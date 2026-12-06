package com.stadnik.energymonitor

import org.junit.Assert.*
import org.junit.Test

class EnergyCalculatorTest {

    // Розрахунок теплової потужності
    @Test
    fun thermalPower() {
        val result = EnergyCalculator.calculateThermalPower(
            500.0, 165.0, 80.0
        )

        assertEquals(177.905, result, 0.001)
    }

    // Розрахунок електричної потужності
    @Test
    fun electricPower() {
        val result = EnergyCalculator.calculateElectricPower(
            177.905, 14.0
        )

        assertEquals(24.9067, result, 0.001)
    }

    // Розрахунок виробленої енергії
    @Test
    fun generatedEnergy() {
        val result = EnergyCalculator.calculateEnergy(
            25.0, 24.0
        )

        assertEquals(600.0, result, 0.001)
    }

    // Розрахунок ККД
    @Test
    fun efficiency() {
        val result = EnergyCalculator.calculateEfficiency(
            25.0, 100.0
        )

        assertEquals(25.0, result, 0.001)
    }

    // Некоректна витрата теплоносія
    @Test(expected = IllegalArgumentException::class)
    fun invalidMassFlow() {
        EnergyCalculator.calculateThermalPower(
            -500.0, 165.0, 80.0
        )
    }

    // Некоректна різниця температур
    @Test(expected = IllegalArgumentException::class)
    fun invalidTemperature() {
        EnergyCalculator.calculateThermalPower(
            500.0, 80.0, 165.0
        )
    }

    // ККД понад 100 відсотків
    @Test(expected = IllegalArgumentException::class)
    fun invalidEfficiency() {
        EnergyCalculator.calculateElectricPower(
            100.0, 150.0
        )
    }

    // Від'ємний час роботи
    @Test(expected = IllegalArgumentException::class)
    fun invalidHours() {
        EnergyCalculator.calculateEnergy(
            25.0, -24.0
        )
    }
}