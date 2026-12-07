package com.stadnik.energymonitor

import com.stadnik.energymonitor.data.Measurement
import org.junit.Assert.*
import org.junit.Test

class DataFilesTest {
    private val row = Measurement(id = 1, temperature = 165.0, pressure = 12.5,
        power = 24.8, note = "Станція, \"контроль\"\nДругий рядок", timestamp = 1796616000000L)

    // Перевірка збереження всіх полів та спеціальних символів.
    @Test fun csvRoundTrip() {
        assertEquals(listOf(row), MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row), false)))
    }
    @Test fun jsonRoundTrip() {
        assertEquals(listOf(row), MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row), true)))
    }
    @Test fun emptyCsv() {
        assertTrue(MeasurementFileCodec.decode(MeasurementFileCodec.encode(emptyList(), false)).isEmpty())
    }
    @Test fun emptyJson() {
        assertTrue(MeasurementFileCodec.decode("[]").isEmpty())
    }
    @Test(expected = IllegalArgumentException::class)
    fun invalidHeader() { MeasurementFileCodec.decode("wrong,header\n1,2") }
    @Test(expected = IllegalArgumentException::class)
    fun invalidTemperature() {
        MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row.copy(temperature = 351.0)), true))
    }
    @Test(expected = IllegalArgumentException::class)
    fun negativePower() {
        MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row.copy(power = -1.0)), false))
    }
    @Test fun boundaryValues() {
        val rows = listOf(row.copy(temperature = 0.0, pressure = 0.0, power = 0.0),
            row.copy(id = 2, temperature = 350.0, pressure = 100.0, power = 1000.0))
        assertEquals(rows, MeasurementFileCodec.decode(MeasurementFileCodec.encode(rows, true)))
    }
    @Test(expected = IllegalArgumentException::class)
    fun invalidTimestamp() {
        MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row.copy(timestamp = 0)), false))
    }
    @Test(expected = IllegalArgumentException::class)
    fun excessiveNote() {
        MeasurementFileCodec.decode(MeasurementFileCodec.encode(listOf(row.copy(note = "a".repeat(251))), true))
    }
}
