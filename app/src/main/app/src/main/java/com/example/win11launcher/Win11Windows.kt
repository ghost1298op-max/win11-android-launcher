package com.example.win11launcher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints

// ═════════════ إطار النافذة (سلس: السحب لا يعيد التركيب) ═════════════
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun W11Window(
    win: W11Win, focused: Boolean, visible: Boolean, areaW: Float, areaH: Float,
    onFocus: () -> Unit, onClose: () -> Unit, onSnap: (Int) -> Unit, env: W11Env
) {
    val density = LocalDensity.current
    val focusS by rememberUpdatedState(onFocus)
    val focusedS by rememberUpdatedState(focused)
    val snapS by rememberUpdatedState(onSnap)
    val areaWS by rememberUpdatedState(areaW)
    var showSnap by remember { mutableStateOf(false) }
    val minW = with(density) { 260.dp.toPx() }
    val minH = with(density) { 170.dp.toPx() }
    val maxed = win.maximized
    val shape = if (maxed) RoundedCornerShape(0.dp) else RoundedCornerShape(8.dp)

    fun moveBy(dx: Float, dy: Float) {
        if (win.maximized) return
        val maxX = (areaW - 120f).coerceAtLeast(0f)
        val minX = (-(win.size.width - 120f)).coerceAtMost(maxX)
        val maxY = (areaH - 40f).coerceAtLeast(0f)
        win.offset = Offset((win.offset.x + dx).coerceIn(minX, maxX), (win.offset.y + dy).coerceIn(0f, maxY))
    }

    fun resizeBy(mask: Int, dx: Float, dy: Float) {
        if (win.maximized) return
        var x = win.offset.x
        var y = win.offset.y
        var w = win.size.width
        var h = win.size.height
        if ((mask and 4) != 0) w = (w + dx).coerceAtLeast(minW)
        if ((mask and 8) != 0) h = (h + dy).coerceAtLeast(minH)
        if ((mask and 1) != 0) { val nw = w - dx; if (nw >= minW) { x += dx; w = nw } }
        if ((mask and 2) != 0) { val nh = h - dy; if (nh >= minH) { y += dy; h = nh } }
        win.offset = Offset(x, y)
        win.size = Size(w, h)
    }

    fun zone(mask: Int): Modifier = Modifier.pointerInput(mask) {
        detectDragGestures { ch, d -> ch.consume(); resizeBy(mask, d.x, d.y) }
    }

    Box(modifier = (if (visible) Modifier.fillMaxSize() else Modifier.size(0.dp)).zIndex(win.z)) {
        Box(
            modifier = Modifier.layout { m, c ->
                val mx = win.maximized
                val w = if (mx) c.maxWidth else win.size.width.roundToInt().coerceIn(0, c.maxWidth)
                val h = if (mx) c.maxHeight else win.size.height.roundToInt().coerceIn(0, c.maxHeight)
                val p = m.measure(Constraints.fixed(w, h))
                layout(c.maxWidth, c.maxHeight) {
                    if (mx) p.place(0, 0) else p.place(win.offset.x.roundToInt(), win.offset.y.roundToInt())
                }
            }
        ) {
            Surface(
                modifier = (if (maxed) Modifier else Modifier.shadow(6.dp, shape)).fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (!focusedS) focusS()
                        }
                    },
                shape = shape,
                color = W11.WinBg,
                border = if (maxed) null else BorderStroke(1.dp, if (focused) Color(0x40FFFFFF) else W11.Stroke)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(32.dp)
                                .background(if (focused) Color(0xFF2B2B2B) else W11.WinBg)
                                .pointerInput(Unit) {
                                    var px = 0f
                                    var py = 0f
                                    detectDragGestures(
                                        onDragStart = { focusS() },
                                        onDragEnd = {
                                            // سحب النافذة لحافة الشاشة: أعلى = تكبير، يسار/يمين = نصف الشاشة (مثل ويندوز)
                                            if (!win.maximized) {
                                                if (win.offset.y + py <= 6f) {
                                                    win.maximized = true
                                                } else if (win.offset.x + px <= 8f) {
                                                    snapS(0)
                                                } else if (win.offset.x + px >= areaWS - 8f) {
                                                    snapS(1)
                                                }
                                            }
                                        }
                                    ) { ch, d ->
                                        ch.consume()
                                        px = ch.position.x
                                        py = ch.position.y
                                        moveBy(d.x, d.y)
                                    }
                                }
                                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { win.maximized = !win.maximized }) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(modifier = Modifier.width(10.dp))
                            W11IconCompat(win.iconName, win.title, Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(win.title, color = Color.White, fontSize = 12.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            W11CaptionBtn("—", { win.minimized = true })
                            W11CaptionBtn(if (maxed) "❐" else "☐", { win.maximized = !win.maximized }, onLong = { showSnap = true })
                            W11CaptionBtn("✕", onClose, close = true)
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth().background(W11.WinBody)) {
                            when (win.kind) {
                                WindowKind.THIS_PC -> W11Explorer(win.url)
                                WindowKind.SETTINGS -> W11SettingsApp(env)
                                WindowKind.BROWSER -> W11Browser(win.url)
                                WindowKind.NOTEPAD -> when (win.id) {
                                    "win_paint" -> W11Paint()
                                    "win_calc" -> W11Calc()
                                    "win_cmd" -> W11Terminal(onExit = onClose)
                                    "win_tasks" -> W11TaskMgr(env)
                                    "win_calendar" -> W11CalendarApp()
                                    "win_photos" -> W11Photos()
                                    "win_player" -> W11Player()
                                    "win_games" -> W11Snake()
                                    else -> W11Notepad()
                                }
                            }
                        }
                    }
                    if (!maxed) {
                        Box(modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(8.dp).then(zone(1)))
                        Box(modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(8.dp).then(zone(4)))
                        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(5.dp).then(zone(2)))
                        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(8.dp).then(zone(8)))
                        Box(modifier = Modifier.align(Alignment.TopStart).size(14.dp).then(zone(3)))
                        Box(modifier = Modifier.align(Alignment.TopEnd).size(10.dp).then(zone(6)))
                        Box(modifier = Modifier.align(Alignment.BottomStart).size(16.dp).then(zone(9)))
                        Box(modifier = Modifier.align(Alignment.BottomEnd).size(20.dp).then(zone(12)),
                            contentAlignment = Alignment.BottomEnd) {
                            Text("◢", color = Color(0x66FFFFFF), fontSize = 10.sp)
                        }
                    }
                    if (showSnap) {
                        Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { showSnap = false }) })
                        W11SnapPopup(
                            onPick = { c -> showSnap = false; onSnap(c) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 34.dp, end = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private class SnapOpt(val code: Int, val wf: Float, val hf: Float, val al: Alignment)

@Composable
private fun W11SnapPopup(onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val opts = listOf(
        SnapOpt(0, 0.5f, 1f, Alignment.CenterStart), SnapOpt(1, 0.5f, 1f, Alignment.CenterEnd),
        SnapOpt(2, 1f, 0.5f, Alignment.TopCenter), SnapOpt(3, 1f, 0.5f, Alignment.BottomCenter),
        SnapOpt(4, 0.5f, 0.5f, Alignment.TopStart), SnapOpt(5, 0.5f, 0.5f, Alignment.TopEnd),
        SnapOpt(6, 0.5f, 0.5f, Alignment.BottomStart), SnapOpt(7, 0.5f, 0.5f, Alignment.BottomEnd)
    )
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = Color(0xF22C2C2C), border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            opts.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { o ->
                        Box(
                            modifier = Modifier.size(width = 38.dp, height = 26.dp).clip(RoundedCornerShape(4.dp))
                                .background(Color(0x22FFFFFF)).border(1.dp, W11.Stroke, RoundedCornerShape(4.dp))
                                .clickable { onPick(o.code) }
                        ) {
                            Box(
                                modifier = Modifier.align(o.al).fillMaxWidth(o.wf).fillMaxHeight(o.hf)
                                    .padding(2.dp).clip(RoundedCornerShape(2.dp)).background(W11.Accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11CaptionBtn(symbol: String, onClick: () -> Unit, close: Boolean = false, onLong: (() -> Unit)? = null) {
    Box(
        modifier = Modifier.width(44.dp).fillMaxHeight()
            .background(if (close) Color(0x33E81123) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center
    ) { Text(symbol, color = Color.White, fontSize = 11.sp) }
}

// ═════════════ المتصفح (وكيل سطح المكتب + فيديو بملء الشاشة) ═════════════
private const val UA_DESKTOP =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun W11Browser(startUrl: String) {
    val context = LocalContext.current
    var address by remember { mutableStateOf(startUrl) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var desktop by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf<View?>(null) }
    var customCb by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    fun go() {
        val t = address.trim()
        val u = when {
            t.startsWith("http") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web?.loadUrl(u)
    }
    LaunchedEffect(desktop, web) {
        web?.let {
            it.settings.userAgentString = if (desktop) UA_DESKTOP else WebSettings.getDefaultUserAgent(context)
            it.reload()
        }
    }

    DisposableEffect(Unit) { onDispose { runCatching { web?.destroy() } } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(38.dp).background(W11.WinBg).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                W11Cmd("←") { web?.goBack() }
                W11Cmd("→") { web?.goForward() }
                W11Cmd("⟳") { web?.reload() }
                Box(
                    modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1AFFFFFF)).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = address, onValueChange = { address = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { go() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                W11Cmd(if (desktop) "🖥" else "📱") { desktop = !desktop }
            }
            if (progress in 1..99) {
                Box(modifier = Modifier.fillMaxWidth(progress / 100f).height(2.dp).background(W11.Accent))
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.userAgentString = UA_DESKTOP
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) { if (url != null) address = url }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                custom = view; customCb = callback
                            }
                            override fun onHideCustomView() {
                                custom = null; customCb?.onCustomViewHidden(); customCb = null
                            }
                        }
                        loadUrl(startUrl)
                    }
                },
                update = { web = it }
            )
        }
        val cv = custom
        if (cv != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        (cv.parent as? ViewGroup)?.removeView(cv)
                        addView(cv)
                    }
                }
            )
        }
    }
}

internal fun w11RecycleDir(): File = File(Environment.getExternalStorageDirectory(), ".W11Recycle")

internal fun w11InRecycle(f: File): Boolean =
    f.absolutePath.startsWith(w11RecycleDir().absolutePath + File.separator)

internal fun w11DisplayName(f: File): String =
    if (f.parentFile?.absolutePath == w11RecycleDir().absolutePath) f.name.replace(Regex("^\\d+_"), "") else f.name

internal fun w11DeleteToBin(f: File): Boolean = runCatching {
    if (w11InRecycle(f)) return@runCatching f.deleteRecursively()
    val dir = w11RecycleDir().also { it.mkdirs() }
    val dest = File(dir, "${System.currentTimeMillis()}_${f.name}")
    File(dir, ".meta_" + dest.name).writeText(f.absolutePath)
    if (!f.renameTo(dest)) {
        f.copyRecursively(dest, overwrite = true)
        f.deleteRecursively()
    } else {
        true
    }
}.getOrDefault(false)

internal fun w11Restore(f: File): String? {
    val meta = File(f.parentFile, ".meta_" + f.name)
    val orig = runCatching { File(meta.readText()) }.getOrNull() ?: return "لا يوجد مسار أصلي لهذا العنصر"
    var target = orig
    var n = 1
    while (target.exists()) {
        val ext = if (orig.extension.isEmpty()) "" else "." + orig.extension
        target = File(orig.parentFile, orig.nameWithoutExtension + " (" + n + ")" + ext)
        n++
    }
    return runCatching {
        target.parentFile?.mkdirs()
        if (!f.renameTo(target)) {
            f.copyRecursively(target)
            f.deleteRecursively()
        }
        meta.delete()
        null as String?
    }.getOrElse { "فشلت الاستعادة" }
}

// ═════════════ مدير الملفات ═════════════
private sealed class ExDlg {
    class Actions(val f: File) : ExDlg()
    class Rename(val f: File) : ExDlg()
    class NewItem(val folder: Boolean) : ExDlg()
    class Delete(val f: File) : ExDlg()
    class Props(val f: File) : ExDlg()
    class Msg(val text: String) : ExDlg()
    object EmptyBin : ExDlg()
}

private val IMG_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
private val TXT_EXT = setOf(
    "txt", "md", "json", "xml", "log", "csv", "kt", "java", "html", "htm", "js", "css",
    "ini", "conf", "properties", "yml", "yaml", "sh", "gradle", "kts", "srt"
)
private val AUD_EXT = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")
private val VID_EXT = setOf("mp4", "mkv", "webm", "3gp", "avi", "mov")
private val ZIP_EXT = setOf("zip", "rar", "7z", "tar", "gz")

private fun kindOf(f: File): String {
    if (f.isDirectory) return "dir"
    val e = f.extension.lowercase()
    return when {
        e in IMG_EXT -> "img"
        e in TXT_EXT -> "txt"
        e in AUD_EXT -> "aud"
        e in VID_EXT -> "vid"
        e in ZIP_EXT -> "zip"
        else -> "file"
    }
}

private fun iconOf(f: File): String = when (kindOf(f)) {
    "dir" -> "icon_folder"
    "img" -> "icon_photo"
    "aud" -> "icon_music"
    "vid" -> "icon_video"
    "zip" -> "icon_zip"
    else -> "icon_docs"
}

private fun typeLabel(f: File): String = when (kindOf(f)) {
    "dir" -> "مجلد ملفات"
    "img" -> "صورة"
    "txt" -> "مستند نصي"
    "aud" -> "ملف صوتي"
    "vid" -> "ملف فيديو"
    "zip" -> "ملف مضغوط"
    else -> if (f.extension.isEmpty()) "ملف" else "ملف ${f.extension.uppercase()}"
}

private fun fmtSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
}

private fun fmtDate(ms: Long): String =
    runCatching { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(ms)) }.getOrDefault("")

private fun w11Decode(f: File, maxSide: Int): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    var s = 1
    while (o.outWidth / s > maxSide * 2 || o.outHeight / s > maxSide * 2) s *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    BitmapFactory.decodeFile(f.path, o2)?.asImageBitmap()
}.getOrNull()

/** نسخ أو نقل. يرجع نص الخطأ أو null عند النجاح */
private fun w11Paste(src: File, destDir: File, cut: Boolean): String? {
    var target = File(destDir, src.name)
    if (src.isDirectory && (target.absolutePath + File.separator).startsWith(src.absolutePath + File.separator)) {
        return "لا يمكن نسخ المجلد داخل نفسه"
    }
    var n = 1
    while (target.exists()) {
        val nm = if (src.isDirectory || src.extension.isEmpty()) {
            "${src.name} - نسخة $n"
        } else {
            "${src.nameWithoutExtension} - نسخة $n.${src.extension}"
        }
        target = File(destDir, nm)
        n++
    }
    return runCatching {
        if (cut) {
            if (!src.renameTo(target)) {
                src.copyRecursively(target, overwrite = false)
                src.deleteRecursively()
            }
        } else {
            src.copyRecursively(target, overwrite = false)
        }
        null as String?
    }.getOrElse { "فشلت العملية: ${it.message}" }
}

@Composable
private fun W11FileIcon(f: File, size: Dp, thumb: Boolean) {
    val isImg = thumb && kindOf(f) == "img"
    val bmp by produceState<ImageBitmap?>(null, f.absolutePath, isImg) {
        value = if (isImg) withContext(Dispatchers.IO) { w11Decode(f, 200) } else null
    }
    val b = bmp
    if (b != null) {
        Image(
            bitmap = b, contentDescription = null,
            modifier = Modifier.size(size).clip(RoundedCornerShape(4.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        W11IconCompat(name = iconOf(f), fallbackText = f.name, modifier = Modifier.size(size))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11FileRow(
    f: File, selected: Boolean, showType: Boolean, showDate: Boolean,
    onClick: () -> Unit, onOpen: () -> Unit, onMenu: () -> Unit
) {
    val dateTxt = remember(f.absolutePath) { fmtDate(f.lastModified()) }
    val sizeTxt = remember(f.absolutePath) { if (f.isDirectory) "" else fmtSize(f.length()) }
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(4.dp))
            .background(if (selected) W11.Select else Color.Transparent)
            .combinedClickable(onClick = onClick, onDoubleClick = onOpen, onLongClick = onMenu)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        W11FileIcon(f, 18.dp, false)
        Spacer(modifier = Modifier.width(8.dp))
        Text(w11DisplayName(f), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        if (showType) Text(typeLabel(f), color = W11.Sub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(90.dp))
        if (showDate) Text(dateTxt, color = W11.Sub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(110.dp))
        Text(sizeTxt, color = W11.Sub, fontSize = 11.sp,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(64.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11FileTile(f: File, selected: Boolean, onClick: () -> Unit, onOpen: () -> Unit, onMenu: () -> Unit) {
    Column(
        modifier = Modifier.padding(2.dp).clip(RoundedCornerShape(6.dp))
            .background(if (selected) W11.Select else Color.Transparent)
            .combinedClickable(onClick = onClick, onDoubleClick = onOpen, onLongClick = onMenu)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        W11FileIcon(f, 44.dp, true)
        Spacer(modifier = Modifier.height(3.dp))
        Text(w11DisplayName(f), color = Color.White, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun W11ThisPc(root: File, folders: List<Triple<String, String, File?>>, onOpen: (File) -> Unit) {
    val (total, free) = remember {
        runCatching { val s = StatFs(root.path); s.totalBytes to s.availableBytes }.getOrDefault(0L to 0L)
    }
    val used = if (total > 0) ((total - free).toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("المجلدات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            folders.drop(2).forEach { (label, icon, dir) ->
                Column(
                    modifier = Modifier.width(78.dp).clip(RoundedCornerShape(6.dp))
                        .clickable { if (dir != null) onOpen(dir) }.padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    W11IconCompat(icon, label, Modifier.size(34.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        Text("الأجهزة والمحركات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(W11.Card)
                .border(1.dp, W11.Stroke, RoundedCornerShape(8.dp)).clickable { onOpen(root) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            W11IconCompat("icon_disk", "C", Modifier.size(44.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("التخزين الداخلي (C:)", color = Color.White, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(5.dp))
                W11Bar(used, if (used > 0.9f) Color(0xFFEF4444) else W11.Accent)
                Spacer(modifier = Modifier.height(4.dp))
                Text("${fmtSize(free)} متاح من ${fmtSize(total)}", color = W11.Sub, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun W11Viewer(file: File, onBack: () -> Unit, onProps: () -> Unit) {
    val context = LocalContext.current
    val kind = kindOf(file)
    val tooBig = remember(file) { file.length() > 1_000_000 }
    var text by remember(file) { mutableStateOf("") }
    var dirty by remember(file) { mutableStateOf(false) }
    var msg by remember(file) { mutableStateOf("") }
    LaunchedEffect(file) {
        if (kind == "txt" && !tooBig) {
            text = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrDefault("") }
        }
    }
    val img by produceState<ImageBitmap?>(null, file.absolutePath) {
        value = if (kind == "img") withContext(Dispatchers.IO) { w11Decode(file, 1600) } else null
    }
    val editable = kind == "txt" && !tooBig

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).background(W11.WinBg).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            W11Cmd("←", "رجوع", onClick = onBack)
            Text(file.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
            if (editable) {
                W11Cmd("💾", "حفظ", enabled = dirty) {
                    runCatching { file.writeText(text) }
                        .onSuccess { dirty = false; msg = "تم الحفظ" }
                        .onFailure { msg = "تعذر الحفظ" }
                }
            }
            W11Cmd("↗", "فتح بتطبيق") { w11OpenExternal(context, file) }
            W11Cmd("ⓘ", onClick = onProps)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                editable -> Box(modifier = Modifier.fillMaxSize().padding(10.dp).verticalScroll(rememberScrollState())) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it; dirty = true },
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                kind == "img" -> Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    val b = img
                    if (b != null) {
                        Image(bitmap = b, contentDescription = file.name, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize())
                    } else {
                        Text("جارٍ التحميل...", color = W11.Sub, fontSize = 12.sp)
                    }
                }
                else -> Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    W11FileIcon(file, 56.dp, false)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(file.name, color = Color.White, fontSize = 13.sp)
                    Text("${typeLabel(file)} • ${fmtSize(file.length())}", color = W11.Sub, fontSize = 11.sp)
                    if (tooBig && kind == "txt") {
                        Text("الملف كبير جداً للتحرير هنا", color = Color(0xFFFBBF24), fontSize = 11.sp)
                    }
                }
            }
        }
        if (msg.isNotEmpty()) {
            Text(msg, color = Color(0xFF6CCB5F), fontSize = 10.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        }
    }
}

@Composable
internal fun W11NameDialog(title: String, initial: String, okText: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    W11Dialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            W11Btn("إلغاء", onClick = onDismiss)
            W11Btn(okText, primary = true, enabled = name.trim().isNotEmpty()) { onOk(name.trim()) }
        }
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(Color(0x1AFFFFFF))
                .border(1.dp, W11.Stroke, RoundedCornerShape(5.dp)).padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            BasicTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun W11PropsDialog(f: File, onDismiss: () -> Unit) {
    val info by produceState<Pair<Long, Int>?>(null, f.absolutePath) {
        value = withContext(Dispatchers.IO) {
            if (f.isDirectory) {
                val files = runCatching { f.walkTopDown().filter { it.isFile }.take(20000).toList() }
                    .getOrDefault(emptyList())
                files.sumOf { it.length() } to files.size
            } else {
                f.length() to 1
            }
        }
    }
    @Composable
    fun kv(k: String, v: String) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(k, color = W11.Sub, fontSize = 11.sp, modifier = Modifier.width(78.dp))
            Text(v, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
        }
    }
    W11Dialog(title = "خصائص", onDismiss = onDismiss, actions = { W11Btn("موافق", primary = true, onClick = onDismiss) }) {
        kv("الاسم", f.name.ifEmpty { "التخزين الداخلي" })
        kv("النوع", typeLabel(f))
        kv("الموقع", f.parent ?: "/")
        val i = info
        kv("الحجم", if (i == null) "جارٍ الحساب..." else fmtSize(i.first))
        if (f.isDirectory) kv("المحتويات", if (i == null) "..." else "${i.second} ملف")
        kv("آخر تعديل", fmtDate(f.lastModified()))
        kv("الصلاحيات", (if (f.canRead()) "قراءة " else "") + (if (f.canWrite()) "• كتابة" else ""))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11Explorer(startPath: String = "") {
    val context = LocalContext.current
    val root = remember { runCatching { Environment.getExternalStorageDirectory() }.getOrNull() ?: File("/") }
    var current by remember {
        mutableStateOf<File?>(
            when {
                startPath == "recycle" -> w11RecycleDir().also { it.mkdirs() }
                startPath.startsWith("/") -> File(startPath)
                else -> null
            }
        )
    }
    val back = remember { mutableStateListOf<File?>() }
    val fwd = remember { mutableStateListOf<File?>() }
    var selected by remember { mutableStateOf<File?>(null) }
    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableIntStateOf(0) }
    var grid by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var clip by remember { mutableStateOf<File?>(null) }
    var clipCut by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<ExDlg?>(null) }
    var viewing by remember { mutableStateOf<File?>(null) }
    var hasAll by remember { mutableStateOf(w11HasAllFiles()) }

    LaunchedEffect(Unit) {
        while (true) {
            val v = w11HasAllFiles()
            if (v != hasAll) { hasAll = v; refresh++ }
            delay(1500L)
        }
    }

    val binFull = remember(refresh) { w11RecycleDir().list()?.isNotEmpty() == true }
    val side = listOf(
        Triple("هذا الكمبيوتر", "icon_computer", null as File?),
        Triple("التخزين الداخلي", "icon_disk", root as File?),
        Triple("التنزيلات", "icon_downloads", File(root, "Download") as File?),
        Triple("المستندات", "icon_docs", File(root, "Documents") as File?),
        Triple("الصور", "icon_photo", File(root, "Pictures") as File?),
        Triple("الموسيقى", "icon_music", File(root, "Music") as File?),
        Triple("الفيديو", "icon_video", File(root, "Movies") as File?),
        Triple("الكاميرا", "icon_camera", File(root, "DCIM") as File?),
        Triple("سلة المحذوفات", if (binFull) "icon_bin_full" else "icon_bin", w11RecycleDir() as File?)
    )

    fun go(dir: File?) {
        back.add(current); fwd.clear()
        current = dir; selected = null; query = ""; viewing = null
    }
    fun openItem(f: File) { if (f.isDirectory) go(f) else viewing = f }
    fun goBack() {
        if (back.isNotEmpty()) { fwd.add(current); current = back.removeAt(back.lastIndex); selected = null; viewing = null }
    }
    fun goFwd() {
        if (fwd.isNotEmpty()) { back.add(current); current = fwd.removeAt(fwd.lastIndex); selected = null; viewing = null }
    }
    fun goUp() {
        val c = current ?: return
        val p = c.parentFile
        if (p != null && c.absolutePath != root.absolutePath) go(p) else go(null)
    }
    fun pasteInto(dir: File) {
        val src = clip ?: return
        val err = w11Paste(src, dir, clipCut)
        if (err != null) dlg = ExDlg.Msg(err) else { if (clipCut) clip = null; refresh++ }
    }

    val entriesState = produceState(emptyList<File>(), current, refresh, sortMode, query) {
        val c = current
        value = withContext(Dispatchers.IO) {
            if (c == null) {
                emptyList<File>()
            } else {
                val all = runCatching { c.listFiles()?.toList() }.getOrNull() ?: emptyList()
                val cmp: Comparator<File> = when (sortMode) {
                    1 -> compareBy<File>({ !it.isDirectory }, { -it.lastModified() })
                    2 -> compareBy<File>({ !it.isDirectory }, { -it.length() })
                    3 -> compareBy<File>({ !it.isDirectory }, { it.extension.lowercase() }, { it.name.lowercase() })
                    else -> compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })
                }
                all.filter { !it.name.startsWith(".") && (query.isBlank() || it.name.contains(query, ignoreCase = true)) }
                    .sortedWith(cmp)
            }
        }
    }
    val entries = entriesState.value
    val sortNames = listOf("الاسم", "التاريخ", "الحجم", "النوع")
    val sel = selected

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wide = maxWidth > 430.dp
            val veryWide = maxWidth > 560.dp
            val v = viewing
            if (v != null) {
                W11Viewer(v, onBack = { viewing = null }, onProps = { dlg = ExDlg.Props(v) })
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // شريط الأوامر
                    Row(
                        modifier = Modifier.fillMaxWidth().height(36.dp).background(W11.WinBg)
                            .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        W11Cmd("📁＋", "مجلد", enabled = current != null) { dlg = ExDlg.NewItem(true) }
                        W11Cmd("📄＋", "ملف", enabled = current != null) { dlg = ExDlg.NewItem(false) }
                        W11Cmd("✂", enabled = sel != null) { clip = sel; clipCut = true }
                        W11Cmd("⧉", enabled = sel != null) { clip = sel; clipCut = false }
                        W11Cmd("📋", enabled = clip != null && current != null) { current?.let { pasteInto(it) } }
                        W11Cmd("✎", enabled = sel != null) { sel?.let { dlg = ExDlg.Rename(it) } }
                        W11Cmd("🗑", enabled = sel != null) { sel?.let { dlg = ExDlg.Delete(it) } }
                        if (current?.let { it.absolutePath == w11RecycleDir().absolutePath } == true) {
                            W11Cmd("♻", "إفراغ السلة") { dlg = ExDlg.EmptyBin }
                        }
                        W11Cmd("⇅", "ترتيب: ${sortNames[sortMode]}", enabled = current != null) { sortMode = (sortMode + 1) % 4 }
                        W11Cmd(if (grid) "☰" else "▦", if (grid) "تفاصيل" else "أيقونات", enabled = current != null) { grid = !grid }
                        W11Cmd("ⓘ", "خصائص", enabled = sel != null || current != null) {
                            (sel ?: current)?.let { dlg = ExDlg.Props(it) }
                        }
                    }
                    // شريط التنقل والعنوان والبحث
                    Row(
                        modifier = Modifier.fillMaxWidth().height(36.dp).background(W11.WinBody).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        W11Cmd("←", enabled = back.isNotEmpty()) { goBack() }
                        W11Cmd("→", enabled = fwd.isNotEmpty()) { goFwd() }
                        W11Cmd("↑", enabled = current != null) { goUp() }
                        W11Cmd("⟳") { refresh++ }
                        Box(
                            modifier = Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(5.dp))
                                .background(Color(0x14FFFFFF)).border(1.dp, W11.Stroke, RoundedCornerShape(5.dp))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val c = current
                            val label = if (c == null) "هذا الكمبيوتر" else {
                                val rel = c.absolutePath.removePrefix(root.absolutePath)
                                "التخزين الداخلي" + rel.split("/").filter { it.isNotEmpty() }.joinToString("") { " › $it" }
                            }
                            Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier.width(if (wide) 130.dp else 90.dp).height(26.dp).clip(RoundedCornerShape(5.dp))
                                .background(Color(0x14FFFFFF)).border(1.dp, W11.Stroke, RoundedCornerShape(5.dp))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (query.isEmpty()) Text("🔍 بحث", color = W11.Sub, fontSize = 11.sp)
                            BasicTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                                cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (!hasAll) {
                        Row(
                            modifier = Modifier.fillMaxWidth().background(Color(0x33FBBF24)).padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("للوصول لكل الملفات امنح صلاحية إدارة الملفات", color = Color.White, fontSize = 11.sp,
                                modifier = Modifier.weight(1f))
                            W11Btn("منح الصلاحية", primary = true) { w11OpenAllFilesSettings(context) }
                        }
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (wide) {
                            Column(
                                modifier = Modifier.width(128.dp).fillMaxHeight().background(Color(0x0DFFFFFF))
                                    .verticalScroll(rememberScrollState()).padding(4.dp)
                            ) {
                                side.forEach { (label, icon, dir) ->
                                    val active = if (dir == null) current == null else current?.absolutePath == dir.absolutePath
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                                            .background(if (active) W11.Select else Color.Transparent)
                                            .clickable { go(dir) }.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        W11IconCompat(icon, label, Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (current == null) {
                                W11ThisPc(root, side) { go(it) }
                            } else if (entries.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (!hasAll) "لا توجد ملفات ظاهرة. امنح الصلاحية من الأعلى" else "هذا المجلد فارغ",
                                        color = W11.Sub, fontSize = 12.sp, textAlign = TextAlign.Center
                                    )
                                }
                            } else if (grid) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(84.dp),
                                    modifier = Modifier.fillMaxSize().padding(4.dp)
                                ) {
                                    items(entries, key = { it.absolutePath }) { f ->
                                        W11FileTile(
                                            f, selected?.absolutePath == f.absolutePath,
                                            onClick = { if (selected?.absolutePath == f.absolutePath) openItem(f) else selected = f },
                                            onOpen = { openItem(f) },
                                            onMenu = { selected = f; dlg = ExDlg.Actions(f) }
                                        )
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(22.dp).padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Spacer(modifier = Modifier.width(26.dp))
                                        Text("الاسم", color = W11.Sub, fontSize = 10.sp, modifier = Modifier.weight(1f))
                                        if (veryWide) Text("النوع", color = W11.Sub, fontSize = 10.sp, modifier = Modifier.width(90.dp))
                                        if (wide) Text("تاريخ التعديل", color = W11.Sub, fontSize = 10.sp, modifier = Modifier.width(110.dp))
                                        Text("الحجم", color = W11.Sub, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
                                    }
                                    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                                        items(entries, key = { it.absolutePath }) { f ->
                                            W11FileRow(
                                                f, selected?.absolutePath == f.absolutePath, veryWide, wide,
                                                onClick = { if (selected?.absolutePath == f.absolutePath) openItem(f) else selected = f },
                                                onOpen = { openItem(f) },
                                                onMenu = { selected = f; dlg = ExDlg.Actions(f) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // شريط الحالة
                    Row(
                        modifier = Modifier.fillMaxWidth().height(22.dp).background(W11.WinBg).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(if (current == null) "" else "${entries.size} عنصر", color = W11.Sub, fontSize = 10.sp)
                        Text(
                            if (sel != null) "${sel.name}  ${if (sel.isDirectory) "" else fmtSize(sel.length())}" else "",
                            color = W11.Sub, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // النوافذ الحوارية
        when (val d = dlg) {
            is ExDlg.Actions -> {
                val f = d.f
                W11Dialog(
                    title = f.name, onDismiss = { dlg = null },
                    actions = { W11Btn("إغلاق", onClick = { dlg = null }) }
                ) {
                    W11ListItem("فتح") { dlg = null; openItem(f) }
                    W11ListItem("نسخ") { clip = f; clipCut = false; dlg = null }
                    W11ListItem("قص") { clip = f; clipCut = true; dlg = null }
                    W11ListItem("لصق هنا", enabled = f.isDirectory && clip != null) { dlg = null; pasteInto(f) }
                    W11ListItem("إعادة تسمية") { dlg = ExDlg.Rename(f) }
                    if (w11InRecycle(f)) {
                        W11ListItem("استعادة") {
                            val r = w11Restore(f)
                            dlg = if (r == null) null else ExDlg.Msg(r)
                            refresh++
                        }
                    }
                    W11ListItem("حذف") { dlg = ExDlg.Delete(f) }
                    W11ListItem("خصائص") { dlg = ExDlg.Props(f) }
                }
            }
            is ExDlg.Rename -> {
                val f = d.f
                W11NameDialog("إعادة تسمية", f.name, "تم", onOk = { n ->
                    val ok = !n.contains('/') && f.renameTo(File(f.parentFile, n))
                    if (ok) { selected = null; refresh++; dlg = null } else dlg = ExDlg.Msg("تعذر إعادة التسمية")
                }, onDismiss = { dlg = null })
            }
            is ExDlg.NewItem -> {
                W11NameDialog(if (d.folder) "مجلد جديد" else "ملف نصي جديد", if (d.folder) "مجلد جديد" else "ملف جديد.txt", "إنشاء",
                    onOk = { n ->
                        val dir = current
                        val ok = dir != null && !n.contains('/') && runCatching {
                            val t = File(dir, n)
                            if (d.folder) t.mkdirs() else t.createNewFile()
                        }.getOrDefault(false)
                        if (ok) { refresh++; dlg = null } else dlg = ExDlg.Msg("تعذر الإنشاء (الاسم موجود أو لا توجد صلاحية)")
                    }, onDismiss = { dlg = null })
            }
            is ExDlg.Delete -> {
                val f = d.f
                W11Dialog(
                    title = "حذف", onDismiss = { dlg = null },
                    actions = {
                        W11Btn("إلغاء", onClick = { dlg = null })
                        W11Btn("حذف", primary = true) {
                            val ok = w11DeleteToBin(f)
                            if (ok) { selected = null; refresh++; dlg = null } else dlg = ExDlg.Msg("تعذر الحذف")
                        }
                    }
                ) {
                    Text(
                        if (w11InRecycle(f)) "هل تريد حذف \"${w11DisplayName(f)}\" نهائياً؟" else "سيتم نقل \"${f.name}\" إلى سلة المحذوفات.",
                        color = Color.White, fontSize = 12.sp
                    )
                }
            }
            is ExDlg.EmptyBin -> W11Dialog(
                title = "إفراغ سلة المحذوفات", onDismiss = { dlg = null },
                actions = {
                    W11Btn("إلغاء", onClick = { dlg = null })
                    W11Btn("إفراغ", primary = true) {
                        w11RecycleDir().listFiles()?.forEach { runCatching { it.deleteRecursively() } }
                        refresh++; dlg = null
                    }
                }
            ) { Text("سيتم حذف كل العناصر نهائياً.", color = Color.White, fontSize = 12.sp) }
            is ExDlg.Props -> W11PropsDialog(d.f) { dlg = null }
            is ExDlg.Msg -> W11Dialog(
                title = "تنبيه", onDismiss = { dlg = null },
                actions = { W11Btn("موافق", primary = true, onClick = { dlg = null }) }
            ) { Text(d.text, color = Color.White, fontSize = 12.sp) }
            else -> {}
        }
    }
}

