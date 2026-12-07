package com.stadnik.energymonitor

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stadnik.energymonitor.data.EnergyDatabase
import com.stadnik.energymonitor.data.Measurement
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun reportNumber(v: Double) = String.format(Locale.US, "%.2f", v)
private fun reportDate(v: Long) = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(v))

// Формуємо окрему аналітичну сторінку та сторінки таблиці.
private fun createEnergyPdf(file: File, rows: List<Measurement>, author: String, comment: String, period: String) {
    require(rows.isNotEmpty()) { "Немає вимірювань" }
    val doc = PdfDocument()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val pages = rows.chunked(24)
    val total = pages.size + 1
    fun page(number: Int, content: (android.graphics.Canvas) -> Unit) {
        val p = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
        try {
            content(p.canvas)
            paint.color = android.graphics.Color.DKGRAY
            paint.textSize = 10f
            paint.typeface = Typeface.DEFAULT
            p.canvas.drawText("EnergyMonitor • $number / $total", 36f, 815f, paint)
        } finally { doc.finishPage(p) }
    }
    fun text(c: android.graphics.Canvas, s: String, x: Float, y: Float, size: Float = 12f, bold: Boolean = false) {
        paint.color = android.graphics.Color.BLACK
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(s, x, y, paint)
    }
    try {
        page(1) { c ->
            text(c, "EnergyMonitor | Звіт станції", 36f, 55f, 24f, true)
            text(c, "Геотермальна електростанція • Варіант 07", 36f, 82f, 15f)
            text(c, "Дата: ${reportDate(System.currentTimeMillis())}", 36f, 110f)
            text(c, "Автор: $author", 36f, 132f)
            text(c, "Період: $period • Записів: ${rows.size}", 36f, 154f)
            text(c, "1. Аналітика потужності", 36f, 195f, 18f, true)
            text(c, "Середня: ${reportNumber(rows.map { it.power }.average())} МВт", 36f, 225f)
            text(c, "Мінімум: ${reportNumber(rows.minOf { it.power })} МВт", 36f, 247f)
            text(c, "Максимум: ${reportNumber(rows.maxOf { it.power })} МВт", 36f, 269f)
            // Графік останніх 60 вимірювань у хронологічному порядку.
            val values = rows.sortedBy { it.timestamp }.takeLast(60).map { it.power }
            val max = values.maxOrNull()!!.coerceAtLeast(1.0)
            text(c, "Потужність, МВт (останні ${values.size} записів)", 36f, 310f, 13f, true)
            for (i in 0..4) {
                val y = 350f + i * 40f
                paint.color = android.graphics.Color.LTGRAY
                paint.strokeWidth = 1f
                c.drawLine(95f, y, 550f, y, paint)
                text(c, reportNumber(max * (4-i)/4), 36f, y+4)
            }
            val points = values.mapIndexed { i, v -> Pair(95f + 455f*i/(values.size-1).coerceAtLeast(1), 510f - (160*v/max).toFloat()) }
            paint.color = android.graphics.Color.rgb(30,100,150)
            paint.strokeWidth = 2f
            points.zipWithNext().forEach { (a,b) -> c.drawLine(a.first,a.second,b.first,b.second,paint) }
            points.forEach { c.drawCircle(it.first,it.second,3f,paint) }
            text(c, "2. Пояснення", 36f, 565f, 18f, true)
            text(c, "Джерело: локальна база Room. Дані введені користувачем.", 36f, 590f)
            text(c, "Графік відображає послідовність вимірювань, не інтервали часу.", 36f, 610f)
            comment.chunked(65).take(7).forEachIndexed { i, line -> text(c,line,36f,640f+i*19f) }
        }
        pages.forEachIndexed { index, batch -> page(index+2) { c ->
            text(c,"3. Таблиця вимірювань",36f,55f,20f,true)
            val xs = listOf(36f,190f,300f,410f)
            listOf("Дата і час","Темп., °C","Тиск, бар","Потужн., МВт").forEachIndexed { i,s -> text(c,s,xs[i],90f,12f,true) }
            batch.forEachIndexed { i,r ->
                val y = 120f+i*27f
                if(i%2==0) { paint.color=android.graphics.Color.rgb(235,240,245); c.drawRect(30f,y-16f,565f,y+7f,paint) }
                listOf(reportDate(r.timestamp),reportNumber(r.temperature),reportNumber(r.pressure),reportNumber(r.power)).forEachIndexed { j,s -> text(c,s,xs[j],y) }
            }
        } }
        // Запис у приватний каталог застосунку, закриття документа навіть при помилці.
        file.outputStream().use { doc.writeTo(it) }
    } finally { doc.close() }
}

@Composable
fun PdfReportsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { EnergyDatabase.get(context.applicationContext as android.app.Application).measurements() }
    val records by dao.observeAll().collectAsState(initial = emptyList())
    var author by remember { mutableStateOf("Стаднік Діана") }
    var comment by remember { mutableStateOf("Контроль показників геотермальної станції.") }
    var days by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val folder = remember { File(context.filesDir,"reports").apply { mkdirs() } }
    var file by remember { mutableStateOf(folder.listFiles()?.filter { it.extension == "pdf" }?.maxByOrNull { it.lastModified() }) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var pageIndex by remember { mutableStateOf(0) }
    var pageCount by remember { mutableStateOf(0) }
    val rows = records.filter { days == 0 || it.timestamp >= System.currentTimeMillis()-days*86400000L }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val source = file
        if(uri != null && source != null) scope.launch {
            busy=true
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: error("Не вдалося відкрити файл") }; message="PDF експортовано" }
            catch(e: CancellationException) { throw e } catch(e: Exception) { message="Помилка: ${e.message}" } finally { busy=false }
        }
    }
    LaunchedEffect(file,pageIndex) {
        preview=null
        val source=file ?: return@LaunchedEffect
        try {
            val result=withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        renderer.openPage(pageIndex.coerceIn(0,renderer.pageCount-1)).use { p ->
                            val b=Bitmap.createBitmap(p.width,p.height,Bitmap.Config.ARGB_8888)
                            b.eraseColor(android.graphics.Color.WHITE)
                            p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Pair(b,renderer.pageCount)
                        }
                    }
                }
            }
            preview=result.first; pageCount=result.second
        } catch(e: CancellationException) { throw e } catch(e: Exception) { message="Помилка перегляду: ${e.message}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("ϟ EnergyMonitor",color=MaterialTheme.colorScheme.primary)
        Text("PDF-звіти",style=MaterialTheme.typography.headlineSmall)
        OutlinedTextField(author,{author=it.take(50)},label={Text("Автор звіту")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        OutlinedTextField(comment,{comment=it.take(400).replace('\n',' ')},label={Text("Пояснення")},modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf(0 to "Усі",1 to "24 год",7 to "7 днів",30 to "30 днів").forEach { (d,label) -> FilterChip(selected=days==d,onClick={days=d},label={Text(label)}) } }
        Text("Записів: ${rows.size}")
        Button(enabled=!busy && rows.isNotEmpty() && author.isNotBlank(),modifier=Modifier.fillMaxWidth(),onClick={
            val snapshot=rows.toList(); val a=author; val c=comment; val period=if(days==0) "Усі записи" else "$days дн."
            scope.launch { busy=true; try {
                val target=withContext(Dispatchers.IO) { File(folder,"EnergyReport_${System.currentTimeMillis()}.pdf").also { createEnergyPdf(it,snapshot,a,c,period) } }
                pageIndex=0; file=target; message="PDF збережено у внутрішньому сховищі"
            } catch(e: CancellationException) { throw e } catch(e: Exception) { message="Помилка: ${e.message}" } finally { busy=false } }
        }) { Text("Сформувати PDF") }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotEmpty()) Text(message,color=MaterialTheme.colorScheme.primary)
        file?.let { f ->
            Text(f.name)
            OutlinedButton(enabled=!busy,onClick={export.launch(f.name)},modifier=Modifier.fillMaxWidth()) { Text("Експорт PDF у Downloads") }
            if(pageCount>0) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled=pageIndex>0,onClick={pageIndex--}) { Text("Назад") }
                Text("${pageIndex+1} / $pageCount",modifier=Modifier.padding(top=12.dp))
                OutlinedButton(enabled=pageIndex+1<pageCount,onClick={pageIndex++}) { Text("Далі") }
            }
            preview?.let { Image(it.asImageBitmap(),contentDescription="Сторінка PDF",modifier=Modifier.fillMaxWidth().height(500.dp)) }
        }
    }
}
