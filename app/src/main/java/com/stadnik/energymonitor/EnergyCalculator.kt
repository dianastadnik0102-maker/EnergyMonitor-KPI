
package com.stadnik.energymonitor

object EnergyCalculator {

    // Питома теплоємність води, кДж/(кг·°C)
    private const val SPECIFIC_HEAT = 4.186

    // Розрахунок теплової потужності, МВт
    fun calculateThermalPower(
        massFlow: Double,
        inletTemperature: Double,
        outletTemperature: Double
    ): Double {
        require(massFlow > 0)
        require(inletTemperature >= outletTemperature)

        return massFlow * SPECIFIC_HEAT *
                (inletTemperature - outletTemperature) / 1000
    }

    // Розрахунок електричної потужності, МВт
    fun calculateElectricPower(
        thermalPower: Double,
        efficiency: Double
    ): Double {
        require(thermalPower >= 0)
        require(efficiency in 0.0..100.0)

        return thermalPower * efficiency / 100
    }

    // Розрахунок виробленої енергії, МВт·год
    fun calculateEnergy(
        power: Double,
        hours: Double
    ): Double {
        require(power >= 0)
        require(hours >= 0)

        return power * hours
    }

    // Розрахунок коефіцієнта корисної дії, %
    fun calculateEfficiency(
        electricPower: Double,
        thermalPower: Double
    ): Double {
        require(thermalPower > 0)
        require(electricPower in 0.0..thermalPower)

        return electricPower / thermalPower * 100
    }
}
