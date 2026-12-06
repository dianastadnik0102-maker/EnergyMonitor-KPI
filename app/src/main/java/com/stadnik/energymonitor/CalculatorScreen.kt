
package com.stadnik.energymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun CalculatorScreen() {

    val yellow = Color(0xFFFFD500)

    var flow by remember { mutableStateOf("500") }
    var inlet by remember { mutableStateOf("165") }
    var outlet by remember { mutableStateOf("80") }
    var efficiency by remember { mutableStateOf("14") }
    var hours by remember { mutableStateOf("24") }

    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF222226)
        )
    ) {

        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Text(
                "ENGINEERING TOOLS",
                color = yellow,
                fontSize = 11.sp,
                letterSpacing = 2.sp
            )

            Text(
                "Калькулятор потужності",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                "Розрахунок параметрів геотермальної електростанції",
                color = Color(0xFFA1A1AA),
                fontSize = 13.sp
            )

            CalculatorField(
                "Витрата теплоносія, кг/с",
                flow
            ) { flow = it }

            CalculatorField(
                "Температура на вході, °C",
                inlet
            ) { inlet = it }

            CalculatorField(
                "Температура на виході, °C",
                outlet
            ) { outlet = it }

            CalculatorField(
                "ККД, %",
                efficiency
            ) { efficiency = it }

            CalculatorField(
                "Тривалість роботи, год",
                hours
            ) { hours = it }

            Button(
                onClick = {

                    try {
                        val f = flow.replace(',', '.').toDouble()
                        val t1 = inlet.replace(',', '.').toDouble()
                        val t2 = outlet.replace(',', '.').toDouble()
                        val e = efficiency.replace(',', '.').toDouble()
                        val h = hours.replace(',', '.').toDouble()

                        require(
                            listOf(f, t1, t2, e, h)
                                .all { it.isFinite() }
                        )

                        require(f > 0)
                        require(t1 > t2)
                        require(e in 0.0..100.0)
                        require(h >= 0)

                        val thermal =
                            EnergyCalculator.calculateThermalPower(
                                f, t1, t2
                            )

                        val electric =
                            EnergyCalculator.calculateElectricPower(
                                thermal, e
                            )

                        val energy =
                            EnergyCalculator.calculateEnergy(
                                electric, h
                            )

                        val calculatedEfficiency =
                            EnergyCalculator.calculateEfficiency(
                                electric, thermal
                            )

                        require(
                            listOf(
                                thermal,
                                electric,
                                energy,
                                calculatedEfficiency
                            ).all { it.isFinite() }
                        )

                        result = String.format(
                            Locale.US,
                            "Теплова потужність: %.2f МВт\n\n" +
                                    "Електрична потужність: %.2f МВт\n\n" +
                                    "Вироблена енергія: %.2f МВт·год\n\n" +
                                    "ККД станції: %.2f %%",
                            thermal,
                            electric,
                            energy,
                            calculatedEfficiency
                        )

                        error = ""

                    } catch (exception: IllegalArgumentException) {

                        result = ""

                        error = "Перевірте введені дані. " +
                                "Витрата має бути більшою за 0, " +
                                "вхідна температура — вищою за вихідну, " +
                                "ККД — від 0 до 100%, " +
                                "час — невід’ємним."
                    }
                },

                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),

                shape = RoundedCornerShape(15.dp),

                colors = ButtonDefaults.buttonColors(
                    containerColor = yellow,
                    contentColor = Color.Black
                )

            ) {
                Text(
                    "Розрахувати",
                    fontWeight = FontWeight.Bold
                )
            }

            if (error.isNotEmpty()) {
                Text(
                    error,
                    color = Color(0xFFFF6B6B),
                    fontSize = 13.sp
                )
            }

            if (result.isNotEmpty()) {

                HorizontalDivider(
                    color = Color(0xFF444448)
                )

                Text(
                    "РЕЗУЛЬТАТИ РОЗРАХУНКУ",
                    color = yellow,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    result,
                    color = Color.White,
                    fontSize = 16.sp,
                    lineHeight = 24.sp
                )
            }
        }
    }
}

@Composable
private fun CalculatorField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color(0xFFFFD500),
            focusedLabelColor = Color(0xFFFFD500),
            unfocusedBorderColor = Color(0xFF555559),
            unfocusedTextColor = Color.White,
            focusedTextColor = Color.White
        )
    )
}
