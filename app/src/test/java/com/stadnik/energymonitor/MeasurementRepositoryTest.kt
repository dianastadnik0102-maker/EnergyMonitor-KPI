package com.stadnik.energymonitor

import com.stadnik.energymonitor.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

// Тестовий DAO без підключення до справжньої бази
class FakeMeasurementDao : MeasurementDao {

    private val items =
        MutableStateFlow<List<Measurement>>(emptyList())

    private var nextId = 1L

    override fun observeAll() = items

    override suspend fun findById(id: Long): Measurement? =
        items.value.find { it.id == id }

    override suspend fun insert(item: Measurement) {
        val record = if (item.id == 0L) {
            item.copy(id = nextId++)
        } else {
            item
        }

        items.value = (items.value + record)
            .sortedWith(
                compareByDescending<Measurement> { it.timestamp }
                    .thenByDescending { it.id }
            )
    }

    override suspend fun update(item: Measurement) {
        items.value = items.value.map {
            if (it.id == item.id) item else it
        }
    }

    override suspend fun delete(item: Measurement) {
        items.value = items.value.filter {
            it.id != item.id
        }
    }
}

class MeasurementRepositoryTest {

    private val dao = FakeMeasurementDao()
    private val repository = MeasurementRepository(dao)

    private fun measurement() = Measurement(
        id = 1L,
        temperature = 165.0,
        pressure = 12.5,
        power = 28.0,
        note = "Тестове вимірювання"
    )

    // Перевіряємо порожній список
    @Test
    fun emptyRepository() = runTest {
        assertTrue(repository.records.first().isEmpty())
    }

    // Перевіряємо додавання запису
    @Test
    fun saveMeasurement() = runTest {
        repository.save(measurement())

        val records = repository.records.first()

        assertEquals(1, records.size)
        assertEquals(165.0, records[0].temperature, 0.001)
        assertEquals(28.0, records[0].power, 0.001)
    }

    // Перевіряємо пошук за ID
    @Test
    fun findMeasurementById() = runTest {
        repository.save(measurement())

        val result = repository.findById(1L)

        assertNotNull(result)
        assertEquals(measurement().note, result?.note)
    }

    // Перевіряємо редагування запису
    @Test
    fun updateMeasurement() = runTest {
        val original = measurement()

        repository.save(original)

        repository.update(
            original.copy(power = 35.0)
        )

        val result = repository.findById(1L)

        assertNotNull(result)
        assertEquals(35.0, result!!.power, 0.001)
        assertEquals(original.timestamp, result.timestamp)
    }

    // Перевіряємо видалення запису
    @Test
    fun deleteMeasurement() = runTest {
        val item = measurement()

        repository.save(item)
        repository.delete(item)

        assertTrue(repository.records.first().isEmpty())
        assertNull(repository.findById(1L))
    }

    // Перевіряємо пошук неіснуючого запису
    @Test
    fun findMissingMeasurement() = runTest {
        assertNull(repository.findById(999L))
    }
}