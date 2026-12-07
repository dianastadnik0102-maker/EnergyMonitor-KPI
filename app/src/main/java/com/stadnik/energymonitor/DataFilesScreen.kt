package com.stadnik.energymonitor

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.stadnik.energymonitor.data.EnergyDatabase
import com.stadnik.energymonitor.data.Measurement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Окремий код перетворення даних для повторного використання і тестів.
object MeasurementFileCodec {
    private val gson = Gson()
    private const val header = "id,temperature,pressure,power,note,timestamp"
    fun encode(rows: List<Measurement>, json: Boolean): String = if (json) {
        gson.toJson(rows)
    } else buildString {
        appendLine(header)
        rows.forEach { r ->
            val note = "\"" + r.note.replace("\"", "\"\"") + "\""
            appendLine("${r.id},${r.temperature},${r.pressure},${r.power},$note,${r.timestamp}")
        }
    }
    fun decode(text: String): List<Measurement> {
        val clean = text.removePrefix("\uFEFF").trim()
        val rows: List<Measurement> = if (clean.startsWith("[")) {
            gson.fromJson<List<Measurement>>(clean, object : TypeToken<List<Measurement>>() {}.type)
                ?: error("Порожній JSON")
        } else {
            val table = parseCsv(clean)
            require(table.firstOrNull()?.joinToString(",") == header) { "Неправильний заголовок CSV" }
            table.drop(1).map { r ->
                require(r.size == 6) { "CSV: потрібно 6 полів" }
                Measurement(id = r[0].toLong(), temperature = r[1].toDouble(), pressure = r[2].toDouble(), power = r[3].toDouble(), note = r[4], timestamp = r[5].toLong())
            }
        }
        require(rows.size <= 10000) { "Забагато записів" }
        rows.forEach { r ->
            require(r.temperature in 0.0..350.0 && r.pressure in 0.0..100.0 && r.power in 0.0..1000.0 && r.note.length <= 250 && r.timestamp > 0) { "Некоректні показники вимірювання" }
        }
        return rows
    }
    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() { row.add(field.toString()); field.clear() }
        fun endRow() { endField(); rows.add(row.toList()); row.clear() }
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' && quoted && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                c == '"' -> { quoted = !quoted }
                c == ',' && !quoted -> endField()
                c == '\n' && !quoted -> endRow()
                c == '\r' && !quoted -> { if (i + 1 >= text.length || text[i + 1] != '\n') endRow() }
                else -> field.append(c)
            }
            i++
        }
        require(!quoted) { "Незакриті лапки CSV" }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

class DataFilesViewModel(app: Application) : AndroidViewModel(app) {
    val local = EnergyDatabase.get(app).measurements().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _imported = MutableStateFlow<List<Measurement>?>(null)
    val imported = _imported.asStateFlow()
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private fun task(block: suspend () -> String) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try { _message.value = block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _message.value = "Помилка: ${e.message ?: "некоректний файл"}" }
            finally { _busy.value = false }
        }
    }
    fun read(uri: Uri) = task {
        val rows = withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 5_000_000) { "Файл більший за 5 МБ" }
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            } ?: error("Не вдалося відкрити файл")
            MeasurementFileCodec.decode(bytes.toString(Charsets.UTF_8))
        }
        _imported.value = rows
        "Імпортовано записів: ${rows.size}"
    }
    fun write(uri: Uri, rows: List<Measurement>, json: Boolean) = task {
        withContext(Dispatchers.IO) {
            val text = MeasurementFileCodec.encode(rows, json)
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("Не вдалося записати файл")
        }
        "Збережено ${if (json) "JSON" else "CSV"}: ${rows.size} записів"
    }
    fun showLocal() { _imported.value = null; _message.value = "Показано дані Room" }
}

@Composable
fun DataFilesScreen(vm: DataFilesViewModel = viewModel()) {
    val local by vm.local.collectAsStateWithLifecycle()
    val imported by vm.imported.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var period by remember { mutableStateOf(0) }
    var sort by remember { mutableStateOf(0) }
    val source = imported ?: local
    val now = System.currentTimeMillis()
    val filtered = source.filter { period == 0 || it.timestamp >= now - period * 86400000L }
    val rows = when (sort) {
        1 -> filtered.sortedByDescending { it.power }
        2 -> filtered.sortedByDescending { it.temperature }
        else -> filtered.sortedByDescending { it.timestamp }
    }
    val currentRows by rememberUpdatedState(rows)
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::read) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let { vm.write(it, currentRows, false) } }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.write(it, currentRows, true) } }
    val yellow = Color(0xFFFFD500)
    val date = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("ϟ EnergyMonitor", color = yellow, style = MaterialTheme.typography.titleLarge)
            Text("CSV / JSON", style = MaterialTheme.typography.headlineSmall)
            Text(if (imported == null) "Джерело: база Room" else "Джерело: імпортований файл (перегляд)")
            Button(onClick = { open.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Імпортувати CSV / JSON") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { csv.launch("measurements.csv") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Експорт CSV") }
                Button(onClick = { json.launch("measurements.json") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Експорт JSON") }
            }
            OutlinedButton(onClick = vm::showLocal, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Повернутися до Room") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message, color = if (message.startsWith("Помилка")) Color(0xFFFF7777) else yellow)
            Text("Період")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Усі", 1 to "24 год", 7 to "7 днів", 30 to "30 днів").forEach { (v, label) ->
                    FilterChip(selected = period == v, onClick = { period = v }, label = { Text(label) })
                }
            }
            Text("Сортування")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Дата", "Потужність", "Температура").forEachIndexed { i, label ->
                    FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(label) })
                }
            }
            Text("Записів: ${rows.size}", color = yellow)
            if (rows.isNotEmpty()) {
                Text("Середня потужність: %.2f МВт".format(rows.map { it.power }.average()))
                Text("Мінімум: %.2f МВт • Максимум: %.2f МВт".format(rows.minOf { it.power }, rows.maxOf { it.power }))
                Text("Графік потужності за часом (до 60 точок)")
                val points = rows.sortedBy { it.timestamp }.takeLast(60)
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val max = points.maxOf { it.power }.coerceAtLeast(1.0)
                    val coords = points.mapIndexed { i, r -> Offset(size.width * i / (points.size - 1).coerceAtLeast(1), size.height * (1 - r.power / max).toFloat()) }
                    coords.zipWithNext().forEach { (a,b) -> drawLine(yellow, a,b, 3.dp.toPx()) }
                    coords.forEach { drawCircle(yellow, 3.dp.toPx(), it) }
                }
            } else Text("Немає записів за вибраний період")
        }
        items(rows) { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(date.format(Date(r.timestamp)), color = yellow)
                    Text("${r.temperature} °C • ${r.pressure} бар • ${r.power} МВт")
                    Text(r.note)
                }
            }
        }
    }
}
