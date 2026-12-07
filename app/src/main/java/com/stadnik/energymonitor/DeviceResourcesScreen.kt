package com.stadnik.energymonitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private data class ResourceSample(val time: Long, val cpu: Long, val ram: Float,
                                  val usedMb: Long, val totalMb: Long, val battery: Float?, val temperature: Float?, val rx: Long, val tx: Long)

// Read actual Android counters off the UI thread. CPU is process time, not system-wide load.
private fun readResources(context: Context): ResourceSample {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    return ResourceSample(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime(),
        if (memory.totalMem > 0) (1.0 - memory.availMem.toDouble()/memory.totalMem).toFloat()*100 else 0f,
        (memory.totalMem-memory.availMem)/1048576, memory.totalMem/1048576,
        if (level >= 0 && scale > 0) level*100f/scale else null,
        temp?.takeIf { it != Int.MIN_VALUE }?.div(10f),
        TrafficStats.getUidRxBytes(Process.myUid()), TrafficStats.getUidTxBytes(Process.myUid()))
}
private fun resourceNumber(n: Float) = String.format(Locale.US, "%.1f", n)

@Composable
fun DeviceResourcesScreen() {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember { context.getSharedPreferences("resource_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
    var running by remember { mutableStateOf(true) }
    var interval by remember { mutableStateOf(2000L) }
    var sample by remember { mutableStateOf<ResourceSample?>(null) }
    var cpu by remember { mutableStateOf(0f) }
    var rx by remember { mutableStateOf<Float?>(null) }
    var tx by remember { mutableStateOf<Float?>(null) }
    var cpuHistory by remember { mutableStateOf(listOf<Float>()) }
    var ramHistory by remember { mutableStateOf(listOf<Float>()) }
    var updates by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(running, interval, lifecycle) {
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous: ResourceSample? = null
            while (true) {
                val next = withContext(Dispatchers.IO) { runCatching { readResources(context) } }
                next.onSuccess { current ->
                    sample = current
                    previous?.let { old ->
                        val elapsed = (current.time-old.time).coerceAtLeast(1)
                        cpu = ((current.cpu-old.cpu)*100f/elapsed/Runtime.getRuntime().availableProcessors().coerceAtLeast(1)).coerceIn(0f,100f)
                        rx = if (old.rx >= 0 && current.rx >= old.rx) (current.rx-old.rx)*1000f/elapsed/1024 else null
                        tx = if (old.tx >= 0 && current.tx >= old.tx) (current.tx-old.tx)*1000f/elapsed/1024 else null
                        cpuHistory = (cpuHistory + cpu).takeLast(60)
                    }
                    ramHistory = (ramHistory + current.ram).takeLast(60)
                    previous = current
                    updates++
                    error = ""
                }.onFailure { error = it.message ?: "Помилка читання ресурсів" }
                delay(interval)
            }
        }
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary=Color(0xFFFFD500)) else lightColorScheme(primary=Color(0xFF705D00))) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("ϟ EnergyMonitor", color=MaterialTheme.colorScheme.primary, style=MaterialTheme.typography.titleLarge)
            Text("Ресурси пристрою", style=MaterialTheme.typography.headlineSmall, color=MaterialTheme.colorScheme.onBackground)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                Text(if(dark) "Темна тема" else "Світла тема", color=MaterialTheme.colorScheme.onBackground)
                Switch(checked=dark, onCheckedChange={ dark=it; prefs.edit().putBoolean("dark",it).apply() })
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={running=!running}) { Text(if(running) "Пауза" else "Продовжити") }
                OutlinedButton(onClick={cpuHistory=emptyList();ramHistory=emptyList()}) { Text("Очистити графіки") }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(1000L,2000L,5000L).forEach { ms -> FilterChip(selected=interval==ms,onClick={interval=ms},label={Text("${ms/1000} с")}) }
            }
            Text("Оновлень: $updates • ${if(running) "Активно" else "Пауза"}",color=MaterialTheme.colorScheme.onBackground)
            if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
            sample?.let { s ->
                ResourceMeter("CPU застосунку (частка всіх ядер)",cpu,"${resourceNumber(cpu)} %")
                ResourceGraph(cpuHistory)
                ResourceMeter("RAM пристрою",s.ram,"${s.usedMb} / ${s.totalMb} МБ")
                ResourceGraph(ramHistory)
                ResourceMeter("Батарея",s.battery ?: 0f,s.battery?.let { "${resourceNumber(it)} %" } ?: "Недоступно")
                Text("Температура батареї: ${s.temperature?.let { resourceNumber(it)+" °C" } ?: "Недоступно"}",color=MaterialTheme.colorScheme.onBackground)
                Text("Мережа застосунку",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onBackground)
                Text("RX: ${rx?.let { resourceNumber(it)+" КіБ/с" } ?: "—"}   TX: ${tx?.let { resourceNumber(it)+" КіБ/с" } ?: "—"}",color=MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
private fun ResourceMeter(title: String, percent: Float, detail: String) {
    val animated by animateFloatAsState((percent/100).coerceIn(0f,1f),label="resource")
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(title); Text(detail)
            val color = if(percent >= 85) Color(0xFFE05252) else MaterialTheme.colorScheme.primary
            LinearProgressIndicator(progress={animated},modifier=Modifier.fillMaxWidth(),color=color)
        }
    }
}
@Composable
private fun ResourceGraph(values: List<Float>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        for(i in 0..4) { val y=size.height*i/4; drawLine(grid,Offset(0f,y),Offset(size.width,y)) }
        val points=values.mapIndexed { i,v -> Offset(size.width*i/(values.size-1).coerceAtLeast(1),size.height*(1-v.coerceIn(0f,100f)/100f)) }
        points.zipWithNext().forEach { (a,b) -> drawLine(line,a,b,2.dp.toPx()) }
        points.lastOrNull()?.let { drawCircle(line,3.dp.toPx(),it) }
    }
}
