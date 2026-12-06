package com.stadnik.energymonitor.ui.measurements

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
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date
import com.stadnik.energymonitor.data.*
import com.stadnik.energymonitor.viewmodel.*

@Composable
fun MeasurementForm(
    vm: MeasurementViewModel,
    done: () -> Unit
) {
    var t by rememberSaveable { mutableStateOf("") }
    var p by rememberSaveable { mutableStateOf("") }
    var w by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }

    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.clearFeedback()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Ручне введення показників станції",
            style = MaterialTheme.typography.titleLarge
        )

        Text(
            "Навчальні діапазони валідації",
            color = Color.Gray
        )

        MeasurementField(
            "Температура, °C",
            t,
            "Допустимий діапазон: 0–350 °C",
            !busy
        ) { t = it }

        MeasurementField(
            "Тиск, бар",
            p,
            "Допустимий діапазон: 0–100 бар",
            !busy
        ) { p = it }

        MeasurementField(
            "Потужність, МВт",
            w,
            "Допустимий діапазон: 0–1000 МВт",
            !busy
        ) { w = it }

        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Примітка") },
            supportingText = {
                Text("${note.length}/250 символів")
            },
            isError = note.length > 250,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        )

        MeasurementFeedback(error, "", busy)

        // Заповнюємо форму тестовими значеннями
        OutlinedButton(
            onClick = {
                t = "165"
                p = "12.5"
                w = "24.8"
                note = "Демонстраційне вимірювання"
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Заповнити демо-дані")
        }

        Button(
            onClick = {
                vm.save(t, p, w, note) {
                    t = ""
                    p = ""
                    w = ""
                    note = ""
                    done()
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (busy) "Збереження…"
                else "Зберегти вимірювання"
            )
        }
    }
}

// Поле для введення чисел з підказкою
@Composable
private fun MeasurementField(
    label: String,
    value: String,
    hint: String,
    enabled: Boolean = true,
    change: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        label = { Text(label) },
        supportingText = { Text(hint) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

// Показуємо стан завантаження та повідомлення
@Composable
private fun MeasurementFeedback(
    error: String,
    message: String,
    busy: Boolean
) {
    if (busy) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (error.isNotEmpty()) {
        Text(error, color = Color(0xFFFF7777))
    }

    if (message.isNotEmpty()) {
        Text(message, color = Color(0xFF66BB6A))
    }
}

// Пошук і налаштування списку
@Composable
private fun MeasurementFilters(
    vm: MeasurementViewModel
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val highPower by vm.highPower.collectAsStateWithLifecycle()

    var expanded by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = query,
        onValueChange = vm::setQuery,
        label = { Text("Пошук вимірювань") },
        placeholder = {
            Text("Примітка, дата або показник")
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Сортування: ${sort.label}")
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            MeasurementSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        vm.setSort(option)
                        expanded = false
                    }
                )
            }
        }
    }

    Row(
        verticalAlignment =
            androidx.compose.ui.Alignment.CenterVertically
    ) {
        Checkbox(
            checked = highPower,
            onCheckedChange = vm::setHighPower
        )

        Text("Потужність від 25 МВт")
    }

    TextButton(
        onClick = {
            vm.setQuery("")
            vm.setSort(MeasurementSort.NEWEST)
            vm.setHighPower(false)
        }
    ) {
        Text("Скинути фільтри")
    }
}

// Екран зі збереженими вимірюваннями
@Composable
fun MeasurementHistory(
    vm: MeasurementViewModel,
    onEdit: ((Long) -> Unit)? = null
) {
    val records by vm.records.collectAsStateWithLifecycle()
    val filtered by vm.filteredRecords.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var selected by remember {
        mutableStateOf<Measurement?>(null)
    }

    var editing by remember {
        mutableStateOf<Measurement?>(null)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Історія вимірювань",
            style = MaterialTheme.typography.titleLarge
        )

        Text(
            "Збережено записів: ${records.size}",
            color = Color(0xFFFFD500)
        )

        MeasurementFilters(vm)

        Text("Знайдено: ${filtered.size}")

        // Рахуємо середню потужність за всіма записами
        if (records.isNotEmpty()) {
            val average = records.map { it.power }.average()

            Text(
                "Середня потужність: " +
                        "%.2f".format(average) + " МВт"
            )
        }

        MeasurementFeedback(
            if (editing == null) error else "",
            message,
            busy
        )

        if (filtered.isEmpty()) {
            Text(
                if (records.isEmpty())
                    "Поки немає вимірювань."
                else
                    "За заданими умовами нічого не знайдено."
            )
        }

        filtered.forEach { item ->
            key(item.id) {
                MeasurementCard(
                    item = item,
                    enabled = !busy,
                    onEdit = {
                        vm.clearFeedback()

                        // Передаємо ID вибраного запису
                        if (onEdit != null) {
                            onEdit(item.id)
                        } else {
                            editing = item
                        }
                    },
                    onDelete = {
                        selected = item
                    }
                )
            }
        }
    }

    // Запитуємо підтвердження перед видаленням
    selected?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = {
                Text("Видалити вимірювання?")
            },
            text = {
                Text("Цю дію неможливо скасувати.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.delete(item)
                        selected = null
                    }
                ) {
                    Text("Видалити")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { selected = null }
                ) {
                    Text("Скасувати")
                }
            }
        )
    }

    editing?.let { item ->
        MeasurementEditDialog(
            item = item,
            vm = vm,
            close = {
                editing = null
                vm.clearFeedback()
            }
        )
    }
}

// Картка з показниками одного вимірювання
@Composable
private fun MeasurementCard(
    item: Measurement,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                DateFormat.getDateTimeInstance()
                    .format(Date(item.timestamp)),
                color = Color(0xFFFFD500)
            )

            Text("Запис №${item.id}")
            Text("Температура: ${item.temperature} °C")
            Text("Тиск: ${item.pressure} бар")
            Text("Потужність: ${item.power} МВт")

            if (item.note.isNotBlank()) {
                Text(item.note)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onEdit,
                    enabled = enabled
                ) {
                    Text("Редагувати")
                }

                TextButton(
                    onClick = onDelete,
                    enabled = enabled
                ) {
                    Text(
                        "Видалити",
                        color = Color(0xFFFF7777)
                    )
                }
            }
        }
    }
}

// Діалог для редагування вимірювання
@Composable
private fun MeasurementEditDialog(
    item: Measurement,
    vm: MeasurementViewModel,
    close: () -> Unit
) {
    var t by rememberSaveable(item.id) {
        mutableStateOf(item.temperature.toString())
    }

    var p by rememberSaveable(item.id) {
        mutableStateOf(item.pressure.toString())
    }

    var w by rememberSaveable(item.id) {
        mutableStateOf(item.power.toString())
    }

    var note by rememberSaveable(item.id) {
        mutableStateOf(item.note)
    }

    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    AlertDialog(
        onDismissRequest = {
            if (!busy) close()
        },
        title = {
            Text("Редагування №${item.id}")
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MeasurementField(
                    "Температура, °C",
                    t,
                    "0–350 °C",
                    !busy
                ) { t = it }

                MeasurementField(
                    "Тиск, бар",
                    p,
                    "0–100 бар",
                    !busy
                ) { p = it }

                MeasurementField(
                    "Потужність, МВт",
                    w,
                    "0–1000 МВт",
                    !busy
                ) { w = it }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Примітка") },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )

                MeasurementFeedback(error, "", busy)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    vm.update(item, t, p, w, note, close)
                }
            ) {
                Text("Зберегти")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = close
            ) {
                Text("Скасувати")
            }
        }
    )
}

// Окремий екран редагування через навігацію
@Composable
fun MeasurementEditScreen(
    id: Long,
    vm: MeasurementViewModel,
    onBack: () -> Unit
) {
    val records by vm.records.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    // Шукаємо запис за ID, який отримали з історії
    val item = records.find { it.id == id }

    LaunchedEffect(id) {
        vm.clearFeedback()
    }

    if (item == null) {
        Text("Очікування даних або запис не знайдено")

        OutlinedButton(onClick = onBack) {
            Text("Назад")
        }
        return
    }

    // Підставляємо збережені значення у форму
    var t by rememberSaveable(id) {
        mutableStateOf(item.temperature.toString())
    }

    var p by rememberSaveable(id) {
        mutableStateOf(item.pressure.toString())
    }

    var w by rememberSaveable(id) {
        mutableStateOf(item.power.toString())
    }

    var note by rememberSaveable(id) {
        mutableStateOf(item.note)
    }

    Text(
        "Редагування запису №$id",
        color = Color(0xFFFFD500),
        style = MaterialTheme.typography.titleLarge
    )

    Text("ID отримано через Navigation Compose")

    MeasurementField(
        "Температура, °C",
        t,
        "Від 0 до 350 °C",
        !busy
    ) { t = it }

    MeasurementField(
        "Тиск, бар",
        p,
        "Від 0 до 100 бар",
        !busy
    ) { p = it }

    MeasurementField(
        "Потужність, МВт",
        w,
        "Від 0 до 1000 МВт",
        !busy
    ) { w = it }

    OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        label = { Text("Примітка") },
        supportingText = {
            Text("${note.length}/250 символів")
        },
        isError = note.length > 250,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth()
    )

    MeasurementFeedback(error, "", busy)

    // Зберігаємо зміни та повертаємось до історії
    Button(
        onClick = {
            vm.update(item, t, p, w, note, onBack)
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Зберегти зміни")
    }

    // Виходимо без збереження
    OutlinedButton(
        onClick = onBack,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Скасувати")
    }
}
