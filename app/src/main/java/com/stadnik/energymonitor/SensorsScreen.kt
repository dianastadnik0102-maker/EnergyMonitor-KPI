
package com.stadnik.energymonitor

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.random.Random

private val SensorYellow = Color(0xFFFFD500)
private val SensorGreen = Color(0xFFA3E635)
private val SensorRed = Color(0xFFFF7777)

// Навчальна модель промислового датчика
data class EnergySensor(
    val id: Int,
    val name: String,
    val unit: String,
    val value: Double,
    val threshold: Double
) {
    val warning: Boolean
        get() = value > threshold
}

class SensorRepository {

    fun initialSensors() = listOf(
        EnergySensor(1, "Температура", "°C", 165.0, 180.0),
        EnergySensor(2, "Струм", "А", 42.0, 50.0),
        EnergySensor(3, "Напруга", "В", 380.0, 410.0),
        EnergySensor(4, "Потужність", "МВт", 25.0, 30.0)
    )

    // Імітуємо отримання даних від обладнання станції
    fun nextValue(sensor: EnergySensor): Double {
        return when (sensor.id) {
            1 -> Random.nextDouble(155.0, 175.0)
            2 -> Random.nextDouble(38.0, 48.0)
            3 -> Random.nextDouble(370.0, 400.0)
            else -> Random.nextDouble(20.0, 29.0)
        }
    }
}

class EnergySensorViewModel : ViewModel() {

    private val repository = SensorRepository()

    private val _sensors =
        MutableStateFlow(repository.initialSensors())

    val sensors = _sensors.asStateFlow()

    private val _running = MutableStateFlow(true)
    val running = _running.asStateFlow()

    private val _updates = MutableStateFlow(0)
    val updates = _updates.asStateFlow()

    private val _onlyWarnings = MutableStateFlow(false)
    val onlyWarnings = _onlyWarnings.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()

    private val _sort = MutableStateFlow("name")
    val sort = _sort.asStateFlow()

    private val _selectedSensor = MutableStateFlow(0)
    val selectedSensor = _selectedSensor.asStateFlow()

    fun setSort(value: String) {
        _sort.value = value
    }

    fun selectSensor(id: Int) {
        _selectedSensor.value = id
    }

    private var testUntil = 0L

    val visibleSensors = combine(
        sensors,
        onlyWarnings,
        query,
        sort,
        selectedSensor
    ) { list, warnings, search, order, selected ->

        val filtered = list.filter {
            (!warnings || it.warning) &&
                    it.name.contains(search.trim(), true) &&
                (selected == 0 || it.id == selected)
        }

        when (order) {
            "value" -> filtered.sortedByDescending {
                it.value / it.threshold
            }
            "warning" -> filtered.sortedByDescending {
                it.warning
            }
            else -> filtered.sortedBy { it.name }
        }

    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        repository.initialSensors()
    )

    init {
        viewModelScope.launch {
            while (true) {
                delay(2000)

                if (_running.value &&
                    System.currentTimeMillis() >= testUntil
                ) {
                    _sensors.update { list ->
                        list.map {
                            it.copy(
                                value = repository.nextValue(it)
                            )
                        }
                    }

                    _updates.update { it + 1 }
                }
            }
        }
    }

    fun toggleRunning() {
        _running.value = !_running.value
    }

    fun setWarnings(value: Boolean) {
        _onlyWarnings.value = value
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    // Перевіряємо введене порогове значення
    fun setThreshold(id: Int, text: String) {

        val number = text.trim()
            .replace(',', '.')
            .toDoubleOrNull()

        if (number == null ||
            !number.isFinite() ||
            number <= 0 ||
            number > 100000
        ) {
            _message.value =
                "Введіть коректне додатне число"
            return
        }

        _sensors.update { list ->
            list.map {
                if (it.id == id)
                    it.copy(threshold = number)
                else it
            }
        }

        _message.value = "Порогове значення збережено"
    }

    // Створюємо аварійну ситуацію для перевірки
    fun simulateWarning() {

        testUntil = System.currentTimeMillis() + 20000L

        _sensors.update { list ->
            list.map {
                if (it.id == 1)
                    it.copy(value = it.threshold + 15.0)
                else it
            }
        }

        _message.value =
            "Імітація перевищення температури"
    }

    fun resetSensors() {
        testUntil = 0L
        _sensors.value = repository.initialSensors()
        _message.value = "Початкові значення відновлено"
    }
}

@Composable
fun SensorsScreen(
    vm: EnergySensorViewModel = viewModel()
) {

    val context = LocalContext.current

    val sort by vm.sort.collectAsStateWithLifecycle()
    val selectedSensor by vm.selectedSensor.collectAsStateWithLifecycle()

    var sortExpanded by remember { mutableStateOf(false) }
    var sensorExpanded by remember { mutableStateOf(false) }

    val sensors by vm.sensors.collectAsStateWithLifecycle()
    val visible by vm.visibleSensors.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val updates by vm.updates.collectAsStateWithLifecycle()
    val onlyWarnings by vm.onlyWarnings.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var notificationMessage by remember {
        mutableStateOf("")
    }

    var lastAction by remember {
        mutableStateOf(
            EnergyNotifications.lastAction(context)
        )
    }

    var notifiedIds by remember {
        mutableStateOf(emptySet<Int>())
    }

    var permissionGranted by remember {
        mutableStateOf(
            EnergyNotifications.hasPermission(context)
        )
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            permissionGranted = granted

            notificationMessage =
                if (granted)
                    "Сповіщення дозволено"
                else
                    "Дозвіл на сповіщення відхилено"
        }

    LaunchedEffect(Unit) {

        EnergyNotifications.createChannel(context)

        while (true) {
            permissionGranted =
                EnergyNotifications.hasPermission(context)

            lastAction =
                EnergyNotifications.lastAction(context)

            delay(1000)
        }
    }

    // Надсилаємо попередження лише при появі нового перевищення
    LaunchedEffect(sensors, permissionGranted) {

        val warnings = sensors.filter { it.warning }

        val currentIds = warnings.map { it.id }.toSet()

        val newWarnings = warnings.filter {
            it.id !in notifiedIds
        }

        if (permissionGranted && newWarnings.isNotEmpty()) {

            val alert = newWarnings.joinToString("\n") {
                "${it.name}: %.1f".format(it.value) +
                        " ${it.unit}. Поріг: ${it.threshold}"
            }

            if (EnergyNotifications.show(context, alert)) {
                notificationMessage =
                    "Надіслано аварійне сповіщення"

                notifiedIds = currentIds
            }

        } else {
            notifiedIds =
                notifiedIds.intersect(currentIds)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        item {
            Text(
                "ϟ EnergyMonitor",
                color = SensorYellow,
                style = MaterialTheme.typography.titleLarge
            )

            Text(
                "Моніторинг датчиків",
                style = MaterialTheme.typography.headlineSmall
            )

            Text(
                "Геотермальна електростанція"
            )

            Text(
                "Промислові показники демонстраційні",
                style = MaterialTheme.typography.bodySmall
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {

                    Text(
                        if (running)
                            "● Моніторинг активний"
                        else
                            "● Моніторинг призупинено",
                        color =
                            if (running) SensorGreen
                            else SensorRed
                    )

                    Text("Оновлень: $updates")

                    Text(
                        "Датчиків: ${sensors.size}"
                    )

                    Text(
                        "Перевищень: " +
                                sensors.count { it.warning }
                    )

                    Button(
                        onClick = vm::toggleRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (running)
                                "Призупинити"
                            else
                                "Відновити"
                        )
                    }

                    OutlinedButton(
                        onClick = vm::simulateWarning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Імітувати аварію")
                    }

                    TextButton(
                        onClick = vm::resetSensors
                    ) {
                        Text("Скинути показники")
                    }

                    if (message.isNotBlank()) {
                        Text(message)
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = vm::setQuery,
                label = { Text("Пошук датчиків") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.SpaceBetween
            ) {
                Text("Тільки аварійні датчики")

                Switch(
                    checked = onlyWarnings,
                    onCheckedChange = vm::setWarnings
                )
            }
        }

        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    OutlinedButton(
                        onClick = { sensorExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            sensors.find { it.id == selectedSensor }
                                ?.name ?: "Усі датчики"
                        )
                    }

                    DropdownMenu(
                        expanded = sensorExpanded,
                        onDismissRequest = { sensorExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Усі датчики") },
                            onClick = {
                                vm.selectSensor(0)
                                sensorExpanded = false
                            }
                        )

                        sensors.forEach { sensor ->
                            DropdownMenuItem(
                                text = { Text(sensor.name) },
                                onClick = {
                                    vm.selectSensor(sensor.id)
                                    sensorExpanded = false
                                }
                            )
                        }
                    }
                }

                Box {
                    OutlinedButton(
                        onClick = { sortExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when (sort) {
                                "value" -> "За відношенням до порогу"
                                "warning" -> "Спочатку аварійні"
                                else -> "За назвою"
                            }
                        )
                    }

                    DropdownMenu(
                        expanded = sortExpanded,
                        onDismissRequest = { sortExpanded = false }
                    ) {
                        listOf(
                            "name" to "За назвою",
                            "value" to "За відношенням до порогу",
                            "warning" to "Спочатку аварійні"
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    vm.setSort(key)
                                    sortExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item {
                Text("Датчиків не знайдено")
            }
        }

        items(
            items = visible,
            key = { it.id }
        ) { sensor ->

            EnergySensorCard(
                sensor = sensor,
                onSave = {
                    vm.setThreshold(sensor.id, it)
                }
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(10.dp)
                ) {

                    Text(
                        "Сповіщення",
                        color = SensorYellow,
                        style = MaterialTheme.typography.titleLarge
                    )

                    Text(
                        if (permissionGranted)
                            "● Дозвіл отримано"
                        else
                            "● Потрібен дозвіл",
                        color =
                            if (permissionGranted)
                                SensorGreen
                            else SensorRed
                    )

                    if (!permissionGranted &&
                        Build.VERSION.SDK_INT >= 33
                    ) {
                        Button(
                            onClick = {
                                permissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            }
                        ) {
                            Text("Дозволити сповіщення")
                        }
                    }

                    Button(
                        enabled = permissionGranted,
                        onClick = {

                            val sent = EnergyNotifications.show(
                                context,
                                "Тестове попередження EnergyMonitor"
                            )

                            notificationMessage =
                                if (sent)
                                    "Тестове сповіщення надіслано"
                                else
                                    "Немає дозволу"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Тестове сповіщення")
                    }

                    OutlinedButton(
                        enabled = permissionGranted,
                        onClick = {

                            EnergyNotifications.schedule(
                                context,
                                "Час перевірити обладнання станції",
                                60000L
                            )

                            notificationMessage =
                                "Сповіщення заплановано через 1 хв"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Запланувати сповіщення")
                    }

                    OutlinedButton(
                        onClick = {

                            EnergyNotifications.cancelScheduled(
                                context
                            )

                            notificationMessage =
                                "Заплановане сповіщення скасовано"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Скасувати заплановане")
                    }

                    Text(notificationMessage)

                    HorizontalDivider()

                    Text("Остання дія: $lastAction")
                }
            }
        }
    }
}

@Composable
private fun EnergySensorCard(
    sensor: EnergySensor,
    onSave: (String) -> Unit
) {

    var thresholdText by remember(
        sensor.id,
        sensor.threshold
    ) {
        mutableStateOf(sensor.threshold.toString())
    }

    Card(
        modifier = Modifier.fillMaxWidth()
    ) {

        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            Text(
                sensor.name,
                color = SensorYellow,
                style = MaterialTheme.typography.titleLarge
            )

            Text(
                "%.1f".format(sensor.value) +
                        " ${sensor.unit}",
                color =
                    if (sensor.warning)
                        SensorRed
                    else SensorGreen,
                style =
                    MaterialTheme.typography.headlineMedium
            )

            Text(
                if (sensor.warning)
                    "⚠ Перевищення порогу"
                else
                    "● Показник у нормі",
                color =
                    if (sensor.warning)
                        SensorRed
                    else SensorGreen
            )

            LinearProgressIndicator(
                progress = {
                    (sensor.value / sensor.threshold)
                        .toFloat()
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
                color =
                    if (sensor.warning)
                        SensorRed
                    else SensorGreen
            )

            OutlinedTextField(
                value = thresholdText,
                onValueChange = {
                    thresholdText = it
                },
                label = {
                    Text("Порогове значення, ${sensor.unit}")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedButton(
                onClick = {
                    onSave(thresholdText)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Зберегти поріг")
            }
        }
    }
}

