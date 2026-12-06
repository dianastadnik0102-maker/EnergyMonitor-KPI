package com.stadnik.energymonitor

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.stadnik.energymonitor.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeasurementDatabaseTest {

    private lateinit var database: EnergyDatabase
    private lateinit var dao: MeasurementDao
    private lateinit var repository: MeasurementRepository

    @Before
    fun setup() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            EnergyDatabase::class.java
        ).build()

        dao = database.measurements()
        repository = MeasurementRepository(dao)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun measurement() = Measurement(
        temperature = 165.0,
        pressure = 12.5,
        power = 28.0,
        note = "Інтеграційний тест"
    )

    // Перевіряємо збереження в Room
    @Test
    fun insertAndRead() = runBlocking {
        repository.save(measurement())

        val records = repository.records.first()

        assertEquals(1, records.size)
        assertEquals(165.0, records.first().temperature, 0.001)
        assertEquals(28.0, records.first().power, 0.001)
        assertTrue(records.first().id > 0)
    }

    // Перевіряємо пошук запису за ID
    @Test
    fun findById() = runBlocking {
        repository.save(measurement())

        val item = repository.records.first().first()
        val result = repository.findById(item.id)

        assertEquals(item, result)
    }

    // Перевіряємо оновлення запису
    @Test
    fun updateRecord() = runBlocking {
        repository.save(measurement())

        val item = repository.records.first().first()

        repository.update(
            item.copy(power = 35.0)
        )

        val updated = repository.findById(item.id)

        assertNotNull(updated)
        assertEquals(35.0, updated!!.power, 0.001)
        assertEquals(item.timestamp, updated.timestamp)
    }

    // Перевіряємо видалення запису
    @Test
    fun deleteRecord() = runBlocking {
        repository.save(measurement())

        val item = repository.records.first().first()

        repository.delete(item)

        assertTrue(repository.records.first().isEmpty())
        assertNull(repository.findById(item.id))
    }

    // Перевіряємо порядок записів
    @Test
    fun recordsOrder() = runBlocking {
        repository.save(
            measurement().copy(timestamp = 1000L)
        )

        repository.save(
            measurement().copy(timestamp = 2000L)
        )

        val records = repository.records.first()

        assertEquals(2, records.size)
        assertEquals(2000L, records[0].timestamp)
        assertEquals(1000L, records[1].timestamp)
    }
}