package com.stadnik.energymonitor

import android.app.Application
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.viewModelScope
import com.stadnik.energymonitor.data.*
import com.stadnik.energymonitor.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class MeasurementViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val dispatcher = StandardTestDispatcher()

    private lateinit var repository: MeasurementRepository
    private lateinit var vm: MeasurementViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)

        repository = MeasurementRepository(
            FakeMeasurementDao()
        )

        vm = MeasurementViewModel(
            mock(Application::class.java),
            repository
        )
    }

    @After
    fun tearDown() {
        vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    // Перевіряємо збереження правильних показників
    @Test
    fun validMeasurement() = runTest {
        var saved = false

        vm.save("165", "12.5", "28", "Тест") {
            saved = true
        }

        advanceUntilIdle()

        assertTrue(saved)
        assertEquals("", vm.error.value)
        assertFalse(vm.busy.value)
        assertEquals(
            "Вимірювання збережено",
            vm.message.value
        )
    }

    // Температура поза допустимим діапазоном
    @Test
    fun invalidTemperature() = runTest {
        vm.save("400", "12.5", "28", "") {}

        assertEquals(
            "Температура: від 0 до 350 °C",
            vm.error.value
        )
    }

    // Від'ємний тиск
    @Test
    fun invalidPressure() = runTest {
        vm.save("165", "-5", "28", "") {}

        assertEquals(
            "Тиск: від 0 до 100 бар",
            vm.error.value
        )
    }

    // Потужність поза допустимим діапазоном
    @Test
    fun invalidPower() = runTest {
        vm.save("165", "12.5", "1500", "") {}

        assertEquals(
            "Потужність: від 0 до 1000 МВт",
            vm.error.value
        )
    }

    // Текст замість числа
    @Test
    fun invalidNumber() = runTest {
        vm.save("abc", "12.5", "28", "") {}

        assertTrue(vm.error.value.isNotEmpty())
    }

    // Перевіряємо обмеження довжини примітки
    @Test
    fun invalidNote() = runTest {
        vm.save(
            "165", "12.5", "28",
            "a".repeat(251)
        ) {}

        assertEquals(
            "Примітка: максимум 250 символів",
            vm.error.value
        )
    }

    // Дробові числа з комою
    @Test
    fun decimalComma() = runTest {
        var saved = false

        vm.save("165,5", "12,5", "28,2", "") {
            saved = true
        }

        advanceUntilIdle()

        assertTrue(saved)
        assertEquals("", vm.error.value)
    }

    // Пошук записів за приміткою
    @Test
    fun searchMeasurements() = runTest {
        backgroundScope.launch(
            UnconfinedTestDispatcher(testScheduler)
        ) {
            vm.filteredRecords.collect {}
        }

        vm.save("165", "12", "28", "Геотермальна") {}
        runCurrent()

        vm.save("170", "14", "20", "Інша станція") {}
        runCurrent()

        vm.setQuery("Геотермальна")
        runCurrent()

        assertEquals(1, vm.filteredRecords.value.size)
        assertEquals(
            "Геотермальна",
            vm.filteredRecords.value.first().note
        )
    }

    // Фільтрація потужності від 25 МВт
    @Test
    fun filterHighPower() = runTest {
        backgroundScope.launch(
            UnconfinedTestDispatcher(testScheduler)
        ) {
            vm.filteredRecords.collect {}
        }

        vm.save("165", "12", "20", "Низька") {}
        runCurrent()

        vm.save("170", "14", "30", "Висока") {}
        runCurrent()

        vm.setHighPower(true)
        runCurrent()

        assertEquals(1, vm.filteredRecords.value.size)
        assertEquals(
            30.0,
            vm.filteredRecords.value.first().power,
            0.001
        )
    }

    // Сортування за потужністю
    @Test
    fun sortByPower() = runTest {
        backgroundScope.launch(
            UnconfinedTestDispatcher(testScheduler)
        ) {
            vm.filteredRecords.collect {}
        }

        vm.save("165", "12", "20", "Перший") {}
        runCurrent()

        vm.save("170", "14", "35", "Другий") {}
        runCurrent()

        vm.save("175", "15", "28", "Третій") {}
        runCurrent()

        vm.setSort(MeasurementSort.POWER)
        runCurrent()

        assertEquals(
            listOf(35.0, 28.0, 20.0),
            vm.filteredRecords.value.map { it.power }
        )
    }
}