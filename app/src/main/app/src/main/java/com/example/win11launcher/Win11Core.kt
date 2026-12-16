package com.example.win11launcher

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.util.Locale

// ═════════════ ألوان ═════════════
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

// ═════════════ إعدادات محفوظة (كل قيمة تُحدّث الواجهة تلقائياً) ═════════════
class SInt(private val sp: SharedPreferences, private val key: String, def: Int) {
    private var s by mutableIntStateOf(sp.getInt(key, def))
    var v: Int
        get() = s
        set(x) { s = x; sp.edit().putInt(key, x).apply() }
}

class SBool(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private var s by mutableStateOf(sp.getBoolean(key, def))
    var v: Boolean
        get() = s
        set(x) { s = x; sp.edit().putBoolean(key, x).apply() }
}

class SFloat(private val sp: SharedPreferences, private val key: String, def: Float) {
    private var s by mutableFloatStateOf(sp.getFloat(key, def))
    var v: Float
        get() = s
        set(x) { s = x; sp.edit().putFloat(key, x).apply() }
}

class SStr(private val sp: SharedPreferences, private val key: String, def: String) {
    private var s by mutableStateOf(sp.getString(key, def) ?: def)
    var v: String
        get() = s
        set(x) { s = x; sp.edit().putString(key, x).apply() }
}

class SList(private val sp: SharedPreferences, private val key: String, def: String = "") {
    val items = mutableStateListOf<String>().apply {
        addAll((sp.getString(key, def) ?: def).split("\u0001").filter { it.isNotEmpty() })
    }
    private fun save() { sp.edit().putString(key, items.joinToString("\u0001")).apply() }
    fun has(k: String) = items.contains(k)
    fun add(k: String) { if (!items.contains(k)) { items.add(k); save() } }
    fun remove(k: String) { if (items.remove(k)) save() }
    fun toggle(k: String) { if (has(k)) remove(k) else add(k) }
    fun front(k: String, max: Int) {
        items.remove(k); items.add(0, k)
        while (items.size > max) items.removeAt(items.lastIndex)
        save()
    }
}

class SNames(private val sp: SharedPreferences) {
    val map = mutableStateMapOf<String, String>().apply {
        (sp.getString("names", "") ?: "").split("\u0001").forEach { e ->
            val i = e.indexOf('\u0002')
            if (i > 0) put(e.substring(0, i), e.substring(i + 1))
        }
    }
    fun get(key: String, def: String): String = map[key] ?: def
    fun set(key: String, v: String) {
        if (v.isBlank()) map.remove(key) else map[key] = v.trim()
        sp.edit().putString("names", map.entries.joinToString("\u0001") { it.key + "\u0002" + it.value }).apply()
    }
}

class W11Prefs(val sp: SharedPreferences) {
    val wallpaper = SStr(sp, "wallpaper", "wall_win11")
    val fit = SInt(sp, "wall_fit", 2)
    val tbCenter = SBool(sp, "tb_center", true)
    val tbSize = SInt(sp, "tb_size", 1)
    val showSearch = SBool(sp, "show_search", true)
    val showTaskView = SBool(sp, "show_taskview", true)
    val showWidgets = SBool(sp, "show_widgets", true)
    val userName = SStr(sp, "user_name", "المستخدم")
    val accent = SInt(sp, "accent", 0)
    val h24 = SBool(sp, "h24", false)
    val startCols = SInt(sp, "start_cols", 6)
    val showRecent = SBool(sp, "show_recent", true)
    val deskIcons = SBool(sp, "desk_icons", true)
    val deskIconSize = SInt(sp, "desk_icon_size", 1)
    val uiScale = SFloat(sp, "ui_scale", 1f)
    val textScale = SFloat(sp, "text_scale", 1f)
    val animations = SBool(sp, "anim", true)
    val openMax = SBool(sp, "open_max", true)
    val keepOn = SBool(sp, "keep_on", true)
    val notifBadge = SBool(sp, "notif_badge", true)
    val appWindows = SBool(sp, "app_windows", true)
    val safeMode = SBool(sp, "safe_mode", false)
    val tbPins = SList(sp, "tb_pins2", "b:win_pc\u0001b:win_browser\u0001b:win_yt\u0001b:win_notes\u0001b:win_settings")
    val deskPins = SList(sp, "desk_pins2", "b:win_pc\u0001b:win_browser\u0001b:win_yt\u0001b:win_bin")
    val startPins = SList(sp, "start_pins2")
    val recent = SList(sp, "recent2")
    val names = SNames(sp)
}

// ═════════════ التطبيقات المدمجة ═════════════
internal class W11Builtin(val key: String, val title: String, val icon: String, val kind: WindowKind, val url: String = "")

internal val W11_BUILTIN = listOf(
    W11Builtin("b:win_pc", "مستكشف الملفات", "icon_computer", WindowKind.THIS_PC),
    W11Builtin("b:win_browser", "متصفح الويب", "icon_chrome", WindowKind.BROWSER, "https://www.google.com"),
    W11Builtin("b:win_yt", "يوتيوب", "icon_youtube", WindowKind.BROWSER, "https://www.youtube.com"),
    W11Builtin("b:win_notes", "المفكرة", "icon_notepad", WindowKind.NOTEPAD),
    W11Builtin("b:win_paint", "الرسام", "icon_paint", WindowKind.NOTEPAD),
    W11Builtin("b:win_calc", "الآلة الحاسبة", "icon_calc", WindowKind.NOTEPAD),
    W11Builtin("b:win_cmd", "موجه الأوامر", "icon_cmd", WindowKind.NOTEPAD),
    W11Builtin("b:win_tasks", "إدارة المهام", "icon_info", WindowKind.NOTEPAD),
    W11Builtin("b:win_calendar", "التقويم", "icon_calendar", WindowKind.NOTEPAD),
    W11Builtin("b:win_photos", "الصور", "icon_photo", WindowKind.NOTEPAD),
    W11Builtin("b:win_player", "مشغّل الوسائط", "icon_player", WindowKind.NOTEPAD),
    W11Builtin("b:win_games", "الألعاب", "icon_games", WindowKind.NOTEPAD),
    W11Builtin("b:win_bin", "سلة المحذوفات", "icon_bin", WindowKind.THIS_PC, "recycle"),
    W11Builtin("b:win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
)

// ═════════════ حالة النوافذ ═════════════
@Stable
class W11Win(
    val id: String,
    title: String,
    val iconName: String,
    val kind: WindowKind,
    val url: String,
    off: Offset,
    sz: Size,
    zi: Float
) {
    var title by mutableStateOf(title)
    var offset by mutableStateOf(off)
    var size by mutableStateOf(sz)
    var maximized by mutableStateOf(false)
    var minimized by mutableStateOf(false)
    var z by mutableFloatStateOf(zi)
    var desk by mutableIntStateOf(0)
}

internal data class W11Status(
    val wifi: Boolean = false,
    val cellular: Boolean = false,
    val airplane: Boolean = false,
    val bluetooth: Boolean = false,
    val location: Boolean = false,
    val powerSave: Boolean = false
)

@Stable
class W11Env(val p: W11Prefs) {
    val wins = mutableStateListOf<W11Win>()
    var battery by mutableIntStateOf(100)
    var charging by mutableStateOf(false)
    internal var status by mutableStateOf(W11Status())
    var volume by mutableFloatStateOf(0.5f)
    var brightness by mutableFloatStateOf(0.8f)
    var notifAccess by mutableStateOf(false)
    var hasFiles by mutableStateOf(true)
    var apps by mutableStateOf<List<InstalledAppItem>>(emptyList())
    var page by mutableStateOf("home")
    var time by mutableStateOf("")
    var date by mutableStateOf("")
    var onVolume: (Float) -> Unit = {}
    var onBrightness: (Float) -> Unit = {}
    var onSystem: (String) -> Unit = {}
    var onPanel: (String) -> Unit = {}
    var onLaunch: (String) -> Unit = {}
    var onRename: (String, String) -> Unit = { _, _ -> }
    var openBuiltin: (String) -> Unit = {}
    var closeWin: (W11Win) -> Unit = {}
    var focusWin: (W11Win) -> Unit = {}
    var onExit: () -> Unit = {}
}

// ═════════════ دوال النظام ═════════════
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

internal fun w11Launch(context: Context, pkg: String, bounds: android.graphics.Rect? = null) {
    runCatching {
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (bounds != null && Build.VERSION.SDK_INT >= 24) {
            // نافذة عائمة: تعمل فقط إذا كان الجهاز يدعم النوافذ الحرة (Freeform)، وإلا يُفتح التطبيق عادياً
            val o = android.app.ActivityOptions.makeBasic().setLaunchBounds(bounds)
            context.startActivity(i, o.toBundle())
        } else {
            context.startActivity(i)
        }
    }
}

internal fun w11OpenAppInfo(context: Context, pkg: String) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

internal fun w11Uninstall(context: Context, pkg: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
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
    }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }.take(400)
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

internal fun w11OpenExternal(context: Context, f: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

internal fun w11FmtSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
}

// ═════════════ كاش الصور (حدود آمنة للذاكرة) ═════════════
internal object W11Img {
    // الكاش محدود بالحجم (بالبايت) وليس بعدد الصور
    private val cache = object : LruCache<String, ImageBitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val apps = LruCache<String, ImageBitmap>(300)

    fun get(context: Context, name: String, maxSide: Int): ImageBitmap? {
        val wall = name.startsWith("wall_")
        val limit = if (wall) maxSide.coerceIn(480, 2048) else maxSide.coerceIn(32, 384)
        val key = "$name@$limit"
        cache.get(key)?.let { return it }
        val res = context.resources
        val id = res.getIdentifier(name, "drawable", context.packageName)
        if (id == 0) return null
        val bmp = runCatching { decode(res, id, limit) }.getOrNull()
        if (bmp != null) cache.put(key, bmp)
        return bmp
    }

    // inScaled=false: بدون تكبير حسب كثافة الشاشة (هذا كان يسبب استهلاك رام ضخم وانهيار)
    private fun decode(res: Resources, id: Int, limit: Int): ImageBitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true; inScaled = false }
        BitmapFactory.decodeResource(res, id, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= limit) s *= 2
        val o2 = BitmapFactory.Options().apply {
            inSampleSize = s
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeResource(res, id, o2)?.asImageBitmap()
    }

    fun app(key: String, d: Drawable?): ImageBitmap? {
        if (d == null) return null
        apps.get(key)?.let { return it }
        val b = runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull()
        if (b != null) apps.put(key, b)
        return b
    }
}

@Composable
internal fun W11YouTubeIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bh = h * 0.72f
        val top = (h - bh) / 2f
        drawRoundRect(Color(0xFFFF0000), Offset(0f, top), Size(w, bh), CornerRadius(bh * 0.3f, bh * 0.3f))
        val tri = Path().apply {
            moveTo(w * 0.40f, top + bh * 0.26f)
            lineTo(w * 0.40f, top + bh * 0.74f)
            lineTo(w * 0.67f, h / 2f)
            close()
        }
        drawPath(tri, Color.White)
    }
}

/** بديل Win11AssetIcon: نفس الشكل لكن بكاش وجودة أفضل */
@Composable
internal fun W11IconCompat(
    name: String,
    fallbackText: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
) {
    val ctx = LocalContext.current
    val side = if (name.startsWith("wall_")) 360 else 192
    val bmp = remember(name) { if (name == "icon_youtube") null else W11Img.get(ctx, name, side) }
    when {
        name == "icon_youtube" -> W11YouTubeIcon(modifier)
        bmp != null -> Image(
            bitmap = bmp, contentDescription = fallbackText, modifier = modifier,
            contentScale = contentScale, filterQuality = FilterQuality.Medium
        )
        else -> Box(
            modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF374151)),
            contentAlignment = Alignment.Center
        ) { Text(fallbackText.take(1), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
internal fun W11DrawableImage(d: Drawable?, size: Dp, key: String? = null) {
    val bmp = remember(key ?: d) { W11Img.app(key ?: (d?.hashCode()?.toString() ?: "null"), d) }
    if (bmp != null) {
        Image(
            bitmap = bmp, contentDescription = null, modifier = Modifier.size(size),
            filterQuality = FilterQuality.Medium
        )
    } else {
        Spacer(modifier = Modifier.size(size))
    }
}

// ═════════════ عناصر واجهة مشتركة ═════════════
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
            Text(label, color = c, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun W11Bar(fraction: Float, color: Color = W11.Accent) {
    Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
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
            modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(0.92f)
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
        Text(text, color = if (enabled) Color.White else Color(0x55FFFFFF), fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun W11Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(5.dp))
            .background(if (selected) W11.AccentFill else Color(0x1FFFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(text, color = Color.White, fontSize = 11.sp) }
}

@Composable
internal fun W11Switch(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        modifier = Modifier.width(40.dp).height(20.dp).clip(RoundedCornerShape(10.dp))
            .background(if (on) W11.AccentFill else Color(0x33FFFFFF))
            .border(1.dp, if (on) Color.Transparent else Color(0x66FFFFFF), RoundedCornerShape(10.dp))
            .clickable { onChange(!on) },
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 3.dp).size(if (on) 14.dp else 12.dp).clip(CircleShape)
                .background(if (on) Color.White else Color(0xFFCCCCCC))
        )
    }
}

@Composable
internal fun W11Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(W11.Card)
            .border(1.dp, W11.Stroke, RoundedCornerShape(8.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun W11SliderRow(glyph: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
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
internal fun W11StatusRow(label: String, on: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (on) Color(0xFF6CCB5F) else Color(0xFF777777)))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (on) "يعمل" else "متوقف", color = W11.Sub, fontSize = 11.sp)
    }
}

@Composable
internal fun W11Kv(k: String, v: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(k, color = W11.Sub, fontSize = 11.sp, modifier = Modifier.width(110.dp))
        Text(v, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
    }
}
