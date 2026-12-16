package com.example.win11launcher

import android.app.Notification
import android.app.PendingIntent
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import androidx.compose.ui.graphics.Canvas as GCanvas

// ═════════════ الإشعارات الحقيقية ═════════════
internal class W11Notif(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    val intent: PendingIntent?,
    val icon: Drawable?,
    val clearable: Boolean
)

internal object W11Notifs {
    val items = mutableStateListOf<W11Notif>()

    @Volatile
    var service: W11NotificationService? = null

    fun dismiss(n: W11Notif) { runCatching { service?.cancelNotification(n.key) } }
    fun dismissAll() { runCatching { service?.cancelAllNotifications() } }
    fun open(n: W11Notif) { runCatching { n.intent?.send() } }
}

class W11NotificationService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        W11Notifs.service = this
        refresh()
    }

    override fun onListenerDisconnected() {
        W11Notifs.service = null
        main.post { W11Notifs.items.clear() }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) { refresh() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { refresh() }

    private fun refresh() {
        val pm = packageManager
        val list = runCatching { activeNotifications?.toList() ?: emptyList() }.getOrDefault(emptyList())
        val mapped = list
            .filter { it.packageName != packageName && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .map { sbn ->
                val n = sbn.notification
                val ex = n.extras
                val app = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
                }.getOrDefault(sbn.packageName)
                val icon = runCatching { pm.getApplicationIcon(sbn.packageName) }.getOrNull()
                val title = ex?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
                val text = (ex?.getCharSequence(Notification.EXTRA_TEXT)
                    ?: ex?.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString() ?: ""
                W11Notif(sbn.key, sbn.packageName, app, title, text, sbn.postTime, n.contentIntent, icon, sbn.isClearable)
            }
            .sortedByDescending { it.time }
        main.post {
            W11Notifs.items.clear()
            W11Notifs.items.addAll(mapped)
        }
    }
}

// ═════════════ المفكرة (محسّنة) ═════════════
@Composable
private fun W11OpenPicker(startDir: File, onPick: (File) -> Unit, onDismiss: () -> Unit) {
    val rootDir = remember { Environment.getExternalStorageDirectory() }
    var dir by remember { mutableStateOf(if (startDir.exists()) startDir else rootDir) }
    val list = remember(dir) {
        (runCatching { dir.listFiles()?.toList() }.getOrNull() ?: emptyList())
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .take(200)
    }
    W11Dialog(title = "فتح ملف", onDismiss = onDismiss, actions = { W11Btn("إلغاء", onClick = onDismiss) }) {
        Text(
            dir.absolutePath.removePrefix(rootDir.absolutePath).ifEmpty { "/" },
            color = W11.Sub, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (dir.absolutePath != rootDir.absolutePath) {
            W11ListItem("⬆  المجلد الأعلى") { dir = dir.parentFile ?: dir }
        }
        list.forEach { f ->
            W11ListItem((if (f.isDirectory) "📁  " else "📄  ") + f.name) {
                if (f.isDirectory) dir = f else onPick(f)
            }
        }
    }
}

@Composable
internal fun W11Notepad() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("win11_notepad_prefs", Context.MODE_PRIVATE) }
    var tv by remember { mutableStateOf(TextFieldValue(prefs.getString("saved_note", "") ?: "")) }
    var file by remember { mutableStateOf<File?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var fontSize by remember { mutableIntStateOf(prefs.getInt("note_font", 13)) }
    var findOn by remember { mutableStateOf(false) }
    var findQ by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var dlg by remember { mutableStateOf("") }
    val docs = remember { File(Environment.getExternalStorageDirectory(), "Documents") }

    fun saveTo(f: File) {
        runCatching { f.parentFile?.mkdirs(); f.writeText(tv.text) }
            .onSuccess { file = f; dirty = false; msg = "تم الحفظ: ${f.name}" }
            .onFailure { msg = "تعذر الحفظ (امنح صلاحية الملفات من الإعدادات)" }
    }
    fun save() { val f = file; if (f != null) saveTo(f) else dlg = "saveas" }
    fun newDoc() {
        tv = TextFieldValue(""); file = null; dirty = false; msg = ""
        prefs.edit().putString("saved_note", "").apply()
    }
    fun findNext() {
        if (findQ.isEmpty()) return
        val start = tv.selection.end.coerceAtMost(tv.text.length)
        var i = tv.text.indexOf(findQ, start, ignoreCase = true)
        if (i < 0) i = tv.text.indexOf(findQ, 0, ignoreCase = true)
        if (i >= 0) tv = tv.copy(selection = TextRange(i, i + findQ.length)) else msg = "لا توجد نتائج"
    }
    val matches = remember(tv.text, findQ) {
        if (findQ.isEmpty()) 0 else Regex(Regex.escape(findQ), RegexOption.IGNORE_CASE).findAll(tv.text).count()
    }
    val before = tv.text.take(tv.selection.start)
    val line = before.count { it == '\n' } + 1
    val col = before.length - (before.lastIndexOf('\n') + 1) + 1

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBg)
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                W11Cmd("📄", "جديد") { newDoc() }
                W11Cmd("📂", "فتح") { dlg = "open" }
                W11Cmd("💾", "حفظ") { save() }
                W11Cmd("💾", "حفظ باسم") { dlg = "saveas" }
                W11Cmd("A−", enabled = fontSize > 9) { fontSize -= 1; prefs.edit().putInt("note_font", fontSize).apply() }
                W11Cmd("A＋", enabled = fontSize < 30) { fontSize += 1; prefs.edit().putInt("note_font", fontSize).apply() }
                W11Cmd("🔍", "بحث") { findOn = !findOn }
                Text(
                    (file?.name ?: "بدون عنوان") + if (dirty) " ●" else "",
                    color = W11.Sub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            if (findOn) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBody).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(5.dp))
                            .background(Color(0x1AFFFFFF)).padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (findQ.isEmpty()) Text("ابحث عن...", color = W11.Sub, fontSize = 11.sp)
                        BasicTextField(
                            value = findQ, onValueChange = { findQ = it }, singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                            cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { findNext() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text("$matches", color = W11.Sub, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp))
                    W11Cmd("↓", "التالي", enabled = findQ.isNotEmpty()) { findNext() }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp).verticalScroll(rememberScrollState())) {
                if (tv.text.isEmpty()) Text("اكتب ملاحظاتك هنا...", color = W11.Sub, fontSize = fontSize.sp)
                BasicTextField(
                    value = tv,
                    onValueChange = {
                        val changed = it.text != tv.text
                        tv = it
                        if (changed) {
                            dirty = true
                            if (file == null) prefs.edit().putString("saved_note", it.text).apply()
                        }
                    },
                    textStyle = TextStyle(color = Color.White, fontSize = fontSize.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(22.dp).background(W11.WinBg).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("سطر $line، عمود $col   |   الحروف: ${tv.text.length}   |   الخط: $fontSize", color = W11.Sub, fontSize = 10.sp)
                Text(msg, color = Color(0xFF6CCB5F), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when (dlg) {
            "open" -> W11OpenPicker(docs, onPick = { f ->
                dlg = ""
                if (f.length() > 1_000_000) {
                    msg = "الملف كبير جداً"
                } else {
                    runCatching { f.readText() }
                        .onSuccess { tv = TextFieldValue(it); file = f; dirty = false; msg = "تم فتح ${f.name}" }
                        .onFailure { msg = "تعذر فتح الملف" }
                }
            }, onDismiss = { dlg = "" })
            "saveas" -> W11NameDialog("حفظ باسم", file?.name ?: "ملاحظة.txt", "حفظ", onOk = { n ->
                dlg = ""
                saveTo(File(docs, n))
            }, onDismiss = { dlg = "" })
            else -> {}
        }
    }
}

// ═════════════ الرسام ═════════════
private class PStroke(val pts: List<Offset>, val color: Color, val width: Float, val tool: Int)

private fun DrawScope.drawPStroke(s: PStroke) {
    val p = s.pts
    if (p.isEmpty()) return
    val st = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (s.tool) {
        1 -> if (p.size > 1) drawLine(s.color, p.first(), p.last(), s.width, StrokeCap.Round)
        2 -> if (p.size > 1) {
            val a = p.first(); val b = p.last()
            drawRect(s.color, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(a.x - b.x), abs(a.y - b.y)), style = st)
        }
        3 -> if (p.size > 1) {
            val a = p.first(); val b = p.last()
            drawOval(s.color, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(a.x - b.x), abs(a.y - b.y)), style = st)
        }
        else -> {
            if (p.size == 1) {
                drawCircle(s.color, s.width / 2f, p[0])
            } else {
                val path = Path().apply {
                    moveTo(p[0].x, p[0].y)
                    for (i in 1 until p.size) lineTo(p[i].x, p[i].y)
                }
                drawPath(path, s.color, style = st)
            }
        }
    }
}

@Composable
internal fun W11Paint() {
    val density = LocalDensity.current
    val appCtx = LocalContext.current
    val strokes = remember { mutableStateListOf<PStroke>() }
    val redo = remember { mutableStateListOf<PStroke>() }
    val cur = remember { mutableStateListOf<Offset>() }
    var tool by remember { mutableIntStateOf(0) }
    var color by remember { mutableStateOf(Color.Black) }
    var width by remember { mutableFloatStateOf(6f) }
    var csize by remember { mutableStateOf(IntSize.Zero) }
    var msg by remember { mutableStateOf("") }
    val palette = listOf(
        Color.Black, Color(0xFF7F7F7F), Color(0xFFED1C24), Color(0xFFFF7F27), Color(0xFFFFF200), Color(0xFF22B14C),
        Color(0xFF00A2E8), Color(0xFF3F48CC), Color(0xFFA349A4), Color(0xFFFFAEC9), Color(0xFF880015), Color.White
    )

    fun commit() {
        if (cur.isNotEmpty()) {
            strokes.add(PStroke(cur.toList(), if (tool == 4) Color.White else color, if (tool == 4) width * 2f else width, tool))
            redo.clear()
            cur.clear()
        }
    }

    fun save() {
        val w = csize.width.coerceAtLeast(1)
        val h = csize.height.coerceAtLeast(1)
        val img = ImageBitmap(w, h)
        val c = GCanvas(img)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, c, Size(w.toFloat(), h.toFloat())) {
            drawRect(Color.White)
            strokes.forEach { drawPStroke(it) }
        }
        val dir = File(Environment.getExternalStorageDirectory(), "Pictures")
        val name = "Paint_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".png"
        val ok = runCatching {
            dir.mkdirs()
            val outFile = File(dir, name)
            val r = FileOutputStream(outFile).use { img.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (r) android.media.MediaScannerConnection.scanFile(appCtx, arrayOf(outFile.absolutePath), null, null)
            r
        }.getOrDefault(false)
        msg = if (ok) "تم الحفظ: Pictures/$name" else "تعذر الحفظ (امنح صلاحية الملفات)"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp).background(W11.WinBg)
                .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(0 to "✏", 1 to "╱", 2 to "▭", 3 to "◯", 4 to "⌫").forEach { (t, g) ->
                Box(
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (tool == t) W11.Select else Color.Transparent).clickable { tool = t },
                    contentAlignment = Alignment.Center
                ) { Text(g, color = Color.White, fontSize = 15.sp) }
            }
            Spacer(modifier = Modifier.width(6.dp))
            W11Cmd("↶", enabled = strokes.isNotEmpty()) {
                if (strokes.isNotEmpty()) redo.add(strokes.removeAt(strokes.lastIndex))
            }
            W11Cmd("↷", enabled = redo.isNotEmpty()) {
                if (redo.isNotEmpty()) strokes.add(redo.removeAt(redo.lastIndex))
            }
            W11Cmd("🗑", "مسح") { strokes.clear(); redo.clear(); cur.clear() }
            W11Cmd("💾", "حفظ") { save() }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBody)
                .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            palette.forEach { c ->
                Box(
                    modifier = Modifier.size(22.dp).clip(CircleShape).background(c)
                        .border(if (color == c) 2.dp else 1.dp, if (color == c) W11.Accent else W11.Stroke, CircleShape)
                        .clickable { color = c; if (tool == 4) tool = 0 }
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text("الحجم ${width.toInt()}", color = W11.Sub, fontSize = 10.sp)
            Slider(
                value = width, onValueChange = { width = it }, valueRange = 1f..40f,
                colors = SliderDefaults.colors(
                    thumbColor = W11.Accent, activeTrackColor = W11.Accent, inactiveTrackColor = Color(0x33FFFFFF)
                ),
                modifier = Modifier.width(120.dp)
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(6.dp).clip(RoundedCornerShape(4.dp))) {
            Canvas(
                modifier = Modifier.fillMaxSize()
                    .onSizeChanged { csize = it }
                    .pointerInput(tool, color, width) {
                        detectDragGestures(
                            onDragStart = { o -> cur.clear(); cur.add(o) },
                            onDragEnd = { commit() },
                            onDragCancel = { cur.clear() },
                            onDrag = { ch, _ ->
                                ch.consume()
                                val p = ch.position
                                if (tool in 1..3) {
                                    if (cur.size > 1) cur[1] = p else cur.add(p)
                                } else {
                                    cur.add(p)
                                }
                            }
                        )
                    }
                    .pointerInput(tool, color, width) {
                        detectTapGestures(onTap = { o ->
                            strokes.add(
                                PStroke(listOf(o), if (tool == 4) Color.White else color, if (tool == 4) width * 2f else width, 0)
                            )
                            redo.clear()
                        })
                    }
            ) {
                drawRect(Color.White)
                strokes.forEach { drawPStroke(it) }
                if (cur.isNotEmpty()) {
                    drawPStroke(PStroke(cur.toList(), if (tool == 4) Color.White else color, if (tool == 4) width * 2f else width, tool))
                }
            }
        }
        if (msg.isNotEmpty()) {
            Text(msg, color = Color(0xFF6CCB5F), fontSize = 10.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        }
    }
}

// ═════════════ الآلة الحاسبة ═════════════
@Composable
internal fun W11Calc() {
    var display by remember { mutableStateOf("0") }
    var acc by remember { mutableStateOf<Double?>(null) }
    var op by remember { mutableStateOf<Char?>(null) }
    var fresh by remember { mutableStateOf(true) }
    var expr by remember { mutableStateOf("") }

    fun fmt(v: Double): String =
        if (v.isNaN() || v.isInfinite()) "خطأ"
        else String.format(Locale.US, "%.10f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    fun calc(a: Double, b: Double, o: Char): Double = when (o) {
        '+' -> a + b
        '−' -> a - b
        '×' -> a * b
        else -> if (b == 0.0) Double.NaN else a / b
    }

    fun digit(d: String) {
        if (fresh) {
            display = if (d == ".") "0." else d
            fresh = false
        } else if (d != "." || !display.contains(".")) {
            display = if (display == "0" && d != ".") d else display + d
        }
    }

    fun applyOp(o: Char) {
        val v = display.toDoubleOrNull() ?: 0.0
        val a = acc
        val p = op
        if (a != null && p != null && !fresh) {
            val r = calc(a, v, p)
            acc = r
            display = fmt(r)
        } else {
            acc = v
        }
        op = o
        fresh = true
        expr = fmt(acc ?: 0.0) + " " + o
    }

    fun equal() {
        val a = acc
        val p = op
        if (a != null && p != null) {
            display = fmt(calc(a, display.toDoubleOrNull() ?: 0.0, p))
            acc = null; op = null; fresh = true; expr = ""
        }
    }

    fun press(l: String) {
        when (l) {
            "C" -> { display = "0"; acc = null; op = null; fresh = true; expr = "" }
            "⌫" -> if (!fresh) display = display.dropLast(1).ifEmpty { "0" }
            "%" -> display = fmt((display.toDoubleOrNull() ?: 0.0) / 100.0)
            "±" -> display = if (display.startsWith("-")) display.drop(1) else if (display != "0") "-$display" else display
            "÷", "×", "−", "+" -> applyOp(l[0])
            "=" -> equal()
            else -> digit(l)
        }
    }

    val rows = listOf(
        listOf("C", "⌫", "%", "÷"), listOf("7", "8", "9", "×"), listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"), listOf("±", "0", ".", "=")
    )
    Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Bottom
        ) {
            Text(expr, color = W11.Sub, fontSize = 11.sp, maxLines = 1)
            Text(display, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        rows.forEach { r ->
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                r.forEach { l ->
                    val isOp = l in listOf("÷", "×", "−", "+")
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(2.dp).clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    l == "=" -> W11.AccentFill
                                    l.length == 1 && l[0].isDigit() -> Color(0x1FFFFFFF)
                                    l == "." -> Color(0x1FFFFFFF)
                                    isOp -> Color(0x14FFFFFF)
                                    else -> Color(0x0DFFFFFF)
                                }
                            )
                            .clickable { press(l) },
                        contentAlignment = Alignment.Center
                    ) { Text(l, color = Color.White, fontSize = 16.sp) }
                }
            }
        }
    }
}

// ═════════════ موجه الأوامر (أوامر ويندوز الحقيقية → أندرويد) ═════════════
private fun runShell(cmd: String, dir: File): String = runCatching {
    val p = ProcessBuilder("sh", "-c", cmd).directory(dir).redirectErrorStream(true).start()
    val sb = StringBuilder()
    val t = Thread { runCatching { p.inputStream.bufferedReader().forEachLine { if (sb.length < 30000) sb.appendLine(it) } } }
    t.start()
    if (!p.waitFor(20, TimeUnit.SECONDS)) { p.destroy(); sb.appendLine("[انتهت المهلة]") }
    t.join(500)
    sb.toString().trimEnd()
}.getOrElse { "خطأ: ${it.message}" }

private fun translate(line: String, root: File): String {
    val t = line.trim()
    val sp = t.indexOf(' ')
    val cmd = (if (sp < 0) t else t.substring(0, sp)).lowercase()
    val args = (if (sp < 0) "" else t.substring(sp + 1)).trim().split(" ")
        .filter { !(it.startsWith("/") && it.length <= 3) }.joinToString(" ")
        .replace('\\', '/').replace(Regex("(?i)^c:/storage"), root.absolutePath)
    return when (cmd) {
        "dir", "ls" -> "ls -la $args"
        "type", "cat" -> "cat $args"
        "copy", "cp" -> "cp -r $args"
        "move", "ren", "rename", "mv" -> "mv $args"
        "del", "erase", "rm" -> "rm -f $args"
        "rd", "rmdir" -> "rm -r $args"
        "md", "mkdir" -> "mkdir -p $args"
        "ver" -> "echo Microsoft Windows [Version 11.0.22631] - Win11 Launcher, Android \$(getprop ro.build.version.release)"
        "hostname" -> "getprop net.hostname"
        "whoami" -> "id"
        "ipconfig" -> "ip addr show"
        "ping" -> "ping -c 4 $args"
        "tasklist" -> "ps -A"
        "systeminfo" -> "getprop | grep -E 'product.model|version.release|manufacturer|cpu.abi'"
        "tree" -> "find . -maxdepth 3 | head -200"
        "date", "time" -> "date"
        "echo" -> "echo $args"
        "more" -> "cat $args | head -100"
        "findstr", "find" -> "grep -rn $args ."
        "set" -> "env"
        else -> t.replace('\\', '/')
    }
}

private fun winPath(root: File, f: File): String =
    "C:\\Storage" + f.absolutePath.removePrefix(root.absolutePath).replace('/', '\\')

private fun hexColor(c: Char): Color? = when (c.lowercaseChar()) {
    '0' -> Color(0xFF0C0C0C); '1' -> Color(0xFF0037DA); '2' -> Color(0xFF13A10E); '3' -> Color(0xFF3A96DD)
    '4' -> Color(0xFFC50F1F); '5' -> Color(0xFF881798); '6' -> Color(0xFFC19C00); '7' -> Color(0xFFCCCCCC)
    '8' -> Color(0xFF767676); '9' -> Color(0xFF3B78FF); 'a' -> Color(0xFF16C60C); 'b' -> Color(0xFF61D6D6)
    'c' -> Color(0xFFE74856); 'd' -> Color(0xFFB4009E); 'e' -> Color(0xFFF9F1A5); 'f' -> Color(0xFFFFFFFF)
    else -> null
}

@Composable
internal fun W11Terminal(onExit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = remember { Environment.getExternalStorageDirectory() }
    val lines = remember { mutableStateListOf("Microsoft Windows [Version 11.0.22631]", "(c) Win11 Launcher. اكتب help.", "") }
    val history = remember { mutableStateListOf<String>() }
    var hIdx by remember { mutableIntStateOf(0) }
    var cwd by remember { mutableStateOf(root) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var fs by remember { mutableIntStateOf(11) }
    var fg by remember { mutableStateOf(Color(0xFFCCCCCC)) }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }

    fun execCmd(cmd: String) {
        val c = cmd.trim()
        lines.add(winPath(root, cwd) + ">" + cmd)
        if (c.isNotEmpty()) { history.add(c); hIdx = history.size }
        val low = c.lowercase()
        when {
            c.isEmpty() -> {}
            low == "cls" || low == "clear" -> lines.clear()
            low == "exit" -> onExit()
            low == "help" -> lines.addAll(listOf(
                "dir type copy move ren del rd md ver hostname whoami ipconfig ping tasklist systeminfo tree date echo more findstr set",
                "cls : مسح   cd <مسار> : تغيير المجلد   color <XY> : لون النص   exit : إغلاق",
                "وأي أمر shell آخر (ls, getprop, df, ps ...). أزرار ▲▼ للتاريخ وTab للإكمال."
            ))
            low.startsWith("color") -> { val ch = c.drop(5).trim().lastOrNull(); val col = ch?.let { hexColor(it) }; if (col != null) fg = col else lines.add("لون غير صالح (مثال: color 0a)") }
            low == "cd" || low.startsWith("cd ") -> {
                val t = c.drop(2).trim().replace('\\', '/').replace(Regex("(?i)^c:/storage"), root.absolutePath)
                val d = when {
                    t.isEmpty() -> cwd
                    t == ".." -> cwd.parentFile ?: cwd
                    t.startsWith("/") -> File(t)
                    else -> File(cwd, t)
                }
                if (d.isDirectory) cwd = d else lines.add("النظام لا يستطيع العثور على المسار المحدد.")
            }
            else -> {
                busy = true
                val dir = cwd
                val sh = translate(c, root)
                scope.launch {
                    val out = withContext(Dispatchers.IO) { runShell(sh, dir) }
                    lines.addAll(out.split("\n"))
                    busy = false
                }
            }
        }
    }

    fun complete() {
        val tok = input.substringAfterLast(' ')
        val base = tok.replace('\\', '/').substringBeforeLast('/', "")
        val part = tok.replace('\\', '/').substringAfterLast('/')
        val dir = if (base.isEmpty()) cwd else if (base.startsWith("/")) File(base) else File(cwd, base)
        val m = dir.listFiles()?.filter { it.name.startsWith(part, ignoreCase = true) }?.map { it.name }.orEmpty()
        if (m.size == 1) input = input.dropLast(part.length) + m[0]
        else if (m.size > 1) lines.add(m.take(30).joinToString("   "))
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0C0C0C))) {
        Row(
            modifier = Modifier.fillMaxWidth().height(30.dp).background(Color(0xFF1B1B1B)).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            W11Cmd("▲", enabled = hIdx > 0) { hIdx -= 1; input = history[hIdx] }
            W11Cmd("▼", enabled = hIdx < history.size - 1) { hIdx += 1; input = history[hIdx] }
            W11Cmd("↹", "Tab") { complete() }
            W11Cmd("⧉", "نسخ") {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("cmd", lines.joinToString("\n")))
            }
            W11Cmd("🧹", "مسح") { lines.clear() }
            W11Cmd("A−", enabled = fs > 8) { fs -= 1 }
            W11Cmd("A＋", enabled = fs < 22) { fs += 1 }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), state = listState) {
            items(lines.toList()) { l -> Text(l, color = fg, fontSize = fs.sp, fontFamily = FontFamily.Monospace) }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(winPath(root, cwd) + ">", color = Color(0xFF16C60C), fontSize = fs.sp, fontFamily = FontFamily.Monospace)
            Spacer(modifier = Modifier.width(6.dp))
            BasicTextField(
                value = input, onValueChange = { input = it }, singleLine = true, enabled = !busy,
                textStyle = TextStyle(color = Color.White, fontSize = fs.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { val c = input; input = ""; execCmd(c) }),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ═════════════ إدارة المهام ═════════════
@Composable
internal fun W11TaskMgr(env: W11Env) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val mem by produceState(0L to 0L) {
        while (true) {
            value = runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                mi.totalMem to mi.availMem
            }.getOrDefault(0L to 0L)
            delay(2000L)
        }
    }
    val up = SystemClock.elapsedRealtime() / 1000
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W11Chip("العمليات", tab == 0) { tab = 0 }
            W11Chip("الأداء", tab == 1) { tab = 1 }
        }
        if (tab == 0) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (env.wins.isEmpty()) Text("لا توجد نوافذ مفتوحة", color = W11.Sub, fontSize = 12.sp)
                env.wins.toList().forEach { w ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(W11.Card).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        W11IconCompat(w.iconName, w.title, Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(w.title, color = Color.White, fontSize = 12.sp, maxLines = 1)
                            Text(if (w.minimized) "مصغّرة" else "تعمل", color = W11.Sub, fontSize = 10.sp)
                        }
                        W11Cmd("↗", "تبديل") { env.focusWin(w) }
                        W11Cmd("✕", "إنهاء") { env.closeWin(w) }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val used = (mem.first - mem.second).coerceAtLeast(0L)
                W11Card {
                    Text("الذاكرة العشوائية", color = Color.White, fontSize = 13.sp)
                    W11Bar(if (mem.first > 0) used.toFloat() / mem.first else 0f)
                    Text("${w11FmtSize(used)} من ${w11FmtSize(mem.first)}", color = W11.Sub, fontSize = 11.sp)
                }
                W11Card {
                    Text("البطارية", color = Color.White, fontSize = 13.sp)
                    W11Bar(env.battery / 100f, Color(0xFF6CCB5F))
                    Text("${env.battery}%" + if (env.charging) " ⚡" else "", color = W11.Sub, fontSize = 11.sp)
                }
                W11Card {
                    W11Kv("النوافذ المفتوحة", "${env.wins.size}")
                    W11Kv("مدة التشغيل", "${up / 3600} س ${(up / 60) % 60} د")
                }
            }
        }
    }
}
