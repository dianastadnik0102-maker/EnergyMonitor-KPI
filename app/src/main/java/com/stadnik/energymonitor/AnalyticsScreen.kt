
package com.stadnik.energymonitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AnalyticsYellow = Color(0xFFFFD500)
private val AnalyticsGreen = Color(0xFFA3E635)
private val AnalyticsBlue = Color(0xFF60A5FA)
private val AnalyticsGrid = Color(0xFF52525B)

// Окремий запис потужності та виробленої енергії
data class EnergySample(
    val time: Long,
    val power: Double,
    val energy: Double
)

class AnalyticsRepository {

    fun initialData(): List<EnergySample> {

        val now = System.currentTimeMillis()

        return List(168) { index ->

            val power = Random.nextDouble(20.0, 30.0)

            EnergySample(
                time = now - (168 - index) * 3600000L,
                power = power,
                energy = power
            )
        }
    }

    // Імітація нового годинного запису
    fun nextSample(previous: EnergySample): EnergySample {

        val power = Random.nextDouble(20.0, 30.0)

        return EnergySample(
            time = previous.time + 3600000L,
            power = power,
            energy = power
        )
    }
}

class EnergyAnalyticsViewModel : ViewModel() {

    private val repository = AnalyticsRepository()

    private val _samples =
        MutableStateFlow(repository.initialData())

    val samples = _samples.asStateFlow()

    private val _period = MutableStateFlow(24)
    val period = _period.asStateFlow()

    private val _running = MutableStateFlow(true)
    val running = _running.asStateFlow()

    private val _updates = MutableStateFlow(0)
    val updates = _updates.asStateFlow()

    val visibleSamples = combine(
        samples,
        period
    ) { data, hours ->

        data.takeLast(hours)

    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        _samples.value.takeLast(24)
    )

    init {
        viewModelScope.launch {

            while (true) {

                delay(3000)

                if (_running.value) {
                    addSample()
                }
            }
        }
    }

    fun addSample() {

        _samples.update { list ->

            (
                    list + repository.nextSample(list.last())
                    ).takeLast(168)
        }

        _updates.update { it + 1 }
    }

    fun setPeriod(hours: Int) {
        _period.value = hours
    }

    fun toggleRunning() {
        _running.value = !_running.value
    }
}

@Composable
fun AnalyticsScreen(
    vm: EnergyAnalyticsViewModel = viewModel()
) {

    val samples by vm.visibleSamples
        .collectAsStateWithLifecycle()

    val period by vm.period
        .collectAsStateWithLifecycle()

    val running by vm.running
        .collectAsStateWithLifecycle()

    val updates by vm.updates
        .collectAsStateWithLifecycle()

    var showBothCharts by remember {
        mutableStateOf(false)
    }

    var zoom by remember {
        mutableStateOf(1f)
    }

    var selectedIndex by remember {
        mutableStateOf(-1)
    }

    var chartType by remember {
        mutableStateOf("line")
    }

    val count = (samples.size / zoom)
        .roundToInt()
        .coerceAtLeast(2)

    val chartSamples = samples.takeLast(count)

    val values = chartSamples.map {
        if (chartType == "line")
            it.power
        else
            it.energy
    }

    val unit =
        if (chartType == "line")
            "МВт"
        else
            "МВт·год"

    val selected =
        chartSamples.getOrNull(selectedIndex)

    LaunchedEffect(period, zoom, chartType) {
        selectedIndex = -1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),

        verticalArrangement =
            Arrangement.spacedBy(14.dp)
    ) {

        Text(
            "ϟ EnergyMonitor",
            color = AnalyticsYellow,
            style = MaterialTheme.typography.titleLarge
        )

        Text(
            "Аналітика та графіки",
            style = MaterialTheme.typography.headlineSmall
        )

        Text("Геотермальна електростанція")

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Обидва графіки")
            Switch(
                checked = showBothCharts,
                onCheckedChange = { showBothCharts = it }
            )
        }

        if (showBothCharts) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (chartType == "line")
                            "Вироблена енергія, МВт·год"
                        else
                            "Потужність, МВт",
                        color = AnalyticsYellow
                    )

                    InteractiveEnergyChart(
                        values = chartSamples.map {
                            if (chartType == "line")
                                it.energy
                            else
                                it.power
                        },
                        barChart = chartType == "line",
                        selectedIndex = selectedIndex,
                        onSelect = { selectedIndex = it }
                    )
                }
            }
        }

        Text(
            "Навчальна симуляція: 3 секунди = 1 година",
            style = MaterialTheme.typography.bodySmall
        )

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(14.dp),

                verticalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {

                Text(
                    if (running)
                        "● Автоматичне оновлення"
                    else
                        "● Оновлення призупинено",

                    color = AnalyticsGreen
                )

                Text("Нових записів: $updates")

                Row(
                    modifier = Modifier.fillMaxWidth(),

                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {

                    Button(
                        onClick = vm::toggleRunning,
                        modifier = Modifier.weight(1f)
                    ) {

                        Text(
                            if (running)
                                "Пауза"
                            else
                                "Старт"
                        )
                    }

                    OutlinedButton(
                        onClick = vm::addSample,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Оновити")
                    }
                }
            }
        }

        Text(
            "Період",
            style = MaterialTheme.typography.titleMedium
        )

        Row(
            modifier = Modifier.fillMaxWidth(),

            horizontalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            listOf(
                6 to "6 год",
                24 to "24 год",
                168 to "7 днів"
            ).forEach { (hours, label) ->

                FilterChip(
                    selected = period == hours,

                    onClick = {
                        vm.setPeriod(hours)
                        zoom = 1f
                    },

                    label = {
                        Text(label)
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),

            horizontalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            FilterChip(
                selected = chartType == "line",

                onClick = {
                    chartType = "line"
                },

                label = {
                    Text("Потужність")
                }
            )

            FilterChip(
                selected = chartType == "bar",

                onClick = {
                    chartType = "bar"
                },

                label = {
                    Text("Енергія")
                }
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(14.dp),

                verticalArrangement =
                    Arrangement.spacedBy(10.dp)
            ) {

                Text(
                    if (chartType == "line")
                        "Графік потужності, МВт"
                    else
                        "Вироблена енергія, МВт·год",

                    color = AnalyticsYellow,

                    style =
                        MaterialTheme.typography.titleMedium
                )

                Text(
                    "Масштаб: %.1f".format(zoom) + "×"
                )

                Slider(
                    value = zoom,

                    onValueChange = {
                        zoom = it
                    },

                    valueRange = 1f..3f
                )

                Text(
                    "Записів на графіку: ${values.size}"
                )

                Text("40 $unit")

                InteractiveEnergyChart(
                    values = values,
                    barChart = chartType == "bar",
                    selectedIndex = selectedIndex,

                    onSelect = {
                        selectedIndex = it
                    }
                )

                Text("0 $unit")

                Row(
                    modifier = Modifier.fillMaxWidth(),

                    horizontalArrangement =
                        Arrangement.SpaceBetween
                ) {

                    Text(
                        chartSamples.firstOrNull()
                            ?.let { analyticsDate(it.time) }
                            ?: ""
                    )

                    Text(
                        chartSamples.lastOrNull()
                            ?.let { analyticsDate(it.time) }
                            ?: ""
                    )
                }

                Text(
                    "Натисніть на графік, щоб переглянути значення",
                    style = MaterialTheme.typography.bodySmall
                )

                if (selected != null) {

                    HorizontalDivider()

                    Text(
                        "Вибраний запис",
                        color = AnalyticsYellow
                    )

                    Text(
                        "Час: ${analyticsDate(selected.time)}"
                    )

                    Text(
                        "Потужність: " +
                                "%.2f".format(selected.power) +
                                " МВт"
                    )

                    Text(
                        "Енергія: " +
                                "%.2f".format(selected.energy) +
                                " МВт·год"
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(14.dp),

                verticalArrangement =
                    Arrangement.spacedBy(10.dp)
            ) {

                Text(
                    "Статистика за вибраний період",

                    color = AnalyticsYellow,

                    style =
                        MaterialTheme.typography.titleLarge
                )

                val powers = samples.map { it.power }

                val average =
                    if (powers.isEmpty())
                        0.0
                    else
                        powers.average()

                AnalyticsMetric(
                    "Мінімальна потужність",
                    powers.minOrNull() ?: 0.0,
                    "МВт"
                )

                AnalyticsMetric(
                    "Максимальна потужність",
                    powers.maxOrNull() ?: 0.0,
                    "МВт"
                )

                AnalyticsMetric(
                    "Середня потужність",
                    average,
                    "МВт"
                )

                AnalyticsMetric(
                    "Загальна вироблена енергія",
                    samples.sumOf { it.energy },
                    "МВт·год"
                )

                Text("Кількість записів: ${samples.size}")
            }
        }
    }
}

@Composable
private fun AnalyticsMetric(
    title: String,
    value: Double,
    unit: String
) {

    Row(
        modifier = Modifier.fillMaxWidth(),

        horizontalArrangement =
            Arrangement.SpaceBetween
    ) {

        Text(
            title,
            modifier = Modifier.weight(1f)
        )

        Text(
            "%.2f".format(value) + " $unit",
            color = AnalyticsGreen
        )
    }
}

// Інтерактивний графік на Canvas
@Composable
private fun InteractiveEnergyChart(
    values: List<Double>,
    barChart: Boolean,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .pointerInput(values.size, barChart) {

                detectTapGestures { position ->

                    if (values.isNotEmpty()) {

                        val fraction =
                            (position.x / size.width)
                                .coerceIn(0f, 1f)

                        val index =
                            if (barChart) {
                                (fraction * values.size)
                                    .toInt()
                            } else {
                                (
                                        fraction *
                                                (values.size - 1)
                                        ).roundToInt()
                            }

                        onSelect(
                            index.coerceIn(
                                0,
                                values.lastIndex
                            )
                        )
                    }
                }
            }
    ) {

        if (values.isEmpty()) return@Canvas

        val maxValue = 40f

        // Горизонтальна сітка графіка
        for (i in 0..4) {

            val y = size.height * i / 4f

            drawLine(
                color = AnalyticsGrid,

                start = Offset(0f, y),

                end = Offset(size.width, y),

                strokeWidth = 1.dp.toPx()
            )
        }

        fun yPosition(value: Double): Float {

            return size.height -
                    (
                            value.toFloat() / maxValue
                            ).coerceIn(0f, 1f) * size.height
        }

        if (barChart) {

            val step = size.width / values.size

            values.forEachIndexed { index, value ->

                val y = yPosition(value)

                drawRect(
                    color =
                        if (index == selectedIndex)
                            AnalyticsYellow
                        else
                            AnalyticsBlue,

                    topLeft = Offset(
                        index * step + step * 0.1f,
                        y
                    ),

                    size = Size(
                        step * 0.8f,
                        size.height - y
                    )
                )
            }

        } else {

            val step =
                size.width /
                        (values.size - 1).coerceAtLeast(1)

            val points = values.mapIndexed { index, value ->

                Offset(
                    index * step,
                    yPosition(value)
                )
            }

            for (i in 0 until points.lastIndex) {

                drawLine(
                    color = AnalyticsYellow,

                    start = points[i],

                    end = points[i + 1],

                    strokeWidth = 2.dp.toPx(),

                    cap = StrokeCap.Round
                )
            }

            if (points.size <= 24) {

                points.forEach { point ->

                    drawCircle(
                        color = AnalyticsYellow,

                        radius = 3.dp.toPx(),

                        center = point
                    )
                }
            }

            points.getOrNull(selectedIndex)?.let { point ->

                drawLine(
                    color = Color.White,

                    start = Offset(point.x, 0f),

                    end = Offset(point.x, size.height),

                    strokeWidth = 1.dp.toPx()
                )

                drawCircle(
                    color = AnalyticsGreen,

                    radius = 7.dp.toPx(),

                    center = point
                )
            }
        }
    }
}

private fun analyticsDate(time: Long): String {

    return SimpleDateFormat(
        "dd.MM HH:mm",
        Locale.getDefault()
    ).format(Date(time))
}

