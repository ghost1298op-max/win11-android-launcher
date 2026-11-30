package com.example.win11launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class W11Panel { NONE, START, QUICK, CALENDAR }

private data class W11Pinned(
    val id: String, val title: String, val icon: String, val kind: WindowKind, val url: String = ""
)

private data class W11Entry(
    val label: String, val iconName: String?, val drawable: Drawable?, val onClick: () -> Unit
)

private val W11_PINNED = listOf(
    W11Pinned("win_pc", "مستكشف الملفات", "icon_computer", WindowKind.THIS_PC),
    W11Pinned("win_browser", "متصفح الويب", "icon_chrome", WindowKind.BROWSER, "https://www.google.com"),
    W11Pinned("win_yt", "يوتيوب", "icon_youtube", WindowKind.BROWSER, "https://m.youtube.com"),
    W11Pinned("win_notes", "المفكرة", "icon_notepad", WindowKind.NOTEPAD),
    W11Pinned("win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
)

private val W11_EXTRA = listOf(
    W11Pinned("win_paint", "الرسام", "icon_paint", WindowKind.NOTEPAD),
    W11Pinned("win_calc", "الآلة الحاسبة", "icon_calc", WindowKind.NOTEPAD),
    W11Pinned("win_cmd", "موجه الأوامر", "icon_cmd", WindowKind.NOTEPAD)
)

// ───────────── نقطة الدخول ─────────────
@Composable
fun Win11DesktopV2(onExitLauncher: () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        W11Root(onExit = onExitLauncher)
    }
}

@Composable
private fun W11Root(onExit: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cfg = LocalConfiguration.current
    val audio = remember {
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    val prefs = remember { context.getSharedPreferences("win11_launcher_prefs", Context.MODE_PRIVATE) }
    val barH = 48.dp

    var wallpaper by remember { mutableStateOf(prefs.getString("wallpaper", "wall_win11") ?: "wall_win11") }
    var fit by remember { mutableIntStateOf(prefs.getInt("wall_fit", 2)) }
    var tbCenter by remember { mutableStateOf(prefs.getBoolean("tb_center", true)) }
    var settingsPage by remember { mutableStateOf("system") }
    var userName by remember { mutableStateOf(prefs.getString("user_name", "المستخدم") ?: "المستخدم") }
    var accentIdx by remember { mutableIntStateOf(prefs.getInt("accent", 0)) }
    var h24 by remember { mutableStateOf(prefs.getBoolean("h24", false)) }
    var notifAccess by remember { mutableStateOf(false) }
    var hasFiles by remember { mutableStateOf(true) }
    var curDesk by remember { mutableIntStateOf(0) }
    var deskCount by remember { mutableIntStateOf(1) }
    var showTaskView by remember { mutableStateOf(false) }
    val deskOf = remember { mutableStateMapOf<String, Int>() }
    remember(accentIdx) { w11SetAccent(accentIdx) }
    var panel by remember { mutableStateOf(W11Panel.NONE) }
    var menu by remember { mutableStateOf("") }
    var menuPos by remember { mutableStateOf<Offset?>(null) }
    var query by remember { mutableStateOf("") }
    var zCounter by remember { mutableFloatStateOf(20f) }
    var brightness by remember { mutableFloatStateOf(0.8f) }
    val windows = remember { mutableStateListOf<DesktopWindow>() }
    val sizes = remember { mutableStateMapOf<String, Size>() }

    // الحالة الحقيقية للنظام
    var status by remember { mutableStateOf(W11Status()) }
    LaunchedEffect(Unit) {
        while (true) {
            status = withContext(Dispatchers.IO) { w11ReadStatus(context) }
            notifAccess = runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
            }.getOrDefault(false)
            hasFiles = w11HasAllFiles()
            delay(2000L)
        }
    }

    // الصوت
    val maxVol = remember(audio) {
        runCatching { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }.getOrDefault(15).coerceAtLeast(1)
    }
    var vol by remember(audio) {
        mutableIntStateOf(runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 5 }.getOrDefault(5))
    }
    LaunchedEffect(audio) {
        while (true) {
            runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC)?.let { if (it != vol) vol = it } }
            delay(1500L)
        }
    }
    val volPct = vol * 100 / maxVol
    val volIcon = when {
        vol == 0 -> "icon_vol_mute"
        volPct <= 25 -> "icon_vol_low"
        volPct <= 66 -> "icon_vol_mid"
        else -> "icon_vol_high"
    }
    val setVolume: (Float) -> Unit = { f ->
        val t = (f * maxVol).roundToInt().coerceIn(0, maxVol)
        vol = t
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, t, 0) }
    }
    val setBrightness: (Float) -> Unit = { b ->
        brightness = b
        (context as? Activity)?.window?.let { win ->
            val lp = win.attributes
            lp.screenBrightness = b.coerceIn(0.05f, 1f)
            win.attributes = lp
        }
    }

    // البطارية
    var battery by remember { mutableIntStateOf(100) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        fun readBattery(i: Intent?) {
            if (i == null) return
            val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (lv >= 0) battery = (lv * 100f / sc).roundToInt()
            val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { readBattery(i) }
        }
        runCatching {
            val f = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, f)
            }
            readBattery(sticky)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // الوقت
    var time by remember { mutableStateOf(w11Time(h24)) }
    var date by remember { mutableStateOf(w11Date()) }
    LaunchedEffect(h24) {
        while (true) {
            time = w11Time(h24); date = w11Date()
            delay(10_000L)
        }
    }

    val apps = remember { w11LoadApps(context) }

    // ───── إدارة النوافذ ─────
    fun updateWin(id: String, f: (DesktopWindow) -> DesktopWindow) {
        val i = windows.indexOfFirst { it.id == id }
        if (i >= 0) windows[i] = f(windows[i])
    }

    fun defaultSize(id: String, kind: WindowKind): Size {
        val aw = cfg.screenWidthDp.toFloat()
        val ah = cfg.screenHeightDp.toFloat() - 48f
        val (fw, fh) = when {
            id == "win_paint" -> 0.80f to 0.94f
            id == "win_calc" -> 0.30f to 0.94f
            id == "win_cmd" -> 0.62f to 0.80f
            kind == WindowKind.THIS_PC -> 0.80f to 0.94f
            kind == WindowKind.SETTINGS -> 0.74f to 0.94f
            kind == WindowKind.BROWSER -> 0.80f to 0.94f
            else -> 0.58f to 0.82f
        }
        return with(density) { Size((aw * fw).dp.toPx(), (ah * fh).dp.toPx()) }
    }

    fun openOrFocus(id: String, title: String, icon: String, kind: WindowKind, url: String = "") {
        zCounter += 1f
        val i = windows.indexOfFirst { it.id == id }
        if (i >= 0) {
            windows[i] = windows[i].copy(isMinimized = false, zIndex = zCounter)
            curDesk = deskOf[id] ?: 0
        } else {
            val sz = defaultSize(id, kind)
            sizes[id] = sz
            deskOf[id] = curDesk
            val aw = with(density) { cfg.screenWidthDp.dp.toPx() }
            val ah = with(density) { (cfg.screenHeightDp.dp - 48.dp).toPx() }
            val shift = (windows.size % 4) * with(density) { 16.dp.toPx() }
            windows.add(
                DesktopWindow(
                    id = id, title = title, iconName = icon, kind = kind,
                    url = if (url.isBlank()) "https://www.google.com" else url,
                    offsetX = ((aw - sz.width) / 2f + shift).coerceAtLeast(0f),
                    offsetY = ((ah - sz.height) / 2f + shift / 2f).coerceAtLeast(0f),
                    zIndex = zCounter
                )
            )
        }
        panel = W11Panel.NONE
        menu = ""
        showTaskView = false
    }

    fun openSettings(page: String) {
        settingsPage = page
        openOrFocus("win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
    }

    fun minimizeAll() {
        for (i in windows.indices) windows[i] = windows[i].copy(isMinimized = true)
        panel = W11Panel.NONE
        menu = ""
    }

    fun snap(id: String, code: Int) {
        val aw = with(density) { cfg.screenWidthDp.dp.toPx() }
        val ah = with(density) { (cfg.screenHeightDp.dp - 48.dp).toPx() }
        val hw = aw / 2f
        val hh = ah / 2f
        val r = when (code) {
            0 -> floatArrayOf(0f, 0f, hw, ah)
            1 -> floatArrayOf(hw, 0f, hw, ah)
            2 -> floatArrayOf(0f, 0f, aw, hh)
            3 -> floatArrayOf(0f, hh, aw, hh)
            4 -> floatArrayOf(0f, 0f, hw, hh)
            5 -> floatArrayOf(hw, 0f, hw, hh)
            6 -> floatArrayOf(0f, hh, hw, hh)
            else -> floatArrayOf(hw, hh, hw, hh)
        }
        sizes[id] = Size(r[2], r[3])
        zCounter += 1f
        updateWin(id) { it.copy(offsetX = r[0], offsetY = r[1], isMaximized = false, isMinimized = false, zIndex = zCounter) }
    }

    fun closeDesk(d: Int) {
        if (deskCount <= 1) return
        for (k in deskOf.keys.toList()) {
            val v = deskOf[k] ?: 0
            deskOf[k] = if (v == d) 0 else if (v > d) v - 1 else v
        }
        deskCount -= 1
        curDesk = if (curDesk == d) 0 else if (curDesk > d) curDesk - 1 else curDesk
    }

    val focusedId = windows.filter { !it.isMinimized && (deskOf[it.id] ?: 0) == curDesk }
        .maxByOrNull { it.zIndex }?.id

    fun taskbarToggle(id: String, title: String, icon: String, kind: WindowKind, url: String) {
        val i = windows.indexOfFirst { it.id == id }
        if (i >= 0 && !windows[i].isMinimized && windows[i].id == focusedId) {
            windows[i] = windows[i].copy(isMinimized = true)
            panel = W11Panel.NONE
        } else {
            openOrFocus(id, title, icon, kind, url)
        }
    }

    fun togglePanel(p: W11Panel) {
        panel = if (panel == p) W11Panel.NONE else p
        menu = ""
        query = ""
    }

    val entries = remember(apps) {
        (W11_PINNED + W11_EXTRA).map { p ->
            W11Entry(p.title, p.icon, null) { openOrFocus(p.id, p.title, p.icon, p.kind, p.url) }
        } + apps.map { a ->
            W11Entry(a.label, null, a.icon) {
                panel = W11Panel.NONE
                w11Launch(context, a.packageName)
            }
        }
    }

    val env = W11Env(
        wallpaper = wallpaper,
        onWallpaper = { wallpaper = it; prefs.edit().putString("wallpaper", it).apply() },
        fit = fit,
        onFit = { fit = it; prefs.edit().putInt("wall_fit", it).apply() },
        taskbarCenter = tbCenter,
        onTaskbarCenter = { tbCenter = it; prefs.edit().putBoolean("tb_center", it).apply() },
        volume = vol.toFloat() / maxVol, onVolume = setVolume,
        brightness = brightness, onBrightness = setBrightness,
        battery = battery, charging = charging, status = status,
        apps = apps,
        onLaunch = { pkg -> panel = W11Panel.NONE; w11Launch(context, pkg) },
        onSystem = { a -> w11OpenSystem(context, a) },
        onPanel = { a -> w11OpenPanel(context, a) },
        page = settingsPage, onPage = { settingsPage = it },
        userName = userName,
        onUserName = { userName = it; prefs.edit().putString("user_name", it).apply() },
        accent = accentIdx,
        onAccent = { accentIdx = it; prefs.edit().putInt("accent", it).apply() },
        h24 = h24,
        onH24 = { h24 = it; prefs.edit().putBoolean("h24", it).apply() },
        notifAccess = notifAccess,
        onGrantNotif = { w11OpenSystem(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
        hasFiles = hasFiles,
        onGrantFiles = { w11OpenAllFilesSettings(context) }
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(
            Brush.linearGradient(listOf(Color(0xFF0B2A6B), Color(0xFF1E6FD9), Color(0xFF6FB7FF)))
        )
    ) {
        val screenW = constraints.maxWidth
        val screenH = constraints.maxHeight
        val sw = maxWidth
        val sh = maxHeight
        val barPx = with(density) { barH.toPx() }
        val areaH = sh - barH
        val startW = if (sw - 16.dp < 520.dp) sw - 16.dp else 520.dp
        val startH = if (areaH - 12.dp < 330.dp) areaH - 12.dp else 330.dp

        val wallBmp = drawableBitmapOrNull(context, wallpaper)
        if (wallBmp != null) {
            Image(
                bitmap = wallBmp, contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = when (fit) { 0 -> ContentScale.Crop; 1 -> ContentScale.Fit; else -> ContentScale.FillBounds }
            )
        }

        // ───── سطح المكتب ─────
        Box(
            modifier = Modifier.fillMaxSize().padding(bottom = barH).pointerInput(Unit) {
                detectTapGestures(
                    onTap = { panel = W11Panel.NONE; menu = "" },
                    onLongPress = { pos -> panel = W11Panel.NONE; menuPos = pos; menu = "desktop" }
                )
            }
        ) {
            Column(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                W11_PINNED.filter { it.id != "win_settings" }.forEach { p ->
                    DesktopIconItem(iconName = p.icon, label = p.title) {
                        openOrFocus(p.id, p.title, p.icon, p.kind, p.url)
                    }
                }
            }

            // النوافذ
            windows.toList().forEach { w ->
                key(w.id) {
                    val vis = !w.isMinimized && (deskOf[w.id] ?: 0) == curDesk
                    Box(modifier = if (vis) Modifier.fillMaxSize().zIndex(w.zIndex) else Modifier.size(0.dp)) {
                        val s = sizes[w.id] ?: defaultSize(w.id, w.kind)
                        W11Window(
                            window = w,
                            widthDp = with(density) { s.width.toDp() },
                            heightDp = with(density) { s.height.toDp() },
                            focused = w.id == focusedId,
                            onFocus = { zCounter += 1f; updateWin(w.id) { it.copy(zIndex = zCounter) } },
                            onMove = { dx, dy ->
                                val cs = sizes[w.id] ?: s
                                updateWin(w.id) { c ->
                                    if (c.isMaximized) c else c.copy(
                                        offsetX = (c.offsetX + dx).coerceIn(0f, (screenW - cs.width).coerceAtLeast(0f)),
                                        offsetY = (c.offsetY + dy).coerceIn(0f, (screenH - barPx - cs.height).coerceAtLeast(0f))
                                    )
                                }
                            },
                            onResize = { dw, dh ->
                                val cs = sizes[w.id] ?: s
                                val minW = with(density) { 280.dp.toPx() }
                                val minH = with(density) { 190.dp.toPx() }
                                sizes[w.id] = Size(
                                    (cs.width + dw).coerceIn(minW, screenW.toFloat()),
                                    (cs.height + dh).coerceIn(minH, screenH - barPx)
                                )
                            },
                            onToggleMax = {
                                zCounter += 1f
                                updateWin(w.id) { it.copy(isMaximized = !it.isMaximized, zIndex = zCounter) }
                            },
                            onMinimize = { updateWin(w.id) { it.copy(isMinimized = true) } },
                            onClose = { windows.removeAll { it.id == w.id }; sizes.remove(w.id); deskOf.remove(w.id) },
                            env = env,
                            onSnap = { c -> snap(w.id, c) }
                        )
                    }
                }
            }

            // قوائم الضغط المطوّل
            if (menu == "desktop") {
                menuPos?.let { pos ->
                    W11MenuPanel(
                        items = listOf<Pair<String, () -> Unit>>(
                            "تحديث" to { menu = "" },
                            "تخصيص" to { openSettings("personal") },
                            "مستكشف الملفات" to { openOrFocus("win_pc", "مستكشف الملفات", "icon_computer", WindowKind.THIS_PC) },
                            "المفكرة" to { openOrFocus("win_notes", "المفكرة", "icon_notepad", WindowKind.NOTEPAD) },
                            "إظهار سطح المكتب" to { minimizeAll() }
                        ),
                        modifier = Modifier.offset {
                            IntOffset(
                                pos.x.roundToInt().coerceIn(0, (screenW - 210.dp.roundToPx()).coerceAtLeast(0)),
                                pos.y.roundToInt().coerceIn(0, (screenH - (barH + 190.dp).roundToPx()).coerceAtLeast(0))
                            )
                        }.zIndex(90002f)
                    )
                }
            }
            if (menu == "start") {
                W11MenuPanel(
                    items = listOf<Pair<String, () -> Unit>>(
                        "مستكشف الملفات" to { openOrFocus("win_pc", "مستكشف الملفات", "icon_computer", WindowKind.THIS_PC) },
                        "الإعدادات" to { openSettings("system") },
                        "عرض المهام" to { showTaskView = true; menu = "" },
                        "الشبكة والإنترنت" to { openSettings("network") },
                        "التطبيقات المثبتة" to { openSettings("apps") },
                        "التخصيص" to { openSettings("personal") },
                        "إظهار سطح المكتب" to { minimizeAll() },
                        "إغلاق اللانشر" to { onExit() }
                    ),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(90002f)
                )
            }
            if (menu == "bar") {
                W11MenuPanel(
                    items = listOf<Pair<String, () -> Unit>>(
                        "إعدادات شريط المهام" to { openSettings("personal") },
                        "إظهار سطح المكتب" to { minimizeAll() }
                    ),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(90002f)
                )
            }

            // قائمة ابدأ
            AnimatedVisibility(
                visible = panel == W11Panel.START,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(90000f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11StartMenu(
                    entries = entries, query = query, onQuery = { query = it },
                    onExit = onExit, onSettings = { openSettings("system") },
                    width = startW, height = startH, userName = userName
                )
            }

            // المركز السريع
            AnimatedVisibility(
                visible = panel == W11Panel.QUICK,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(90001f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11QuickSettings(
                    status = status,
                    volume = vol.toFloat() / maxVol, onVolume = setVolume,
                    brightness = brightness, onBrightness = setBrightness,
                    battery = battery, charging = charging,
                    onWifi = { w11OpenPanel(context, Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
                    onBluetooth = { w11OpenSystem(context, Settings.ACTION_BLUETOOTH_SETTINGS) },
                    onAirplane = { w11OpenPanel(context, Settings.Panel.ACTION_INTERNET_CONNECTIVITY) },
                    onSaver = { openSettings("system") },
                    onLocation = { w11OpenSystem(context, Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                    onDisplay = { openSettings("system") },
                    onOpenSettings = { openSettings("system") }
                )
            }

            // التقويم
            AnimatedVisibility(
                visible = panel == W11Panel.CALENDAR,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(90001f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11ClockPanel(
                    time = time, date = date, access = notifAccess, maxH = areaH - 12.dp,
                    onGrant = { w11OpenSystem(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                )
            }
        }

        if (showTaskView) {
            W11TaskView(
                modifier = Modifier.fillMaxSize().padding(bottom = barH).zIndex(99f),
                wins = windows.filter { (deskOf[it.id] ?: 0) == curDesk },
                deskCount = deskCount, cur = curDesk,
                onPick = { w -> openOrFocus(w.id, w.title, w.iconName, w.kind, w.url) },
                onCloseWin = { w -> windows.removeAll { it.id == w.id }; sizes.remove(w.id); deskOf.remove(w.id) },
                onSwitch = { curDesk = it },
                onNew = { deskCount += 1; curDesk = deskCount - 1 },
                onCloseDesk = { closeDesk(it) },
                onDismiss = { showTaskView = false }
            )
        }

        // ───── شريط المهام ─────
        W11Taskbar(
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(100f),
            windows = windows.filter { (deskOf[it.id] ?: 0) == curDesk },
            focusedId = focusedId, startOpen = panel == W11Panel.START,
            center = tbCenter, time = time, date = date,
            badge = W11Notifs.items.size,
            onTaskView = { showTaskView = !showTaskView; panel = W11Panel.NONE; menu = "" },
            battery = battery, charging = charging, volIcon = volIcon,
            onStart = { togglePanel(W11Panel.START) },
            onStartLong = { panel = W11Panel.NONE; menu = "start" },
            onBarLong = { panel = W11Panel.NONE; menu = "bar" },
            onSearch = { panel = W11Panel.START; menu = "" },
            onPinned = { p -> taskbarToggle(p.id, p.title, p.icon, p.kind, p.url) },
            onWindow = { w -> taskbarToggle(w.id, w.title, w.iconName, w.kind, w.url) },
            onTray = { togglePanel(W11Panel.QUICK) },
            onClock = { togglePanel(W11Panel.CALENDAR) },
            onShowDesktop = { minimizeAll() }
        )
    }
}

// ───────────── قائمة صغيرة (ضغط مطوّل) ─────────────
@Composable
private fun W11MenuPanel(items: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.width(200.dp),
        shape = RoundedCornerShape(8.dp),
        color = Color(0xF22C2C2C),
        border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            items.forEach { (label, action) -> ContextMenuRow(label, action) }
        }
    }
}

// ───────────── شريط المهام ─────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun W11Taskbar(
    windows: List<DesktopWindow>, focusedId: String?, startOpen: Boolean, center: Boolean,
    badge: Int, onTaskView: () -> Unit,
    time: String, date: String, battery: Int, charging: Boolean, volIcon: String,
    onStart: () -> Unit, onStartLong: () -> Unit, onBarLong: () -> Unit, onSearch: () -> Unit,
    onPinned: (W11Pinned) -> Unit, onWindow: (DesktopWindow) -> Unit,
    onTray: () -> Unit, onClock: () -> Unit, onShowDesktop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barLong by rememberUpdatedState(onBarLong)
    Surface(
        modifier = modifier.fillMaxWidth().height(48.dp),
        color = W11.Bar,
        border = BorderStroke(1.dp, Color(0x14FFFFFF))
    ) {
        Box(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(onLongPress = { barLong() })
            }
        ) {
            Row(
                modifier = Modifier.align(if (center) Alignment.Center else Alignment.CenterStart)
                    .padding(start = if (center) 0.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (startOpen) Color(0x26FFFFFF) else Color.Transparent)
                        .combinedClickable(onClick = onStart, onLongClick = onStartLong),
                    contentAlignment = Alignment.Center
                ) { StartLogoMark(sizeDp = 20) }
                Row(
                    modifier = Modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
                        .background(Color(0x1AFFFFFF)).clickable(onClick = onSearch).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔍", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("بحث", color = W11.Sub, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onTaskView),
                    contentAlignment = Alignment.Center
                ) { Text("⧉", color = Color.White, fontSize = 18.sp) }
                Spacer(modifier = Modifier.width(2.dp))
                W11_PINNED.forEach { p ->
                    val w = windows.firstOrNull { it.id == p.id }
                    W11TaskbarButton(p.icon, p.title, w != null, w != null && w.id == focusedId && !w.isMinimized) { onPinned(p) }
                }
                windows.filter { w -> W11_PINNED.none { it.id == w.id } }.forEach { w ->
                    W11TaskbarButton(w.iconName, w.title, true, w.id == focusedId && !w.isMinimized) { onWindow(w) }
                }
            }

            Row(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(vertical = 6.dp).clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onTray).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Win11AssetIcon(name = "icon_network", fallbackText = "NET", modifier = Modifier.size(15.dp))
                    Win11AssetIcon(name = volIcon, fallbackText = "VOL", modifier = Modifier.size(15.dp))
                    DynamicBatteryIndicator(level = battery, isCharging = charging)
                }
                if (badge > 0) {
                    Text("🔔$badge", color = W11.Accent, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClock)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(time, color = Color.White, fontSize = 12.sp)
                    Text(date, color = Color(0xFFD0D0D0), fontSize = 10.sp)
                }
                Box(modifier = Modifier.width(6.dp).fillMaxHeight().clickable(onClick = onShowDesktop))
            }
        }
    }
}

@Composable
private fun W11TaskbarButton(iconName: String, title: String, running: Boolean, focused: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
            .background(if (focused) Color(0x1FFFFFFF) else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Win11AssetIcon(name = iconName, fallbackText = title, modifier = Modifier.size(25.dp))
        if (running) {
            Box(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp)
                    .width(if (focused) 14.dp else 5.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (focused) W11.Accent else Color(0x99FFFFFF))
            )
        }
    }
}

// ───────────── قائمة ابدأ ─────────────
@Composable
private fun W11AppIcon(entry: W11Entry, size: Dp) {
    if (entry.drawable != null) {
        W11DrawableImage(entry.drawable, size)
    } else {
        Win11AssetIcon(name = entry.iconName ?: "", fallbackText = entry.label, modifier = Modifier.size(size))
    }
}

@Composable
private fun W11StartMenu(
    entries: List<W11Entry>, query: String, onQuery: (String) -> Unit,
    onExit: () -> Unit, onSettings: () -> Unit, width: Dp, height: Dp, userName: String
) {
    var showAll by remember { mutableStateOf(false) }
    val listMode = showAll || query.isNotBlank()
    val shown = remember(entries, query) {
        if (query.isBlank()) entries else entries.filter { it.label.contains(query, ignoreCase = true) }
    }
    Surface(
        modifier = Modifier.width(width).height(height),
        shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(17.dp))
                        .background(Color(0x1AFFFFFF)).border(1.dp, W11.Stroke, RoundedCornerShape(17.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔍", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        cursorBrush = SolidColor(Color.White), modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text("ابحث عن التطبيقات", color = W11.Sub, fontSize = 13.sp)
                                inner()
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (listMode) "كل التطبيقات" else "المثبّتة", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (showAll) "رجوع ›" else "كل التطبيقات ›", color = W11.Accent, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .clickable { showAll = !showAll; onQuery("") }.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (listMode) {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(shown) { e ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                    .clickable { e.onClick() }.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                W11AppIcon(e, 26.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(e.label, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(columns = GridCells.Fixed(6), modifier = Modifier.fillMaxSize()) {
                        items(entries) { e ->
                            Column(
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { e.onClick() }.padding(5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                W11AppIcon(e, 36.dp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(e.label, color = Color.White, fontSize = 10.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).background(Color(0x33000000)).padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(W11.AccentFill), contentAlignment = Alignment.Center) {
                        Text("👤", fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(userName, color = Color.White, fontSize = 12.sp)
                }
                Row {
                    Box(
                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).clickable { onSettings() },
                        contentAlignment = Alignment.Center
                    ) { Text("⚙", color = Color.White, fontSize = 16.sp) }
                    Box(
                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).clickable { onExit() },
                        contentAlignment = Alignment.Center
                    ) { Text("⏻", color = Color.White, fontSize = 16.sp) }
                }
            }
        }
    }
}

// ───────────── المركز السريع ─────────────
@Composable
private fun RowScope.W11Tile(label: String, glyph: String, active: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(8.dp))
            .background(if (active) W11.Accent else W11.Card)
            .border(1.dp, if (active) Color.Transparent else W11.Stroke, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(glyph, fontSize = 17.sp)
        Text(label, color = if (active) Color.Black else Color.White, fontSize = 9.sp, maxLines = 1)
    }
}

@Composable
private fun W11QuickSettings(
    status: W11Status,
    volume: Float, onVolume: (Float) -> Unit,
    brightness: Float, onBrightness: (Float) -> Unit,
    battery: Int, charging: Boolean,
    onWifi: () -> Unit, onBluetooth: () -> Unit, onAirplane: () -> Unit,
    onSaver: () -> Unit, onLocation: () -> Unit, onDisplay: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val sliderColors = SliderDefaults.colors(
        thumbColor = W11.Accent, activeTrackColor = W11.Accent, inactiveTrackColor = Color(0x33FFFFFF)
    )
    Surface(
        modifier = Modifier.width(310.dp), shape = RoundedCornerShape(12.dp),
        color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                W11Tile("الواي فاي", "📶", status.wifi, onWifi)
                W11Tile("البلوتوث", "🔷", status.bluetooth, onBluetooth)
                W11Tile("وضع الطيران", "✈️", status.airplane, onAirplane)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                W11Tile("توفير الطاقة", "🔋", status.powerSave, onSaver)
                W11Tile("الموقع", "📍", status.location, onLocation)
                W11Tile("العرض", "🖥️", false, onDisplay)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("☀", color = Color.White, fontSize = 14.sp)
                Slider(value = brightness, onValueChange = onBrightness, valueRange = 0.05f..1f,
                    colors = sliderColors, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔊", fontSize = 14.sp)
                Slider(value = volume, onValueChange = onVolume, valueRange = 0f..1f,
                    colors = sliderColors, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (charging) "🔋 $battery% ⚡" else "🔋 $battery%",
                    color = if (charging) Color(0xFF6CCB5F) else Color.White, fontSize = 11.sp
                )
                Box(
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).clickable { onOpenSettings() },
                    contentAlignment = Alignment.Center
                ) { Text("⚙", color = Color.White, fontSize = 16.sp) }
            }
        }
    }
}

// ───────────── التقويم ─────────────
@Composable
private fun W11Calendar(time: String, date: String) {
    val now = remember { Calendar.getInstance() }
    val today = now.get(Calendar.DAY_OF_MONTH)
    val offset = remember {
        (now.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }.get(Calendar.DAY_OF_WEEK) - 1
    }
    val dayCount = now.getActualMaximum(Calendar.DAY_OF_MONTH)
    val title = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(now.time) }
    val rows = (List(offset) { 0 } + (1..dayCount).toList()).chunked(7)

    Surface(
        modifier = Modifier.width(290.dp), shape = RoundedCornerShape(12.dp),
        color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(time, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(date, color = W11.Sub, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("ح", "ن", "ث", "ر", "خ", "ج", "س").forEach {
                    Text(it, color = W11.Sub, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            rows.forEach { r ->
                Row(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    for (i in 0 until 7) {
                        val d = r.getOrNull(i) ?: 0
                        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (d > 0) {
                                Box(
                                    modifier = Modifier.size(24.dp).clip(CircleShape)
                                        .background(if (d == today) W11.Accent else Color.Transparent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("$d", color = if (d == today) Color.Black else Color.White, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun W11NotifPanel(access: Boolean, onGrant: () -> Unit, height: Dp) {
    val list = W11Notifs.items
    Surface(
        modifier = Modifier.width(280.dp).height(height),
        shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("الإشعارات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (list.isNotEmpty()) {
                    Text(
                        "مسح الكل", color = W11.Accent, fontSize = 11.sp,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { W11Notifs.dismissAll() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (!access) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اسمح للانشر بقراءة الإشعارات ليعرضها هنا.", color = W11.Sub, fontSize = 11.sp)
                    W11Btn("منح الوصول", primary = true) { onGrant() }
                }
            } else if (list.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("لا توجد إشعارات جديدة", color = W11.Sub, fontSize = 12.sp)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.key }) { n ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(W11.Card)
                                .clickable { W11Notifs.open(n); if (n.clearable) W11Notifs.dismiss(n) }.padding(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            W11DrawableImage(n.icon, 20.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(n.app, color = W11.Sub, fontSize = 10.sp, maxLines = 1)
                                if (n.title.isNotEmpty()) {
                                    Text(n.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (n.text.isNotEmpty()) {
                                    Text(n.text, color = Color(0xFFD0D0D0), fontSize = 11.sp, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (n.clearable) {
                                Text("✕", color = W11.Sub, fontSize = 12.sp,
                                    modifier = Modifier.clickable { W11Notifs.dismiss(n) }.padding(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun W11ClockPanel(time: String, date: String, access: Boolean, onGrant: () -> Unit, maxH: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        W11NotifPanel(access, onGrant, maxH)
        W11Calendar(time = time, date = date)
    }
}

@Composable
private fun W11TaskView(
    modifier: Modifier,
    wins: List<DesktopWindow>,
    deskCount: Int,
    cur: Int,
    onPick: (DesktopWindow) -> Unit,
    onCloseWin: (DesktopWindow) -> Unit,
    onSwitch: (Int) -> Unit,
    onNew: () -> Unit,
    onCloseDesk: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = modifier.background(Color(0xCC000000)).pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (wins.isEmpty()) {
                    Text("لا توجد نوافذ مفتوحة في سطح المكتب هذا", color = W11.Sub, fontSize = 13.sp)
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        wins.forEach { w ->
                            Surface(
                                modifier = Modifier.width(160.dp).height(108.dp).clickable { onPick(w) },
                                shape = RoundedCornerShape(8.dp), color = Color(0xFF2B2B2B),
                                border = BorderStroke(1.dp, W11.Stroke)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Win11AssetIcon(w.iconName, w.title, Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(w.title, color = Color.White, fontSize = 11.sp, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("✕", color = W11.Sub, fontSize = 12.sp,
                                            modifier = Modifier.clickable { onCloseWin(w) }.padding(4.dp))
                                    }
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Win11AssetIcon(w.iconName, w.title, Modifier.size(44.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until deskCount) {
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (i == cur) W11.AccentFill else Color(0x33FFFFFF))
                            .clickable { onSwitch(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("سطح المكتب ${i + 1}", color = Color.White, fontSize = 11.sp)
                        if (deskCount > 1) {
                            Text("  ✕", color = Color(0xCCFFFFFF), fontSize = 11.sp,
                                modifier = Modifier.clickable { onCloseDesk(i) })
                        }
                    }
                }
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x33FFFFFF))
                        .clickable { onNew() }.padding(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("＋ سطح مكتب جديد", color = Color.White, fontSize = 11.sp) }
            }
        }
    }
}

private fun w11Time(h24: Boolean): String =
    runCatching { SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date()) }.getOrDefault("")

private fun w11Date(): String =
    runCatching { SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date()) }.getOrDefault("")
