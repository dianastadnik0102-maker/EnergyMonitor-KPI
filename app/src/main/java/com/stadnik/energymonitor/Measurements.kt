package com.stadnik.energymonitor

import android.app.Application
import androidx.room.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException

@Entity(tableName = "measurements")
data class Measurement(@PrimaryKey(autoGenerate = true) val id: Long = 0,
                       val temperature: Double, val pressure: Double, val power: Double,
                       val note: String, val timestamp: Long = System.currentTimeMillis())

@Dao
interface MeasurementDao {
    @Query("SELECT * FROM measurements ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<Measurement>>
    @Insert suspend fun insert(item: Measurement)
    @Delete suspend fun delete(item: Measurement)
}

@Database(entities = [Measurement::class], version = 1, exportSchema = false)
abstract class EnergyDatabase : RoomDatabase() {
    abstract fun measurements(): MeasurementDao
    companion object {
        @Volatile private var instance: EnergyDatabase? = null
        fun get(app: Application): EnergyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(app, EnergyDatabase::class.java, "energy.db")
                .build().also { instance = it }
        }
    }
}

class MeasurementRepository(private val dao: MeasurementDao) {
    val records = dao.observeAll()
    suspend fun save(item: Measurement) = dao.insert(item)
    suspend fun delete(item: Measurement) = dao.delete(item)
}

class MeasurementViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = MeasurementRepository(EnergyDatabase.get(app).measurements())
    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()
    val records = repository.records.catch { _error.value = "Не вдалося прочитати базу даних"; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private val _status = MutableLiveData("Готово до введення")
    val status: LiveData<String> = _status
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    fun save(t: String, p: String, w: String, note: String, done: () -> Unit) {
        if (_busy.value) return
        fun number(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        val temp = number(t); val pressure = number(p); val power = number(w)
        _error.value = when {
            temp == null || temp !in 0.0..350.0 -> "Температура: введіть число від 0 до 350 °C"
            pressure == null || pressure !in 0.0..100.0 -> "Тиск: введіть число від 0 до 100 бар"
            power == null || power !in 0.0..1000.0 -> "Потужність: введіть число від 0 до 1000 МВт"
            note.length > 250 -> "Примітка: максимум 250 символів"
            else -> ""
        }
        if (_error.value.isNotEmpty()) { _status.value = "Помилка валідації"; return }
        _busy.value = true
        viewModelScope.launch {
            try {
                repository.save(Measurement(temperature = temp!!, pressure = pressure!!, power = power!!, note = note.trim()))
                _status.value = "Вимірювання збережено"
                done()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _error.value = "Не вдалося зберегти вимірювання" }
            finally { _busy.value = false }
        }
    }
    fun delete(item: Measurement) = viewModelScope.launch {
        try { repository.delete(item); _error.value = "" }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { _error.value = "Не вдалося видалити запис" }
    }
}

@Composable
fun MeasurementForm(vm: MeasurementViewModel, done: () -> Unit) {
    var t by rememberSaveable { mutableStateOf("") }
    var p by rememberSaveable { mutableStateOf("") }
    var w by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    Text("Ручне введення показників станції")
    Text("Навчальні діапазони валідації", color = Color.Gray)
    MeasurementField("Температура, °C", t) { t = it }
    MeasurementField("Тиск, бар", p) { p = it }
    MeasurementField("Потужність, МВт", w) { w = it }
    OutlinedTextField(note, { note = it }, label = { Text("Примітка") }, modifier = Modifier.fillMaxWidth())
    if (error.isNotEmpty()) Text(error, color = Color(0xFFFF7777))
    OutlinedButton(onClick = { t = "165"; p = "12.5"; w = "24.8"; note = "Демонстраційне вимірювання" }, modifier = Modifier.fillMaxWidth()) { Text("Заповнити демо-дані") }
    Button(onClick = { vm.save(t,p,w,note) { t = ""; p = ""; w = ""; note = ""; done() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Збереження…" else "Зберегти вимірювання") }
}

@Composable
private fun MeasurementField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
}

@Composable
fun MeasurementHistory(vm: MeasurementViewModel) {
    val records by vm.records.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Measurement?>(null) }
    Text("Збережено записів: ${records.size}", color = Color(0xFFFFD500))
    if (error.isNotEmpty()) Text(error, color = Color(0xFFFF7777))
    if (records.isEmpty()) Text("Поки немає вимірювань. Додайте запис через головне меню.")
    records.forEach { item ->
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(DateFormat.getDateTimeInstance().format(Date(item.timestamp)), color = Color(0xFFFFD500))
                Text("Температура: ${item.temperature} °C")
                Text("Тиск: ${item.pressure} бар")
                Text("Потужність: ${item.power} МВт")
                if (item.note.isNotBlank()) Text(item.note)
                TextButton(onClick = { selected = item }) { Text("Видалити") }
            }
        }
    }
    selected?.let { item -> AlertDialog(onDismissRequest = { selected = null }, title = { Text("Видалити вимірювання?") }, confirmButton = { TextButton(onClick = { vm.delete(item); selected = null }) { Text("Видалити") } }, dismissButton = { TextButton(onClick = { selected = null }) { Text("Скасувати") } }) }
}
