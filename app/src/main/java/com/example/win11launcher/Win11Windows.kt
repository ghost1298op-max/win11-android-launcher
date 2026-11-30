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

// ═════════════ ألوان وبيانات مشتركة ═════════════
internal object W11 {
    val Bar = Color(0xF01C1C1C)
    val Panel = Color(0xF2252525)
    val WinBg = Color(0xFF202020)
    val WinBody = Color(0xFF272727)
    val Card = Color(0x14FFFFFF)
    val Stroke = Color(0x1FFFFFFF)
    var Accent by mutableStateOf(Color(0xFF60CDFF))
    var AccentFill by mutableStateOf(Color(0xFF0078D4))
    val Sub = Color(0xFFB8B8B8)
    val Select: Color get() = AccentFill.copy(alpha = 0.25f)
}

internal val W11_ACCENTS = listOf(
    Color(0xFF60CDFF) to Color(0xFF0078D4),
    Color(0xFFC4A1FF) to Color(0xFF7A4DD8),
    Color(0xFF6CCB5F) to Color(0xFF107C10),
    Color(0xFFFF99A8) to Color(0xFFD13438),
    Color(0xFFFFB86C) to Color(0xFFCA5010)
)

internal fun w11SetAccent(i: Int) {
    val p = W11_ACCENTS[i.coerceIn(0, W11_ACCENTS.size - 1)]
    W11.Accent = p.first
    W11.AccentFill = p.second
}

internal val W11_WALLS = listOf(
    "wall_win11" to "ويندوز 11",
    "wall_win11_dark" to "ويندوز 11 داكن",
    "wall_win10" to "ويندوز 10",
    "wall_ascent" to "الجبل",
    "wall_autumn" to "الخريف",
    "wall_azul" to "الأزرق"
)

internal data class W11Status(
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val airplane: Boolean = false,
    val bluetooth: Boolean = false,
    val location: Boolean = false,
    val powerSave: Boolean = false
)

internal class W11Env(
    val wallpaper: String, val onWallpaper: (String) -> Unit,
    val fit: Int, val onFit: (Int) -> Unit,
    val taskbarCenter: Boolean, val onTaskbarCenter: (Boolean) -> Unit,
    val volume: Float, val onVolume: (Float) -> Unit,
    val brightness: Float, val onBrightness: (Float) -> Unit,
    val battery: Int, val charging: Boolean,
    val status: W11Status,
    val apps: List<InstalledAppItem>,
    val onLaunch: (String) -> Unit,
    val onSystem: (String) -> Unit,
    val onPanel: (String) -> Unit,
    val page: String, val onPage: (String) -> Unit,
    val userName: String, val onUserName: (String) -> Unit,
    val accent: Int, val onAccent: (Int) -> Unit,
    val h24: Boolean, val onH24: (Boolean) -> Unit,
    val notifAccess: Boolean, val onGrantNotif: () -> Unit,
    val hasFiles: Boolean, val onGrantFiles: () -> Unit
)

// ═════════════ دوال مساعدة للنظام ═════════════
internal fun w11ReadStatus(context: Context): W11Status {
    var wifi = false
    var cell = false
    runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        cell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }
    val air = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    }.getOrDefault(false)
    val bt = runCatching {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true
    }.getOrDefault(false)
    val loc = runCatching {
        (context.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
    }.getOrDefault(false)
    val ps = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
    }.getOrDefault(false)
    return W11Status(wifi, cell, air, bt, loc, ps)
}

internal fun w11OpenSystem(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal fun w11OpenPanel(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action)) }
        .onFailure { w11OpenSystem(context, Settings.ACTION_WIFI_SETTINGS) }
}

internal fun w11Launch(context: Context, pkg: String) {
    runCatching {
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}

@Suppress("DEPRECATION")
internal fun w11LoadApps(context: Context): List<InstalledAppItem> = runCatching {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
    val list: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        pm.queryIntentActivities(intent, 0)
    }
    list.mapNotNull { ri ->
        val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == context.packageName) return@mapNotNull null
        InstalledAppItem(
            label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg),
            packageName = pkg,
            icon = runCatching { ri.loadIcon(pm) }.getOrNull()
        )
    }.sortedBy { it.label.lowercase() }.take(120)
}.getOrDefault(emptyList())

internal fun w11HasAllFiles(): Boolean =
    Build.VERSION.SDK_INT < 30 || runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

internal fun w11OpenAllFilesSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + context.packageName)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        w11OpenSystem(context, Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    }
}

private fun w11OpenExternal(context: Context, f: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

// ═════════════ عناصر واجهة صغيرة ═════════════
@Composable
internal fun W11DrawableImage(d: Drawable?, size: Dp) {
    val bmp = remember(d) { runCatching { d?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull() }
    if (bmp != null) {
        Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Spacer(modifier = Modifier.size(size))
    }
}

@Composable
internal fun W11Btn(text: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (primary) W11.AccentFill else Color(0x1FFFFFFF))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) Color.White else Color(0x66FFFFFF), fontSize = 12.sp)
    }
}

@Composable
internal fun W11Cmd(glyph: String, label: String = "", enabled: Boolean = true, onClick: () -> Unit) {
    val c = if (enabled) Color.White else Color(0x55FFFFFF)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(glyph, color = c, fontSize = 13.sp)
        if (label.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, color = c, fontSize = 11.sp)
        }
    }
}

@Composable
private fun W11Bar(fraction: Float, color: Color = W11.Accent) {
    Box(
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                .clip(RoundedCornerShape(3.dp)).background(color)
        )
    }
}

@Composable
internal fun W11Dialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(0.92f)
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF2B2B2B),
            border = BorderStroke(1.dp, W11.Stroke)
        ) {
            Column(
                modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                content()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    content = actions
                )
            }
        }
    }
}

@Composable
internal fun W11ListItem(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(5.dp))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text, color = if (enabled) Color.White else Color(0x55FFFFFF), fontSize = 12.sp)
    }
}

// ═════════════ إطار النافذة (شريط عنوان بستايل ويندوز 11) ═════════════
@Composable
internal fun W11Window(
    window: DesktopWindow,
    widthDp: Dp,
    heightDp: Dp,
    focused: Boolean,
    onFocus: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onToggleMax: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    env: W11Env,
    onSnap: (Int) -> Unit
) {
    var showSnap by remember { mutableStateOf(false) }
    val moveS by rememberUpdatedState(onMove)
    val resizeS by rememberUpdatedState(onResize)
    val focusS by rememberUpdatedState(onFocus)
    val maxS by rememberUpdatedState(onToggleMax)
    val focusedS by rememberUpdatedState(focused)
    val max = window.isMaximized
    val shape = if (max) RoundedCornerShape(0.dp) else RoundedCornerShape(8.dp)
    val frame = if (max) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .offset { IntOffset(window.offsetX.roundToInt(), window.offsetY.roundToInt()) }
            .size(widthDp, heightDp)
            .shadow(14.dp, shape)
    }

    Surface(
        modifier = frame.zIndex(window.zIndex).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!focusedS) focusS()
            }
        },
        shape = shape,
        color = W11.WinBg,
        border = if (max) null else BorderStroke(1.dp, if (focused) Color(0x40FFFFFF) else W11.Stroke)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .background(if (focused) Color(0xFF2B2B2B) else W11.WinBg)
                        .pointerInput(max) {
                            detectDragGestures(onDragStart = { focusS() }) { ch, d ->
                                ch.consume()
                                moveS(d.x, d.y)
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { maxS() }) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Win11AssetIcon(name = window.iconName, fallbackText = window.title, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        window.title, color = Color.White, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    W11CaptionBtn("—", onMinimize)
                    W11CaptionBtn(if (max) "❐" else "☐", onToggleMax, onLong = { showSnap = true })
                    W11CaptionBtn("✕", onClose, close = true)
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(W11.WinBody)) {
                    when (window.kind) {
                        WindowKind.THIS_PC -> W11Explorer()
                        WindowKind.SETTINGS -> W11SettingsApp(env)
                        WindowKind.BROWSER -> W11Browser(window.url)
                        WindowKind.NOTEPAD -> when (window.id) {
                            "win_paint" -> W11Paint()
                            "win_calc" -> W11Calc()
                            "win_cmd" -> W11Terminal()
                            else -> W11Notepad()
                        }
                    }
                }
            }
            if (!max) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(20.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { ch, d ->
                                ch.consume()
                                resizeS(d.x, d.y)
                            }
                        },
                    contentAlignment = Alignment.BottomEnd
                ) {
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

private class SnapOpt(val code: Int, val wf: Float, val hf: Float, val al: Alignment)

@Composable
private fun W11SnapPopup(onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val opts = listOf(
        SnapOpt(0, 0.5f, 1f, Alignment.CenterStart), SnapOpt(1, 0.5f, 1f, Alignment.CenterEnd),
        SnapOpt(2, 1f, 0.5f, Alignment.TopCenter), SnapOpt(3, 1f, 0.5f, Alignment.BottomCenter),
        SnapOpt(4, 0.5f, 0.5f, Alignment.TopStart), SnapOpt(5, 0.5f, 0.5f, Alignment.TopEnd),
        SnapOpt(6, 0.5f, 0.5f, Alignment.BottomStart), SnapOpt(7, 0.5f, 0.5f, Alignment.BottomEnd)
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xF22C2C2C),
        border = BorderStroke(1.dp, W11.Stroke)
    ) {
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
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .background(if (close) Color(0x33E81123) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = Color.White, fontSize = 11.sp)
    }
}

// ═════════════ المتصفح ═════════════
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun W11Browser(startUrl: String) {
    var address by remember { mutableStateOf(startUrl) }
    var web by remember { mutableStateOf<WebView?>(null) }

    fun go() {
        val t = address.trim()
        val u = when {
            t.startsWith("http") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web?.loadUrl(u)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(38.dp).background(W11.WinBg).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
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
                    value = address,
                    onValueChange = { address = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            W11Cmd("↵") { go() }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url != null) address = url
                        }
                    }
                    loadUrl(startUrl)
                }
            },
            update = { web = it }
        )
    }
}

// ═════════════ مدير الملفات ═════════════
private sealed class ExDlg {
    class Actions(val f: File) : ExDlg()
    class Rename(val f: File) : ExDlg()
    class NewItem(val folder: Boolean) : ExDlg()
    class Delete(val f: File) : ExDlg()
    class Props(val f: File) : ExDlg()
    class Msg(val text: String) : ExDlg()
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
        Win11AssetIcon(name = iconOf(f), fallbackText = f.name, modifier = Modifier.size(size))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11FileRow(
    f: File, selected: Boolean, showType: Boolean, showDate: Boolean,
    onClick: () -> Unit, onOpen: () -> Unit, onMenu: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(4.dp))
            .background(if (selected) W11.Select else Color.Transparent)
            .combinedClickable(onClick = onClick, onDoubleClick = onOpen, onLongClick = onMenu)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        W11FileIcon(f, 18.dp, false)
        Spacer(modifier = Modifier.width(8.dp))
        Text(f.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        if (showType) Text(typeLabel(f), color = W11.Sub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(90.dp))
        if (showDate) Text(fmtDate(f.lastModified()), color = W11.Sub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(110.dp))
        Text(if (f.isDirectory) "" else fmtSize(f.length()), color = W11.Sub, fontSize = 11.sp,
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
        Text(f.name, color = Color.White, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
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
                    Win11AssetIcon(icon, label, Modifier.size(34.dp))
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
            Win11AssetIcon("icon_disk", "C", Modifier.size(44.dp))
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
private fun W11Explorer() {
    val context = LocalContext.current
    val root = remember { runCatching { Environment.getExternalStorageDirectory() }.getOrNull() ?: File("/") }
    var current by remember { mutableStateOf<File?>(null) }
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

    val side = listOf(
        Triple("هذا الكمبيوتر", "icon_computer", null as File?),
        Triple("التخزين الداخلي", "icon_disk", root as File?),
        Triple("التنزيلات", "icon_downloads", File(root, "Download") as File?),
        Triple("المستندات", "icon_docs", File(root, "Documents") as File?),
        Triple("الصور", "icon_photo", File(root, "Pictures") as File?),
        Triple("الموسيقى", "icon_music", File(root, "Music") as File?),
        Triple("الفيديو", "icon_video", File(root, "Movies") as File?),
        Triple("الكاميرا", "icon_camera", File(root, "DCIM") as File?)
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

    val entries = remember(current, refresh, sortMode, query) {
        val c = current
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
                                        Win11AssetIcon(icon, label, Modifier.size(16.dp))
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
                            val ok = runCatching { f.deleteRecursively() }.getOrDefault(false)
                            if (ok) { selected = null; refresh++; dlg = null } else dlg = ExDlg.Msg("تعذر الحذف")
                        }
                    }
                ) {
                    Text("هل تريد حذف \"${f.name}\" نهائياً؟", color = Color.White, fontSize = 12.sp)
                }
            }
            is ExDlg.Props -> W11PropsDialog(d.f) { dlg = null }
            is ExDlg.Msg -> W11Dialog(
                title = "تنبيه", onDismiss = { dlg = null },
                actions = { W11Btn("موافق", primary = true, onClick = { dlg = null }) }
            ) { Text(d.text, color = Color.White, fontSize = 12.sp) }
            else -> {}
        }
    }
}

// ═════════════ تطبيق الإعدادات (بتصنيفات ويندوز 11) ═════════════
@Composable
private fun W11Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(W11.Card)
            .border(1.dp, W11.Stroke, RoundedCornerShape(8.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
private fun W11SliderRow(glyph: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(glyph, fontSize = 15.sp)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = W11.Accent, activeTrackColor = W11.Accent, inactiveTrackColor = Color(0x33FFFFFF)
            ),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun W11StatusRow(label: String, on: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (on) Color(0xFF6CCB5F) else Color(0xFF777777)))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (on) "يعمل" else "متوقف", color = W11.Sub, fontSize = 11.sp)
        }
    }
}

@Composable
private fun W11Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(5.dp))
            .background(if (selected) W11.AccentFill else Color(0x1FFFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(text, color = Color.White, fontSize = 11.sp) }
}

@Composable
private fun W11Title(text: String) {
    Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun W11H(text: String) {
    Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun W11Kv(k: String, v: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(k, color = W11.Sub, fontSize = 11.sp, modifier = Modifier.width(110.dp))
        Text(v, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun W11SettingsApp(env: W11Env) {
    val pages = listOf(
        "system" to "⚙  النظام",
        "devices" to "🔷  البلوتوث والأجهزة",
        "network" to "📶  الشبكة والإنترنت",
        "personal" to "🎨  التخصيص",
        "apps" to "▦  التطبيقات",
        "accounts" to "👤  الحسابات",
        "time" to "🕒  الوقت واللغة",
        "privacy" to "🔒  الخصوصية والأمان",
        "about" to "ⓘ  حول"
    )
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(150.dp).fillMaxHeight().background(Color(0x0DFFFFFF))
                .verticalScroll(rememberScrollState()).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(W11.AccentFill),
                    contentAlignment = Alignment.Center
                ) { Text(env.userName.take(1), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                Spacer(modifier = Modifier.width(8.dp))
                Text(env.userName, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            pages.forEach { (key, label) ->
                val on = env.page == key
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                        .background(if (on) Color(0x1FFFFFFF) else Color.Transparent)
                        .clickable { env.onPage(key) }.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (on) W11.Accent else Color.Transparent)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (env.page) {
                "devices" -> W11DevicesPage(env)
                "network" -> W11NetworkPage(env)
                "personal" -> W11PersonalPage(env)
                "apps" -> W11AppsPage(env)
                "accounts" -> W11AccountsPage(env)
                "time" -> W11TimePage(env)
                "privacy" -> W11PrivacyPage(env)
                "about" -> W11AboutPage()
                else -> W11SystemPage(env)
            }
        }
    }
}

@Composable
private fun W11SystemPage(env: W11Env) {
    val (total, free) = remember {
        runCatching { val s = StatFs(Environment.getDataDirectory().path); s.totalBytes to s.availableBytes }
            .getOrDefault(0L to 0L)
    }
    W11Title("النظام")
    W11Card {
        W11H("الشاشة")
        W11SliderRow("☀", env.brightness, 0.05f..1f, env.onBrightness)
    }
    W11Card {
        W11H("الصوت")
        W11SliderRow("🔊", env.volume, 0f..1f, env.onVolume)
    }
    W11Card {
        W11H("البطارية")
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("${env.battery}%", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (env.charging) "قيد الشحن ⚡" else "غير موصول بالشاحن", color = W11.Sub, fontSize = 11.sp)
        }
        W11Bar(env.battery / 100f, if (env.battery <= 20 && !env.charging) Color(0xFFEF4444) else Color(0xFF6CCB5F))
        W11StatusRow("وضع توفير الطاقة", env.status.powerSave)
    }
    W11Card {
        W11H("التخزين")
        W11Bar(if (total > 0) (total - free).toFloat() / total else 0f)
        Text("${fmtSize(free)} متاح من ${fmtSize(total)}", color = W11.Sub, fontSize = 11.sp)
    }
}

@Composable
private fun W11DevicesPage(env: W11Env) {
    W11Title("البلوتوث والأجهزة")
    W11Card {
        W11StatusRow("البلوتوث", env.status.bluetooth)
        W11Btn("فتح إعدادات البلوتوث") { env.onSystem(Settings.ACTION_BLUETOOTH_SETTINGS) }
    }
    W11Card {
        W11H("الصوت")
        W11SliderRow("🔊", env.volume, 0f..1f, env.onVolume)
        W11Btn("لوحة الصوت") { env.onPanel(Settings.Panel.ACTION_VOLUME) }
    }
}

@Composable
private fun W11NetworkPage(env: W11Env) {
    W11Title("الشبكة والإنترنت")
    W11Card {
        W11StatusRow("الواي فاي", env.status.wifi)
        W11StatusRow("بيانات الجوال", env.status.cellular)
        W11StatusRow("وضع الطيران", env.status.airplane)
        W11Btn("إدارة الواي فاي والطيران", primary = true) { env.onPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
    }
    W11Card {
        W11StatusRow("الموقع", env.status.location)
        W11Btn("فتح إعدادات الموقع") { env.onSystem(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
    }
    Text(
        "ملاحظة: الحالات حقيقية. التشغيل والإيقاف المباشر يحتاج Shizuku وسيُضاف لاحقاً.",
        color = W11.Sub, fontSize = 10.sp
    )
}

@Composable
private fun W11PersonalPage(env: W11Env) {
    W11Title("التخصيص")
    W11Card {
        W11H("الخلفية")
        W11_WALLS.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (key, title) ->
                    val on = env.wallpaper == key
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .background(if (on) W11.Select else Color(0x14FFFFFF))
                            .border(if (on) 2.dp else 1.dp, if (on) W11.Accent else W11.Stroke, RoundedCornerShape(6.dp))
                            .clickable { env.onWallpaper(key) }.padding(3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Win11AssetIcon(key, title, Modifier.fillMaxWidth().height(54.dp), ContentScale.Crop)
                        Text(title, color = Color.White, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
        Text("ملاءمة الخلفية", color = Color.White, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W11Chip("تمديد", env.fit == 2) { env.onFit(2) }
            W11Chip("ملء", env.fit == 0) { env.onFit(0) }
            W11Chip("ملاءمة", env.fit == 1) { env.onFit(1) }
        }
    }
    W11Card {
        W11H("لون التمييز")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            W11_ACCENTS.forEachIndexed { i, pair ->
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(pair.first)
                        .border(if (env.accent == i) 3.dp else 1.dp, if (env.accent == i) Color.White else W11.Stroke, CircleShape)
                        .clickable { env.onAccent(i) }
                )
            }
        }
    }
    W11Card {
        W11H("شريط المهام")
        Text("محاذاة الأيقونات", color = W11.Sub, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W11Chip("الوسط", env.taskbarCenter) { env.onTaskbarCenter(true) }
            W11Chip("اليسار", !env.taskbarCenter) { env.onTaskbarCenter(false) }
        }
    }
}

@Composable
private fun W11AppsPage(env: W11Env) {
    W11Title("التطبيقات (${env.apps.size})")
    W11Card {
        env.apps.forEach { a ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                    .clickable { env.onLaunch(a.packageName) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                W11DrawableImage(a.icon, 24.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text(a.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                Text("فتح", color = W11.Accent, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun W11AccountsPage(env: W11Env) {
    var name by remember(env.userName) { mutableStateOf(env.userName) }
    W11Title("الحسابات")
    W11Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).background(W11.AccentFill),
                contentAlignment = Alignment.Center
            ) { Text(env.userName.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(env.userName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("حساب محلي", color = W11.Sub, fontSize = 11.sp)
            }
        }
        Text("اسم المستخدم", color = W11.Sub, fontSize = 11.sp)
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(Color(0x1AFFFFFF))
                .border(1.dp, W11.Stroke, RoundedCornerShape(5.dp)).padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            BasicTextField(
                value = name, onValueChange = { name = it.take(24) }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()
            )
        }
        W11Btn("حفظ", primary = true, enabled = name.isNotBlank() && name.trim() != env.userName) { env.onUserName(name.trim()) }
    }
}

@Composable
private fun W11TimePage(env: W11Env) {
    W11Title("الوقت واللغة")
    W11Card {
        W11H("تنسيق الوقت")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W11Chip("12 ساعة", !env.h24) { env.onH24(false) }
            W11Chip("24 ساعة", env.h24) { env.onH24(true) }
        }
    }
    W11Card {
        W11Kv("المنطقة الزمنية", TimeZone.getDefault().id)
        W11Kv("اللغة", Locale.getDefault().displayName)
        W11Btn("إعدادات التاريخ والوقت") { env.onSystem(Settings.ACTION_DATE_SETTINGS) }
        W11Btn("إعدادات اللغة") { env.onSystem(Settings.ACTION_LOCALE_SETTINGS) }
    }
}

@Composable
private fun W11PrivacyPage(env: W11Env) {
    W11Title("الخصوصية والأمان")
    W11Card {
        W11StatusRow("إدارة كل الملفات (مدير الملفات والرسام)", env.hasFiles)
        if (!env.hasFiles) W11Btn("منح الصلاحية", primary = true) { env.onGrantFiles() }
    }
    W11Card {
        W11StatusRow("قراءة الإشعارات (مركز الإشعارات)", env.notifAccess)
        if (!env.notifAccess) W11Btn("منح الصلاحية", primary = true) { env.onGrantNotif() }
        Text(
            "بأندرويد 13: إذا كان الخيار رمادياً، افتح معلومات التطبيق ثم القائمة ⋮ ثم 'السماح بالإعدادات المقيّدة'، وأعد المحاولة.",
            color = W11.Sub, fontSize = 10.sp
        )
    }
}

@Composable
private fun W11AboutPage() {
    val context = LocalContext.current
    val mem = remember {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.totalMem to mi.availMem
        }.getOrDefault(0L to 0L)
    }
    W11Title("حول")
    W11Card {
        W11Kv("الجهاز", "${Build.MANUFACTURER} ${Build.MODEL}")
        W11Kv("إصدار أندرويد", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        W11Kv("الذاكرة العشوائية", "${fmtSize(mem.second)} متاح من ${fmtSize(mem.first)}")
        W11Kv("اللانشر", "Win11 Launcher 2.0")
    }
}
