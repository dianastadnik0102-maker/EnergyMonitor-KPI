package com.stadnik.energymonitor.viewmodel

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

enum class MeasurementSort(val label: String) {
    NEWEST("Спочатку нові"),
    OLDEST("Спочатку старі"),
    TEMPERATURE("За температурою"),
    PRESSURE("За тиском"),
    POWER("За потужністю")
}

// Тут зберігаємо стан екранів і обробляємо дані
class MeasurementViewModel(
    app: Application
) : AndroidViewModel(app) {

    private val repository =
        MeasurementRepository(
            EnergyDatabase.get(app).measurements()
        )

    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _status =
        MutableLiveData("Готово до введення")

    val status: LiveData<String> = _status

    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _sort =
        MutableStateFlow(MeasurementSort.NEWEST)

    val sort = _sort.asStateFlow()

    private val _highPower = MutableStateFlow(false)
    val highPower = _highPower.asStateFlow()

    // Отримуємо записи з Room
    val records = repository.records
        .catch {
            _error.value =
                "Не вдалося прочитати базу даних"
            emit(emptyList())
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

    // Оновлюємо список при зміні пошуку або фільтрів
    val filteredRecords = combine(
        records,
        query,
        sort,
        highPower
    ) { items, search, order, onlyHighPower ->

        val q = search.trim()

        val filtered = items.filter { item ->

            val matchesSearch =
                q.isEmpty() ||
                        item.note.contains(q, ignoreCase = true) ||
                        item.id.toString().contains(q) ||
                        item.temperature.toString().contains(q) ||
                        item.pressure.toString().contains(q) ||
                        item.power.toString().contains(q) ||
                        DateFormat.getDateTimeInstance()
                            .format(Date(item.timestamp))
                            .contains(q, ignoreCase = true)

            val matchesPower =
                !onlyHighPower || item.power >= 25.0

            matchesSearch && matchesPower
        }

        when (order) {
            MeasurementSort.NEWEST ->
                filtered.sortedByDescending { it.timestamp }

            MeasurementSort.OLDEST ->
                filtered.sortedBy { it.timestamp }

            MeasurementSort.TEMPERATURE ->
                filtered.sortedByDescending { it.temperature }

            MeasurementSort.PRESSURE ->
                filtered.sortedByDescending { it.pressure }

            MeasurementSort.POWER ->
                filtered.sortedByDescending { it.power }
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setSort(value: MeasurementSort) {
        _sort.value = value
    }

    fun setHighPower(value: Boolean) {
        _highPower.value = value
    }

    fun clearFeedback() {
        _error.value = ""
        _message.value = ""
    }

    private fun number(value: String): Double? =
        value.trim()
            .replace(',', '.')
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }

    // Перевіряємо введені показники перед збереженням
    private fun validate(
        t: String,
        p: String,
        w: String,
        note: String
    ): Measurement? {

        val temperature = number(t)
        val pressure = number(p)
        val power = number(w)

        _error.value = when {
            temperature == null ||
                    temperature !in 0.0..350.0 ->
                "Температура: від 0 до 350 °C"

            pressure == null ||
                    pressure !in 0.0..100.0 ->
                "Тиск: від 0 до 100 бар"

            power == null ||
                    power !in 0.0..1000.0 ->
                "Потужність: від 0 до 1000 МВт"

            note.length > 250 ->
                "Примітка: максимум 250 символів"

            else -> ""
        }

        if (_error.value.isNotEmpty()) {
            _status.value = "Помилка валідації"
            return null
        }

        return Measurement(
            temperature = temperature!!,
            pressure = pressure!!,
            power = power!!,
            note = note.trim()
        )
    }

    // Зберігаємо нове вимірювання
    fun save(
        t: String,
        p: String,
        w: String,
        note: String,
        done: () -> Unit
    ) {
        if (_busy.value) return

        clearFeedback()

        val item = validate(t, p, w, note) ?: return

        _busy.value = true
        _status.value = "Збереження"

        viewModelScope.launch {
            try {
                repository.save(item)

                _status.value = "Вимірювання збережено"
                _message.value = "Вимірювання збережено"

                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value =
                    "Не вдалося зберегти вимірювання"
                _status.value = "Помилка збереження"
            } finally {
                _busy.value = false
            }
        }
    }

    // Змінюємо показники, але залишаємо старий ID і дату
    fun update(
        original: Measurement,
        t: String,
        p: String,
        w: String,
        note: String,
        done: () -> Unit
    ) {
        if (_busy.value) return

        clearFeedback()

        val item = validate(t, p, w, note) ?: return

        _busy.value = true
        _status.value = "Оновлення"

        viewModelScope.launch {
            try {
                repository.update(
                    item.copy(
                        id = original.id,
                        timestamp = original.timestamp
                    )
                )

                _status.value = "Запис оновлено"
                _message.value = "Запис успішно оновлено"

                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value =
                    "Не вдалося оновити запис"
                _status.value = "Помилка оновлення"
            } finally {
                _busy.value = false
            }
        }
    }

    // Видаляємо вибраний запис
    fun delete(item: Measurement) {
        if (_busy.value) return

        clearFeedback()
        _busy.value = true

        viewModelScope.launch {
            try {
                repository.delete(item)
                _status.value = "Запис видалено"
                _message.value = "Запис успішно видалено"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value =
                    "Не вдалося видалити запис"
                _status.value = "Помилка видалення"
            } finally {
                _busy.value = false
            }
        }
    }
}

// Форма для ручного введення показників
