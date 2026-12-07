package com.stadnik.energymonitor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import java.text.DateFormat
import java.util.Date
import org.xmlpull.v1.XmlPullParser
import android.util.Xml

private val mediaCache = LruCache<String, Bitmap>(8)
private fun mediaName(f: File) = f.name.substringAfter('_')
private fun mediaType(f: File) = when(f.extension.lowercase()) {
    "pdf" -> "PDF"; "docx" -> "DOCX"; else -> "Фото"
}
// Decode sampled images and render PDF pages outside the UI thread.
private fun mediaPreview(f: File, page: Int): Pair<Bitmap?, Int> {
    if (mediaType(f) == "DOCX") return null to 0
    if (mediaType(f) == "PDF") {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val count = renderer.pageCount
                renderer.openPage(page.coerceIn(0, count - 1)).use { p ->
                    val key = "${f.path}:${f.lastModified()}:$page"
                    val b = mediaCache.get(key) ?: Bitmap.createBitmap(900, (900.0 * p.height / p.width).toInt().coerceIn(1, 1800), Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(android.graphics.Color.WHITE)
                        p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        mediaCache.put(key, it)
                    }
                    return b to count
                }
            }
        }
    }
    val key = "${f.path}:${f.lastModified()}"
    val b = mediaCache.get(key) ?: run {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > 1200) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.also { mediaCache.put(key, it) }
    }
    return b to 1
}
private fun docxText(f: File): String = ZipFile(f).use { zip ->
    val entry = requireNotNull(zip.getEntry("word/document.xml")) { "Некоректний DOCX" }
    zip.getInputStream(entry).use { input ->
        val parser = Xml.newPullParser(); parser.setInput(input, null)
        val out = StringBuilder()
        while (parser.eventType != XmlPullParser.END_DOCUMENT && out.length < 20000) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "t") out.append(parser.nextText())
            if (parser.eventType == XmlPullParser.END_TAG && parser.name.substringAfter(':') == "p") out.append('\n')
            parser.next()
        }
        out.toString().ifBlank { "Документ не містить тексту" }
    }
}
@Composable
fun MediaFilesScreen() {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "station_media").apply { mkdirs() } }
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }.orEmpty()) }
    var status by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Усі") }
    var sort by remember { mutableStateOf("Дата") }
    var selected by remember { mutableStateOf<File?>(null) }
    var rename by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    fun refresh() { files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }.orEmpty() }
    // SAF grants access to selected URIs without broad storage permissions.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            var added = 0; var failed = 0
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    var target: File? = null
                    try {
                        val resolver = context.contentResolver
                        val original = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null } ?: "file"
                        val ext = original.substringAfterLast('.', "").lowercase()
                        require(ext in listOf("jpg","jpeg","png","webp","bmp","gif","pdf","docx")) { "Непідтримуваний формат" }
                        val mime = resolver.getType(uri).orEmpty()
                        require(mime.isBlank() || mime == "application/octet-stream" || when(ext) { "pdf" -> mime == "application/pdf"; "docx" -> mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" || mime == "application/zip"; else -> mime.startsWith("image/") })
                        val safe = original.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").takeLast(120)
                        val dest = File(dir, "${UUID.randomUUID()}_$safe")
                        target = dest
                        requireNotNull(resolver.openInputStream(uri)).use { input ->
                            dest.outputStream().use { output ->
                                val buffer = ByteArray(8192); var total = 0L
                                while(true) { val n = input.read(buffer); if(n < 0) break; total += n; require(total <= 30L*1024*1024); output.write(buffer,0,n) }
                            }
                        }
                        if (ext == "docx") docxText(dest) else require(mediaPreview(dest,0).first != null)
                        added++
                    } catch(e: Exception) { target?.delete(); failed++ }
                }
            }
            refresh(); status = "Додано: $added • Відхилено: $failed"; busy = false
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if(bitmap != null) scope.launch {
            busy = true
            status = withContext(Dispatchers.IO) { runCatching {
                File(dir,"${UUID.randomUUID()}_Фото_${System.currentTimeMillis()}.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,90,it) }
                "Фото збережено"
            }.getOrElse { "Помилка збереження" } }
            refresh(); busy = false
        }
    }
    val visible = files.filter { filter == "Усі" || mediaType(it) == filter }.let { list ->
        when(sort) { "Тип" -> list.sortedBy { mediaType(it) }; "Назва" -> list.sortedBy { mediaName(it).lowercase() }; else -> list.sortedByDescending { it.lastModified() } }
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("ϟ EnergyMonitor", color = MaterialTheme.colorScheme.primary)
            Text("Фото та документи", style = MaterialTheme.typography.headlineSmall)
            Text("Геотермальна електростанція • внутрішнє сховище")
            Button(onClick = { picker.launch(arrayOf("image/*","application/pdf","application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Додати фото / документи") }
            OutlinedButton(onClick = { runCatching { camera.launch(null) }.onFailure { status = "Камера недоступна" } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Зробити фото") }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("Усі","Фото","PDF","DOCX").forEach { v -> FilterChip(selected = filter == v, onClick = { filter = v }, label = { Text(v) }) } }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("Дата","Тип","Назва").forEach { v -> FilterChip(selected = sort == v, onClick = { sort = v }, label = { Text(v) }) } }
            Text("Файлів: ${visible.size}")
        }
        items(visible, key = { it.path }) { f ->
            val thumb by produceState<Bitmap?>(null, f.path) { value = withContext(Dispatchers.IO) { runCatching { mediaPreview(f,0).first }.getOrNull() } }
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                thumb?.let { Image(it.asImageBitmap(), mediaName(f), Modifier.fillMaxWidth().height(120.dp)) }
                Text(mediaName(f)); Text("${mediaType(f)} • ${f.length()} Б • ${DateFormat.getDateTimeInstance().format(Date(f.lastModified()))}")
                Row { TextButton(onClick = { page = 0; selected = f }) { Text("Перегляд") }; TextButton(onClick = { rename = f; name = mediaName(f).substringBeforeLast('.') }) { Text("Назва") }; TextButton(onClick = { status = if(f.delete()) "Видалено" else "Помилка"; refresh() }) { Text("Видалити") } }
            } }
        }
    }
    rename?.let { f -> AlertDialog(onDismissRequest = { rename = null }, title = { Text("Редагувати назву") }, text = { OutlinedTextField(name,{ name = it },singleLine = true) }, confirmButton = { TextButton(onClick = {
        val safe = name.trim().replace(Regex("[^\\p{L}\\p{N} _.-]"),"_").take(100)
        if(safe.isNotBlank()) { val dest = File(dir,"${UUID.randomUUID()}_$safe.${f.extension}"); status = if(f.renameTo(dest)) "Назву змінено" else "Помилка"; refresh(); rename = null }
    }) { Text("Зберегти") } }, dismissButton = { TextButton(onClick = { rename = null }) { Text("Скасувати") } }) }
    selected?.let { f ->
        val preview by produceState<Pair<Bitmap?,Int>?>(null,f.path,page) { value = withContext(Dispatchers.IO) { runCatching { mediaPreview(f,page) }.getOrElse { null to -1 } } }
        val text by produceState("",f.path) { if(mediaType(f)=="DOCX") value = withContext(Dispatchers.IO) { runCatching { docxText(f) }.getOrElse { "Помилка читання" } } }
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(mediaName(f)) }, text = { Column {
            if(mediaType(f)=="DOCX") LazyColumn(Modifier.heightIn(max=350.dp)) { item { Text(text) } }
            else { preview?.first?.let { Image(it.asImageBitmap(),mediaName(f),Modifier.fillMaxWidth().height(320.dp)) } ?: Text(if(preview == null) "Завантаження…" else "Не вдалося відкрити") }
            val count = preview?.second ?: 0
            if(count > 1) Row { TextButton(onClick = { page-- },enabled = page>0) { Text("Назад") }; Text("${page+1}/$count"); TextButton(onClick = { page++ },enabled = page<count-1) { Text("Далі") } }
        } }, confirmButton = { TextButton(onClick = { selected = null }) { Text("Закрити") } })
    }
}
