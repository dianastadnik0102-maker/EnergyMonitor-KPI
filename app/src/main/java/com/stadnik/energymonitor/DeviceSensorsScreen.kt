package com.stadnik.energymonitor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateColorAsState
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.sqrt
import kotlin.math.atan2

private val DeviceYellow = Color(0xFFFFD500)
private val DeviceGreen = Color(0xFFA3E635)
private val DeviceBlue = Color(0xFF60A5FA)
private val DeviceRed = Color(0xFFFF7777)

// Показники датчика за трьома осями
data class SensorVector(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    val magnitude: Float
        get() = sqrt(x * x + y * y + z * z)
}

@Composable
fun DeviceSensorsScreen(
    vm: DeviceSensorViewModel = viewModel()
) {

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val sensorManager = remember(context) {
        context.getSystemService(
            Context.SENSOR_SERVICE
        ) as SensorManager
    }

    val accelerometer = remember {
        sensorManager.getDefaultSensor(
            Sensor.TYPE_ACCELEROMETER
        )
    }

    val gyroscope = remember {
        sensorManager.getDefaultSensor(
            Sensor.TYPE_GYROSCOPE
        )
    }

    val acceleration by vm.acceleration.collectAsStateWithLifecycle()
    val rotation by vm.rotation.collectAsStateWithLifecycle()

    var showBothSensors by remember {
        mutableStateOf(true)
    }

    var accelerationUpdates by remember {
        mutableStateOf(0)
    }

    var rotationUpdates by remember {
        mutableStateOf(0)
    }

    var running by remember {
        mutableStateOf(true)
    }

    var accelerationActive by remember {
        mutableStateOf(false)
    }

    var rotationActive by remember {
        mutableStateOf(false)
    }

    var selectedSensor by remember {
        mutableStateOf("accelerometer")
    }

    var scale by remember {
        mutableStateOf(1f)
    }

    var selectedColor by remember {
        mutableStateOf(DeviceYellow)
    }

    var animationEnabled by remember {
        mutableStateOf(true)
    }

    // Підключаємо реальні датчики Android
    DisposableEffect(running, lifecycleOwner) {

        val listener = object : SensorEventListener {

            override fun onSensorChanged(
                event: SensorEvent
            ) {

                if (event.values.size < 3) return

                val vector = SensorVector(
                    event.values[0],
                    event.values[1],
                    event.values[2]
                )

                when (event.sensor.type) {

                    Sensor.TYPE_ACCELEROMETER -> {
                        vm.updateAcceleration(vector)
                        accelerationUpdates++
                    }

                    Sensor.TYPE_GYROSCOPE -> {
                        vm.updateRotation(vector)
                        rotationUpdates++
                    }
                }
            }

            override fun onAccuracyChanged(
                sensor: Sensor?,
                accuracy: Int
            ) {
                // Точність контролюється системою Android
            }
        }

        fun startSensors() {

            if (!running) return

            accelerationActive =
                accelerometer?.let {
                    sensorManager.registerListener(
                        listener,
                        it,
                        SensorManager.SENSOR_DELAY_UI
                    )
                } ?: false

            rotationActive =
                gyroscope?.let {
                    sensorManager.registerListener(
                        listener,
                        it,
                        SensorManager.SENSOR_DELAY_UI
                    )
                } ?: false
        }

        fun stopSensors() {

            sensorManager.unregisterListener(listener)

            accelerationActive = false
            rotationActive = false
        }

        // Зупиняємо датчики, коли застосунок у фоні
        val observer = LifecycleEventObserver { _, event ->

            when (event) {

                Lifecycle.Event.ON_RESUME -> {
                    startSensors()
                }

                Lifecycle.Event.ON_PAUSE -> {
                    stopSensors()
                }

                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {

            stopSensors()

            lifecycleOwner.lifecycle.removeObserver(
                observer
            )
        }
    }

    val currentVector =
        if (selectedSensor == "accelerometer")
            acceleration
        else
            rotation

    val currentUnit =
        if (selectedSensor == "accelerometer")
            "м/с²"
        else
            "рад/с"

    val normalization =
        if (selectedSensor == "accelerometer")
            10f
        else
            3f

    val accelerationHistory = remember { mutableStateListOf<SensorVector>() }
    val rotationHistory = remember { mutableStateListOf<SensorVector>() }
    LaunchedEffect(running, accelerationActive, rotationActive) {
        while (running && (accelerationActive || rotationActive)) {
            if (accelerationActive) {
                accelerationHistory.add(vm.acceleration.value)
                if (accelerationHistory.size > 60) accelerationHistory.removeAt(0)
            }
            if (rotationActive) {
                rotationHistory.add(vm.rotation.value)
                if (rotationHistory.size > 60) rotationHistory.removeAt(0)
            }
            delay(500)
        }
    }
    val history = if (selectedSensor == "accelerometer") accelerationHistory else rotationHistory

    val animatedX by animateFloatAsState(
        targetValue = currentVector.x,
        animationSpec = tween(
            if (animationEnabled) 150 else 0
        ),
        label = "sensorX"
    )

    val animatedY by animateFloatAsState(
        targetValue = currentVector.y,
        animationSpec = tween(
            if (animationEnabled) 150 else 0
        ),
        label = "sensorY"
    )

    val animatedZ by animateFloatAsState(
        targetValue = currentVector.z,
        animationSpec = tween(
            if (animationEnabled) 150 else 0
        ),
        label = "sensorZ"
    )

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
            color = DeviceYellow,
            style = MaterialTheme.typography.titleLarge
        )

        Text(
            "Датчики смартфона",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            "Реальні показники Android SensorManager"
        )

        Card(
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(14.dp),

                verticalArrangement =
                    Arrangement.spacedBy(10.dp)
            ) {

                Text(
                    "Стан датчиків",
                    color = DeviceYellow,
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    if (accelerometer != null)
                        "● Акселерометр доступний"
                    else
                        "● Акселерометр відсутній",

                    color =
                        if (accelerometer != null)
                            DeviceGreen
                        else
                            DeviceRed
                )

                Text(
                    accelerometer?.name ?: "Не підтримується"
                )

                Text(
                    if (gyroscope != null)
                        "● Гіроскоп доступний"
                    else
                        "● Гіроскоп відсутній",

                    color =
                        if (gyroscope != null)
                            DeviceGreen
                        else
                            DeviceRed
                )

                Text(
                    gyroscope?.name ?: "Не підтримується"
                )

                Text(
                    if (accelerationActive || rotationActive)
                        "Зчитування активне"
                    else
                        "Зчитування зупинено"
                )

                Text(
                    "Оновлень акселерометра: $accelerationUpdates"
                )

                Text(
                    "Оновлень гіроскопа: $rotationUpdates"
                )

                Button(
                    onClick = {
                        running = !running
                    },

                    modifier = Modifier.fillMaxWidth()
                ) {

                    Text(
                        if (running)
                            "Зупинити датчики"
                        else
                            "Запустити датчики"
                    )
                }

                OutlinedButton(
                    onClick = {
                        accelerationUpdates = 0
                        rotationUpdates = 0
                    },

                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Скинути лічильники")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),

            horizontalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {

            FilterChip(
                selected =
                    selectedSensor == "accelerometer",

                onClick = {
                    selectedSensor = "accelerometer"
                },

                label = {
                    Text("Акселерометр")
                }
            )

            FilterChip(
                selected =
                    selectedSensor == "gyroscope",

                onClick = {
                    selectedSensor = "gyroscope"
                },

                label = {
                    Text("Гіроскоп")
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
                    if (selectedSensor == "accelerometer")
                        "Прискорення"
                    else
                        "Кутова швидкість",

                    color = DeviceYellow,

                    style =
                        MaterialTheme.typography.titleLarge
                )

                val sensorAvailable =
                    if (selectedSensor == "accelerometer")
                        accelerometer != null
                    else
                        gyroscope != null

                if (!sensorAvailable) {

                    Text(
                        "Цей датчик не підтримується пристроєм",
                        color = DeviceRed
                    )

                } else {

                    DeviceAxisValue(
                        "X",
                        currentVector.x,
                        currentUnit,
                        DeviceRed
                    )

                    DeviceAxisValue(
                        "Y",
                        currentVector.y,
                        currentUnit,
                        DeviceGreen
                    )

                    DeviceAxisValue(
                        "Z",
                        currentVector.z,
                        currentUnit,
                        DeviceBlue
                    )

                    HorizontalDivider()

                    Text(
                        "Модуль вектора: " +
                                "%.3f".format(
                                    currentVector.magnitude
                                ) +
                                " $currentUnit"
                    )

                    SensorVectorCanvas(
                        x = animatedX,
                        y = animatedY,
                        z = animatedZ,
                        scale = scale,
                        normalization = normalization,
                        vectorColor = selectedColor
                    )
                }

                Text(
                    "Візуалізація вектора за осями X, Y, Z",

                    style =
                        MaterialTheme.typography.bodySmall
                )
            }
        }

        SensorHistoryCard(history.toList(), currentUnit, selectedSensor, animationEnabled)
        OutlinedButton(onClick = { accelerationHistory.clear(); rotationHistory.clear() }, modifier = Modifier.fillMaxWidth()) {
            Text("Очистити історію графіків")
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
                    "Налаштування візуалізації",
                    color = DeviceYellow,

                    style =
                        MaterialTheme.typography.titleLarge
                )

                Text(
                    "Масштаб: %.1f".format(scale) + "×"
                )

                Slider(
                    value = scale,

                    onValueChange = {
                        scale = it
                    },

                    valueRange = 0.5f..2f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Обидва сенсори",
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = showBothSensors,
                        onCheckedChange = { showBothSensors = it }
                    )
                }

                if (showBothSensors) {
                    Text("Акселерометр", color = DeviceYellow)

                    SensorVectorCanvas(
                        x = acceleration.x,
                        y = acceleration.y,
                        z = acceleration.z,
                        scale = scale,
                        normalization = 10f,
                        vectorColor = selectedColor
                    )

                    Text("Гіроскоп", color = DeviceYellow)

                    SensorVectorCanvas(
                        x = rotation.x,
                        y = rotation.y,
                        z = rotation.z,
                        scale = scale,
                        normalization = 3f,
                        vectorColor = selectedColor
                    )
                }

                Text("Колір вектора")

                Row(
                    modifier = Modifier.fillMaxWidth(),

                    horizontalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {

                    listOf(
                        DeviceYellow to "Жовтий",
                        DeviceGreen to "Зелений",
                        DeviceBlue to "Синій"
                    ).forEach { (color, label) ->

                        FilterChip(
                            selected =
                                selectedColor == color,

                            onClick = {
                                selectedColor = color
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
                        Arrangement.SpaceBetween
                ) {

                    Text("Плавна анімація")

                    Switch(
                        checked = animationEnabled,

                        onCheckedChange = {
                            animationEnabled = it
                        }
                    )
                }

                OutlinedButton(
                    onClick = {

                        scale = 1f
                        selectedColor = DeviceYellow
                        animationEnabled = true
                    },

                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Скинути налаштування")
                }
            }
        }
    }
}

@Composable
private fun DeviceAxisValue(
    axis: String,
    value: Float,
    unit: String,
    color: Color
) {

    Row(
        modifier = Modifier.fillMaxWidth(),

        horizontalArrangement =
            Arrangement.SpaceBetween
    ) {

        Text(
            "Вісь $axis",
            color = color
        )

        Text(
            "%.3f".format(value) + " $unit",
            color = color
        )
    }
}

// Власний графічний компонент для відображення вектора
@Composable
private fun SensorVectorCanvas(
    x: Float,
    y: Float,
    z: Float,
    scale: Float,
    normalization: Float,
    vectorColor: Color
) {

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
    ) {

        val center = Offset(
            size.width / 2f,
            size.height / 2f
        )

        val radius =
            minOf(size.width, size.height) * 0.38f

        // Координатна сітка
        for (i in 1..3) {

            drawCircle(
                color = Color.Gray.copy(alpha = 0.4f),

                radius = radius * i / 3f,

                center = center,

                style = Stroke(
                    width = 1.dp.toPx()
                )
            )
        }

        // Вісь X
        drawLine(
            color = DeviceRed.copy(alpha = 0.7f),

            start = Offset(
                center.x - radius,
                center.y
            ),

            end = Offset(
                center.x + radius,
                center.y
            ),

            strokeWidth = 2.dp.toPx()
        )

        // Вісь Y
        drawLine(
            color = DeviceGreen.copy(alpha = 0.7f),

            start = Offset(
                center.x,
                center.y - radius
            ),

            end = Offset(
                center.x,
                center.y + radius
            ),

            strokeWidth = 2.dp.toPx()
        )

        var dx =
            x / normalization * radius * scale

        var dy =
            -y / normalization * radius * scale

        val length = sqrt(dx * dx + dy * dy)

        // Не дозволяємо вектору виходити за межі сітки
        if (length > radius) {

            dx *= radius / length
            dy *= radius / length
        }

        val end = Offset(
            center.x + dx,
            center.y + dy
        )

        drawLine(
            color = vectorColor,
            start = center,
            end = end,
            strokeWidth = 5.dp.toPx()
        )

        drawCircle(
            color = vectorColor,
            radius = 8.dp.toPx(),
            center = end
        )

        // Величина Z відображається синім колом
        val zRadius =
            (
                    kotlin.math.abs(z) /
                            normalization * radius * scale
                    ).coerceIn(4.dp.toPx(), radius)

        drawCircle(
            color = DeviceBlue.copy(alpha = 0.45f),

            radius = zRadius,

            center = center,

            style = Stroke(
                width = 3.dp.toPx()
            )
        )

        drawCircle(
            color = Color.White,
            radius = 4.dp.toPx(),
            center = center
        )

        // Показуємо напрямок проєкції вектора
        val angle =
            Math.toDegrees(
                atan2(
                    dy.toDouble(),
                    dx.toDouble()
                )
            ).toFloat()

        if (length > 1f) {

            rotate(
                degrees = angle,
                pivot = end
            ) {

                drawLine(
                    color = vectorColor,
                    start = end,

                    end = Offset(
                        end.x - 14.dp.toPx(),
                        end.y - 8.dp.toPx()
                    ),

                    strokeWidth = 3.dp.toPx()
                )

                drawLine(
                    color = vectorColor,
                    start = end,

                    end = Offset(
                        end.x - 14.dp.toPx(),
                        end.y + 8.dp.toPx()
                    ),

                    strokeWidth = 3.dp.toPx()
                )
            }
        }
    }
}


// Зберігаємо актуальні показники датчиків у ViewModel
class DeviceSensorViewModel : ViewModel() {

    private val _acceleration = MutableStateFlow(SensorVector())
    val acceleration = _acceleration.asStateFlow()

    private val _rotation = MutableStateFlow(SensorVector())
    val rotation = _rotation.asStateFlow()

    fun updateAcceleration(value: SensorVector) {
        if (value.x.isFinite() &&
            value.y.isFinite() &&
            value.z.isFinite()
        ) {
            _acceleration.value = value
        }
    }

    fun updateRotation(value: SensorVector) {
        if (value.x.isFinite() &&
            value.y.isFinite() &&
            value.z.isFinite()
        ) {
            _rotation.value = value
        }
    }
}


// Графік останніх вимірювань з вибором точки дотиком.
@Composable
private fun SensorHistoryCard(samples: List<SensorVector>, unit: String, sensor: String, animated: Boolean) {
    var selected by remember(sensor) { mutableStateOf<Int?>(null) }
    var axis by remember { mutableStateOf("XYZ") }
    val limit = samples.maxOfOrNull { maxOf(kotlin.math.abs(it.x), kotlin.math.abs(it.y), kotlin.math.abs(it.z)) }?.coerceAtLeast(1f) ?: 1f
    val range by animateFloatAsState(limit, tween(if (animated) 250 else 0), label = "historyRange")
    val statusColor by animateColorAsState(if (samples.isEmpty()) DeviceRed else DeviceGreen, tween(if (animated) 300 else 0), label = "historyStatus")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Динамічний графік датчика", color = DeviceYellow, style = MaterialTheme.typography.titleLarge)
            Text("Точок: ${samples.size}/60 • інтервал 0,5 с", color = statusColor)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("XYZ", "X", "Y", "Z").forEach { a ->
                    FilterChip(selected = axis == a, onClick = { axis = a }, label = { Text(a) })
                }
            }
            Text("X — червоний, Y — зелений, Z — синій")
            Text("Шкала: ±%.2f %s".format(range, unit))
            Canvas(Modifier.fillMaxWidth().height(200.dp).pointerInput(samples.size) {
                detectTapGestures { point ->
                    if (samples.isNotEmpty()) selected = ((point.x / size.width) * (samples.size - 1)).let { kotlin.math.round(it).toInt() }.coerceIn(0, samples.lastIndex)
                }
            }) {
                val mid = size.height / 2f
                drawLine(Color.Gray, Offset(0f, mid), Offset(size.width, mid))
                fun point(i: Int, v: Float) = Offset(i * size.width / maxOf(1, samples.lastIndex), mid - (v / range).coerceIn(-1f, 1f) * mid * 0.9f)
                fun series(color: Color, value: (SensorVector) -> Float) {
                    samples.zipWithNext().forEachIndexed { i, (a,b) -> drawLine(color, point(i,value(a)), point(i+1,value(b)), strokeWidth = 2.dp.toPx()) }
                    if (samples.size == 1) drawCircle(color, 3.dp.toPx(), point(0,value(samples[0])))
                }
                if (axis == "XYZ" || axis == "X") series(DeviceRed) { it.x }
                if (axis == "XYZ" || axis == "Y") series(DeviceGreen) { it.y }
                if (axis == "XYZ" || axis == "Z") series(DeviceBlue) { it.z }
                selected?.takeIf { it in samples.indices }?.let { i ->
                    val x = point(i, 0f).x
                    drawLine(DeviceYellow, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                }
            }
            val item = selected?.let { samples.getOrNull(it) }
            if (item != null) Text("Точка ${selected!! + 1}: X %.3f; Y %.3f; Z %.3f %s".format(item.x, item.y, item.z, unit))
            else Text("Торкніться графіка для перегляду значень")
        }
    }
}
