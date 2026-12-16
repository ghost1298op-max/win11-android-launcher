package com.example.win11launcher

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Environment
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

// ═════════════ التقويم ═════════════
@Composable
internal fun W11CalendarApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("win11_calendar", Context.MODE_PRIVATE) }
    val now = remember { Calendar.getInstance() }
    val ty = now.get(Calendar.YEAR)
    val tm = now.get(Calendar.MONTH)
    val td = now.get(Calendar.DAY_OF_MONTH)
    var year by remember { mutableIntStateOf(ty) }
    var month by remember { mutableIntStateOf(tm) }
    var selY by remember { mutableIntStateOf(ty) }
    var selM by remember { mutableIntStateOf(tm) }
    var selD by remember { mutableIntStateOf(td) }
    val noteKey = "n_${selY}_${selM}_$selD"
    var note by remember(noteKey) { mutableStateOf(prefs.getString(noteKey, "") ?: "") }
    val yy = year
    val mm = month
    val first = remember(yy, mm) { Calendar.getInstance().apply { clear(); set(yy, mm, 1) } }
    val offset = first.get(Calendar.DAY_OF_WEEK) - 1
    val dayCount = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val title = remember(yy, mm) { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(first.time) }
    val rows = (List(offset) { 0 } + (1..dayCount).toList()).chunked(7)
    val weekdays = listOf("ح", "ن", "ث", "ر", "خ", "ج", "س")

    fun shiftMonth(d: Int) {
        var m = month + d
        var y = year
        if (m < 0) { m = 11; y -= 1 } else if (m > 11) { m = 0; y += 1 }
        month = m
        year = y
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            W11Cmd("◀") { shiftMonth(-1) }
            W11Cmd("اليوم") { year = ty; month = tm; selY = ty; selM = tm; selD = td }
            W11Cmd("▶") { shiftMonth(1) }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { w ->
                Text(w, color = W11.Sub, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            rows.forEach { r ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (i in 0 until 7) {
                        val d = r.getOrNull(i) ?: 0
                        val isToday = d == td && month == tm && year == ty
                        val isSel = d == selD && month == selM && year == selY
                        Box(
                            modifier = Modifier.weight(1f).height(34.dp).padding(2.dp).clip(RoundedCornerShape(6.dp))
                                .background(
                                    when {
                                        isToday -> W11.AccentFill
                                        isSel -> Color(0x33FFFFFF)
                                        else -> Color.Transparent
                                    }
                                )
                                .then(if (d > 0) Modifier.clickable { selD = d; selM = month; selY = year } else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            if (d > 0) Text("$d", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Text("${selD}/${selM + 1}/${selY}", color = W11.Sub, fontSize = 11.sp)
        Box(
            modifier = Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(6.dp))
                .background(Color(0x1AFFFFFF)).border(1.dp, W11.Stroke, RoundedCornerShape(6.dp)).padding(8.dp)
        ) {
            if (note.isEmpty()) Text("اكتب ملاحظة لهذا اليوم...", color = W11.Sub, fontSize = 11.sp)
            BasicTextField(
                value = note,
                onValueChange = { v ->
                    note = v
                    val ed = prefs.edit()
                    if (v.isEmpty()) ed.remove(noteKey) else ed.putString(noteKey, v)
                    ed.apply()
                },
                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// ═════════════ الصور ═════════════
private val EX_IMG = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

private fun w11xDecode(f: File, maxSide: Int): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    var s = 1
    if (o.outWidth > 0) {
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
    }
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    BitmapFactory.decodeFile(f.path, o2)?.asImageBitmap()
}.getOrNull()

private fun w11xFindImages(): List<File> {
    val root = Environment.getExternalStorageDirectory()
    val out = ArrayList<File>()
    for (d in listOf("DCIM", "Pictures", "Download")) {
        val dir = File(root, d)
        if (!dir.isDirectory) continue
        runCatching {
            dir.walkTopDown().onEnter { !it.name.startsWith(".") }.maxDepth(3).forEach { f ->
                if (out.size < 600 && f.isFile && f.extension.lowercase() in EX_IMG) out.add(f)
            }
        }
    }
    return out.sortedByDescending { it.lastModified() }
}

@Composable
private fun ExThumb(f: File, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, f.absolutePath) {
        value = withContext(Dispatchers.IO) { w11xDecode(f, 220) }
    }
    Box(
        modifier = Modifier.padding(2.dp).aspectRatio(1f).clip(RoundedCornerShape(4.dp))
            .background(W11.Card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ExViewer(list: List<File>, index: Int, onIndex: (Int) -> Unit, onBack: () -> Unit) {
    val f = list[index]
    val bmp by produceState<ImageBitmap?>(null, f.absolutePath) {
        value = withContext(Dispatchers.IO) { w11xDecode(f, 1800) }
    }
    var scale by remember(index) { mutableFloatStateOf(1f) }
    var tx by remember(index) { mutableFloatStateOf(0f) }
    var tyy by remember(index) { mutableFloatStateOf(0f) }

    fun zoom(z: Float) {
        scale = (scale * z).coerceIn(1f, 6f)
        if (scale <= 1f) { tx = 0f; tyy = 0f }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBg).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            W11Cmd("←", "رجوع", onClick = onBack)
            Text(
                f.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
            )
            W11Cmd("‹", enabled = index > 0) { onIndex(index - 1) }
            W11Cmd("›", enabled = index < list.size - 1) { onIndex(index + 1) }
            Box(modifier = Modifier.size(30.dp).clip(RoundedCornerShape(5.dp)).clickable { zoom(0.7f) }, contentAlignment = Alignment.Center) {
                W11IconCompat("icon_zoom_out", "-", Modifier.size(18.dp))
            }
            Box(modifier = Modifier.size(30.dp).clip(RoundedCornerShape(5.dp)).clickable { zoom(1.4f) }, contentAlignment = Alignment.Center) {
                W11IconCompat("icon_zoom_in", "+", Modifier.size(18.dp))
            }
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black)
                .pointerInput(index) {
                    detectTransformGestures { _, pan, z, _ ->
                        scale = (scale * z).coerceIn(1f, 6f)
                        if (scale > 1f) { tx += pan.x; tyy += pan.y } else { tx = 0f; tyy = 0f }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val b = bmp
            if (b != null) {
                Image(
                    bitmap = b, contentDescription = f.name, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = tx, translationY = tyy)
                )
            } else {
                Text("جارٍ التحميل...", color = W11.Sub, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun W11Photos() {
    var list by remember { mutableStateOf<List<File>?>(null) }
    var open by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { list = withContext(Dispatchers.IO) { w11xFindImages() } }
    val l = list

    if (l != null && open >= 0 && open < l.size) {
        ExViewer(l, open, onIndex = { open = it }, onBack = { open = -1 })
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBg).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "الصور" + if (l != null) " (${l.size})" else "",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
            when {
                l == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("جارٍ البحث عن الصور...", color = W11.Sub, fontSize = 12.sp)
                }
                l.isEmpty() -> Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (!w11HasAllFiles()) "امنح صلاحية الملفات من الإعدادات ← الخصوصية والأمان" else "لا توجد صور",
                        color = W11.Sub, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                ) {
                    items(l.size, key = { l[it].absolutePath }) { i ->
                        ExThumb(l[i]) { open = i }
                    }
                }
            }
        }
    }
}

// ═════════════ مشغّل الوسائط ═════════════
private val EX_MEDIA = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus", "mp4", "mkv", "webm", "3gp", "mov")

private fun w11xFindMedia(): List<File> {
    val root = Environment.getExternalStorageDirectory()
    val out = ArrayList<File>()
    for (d in listOf("Music", "Movies", "Download", "DCIM", "Recordings")) {
        val dir = File(root, d)
        if (!dir.isDirectory) continue
        runCatching {
            dir.walkTopDown().onEnter { !it.name.startsWith(".") }.maxDepth(3).forEach { f ->
                if (out.size < 400 && f.isFile && f.extension.lowercase() in EX_MEDIA) out.add(f)
            }
        }
    }
    return out.sortedBy { it.name.lowercase() }
}

private fun w11xTime(ms: Int): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
internal fun W11Player() {
    var list by remember { mutableStateOf<List<File>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var cur by remember { mutableIntStateOf(-1) }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableIntStateOf(0) }
    var dur by remember { mutableIntStateOf(0) }
    var vv by remember { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(Unit) {
        list = withContext(Dispatchers.IO) { w11xFindMedia() }
        loaded = true
    }
    LaunchedEffect(vv) {
        while (true) {
            val v = vv
            if (v != null) {
                runCatching {
                    pos = v.currentPosition
                    dur = v.duration.coerceAtLeast(0)
                    playing = v.isPlaying
                }
            }
            delay(500L)
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { vv?.stopPlayback() } } }

    fun play(i: Int) {
        val v = vv
        if (v == null || i < 0 || i >= list.size) return
        cur = i
        runCatching {
            v.setVideoPath(list[i].path)
            v.start()
        }
    }

    fun toggle() {
        val v = vv
        if (v != null && cur >= 0) {
            runCatching { if (v.isPlaying) v.pause() else v.start() }
            playing = v.isPlaying
        } else if (list.isNotEmpty()) {
            play(0)
        }
    }

    val onDone = rememberUpdatedState<() -> Unit>({ if (cur + 1 < list.size) play(cur + 1) })

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setOnCompletionListener { onDone.value() }
                        setOnErrorListener { _, _, _ -> true }
                    }
                },
                update = { vv = it }
            )
            Text(
                list.getOrNull(cur)?.name ?: "اختر ملفاً من القائمة",
                color = Color(0xCCFFFFFF), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopCenter).padding(6.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp).background(W11.WinBg).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            W11Cmd("⏮", enabled = cur > 0) { play(cur - 1) }
            Box(
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable { toggle() },
                contentAlignment = Alignment.Center
            ) {
                W11IconCompat(if (playing) "icon_pause" else "icon_play", "play", Modifier.size(20.dp))
            }
            W11Cmd("⏭", enabled = cur + 1 < list.size) { play(cur + 1) }
            Text(w11xTime(pos), color = W11.Sub, fontSize = 10.sp)
            Slider(
                value = pos.toFloat().coerceIn(0f, maxOf(dur, 1).toFloat()),
                onValueChange = { pos = it.toInt(); runCatching { vv?.seekTo(it.toInt()) } },
                valueRange = 0f..maxOf(dur, 1).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = W11.Accent, activeTrackColor = W11.Accent, inactiveTrackColor = Color(0x33FFFFFF)
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
            )
            Text(w11xTime(dur), color = W11.Sub, fontSize = 10.sp)
        }
        Box(modifier = Modifier.fillMaxWidth().height(96.dp).background(W11.WinBody)) {
            when {
                !loaded -> Text("جارٍ البحث عن ملفات الوسائط...", color = W11.Sub, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                list.isEmpty() -> Text(
                    if (!w11HasAllFiles()) "امنح صلاحية الملفات من الإعدادات ← الخصوصية والأمان" else "لا توجد ملفات صوت أو فيديو",
                    color = W11.Sub, fontSize = 11.sp, modifier = Modifier.padding(10.dp)
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                    items(list.size) { i ->
                        W11ListItem((if (i == cur) "▶  " else "♪  ") + list[i].name) { play(i) }
                    }
                }
            }
        }
    }
}

// ═════════════ الألعاب (الثعبان) ═════════════
@Composable
internal fun W11Snake() {
    val cols = 20
    val rows = 12
    var snake by remember { mutableStateOf(listOf(Pair(5, 6), Pair(4, 6), Pair(3, 6))) }
    var dir by remember { mutableStateOf(Pair(1, 0)) }
    var pending by remember { mutableStateOf(Pair(1, 0)) }
    var food by remember { mutableStateOf(Pair(12, 6)) }
    var score by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }

    fun restart() {
        snake = listOf(Pair(5, 6), Pair(4, 6), Pair(3, 6))
        dir = Pair(1, 0)
        pending = Pair(1, 0)
        food = Pair(12, 6)
        score = 0
        over = false
        paused = false
    }

    fun turn(d: Pair<Int, Int>) {
        if (d.first != -dir.first || d.second != -dir.second) pending = d
    }

    LaunchedEffect(over, paused) {
        while (!over && !paused) {
            delay(140L)
            dir = pending
            val h = snake.first()
            val nx = h.first + dir.first
            val ny = h.second + dir.second
            val nh = Pair(nx, ny)
            val grow = nh == food
            val body = if (grow) snake else snake.dropLast(1)
            if (nx < 0 || ny < 0 || nx >= cols || ny >= rows || body.contains(nh)) {
                over = true
                if (score > best) best = score
            } else {
                snake = listOf(nh) + body
                if (grow) {
                    score += 1
                    var f: Pair<Int, Int>
                    do {
                        f = Pair(Random.nextInt(cols), Random.nextInt(rows))
                    } while (snake.contains(f))
                    food = f
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("النقاط: $score   الأفضل: $best", color = Color.White, fontSize = 12.sp)
            Row {
                W11Cmd(if (paused) "▶" else "⏸", if (paused) "متابعة" else "إيقاف", enabled = !over) { paused = !paused }
                W11Cmd("↻", "جديدة") { restart() }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    var dx = 0f
                    var dy = 0f
                    detectDragGestures(
                        onDragStart = { dx = 0f; dy = 0f },
                        onDragEnd = {
                            if (abs(dx) > abs(dy)) {
                                turn(if (dx > 0) Pair(1, 0) else Pair(-1, 0))
                            } else {
                                turn(if (dy > 0) Pair(0, 1) else Pair(0, -1))
                            }
                        }
                    ) { ch, d ->
                        ch.consume()
                        dx += d.x
                        dy += d.y
                    }
                }
            ) {
                val cell = minOf(size.width / cols, size.height / rows)
                val ox = (size.width - cell * cols) / 2f
                val oy = (size.height - cell * rows) / 2f
                drawRect(Color(0xFF1B1B1B), Offset(ox, oy), Size(cell * cols, cell * rows))
                snake.forEachIndexed { i, c ->
                    drawRoundRect(
                        color = if (i == 0) Color(0xFF6CCB5F) else Color(0xFF107C10),
                        topLeft = Offset(ox + c.first * cell + 1f, oy + c.second * cell + 1f),
                        size = Size(cell - 2f, cell - 2f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
                drawCircle(
                    Color(0xFFE81123), cell * 0.38f,
                    Offset(ox + food.first * cell + cell / 2f, oy + food.second * cell + cell / 2f)
                )
            }
            if (over) {
                Text(
                    "انتهت اللعبة", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            W11Btn("◀") { turn(Pair(-1, 0)) }
            W11Btn("▲") { turn(Pair(0, -1)) }
            W11Btn("▼") { turn(Pair(0, 1)) }
            W11Btn("▶") { turn(Pair(1, 0)) }
        }
    }
}
