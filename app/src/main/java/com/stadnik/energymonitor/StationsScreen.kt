package com.stadnik.energymonitor

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

private val Accent = Color(0xFFFFD500)
private val Good = Color(0xFFA3E635)
private val Bad = Color(0xFFFF7777)

data class GeoStation(val id: Int, val name: String, val latitude: Double,
                      val longitude: Double, val temperature: Double, val power: Double,
                      val active: Boolean, val type: String, val updated: Long = 0)

class GeoStationRepository {
    val initial = listOf(
        GeoStation(1,"Hellisheiði",64.037,-21.400,180.0,303.0,true,"Когенераційна"),
        GeoStation(2,"Nesjavellir",64.108,-21.257,175.0,120.0,true,"Когенераційна"),
        GeoStation(3,"Krafla",65.703,-16.773,195.0,60.0,true,"Електрична"),
        GeoStation(4,"Svartsengi",63.879,-22.435,165.0,75.0,true,"Когенераційна"),
        GeoStation(5,"Reykjanes",63.826,-22.680,185.0,100.0,true,"Електрична"),
        GeoStation(6,"Bjarnarflag",65.641,-16.856,150.0,0.0,false,"Електрична")
    )
    // Два незалежні навчальні джерела, кожне має свій інтервал.
    fun temperatures(fail: () -> Boolean): Flow<Map<Int, Double>> = flow {
        while (true) {
            if (fail()) throw IOException("Імітація помилки датчика температури")
            emit(initial.associate { it.id to (it.temperature + if (it.active) Random.nextDouble(-2.0,2.0) else 0.0) })
            delay(3000)
        }
    }
    fun powers(): Flow<Map<Int, Double>> = flow {
        while (true) {
            emit(initial.associate { it.id to (it.power + if (it.active) Random.nextDouble(-3.0,3.0) else 0.0) })
            delay(4000)
        }
    }
}

data class GeoFilters(val query: String = "", val status: String = "Усі", val type: String = "Усі",
                      val high: Boolean = false, val sort: String = "Назва")

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GeoStationViewModel : ViewModel() {
    private val repo = GeoStationRepository()
    private val latest = MutableStateFlow(repo.initial)
    private val fail = java.util.concurrent.atomic.AtomicBoolean(false)
    val running = MutableStateFlow(true)
    val filters = MutableStateFlow(GeoFilters())
    val selected = MutableStateFlow<Int?>(null)
    val updates = MutableStateFlow(0)
    val message = MutableStateFlow("Потоки працюють")
    val retries = MutableStateFlow(0)
    fun simulateError() { fail.set(true) }
    // retryWhen повторно запускає джерело після навчальної помилки.
    private fun source() = combine(
        repo.temperatures { fail.getAndSet(false) }.retryWhen { cause, _ ->
            if (cause is IOException) {
                retries.value += 1
                message.value = "Помилка датчика. Повтор через 2 секунди…"
                delay(2000)
                true
            } else false
        }.onEach { message.value = "Потоки працюють" },
        repo.powers()
    ) { t, p ->
        val now = System.currentTimeMillis()
        repo.initial.map { it.copy(temperature = t.getValue(it.id), power = p.getValue(it.id), updated = now) }
    }.onEach { latest.value = it; updates.value += 1 }
        .catch { message.value = "Помилка потоку: ${it.message}"; emit(latest.value) }
    val stations = running.flatMapLatest { if (it) source() else flowOf(latest.value) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), repo.initial)
    val visible = combine(stations, filters) { list, f ->
        val result = list.filter {
            (it.name.contains(f.query.trim(), true) || "Ісландія".contains(f.query.trim(), true)) &&
                    (f.status == "Усі" || it.active == (f.status == "Активні")) &&
                    (f.type == "Усі" || it.type == f.type) && (!f.high || it.power >= 100)
        }
        when(f.sort) {
            "Потужність" -> result.sortedByDescending { it.power }
            "Температура" -> result.sortedByDescending { it.temperature }
            "Дата" -> result.sortedByDescending { it.updated }
            else -> result.sortedBy { it.name }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), repo.initial)
}

private fun dateText(time: Long) = if (time == 0L) "Очікування даних" else
    SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(time))

@Composable
private fun Choice(label: String, value: String, options: List<String>, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: $value") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { change(option); expanded = false }) }
        }
    }
}

@Composable
fun StationsScreen(vm: GeoStationViewModel = viewModel()) {
    val context = LocalContext.current
    val all by vm.stations.collectAsStateWithLifecycle()
    val stations by vm.visible.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val updates by vm.updates.collectAsStateWithLifecycle()
    val retries by vm.retries.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var detail by rememberSaveable { mutableStateOf<Int?>(null) }
    var location by remember { mutableStateOf<GeoPoint?>(null) }
    var locationMessage by remember { mutableStateOf("Місцеположення ще не визначено") }
    var loading by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf<CancellationTokenSource?>(null) }
    val client = remember(context) { LocationServices.getFusedLocationProviderClient(context) }
    DisposableEffect(Unit) { onDispose { token?.cancel() } }
    fun allowed(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission")
    fun locate() {
        if (!allowed(Manifest.permission.ACCESS_FINE_LOCATION) && !allowed(Manifest.permission.ACCESS_COARSE_LOCATION)) return
        token?.cancel()
        val request = CancellationTokenSource(); token = request
        loading = true; locationMessage = "Визначаємо координати…"
        try {
            client.getCurrentLocation(if (allowed(Manifest.permission.ACCESS_FINE_LOCATION)) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY, request.token)
                .addOnSuccessListener { result ->
                    loading = false
                    if (result == null) locationMessage = "Координати недоступні. Перевірте GPS."
                    else { location = GeoPoint(result.latitude,result.longitude); vm.selected.value = null
                        locationMessage = "Широта: %.5f\nДовгота: %.5f".format(result.latitude,result.longitude) }
                }.addOnFailureListener { loading = false; locationMessage = "Не вдалося отримати координати" }
        } catch (e: SecurityException) { loading = false; locationMessage = "Доступ заборонено" }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) locate() else locationMessage = "Дозвіл відхилено"
    }
    val detailStation = all.find { it.id == detail }
    BackHandler(detail != null) { detail = null }
    if (detailStation != null) {
        LazyColumn(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Детальна інформація", style = MaterialTheme.typography.headlineSmall, color = Accent)
                StationInfo(detailStation)
                Text("Координати: ${detailStation.latitude}, ${detailStation.longitude}")
                Text("Навчальні показники геотермальної електростанції в Ісландії.")
                Button(onClick = { detail = null }, modifier = Modifier.fillMaxWidth()) { Text("Назад до списку") }
            }
        }
        return
    }
    // Карта і список прокручуються разом.
    val listState = rememberLazyListState()
    var mapFocus by remember { mutableStateOf(0) }
    var showMap by remember { mutableStateOf(0) }
    var markerSelection by remember { mutableStateOf(0) }
    var mapTarget by remember { mutableStateOf<GeoPoint?>(null) }
    val mapPanel: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { modifier, mapHeight ->
        Column(modifier.clipToBounds(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Карта станцій", color = Accent, style = MaterialTheme.typography.titleMedium)
            StationMap(stations, selected, location, mapTarget, mapFocus, mapHeight) { id ->
                vm.selected.value = id
                mapTarget = stations.find { it.id == id }?.let { GeoPoint(it.latitude,it.longitude) }
                mapFocus++
                markerSelection++
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { mapTarget = null; mapFocus++ }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent), modifier = Modifier.weight(1f)) { Text("До станцій") }
                Button(onClick = {
                    if (allowed(Manifest.permission.ACCESS_FINE_LOCATION) || allowed(Manifest.permission.ACCESS_COARSE_LOCATION)) locate()
                    else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, enabled = !loading, modifier = Modifier.weight(1f)) { Text("Мій GPS") }
            }
        }
    }
    val listPanel: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { modifier, mapHeight ->
        LazyColumn(state = listState, modifier = modifier, contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "map") { mapPanel(Modifier.fillMaxWidth(), mapHeight) }
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(locationMessage)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Навчальні дані • Ісландія", color = Accent)
                    Text(if (running) message else "Оновлення призупинено", color = if (running && message == "Потоки працюють") Good else Accent)
                    Text("Оновлень: $updates • Повторів: $retries")
                    Text("Температура: 3 с • Потужність: 4 с")
                    Text("Сумарна потужність: %.1f МВт".format(all.sumOf { it.power }))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.running.value = !running }, modifier = Modifier.weight(1f)) { Text(if (running) "Пауза" else "Відновити") }
                        OutlinedButton(onClick = vm::simulateError, enabled = running, modifier = Modifier.weight(1f)) { Text("Тест помилки") }
                    }
                    OutlinedTextField(value = filters.query, onValueChange = { vm.filters.value = filters.copy(query = it) }, label = { Text("Пошук станції") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Choice("Статус", filters.status, listOf("Усі","Активні","Неактивні")) { vm.filters.value = filters.copy(status = it) }
                    Choice("Тип", filters.type, listOf("Усі","Когенераційна","Електрична")) { vm.filters.value = filters.copy(type = it) }
                    Row { Checkbox(checked = filters.high, onCheckedChange = { vm.filters.value = filters.copy(high = it) }); Text("Потужність від 100 МВт", modifier = Modifier.padding(top = 12.dp)) }
                    Choice("Сортування", filters.sort, listOf("Назва","Потужність","Температура","Дата")) { vm.filters.value = filters.copy(sort = it) }
                    TextButton(onClick = { vm.filters.value = GeoFilters(); vm.selected.value = null }) { Text("Скинути фільтри") }
                    Text("Знайдено: ${stations.size}")
                }
            }
            items(stations, key = { it.id }) { station ->
                Card(modifier = Modifier.fillMaxWidth().clickable { detail = station.id }, colors = CardDefaults.cardColors(containerColor = if (selected == station.id) Color(0xFF45402A) else Color(0xFF29292E))) {
                    Column(Modifier.padding(12.dp)) {
                        StationInfo(station)
                        OutlinedButton(onClick = { vm.selected.value = station.id; mapTarget = GeoPoint(station.latitude,station.longitude); mapFocus++; showMap++ }, modifier = Modifier.fillMaxWidth()) { Text("Показати на карті") }
                        TextButton(onClick = { detail = station.id }) { Text("Детальніше") }
                    }
                }
            }
            if (stations.isEmpty()) item { Text("Станцій не знайдено") }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(Color(0xFF111114))) {
        val mapHeight = if (maxWidth > maxHeight) 112.dp else 240.dp
        listPanel(Modifier.fillMaxSize(), mapHeight)
    }
    LaunchedEffect(location) {
        location?.let { mapTarget = it; mapFocus++; listState.animateScrollToItem(0) }
    }
    LaunchedEffect(showMap) { if (showMap > 0) listState.animateScrollToItem(0) }
    LaunchedEffect(markerSelection) {
        if (markerSelection == 0) return@LaunchedEffect
        val index = stations.indexOfFirst { it.id == selected }
        if (index >= 0) listState.animateScrollToItem(index + 2)
    }

}

@Composable
private fun StationInfo(s: GeoStation) {
    Text(s.name, color = Accent, style = MaterialTheme.typography.titleLarge)
    Text("Ісландія • Геотермальна • ${s.type}")
    Text(if (s.active) "● Активна" else "● Неактивна", color = if (s.active) Good else Bad)
    Text("Температура: %.1f °C".format(s.temperature))
    Text("Потужність: %.1f МВт".format(s.power))
    Text("Оновлено: ${dateText(s.updated)}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun StationMap(stations: List<GeoStation>, selected: Int?, location: GeoPoint?, target: GeoPoint?, focus: Int, height: androidx.compose.ui.unit.Dp, onSelect: (Int) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val callback by rememberUpdatedState(onSelect)
    val map = remember(context) {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply { setTileSource(TileSourceFactory.MAPNIK); setMultiTouchControls(true); controller.setZoom(6.0); controller.setCenter(GeoPoint(64.9,-19.0)) }
    }
    val markers = remember(map) { mutableMapOf<Int, Marker>() }
    DisposableEffect(map,lifecycle) {
        val observer = LifecycleEventObserver { _, event -> when(event) {
            Lifecycle.Event.ON_RESUME -> map.onResume()
            Lifecycle.Event.ON_PAUSE -> map.onPause()
            else -> Unit
        } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); map.onPause(); map.onDetach() }
    }
    AndroidView(factory = { map }, modifier = Modifier.fillMaxWidth().height(height).clipToBounds(), update = { view ->
        val ids = stations.map { it.id }.toSet()
        (markers.keys - ids).forEach { id -> markers.remove(id)?.let { it.closeInfoWindow(); view.overlays.remove(it) } }
        stations.forEach { s ->
            val marker = markers.getOrPut(s.id) {
                Marker(view).apply {
                    position = GeoPoint(s.latitude,s.longitude)
                    setAnchor(Marker.ANCHOR_CENTER,Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { m, _ -> callback(s.id); m.showInfoWindow(); true }
                    view.overlays.add(this)
                }
            }
            marker.title = s.name
            marker.snippet = "Геотермальна • ${s.type}\n%.1f МВт".format(s.power)
            marker.alpha = if (selected == null || selected == s.id) 1f else 0.45f
            if (selected == s.id && !marker.isInfoWindowShown) marker.showInfoWindow()
            if (selected != s.id && marker.isInfoWindowShown) marker.closeInfoWindow()
        }
        view.invalidate()
    })
    DisposableEffect(map, location) {
        val marker = location?.let { point -> Marker(map).apply { position = point; title = "Моє місцеположення"; map.overlays.add(this); map.invalidate() } }
        onDispose { marker?.let { map.overlays.remove(it) } }
    }
    LaunchedEffect(focus) {
        if (target == null) { map.controller.setZoom(6.0); map.controller.animateTo(GeoPoint(64.9,-19.0)) }
        else { map.controller.setZoom(11.0); map.controller.animateTo(target) }
    }
}
