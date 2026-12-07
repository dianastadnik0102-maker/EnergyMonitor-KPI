package com.stadnik.energymonitor

import com.stadnik.energymonitor.data.*
import com.stadnik.energymonitor.viewmodel.*
import com.stadnik.energymonitor.ui.measurements.*

import android.os.Bundle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.random.Random

private val Background = Color(0xFF111114)
private val SurfaceColor = Color(0xFF222226)
private val Yellow = Color(0xFFFFD500)
private val Gold = Color(0xFFFFB800)
private val Muted = Color(0xFFA1A1AA)
private val Green = Color(0xFFA3E635)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Yellow,
                    background = Background,
                    surface = SurfaceColor,
                    onBackground = Color.White,
                    onSurface = Color.White,
                    onPrimary = Background
                )
            ) {
                EnergyApp()
            }
        }
    }
}

private fun formatValue(value: Float): String {
    return String.format(Locale.US, "%.1f", value)
}

@Composable
fun EnergyDashboard(onLogout: () -> Unit = {}) {

    var temperature by remember {
        mutableStateOf(165f)
    }

    var pressure by remember {
        mutableStateOf(12.5f)
    }

    var power by remember {
        mutableStateOf(24.8f)
    }

    var updates by remember {
        mutableStateOf(0)
    }

    var history by remember {
        mutableStateOf(
            listOf(
                21f, 22.5f, 21.8f, 23.6f,
                22.9f, 24.2f, 23.7f, 24.8f
            )
        )
    }

    val animatedTemperature by animateFloatAsState(
        targetValue = temperature,
        animationSpec = tween(800),
        label = "temperature"
    )

    val animatedPressure by animateFloatAsState(
        targetValue = pressure,
        animationSpec = tween(800),
        label = "pressure"
    )

    val animatedPower by animateFloatAsState(
        targetValue = power,
        animationSpec = tween(800),
        label = "power"
    )

    Scaffold(
        containerColor = Background
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {

            Spacer(Modifier.height(20.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            Yellow,
                            RoundedCornerShape(15.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "ϟ",
                        color = Background,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "EnergyMonitor",
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "GEOTHERMAL ENERGY SYSTEM",
                        fontSize = 9.sp,
                        letterSpacing = 1.sp,
                        color = Muted
                    )
                }

                Box(
                    modifier = Modifier
                        .background(
                            SurfaceColor,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        "07",
                        color = Yellow,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            HorizontalDivider(
                color = Color(0xFF303035)
            )

            Spacer(Modifier.height(22.dp))

            StationIllustration()
            Spacer(Modifier.height(16.dp))

            Text(
                "ПАНЕЛЬ МОНІТОРИНГУ",
                color = Yellow,
                fontSize = 11.sp,
                letterSpacing = 2.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "Геотермальна\nелектростанція",
                color = Color.White,
                fontSize = 29.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                Box(
                    modifier = Modifier
                        .background(
                            Color(0xFF25321A),
                            RoundedCornerShape(30.dp)
                        )
                        .padding(
                            horizontal = 12.dp,
                            vertical = 7.dp
                        )
                ) {
                    Text(
                        "● Демо-система активна",
                        color = Green,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.weight(1f))

                Text(
                    "DEMO MODE",
                    color = Muted,
                    fontSize = 10.sp
                )
            }

            Spacer(Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Yellow,
                                Gold
                            )
                        ),
                        shape = RoundedCornerShape(26.dp)
                    )
                    .padding(22.dp)
            ) {

                Column {

                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        Text(
                            "Поточна генерація",
                            color = Color(0xFF514600),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            "ϟ",
                            color = Background,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.Bottom
                    ) {

                        Text(
                            formatValue(animatedPower),
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold,
                            color = Background
                        )

                        Spacer(Modifier.width(8.dp))

                        Text(
                            "МВт",
                            fontSize = 20.sp,
                            color = Color(0xFF514600),
                            modifier = Modifier.padding(
                                bottom = 8.dp
                            )
                        )
                    }

                    Spacer(Modifier.height(15.dp))

                    VicoEnergyChart(history)

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Демонстраційна динаміка",
                            color = Color(0xFF514600),
                            fontSize = 11.sp
                        )

                        Text(
                            "8 ЗНАЧЕНЬ",
                            color = Background,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Text(
                "Показники станції",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(12.dp)
            ) {

                DashboardMetric(
                    modifier = Modifier.weight(1f),
                    symbol = "T°",
                    title = "Температура",
                    value = formatValue(animatedTemperature),
                    unit = "°C",
                    progress = animatedTemperature / 200f
                )

                DashboardMetric(
                    modifier = Modifier.weight(1f),
                    symbol = "P",
                    title = "Тиск теплоносія",
                    value = formatValue(animatedPressure),
                    unit = "бар",
                    progress = animatedPressure / 20f
                )
            }

            Spacer(Modifier.height(20.dp))

            OutlinedButton(
                onClick = {

                    temperature = Random.nextDouble(
                        150.0, 180.0
                    ).toFloat()

                    pressure = Random.nextDouble(
                        10.0, 15.0
                    ).toFloat()

                    power = Random.nextDouble(
                        20.0, 30.0
                    ).toFloat()

                    history = (history + power)
                        .takeLast(8)

                    updates++
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(17.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, Yellow
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Yellow
                )
            ) {
                Text(
                    "↻  Оновити показники",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                "Кількість оновлень: $updates",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier.align(
                    Alignment.CenterHorizontally
                )
            )

            Spacer(Modifier.height(24.dp))


            Spacer(Modifier.height(16.dp))


            Spacer(Modifier.height(22.dp))

            HorizontalDivider(
                color = Color(0xFF303035)
            )

            Spacer(Modifier.height(16.dp))

            Text(
                "ENERGYMONITOR  /  VERSION 5.0",
                color = Yellow,
                fontSize = 10.sp,
                letterSpacing = 1.sp
            )

            Spacer(Modifier.height(6.dp))

            Text(
                "Стаднік Діана • ТВ-з31 • КПІ",
                color = Muted,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun DashboardMetric(
    modifier: Modifier = Modifier,
    symbol: String,
    title: String,
    value: String,
    unit: String,
    progress: Float
) {

    Column(
        modifier = modifier
            .background(
                SurfaceColor,
                RoundedCornerShape(22.dp)
            )
            .padding(16.dp)
    ) {

        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    Yellow.copy(alpha = 0.12f),
                    RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                symbol,
                color = Yellow,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(15.dp))

        Text(
            title,
            color = Muted,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(7.dp))

        Text(
            "$value $unit",
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(Modifier.height(15.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .background(
                    Color(0xFF38383C),
                    RoundedCornerShape(10.dp)
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(
                        progress.coerceIn(0f, 1f)
                    )
                    .fillMaxHeight()
                    .background(
                        Yellow,
                        RoundedCornerShape(10.dp)
                    )
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            "Демо-показник",
            color = Yellow,
            fontSize = 11.sp
        )
    }
}

@Composable
fun EnergyChart(values: List<Float>) {

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(85.dp)
    ) {

        val width = size.width
        val height = size.height

        for (i in 0..3) {

            val y = height * i / 3f

            drawLine(
                color = Background.copy(alpha = 0.12f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val minValue = 18f
        val maxValue = 32f

        val points = values.mapIndexed { index, value ->

            val x = width * index /
                    (values.size - 1).coerceAtLeast(1)

            val normalized =
                (value - minValue) /
                        (maxValue - minValue)

            val y = height -
                    normalized.coerceIn(0f, 1f) * height

            Offset(x, y)
        }

        if (points.isNotEmpty()) {

            val line = Path().apply {

                moveTo(
                    points.first().x,
                    points.first().y
                )

                points.drop(1).forEach {
                    lineTo(it.x, it.y)
                }
            }

            val area = Path().apply {

                moveTo(0f, height)

                points.forEach {
                    lineTo(it.x, it.y)
                }

                lineTo(width, height)
                close()
            }

            drawPath(
                path = area,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Background.copy(alpha = 0.2f),
                        Color.Transparent
                    )
                )
            )

            drawPath(
                path = line,
                color = Background,
                style = Stroke(
                    width = 3.dp.toPx()
                )
            )

            drawCircle(
                color = Background,
                radius = 4.dp.toPx(),
                center = points.last()
            )
        }
    }
}

// Локальна демонстраційна авторизація. Паролі не зберігаються на диску.
@Composable
fun EnergyApp() {
    var signedIn by rememberSaveable { mutableStateOf(false) }
    var registeredEmail by remember { mutableStateOf("demo@energy.ua") }
    var registeredPassword by remember { mutableStateOf("Energy123") }
    if (signedIn) {
        EnergyNavigation(email = registeredEmail, onLogout = { signedIn = false })
    } else {
        AuthScreen(onSubmit = { email, password, register ->
            if (register) {
                registeredEmail = email
                registeredPassword = password
                signedIn = true
                true
            } else if (email.equals(registeredEmail, ignoreCase = true) && password == registeredPassword) {
                signedIn = true
                true
            } else false
        })
    }
}

@Composable
fun AuthScreen(onSubmit: (String, String, Boolean) -> Boolean) {
    var register by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) {
            delay(650)
            loading = false
            if (!onSubmit(email.trim(), password, register)) {
                error = "Неправильна електронна пошта або пароль"
            }
        }
    }
    Scaffold(containerColor = Background) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            Text("ϟ  EnergyMonitor", color = Yellow, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            StationIllustration()
            Text(if (register) "Створити обліковий запис" else "Вітаємо в EnergyMonitor",
                fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Геотермальна електростанція • Варіант 07", color = Muted, fontSize = 13.sp)
            if (register) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ім’я") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !loading)
            }
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Електронна пошта") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !loading,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Пароль") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !loading,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            if (register) {
                OutlinedTextField(value = confirm, onValueChange = { confirm = it }, label = { Text("Повторіть пароль") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !loading,
                    visualTransformation = PasswordVisualTransformation())
            }
            if (error.isNotEmpty()) Text(error, color = Color(0xFFFF7777), fontSize = 13.sp)
            Button(onClick = {
                error = when {
                    register && name.isBlank() -> "Введіть ім’я"
                    !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Введіть коректну електронну пошту"
                    password.length < 8 -> "Пароль має містити щонайменше 8 символів"
                    register && password != confirm -> "Паролі не збігаються"
                    else -> ""
                }
                if (error.isEmpty()) loading = true
            }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(15.dp)) {
                if (loading) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Background, strokeWidth = 2.dp)
                else Text(if (register) "Зареєструватися" else "Увійти", fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { register = !register; error = ""; confirm = "" }, enabled = !loading,
                modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (register) "Вже є акаунт? Увійти" else "Немає акаунта? Зареєструватися")
            }
            if (!register) {
                Text("Демо: demo@energy.ua / Energy123", color = Muted, fontSize = 12.sp)
                TextButton(onClick = { email = "demo@energy.ua"; password = "Energy123"; error = "" }, enabled = !loading) {
                    Text("Заповнити демо-дані")
                }
            }
            Text("Локальний демонстраційний режим", color = Muted, fontSize = 12.sp)
        }
    }
}

// Векторна ілюстрація станції, що масштабується разом з екраном.
@Composable
fun StationIllustration() {
    val painter = remember {
        object : Painter() {
            override val intrinsicSize = Size(320f, 110f)
            override fun DrawScope.onDraw() {
                val w = size.width
                val h = size.height
                drawRect(Color(0xFF222226))
                drawRect(Color(0xFF403A25), Offset(0f, h * .76f), Size(w, h * .24f))
                drawRect(Color(0xFF73737A), Offset(w * .38f, h * .38f), Size(w * .38f, h * .38f))
                drawRect(Yellow, Offset(w * .42f, h * .46f), Size(w * .09f, h * .12f))
                drawRect(Yellow, Offset(w * .56f, h * .46f), Size(w * .09f, h * .12f))
                drawRect(Color(0xFF99999F), Offset(w * .68f, h * .16f), Size(w * .07f, h * .28f))
                val pipe = Path().apply {
                    moveTo(w * .16f, h * .92f); lineTo(w * .16f, h * .56f)
                    lineTo(w * .38f, h * .56f)
                }
                drawPath(pipe, Yellow, style = Stroke(width = h * .045f))
                val returnPipe = Path().apply {
                    moveTo(w * .76f, h * .66f); lineTo(w * .86f, h * .66f); lineTo(w * .86f, h * .92f)
                }
                drawPath(returnPipe, Color(0xFF60A5FA), style = Stroke(width = h * .045f))
                drawCircle(Yellow.copy(alpha = .8f), h * .08f, Offset(w * .16f, h * .92f))
                drawCircle(Color(0xFF60A5FA), h * .08f, Offset(w * .86f, h * .92f))
            }
        }
    }
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = SurfaceColor)) {
        Image(painter = painter, contentDescription = "Схема геотермальної станції з подавальною та зворотною свердловинами",
            modifier = Modifier.fillMaxWidth().height(120.dp))
        Text("Геотермальний контур • умовна схема", color = Muted, fontSize = 11.sp,
            modifier = Modifier.padding(12.dp))
    }
}

private enum class EnergyRoute(val label: String, val symbol: String) {
    HOME("Головна", "⌂"), MONITOR("Станція", "ϟ"),
    CALCULATOR("Калькулятор", "∑"), MEASURE("Вимірювання", "+"),
    HISTORY("Історія", "↻"), PROFILE("Профіль", "●"), NETWORK("Мережа", "↗"),
    STATIONS("Карта станцій", "◎"),
    SENSORS("Датчики станції", "T°"),
    ANALYTICS("Аналітика", "▥"),
    DEVICE_SENSORS("Датчики смартфона", "◇"),
    DATA_FILES("CSV / JSON", "⇄"),
    MEDIA_FILES("Фото та документи", "▧"),
    PDF_REPORTS("PDF-звіти", "▤"),
    DEVICE_RESOURCES("Ресурси пристрою", "▥")
}

@Composable
fun EnergyNavigation(email: String, onLogout: () -> Unit) {
    val measurements: MeasurementViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val network: StationNetworkViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val tabs = listOf(EnergyRoute.HOME, EnergyRoute.MONITOR,
        EnergyRoute.HISTORY, EnergyRoute.PROFILE)
    fun open(route: EnergyRoute) {
        nav.navigate(route.name) {
            popUpTo(EnergyRoute.HOME.name) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    Scaffold(containerColor = Background, bottomBar = {
        NavigationBar(containerColor = SurfaceColor) {
            tabs.forEach { route ->
                NavigationBarItem(
                    selected = current == route.name || (route == EnergyRoute.HISTORY && current == "edit/{id}"),
                    onClick = { open(route) },
                    icon = { Text(route.symbol, fontSize = 24.sp) },
                    label = { Text(route.label, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Background,
                        indicatorColor = Yellow,
                        selectedTextColor = Yellow,
                        unselectedIconColor = Muted,
                        unselectedTextColor = Muted
                    )
                )
            }
        }
    }) { padding ->
        NavHost(navController = nav, startDestination = EnergyRoute.HOME.name,
            modifier = Modifier.padding(padding).fillMaxSize()) {
            composable(EnergyRoute.HOME.name) { EnergyHome { open(it) } }
            composable(EnergyRoute.MONITOR.name) { EnergyDashboard() }
            composable(EnergyRoute.CALCULATOR.name) {
                EnergyPage("Калькулятор") { CalculatorScreen() }
            }
            composable(EnergyRoute.MEASURE.name) {
                EnergyPage("Вимірювання") { MeasurementForm(measurements) { open(EnergyRoute.HISTORY) } }
            }
            composable(EnergyRoute.HISTORY.name) {
                EnergyPage("Історія") {
                    MeasurementHistory(measurements) { id ->
                        // Передаємо номер запису на екран редагування
                        nav.navigate("edit/$id")
                    }
                }
            }
            composable("edit/{id}", arguments = listOf(navArgument("id") {
                type = NavType.LongType
            })) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                EnergyPage("Редагування") {
                    MeasurementEditScreen(id, measurements) { nav.popBackStack() }
                }
            }
            composable(EnergyRoute.NETWORK.name) {
                EnergyPage("Мережевий моніторинг") { NetworkScreen(network) }
            }
            composable(EnergyRoute.STATIONS.name) {
                StationsScreen()
            }
            composable(EnergyRoute.SENSORS.name) { SensorsScreen() }
            composable(EnergyRoute.ANALYTICS.name) { AnalyticsScreen() }
            composable(EnergyRoute.DEVICE_SENSORS.name) { DeviceSensorsScreen() }
            composable(EnergyRoute.DATA_FILES.name) { DataFilesScreen() }
            composable(EnergyRoute.MEDIA_FILES.name) { MediaFilesScreen() }
            composable(EnergyRoute.PDF_REPORTS.name) { PdfReportsScreen() }
            composable(EnergyRoute.DEVICE_RESOURCES.name) { DeviceResourcesScreen() }
            composable(EnergyRoute.PROFILE.name) {
                EnergyPage("Профіль") {
                    Text(email, color = Yellow, fontSize = 20.sp)
                    Text("Локальний демонстраційний обліковий запис", color = Muted)
                    Button(onClick = { network.logout(); onLogout() }, enabled = !network.state.collectAsState().value.loading, modifier = Modifier.fillMaxWidth()) { Text("Вийти") }
                }
            }
        }
    }
}

@Composable
private fun EnergyPage(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Background)
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("ϟ  EnergyMonitor", color = Yellow, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun EnergyHome(onOpen: (EnergyRoute) -> Unit) {
    EnergyPage("Головне меню") {
        Text("ГЕОТЕРМАЛЬНА ЕЛЕКТРОСТАНЦІЯ • 07", color = Muted, fontSize = 11.sp)
        StationIllustration()
        Text("Керування станцією", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        val items = listOf(
            EnergyRoute.MONITOR to "Показники станції",
            EnergyRoute.CALCULATOR to "Розрахунок енергії",
            EnergyRoute.MEASURE to "Введення даних",
            EnergyRoute.HISTORY to "Збережені записи",
            EnergyRoute.NETWORK to "REST API та авторизація",
            EnergyRoute.STATIONS to "Карта, GPS та моніторинг",
            EnergyRoute.SENSORS to "Датчики та сповіщення",
            EnergyRoute.ANALYTICS to "Графіки та статистика",
            EnergyRoute.DEVICE_SENSORS to "Акселерометр і гіроскоп",
            EnergyRoute.DATA_FILES to "Імпорт та експорт даних",
            EnergyRoute.MEDIA_FILES to "Фото обладнання та документи",
            EnergyRoute.PDF_REPORTS to "Генерація звітів",
            EnergyRoute.DEVICE_RESOURCES to "CPU, RAM, батарея та мережа",
            EnergyRoute.PROFILE to "Обліковий запис"
        )
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { (route, description) ->
                    Card(onClick = { onOpen(route) }, modifier = Modifier.weight(1f).heightIn(min = 145.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceColor)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(route.symbol, color = Yellow, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Text(if (route == EnergyRoute.MONITOR) "Моніторинг" else route.label,
                                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(description, color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Text("ENERGYMONITOR / VERSION 5.0", color = Yellow, fontSize = 11.sp)
        Text("Стаднік Діана • ТВ-з31 • КПІ", color = Muted, fontSize = 12.sp)
    }
}
