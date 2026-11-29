package com.example.win11launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ───────────── ألوان ويندوز 11 (Dark) ─────────────
private object W11 {
    val Bar = Color(0xF01C1C1C)
    val Panel = Color(0xF2252525)
    val Card = Color(0x14FFFFFF)
    val Stroke = Color(0x1FFFFFFF)
    val Accent = Color(0xFF60CDFF)
    val Sub = Color(0xFFB8B8B8)
}

private enum class W11Panel { NONE, START, QUICK, CALENDAR }

private data class W11Pinned(
    val id: String,
    val title: String,
    val icon: String,
    val kind: WindowKind,
    val url: String = ""
)

private data class W11Entry(
    val label: String,
    val iconName: String?,
    val drawable: Drawable?,
    val onClick: () -> Unit
)

private val W11_PINNED = listOf(
    W11Pinned("win_pc", "هذا الكمبيوتر", "icon_computer", WindowKind.THIS_PC),
    W11Pinned("win_browser", "متصفح الويب", "icon_chrome", WindowKind.BROWSER, "https://www.google.com"),
    W11Pinned("win_yt", "يوتيوب", "icon_youtube", WindowKind.BROWSER, "https://m.youtube.com"),
    W11Pinned("win_notes", "المفكرة", "icon_notepad", WindowKind.NOTEPAD),
    W11Pinned("win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
)

// ───────────── نقطة الدخول: غيّر الاستدعاء في MainActivity إلى هذي ─────────────
@Composable
fun Win11DesktopV2(onExitLauncher: () -> Unit) {
    // ويندوز يكون الشريط والنظام من اليسار لليمين
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        W11Root(onExit = onExitLauncher)
    }
}

@Composable
private fun W11Root(onExit: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val audio = remember {
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    val prefs = remember { context.getSharedPreferences("win11_launcher_prefs", Context.MODE_PRIVATE) }

    var wallpaper by remember { mutableStateOf(prefs.getString("wallpaper", "wall_win11") ?: "wall_win11") }
    var panel by remember { mutableStateOf(W11Panel.NONE) }
    var query by remember { mutableStateOf("") }
    var menuPos by remember { mutableStateOf<Offset?>(null) }
    var zCounter by remember { mutableFloatStateOf(20f) }
    var brightness by remember { mutableFloatStateOf(0.8f) }
    val windows = remember { mutableStateListOf<DesktopWindow>() }

    // الصوت
    val maxVol = remember(audio) {
        runCatching { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }.getOrDefault(15).coerceAtLeast(1)
    }
    var vol by remember(audio) {
        mutableIntStateOf(runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 5 }.getOrDefault(5))
    }
    LaunchedEffect(audio) {
        while (true) {
            runCatching {
                audio?.getStreamVolume(AudioManager.STREAM_MUSIC)?.let { if (it != vol) vol = it }
            }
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
            override fun onReceive(c: Context?, i: Intent?) {
                readBattery(i)
            }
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
    var time by remember { mutableStateOf(w11Time()) }
    var date by remember { mutableStateOf(w11Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = w11Time()
            date = w11Date()
            delay(10_000L)
        }
    }

    val apps = remember { w11LoadApps(context) }

    // ───── دوال إدارة النوافذ (تقرأ القيمة الحالية بالـ id، فسحب النافذة يشتغل صح) ─────
    fun updateWin(id: String, f: (DesktopWindow) -> DesktopWindow) {
        val i = windows.indexOfFirst { it.id == id }
        if (i >= 0) windows[i] = f(windows[i])
    }

    fun openOrFocus(id: String, title: String, icon: String, kind: WindowKind, url: String = "") {
        zCounter += 1f
        val i = windows.indexOfFirst { it.id == id }
        if (i >= 0) {
            windows[i] = windows[i].copy(isMinimized = false, zIndex = zCounter)
        } else {
            val shift = (windows.size % 4) * with(density) { 14.dp.toPx() }
            windows.add(
                DesktopWindow(
                    id = id,
                    title = title,
                    iconName = icon,
                    kind = kind,
                    url = if (url.isBlank()) "https://www.google.com" else url,
                    offsetX = with(density) { 36.dp.toPx() } + shift,
                    offsetY = with(density) { 16.dp.toPx() } + shift,
                    zIndex = zCounter
                )
            )
        }
        panel = W11Panel.NONE
        menuPos = null
    }

    val focusedId = windows.filter { !it.isMinimized }.maxByOrNull { it.zIndex }?.id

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
        menuPos = null
        query = ""
    }

    val entries = remember(apps) {
        W11_PINNED.map { p ->
            W11Entry(p.title, p.icon, null) { openOrFocus(p.id, p.title, p.icon, p.kind, p.url) }
        } + apps.map { a ->
            W11Entry(a.label, null, a.icon) {
                panel = W11Panel.NONE
                w11Launch(context, a.packageName)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(listOf(Color(0xFF0B2A6B), Color(0xFF1E6FD9), Color(0xFF6FB7FF)))
            )
    ) {
        val barH = 44.dp
        val screenW = constraints.maxWidth
        val screenH = constraints.maxHeight
        val maxX = (constraints.maxWidth - with(density) { 285.dp.toPx() }).coerceAtLeast(0f)
        val maxY = (constraints.maxHeight - with(density) { (barH + 195.dp).toPx() }).coerceAtLeast(0f)

        val wallBmp = drawableBitmapOrNull(context, wallpaper)
        if (wallBmp != null) {
            Image(
                bitmap = wallBmp,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }

        // ───── سطح المكتب ─────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = barH)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            panel = W11Panel.NONE
                            menuPos = null
                        },
                        onLongPress = { pos ->
                            panel = W11Panel.NONE
                            menuPos = pos
                        }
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
                    if (!w.isMinimized) {
                        FloatingDesktopWindow(
                            window = w,
                            onFocus = {
                                zCounter += 1f
                                updateWin(w.id) { it.copy(zIndex = zCounter) }
                            },
                            onMove = { dx, dy ->
                                updateWin(w.id) { c ->
                                    if (c.isMaximized) c
                                    else c.copy(
                                        offsetX = (c.offsetX + dx).coerceIn(0f, maxX),
                                        offsetY = (c.offsetY + dy).coerceIn(0f, maxY)
                                    )
                                }
                            },
                            onToggleMaximize = {
                                zCounter += 1f
                                updateWin(w.id) { it.copy(isMaximized = !it.isMaximized, zIndex = zCounter) }
                            },
                            onMinimize = { updateWin(w.id) { it.copy(isMinimized = true) } },
                            onClose = { windows.removeAll { it.id == w.id } },
                            selectedWallpaper = wallpaper,
                            onSelectWallpaper = { nw ->
                                wallpaper = nw
                                prefs.edit().putString("wallpaper", nw).apply()
                            },
                            installedApps = apps,
                            onLaunchExternalApp = { a -> w11Launch(context, a.packageName) },
                            onOpenWindow = { id, t, ic, k, u -> openOrFocus(id, t, ic, k, u) }
                        )
                    }
                }
            }

            // قائمة السياق (ضغط مطوّل على سطح المكتب)
            menuPos?.let { pos ->
                Surface(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                pos.x.roundToInt().coerceIn(0, (screenW - 190.dp.roundToPx()).coerceAtLeast(0)),
                                pos.y.roundToInt().coerceIn(0, (screenH - (barH + 160.dp).roundToPx()).coerceAtLeast(0))
                            )
                        }
                        .width(180.dp)
                        .zIndex(97f),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xF22C2C2C),
                    border = BorderStroke(1.dp, W11.Stroke)
                ) {
                    Column(modifier = Modifier.padding(4.dp)) {
                        ContextMenuRow("تحديث") { menuPos = null }
                        ContextMenuRow("تخصيص الخلفية") {
                            openOrFocus("win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
                        }
                        ContextMenuRow("المفكرة") {
                            openOrFocus("win_notes", "المفكرة", "icon_notepad", WindowKind.NOTEPAD)
                        }
                        ContextMenuRow("إظهار سطح المكتب") {
                            for (i in windows.indices) windows[i] = windows[i].copy(isMinimized = true)
                            menuPos = null
                        }
                    }
                }
            }

            // قائمة ابدأ
            AnimatedVisibility(
                visible = panel == W11Panel.START,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(95f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11StartMenu(entries = entries, query = query, onQuery = { query = it }, onExit = onExit)
            }

            // المركز السريع
            AnimatedVisibility(
                visible = panel == W11Panel.QUICK,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(96f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11QuickSettings(
                    volume = vol.toFloat() / maxVol,
                    onVolume = { f ->
                        val t = (f * maxVol).roundToInt().coerceIn(0, maxVol)
                        vol = t
                        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, t, 0) }
                    },
                    brightness = brightness,
                    onBrightness = { b ->
                        brightness = b
                        (context as? Activity)?.window?.let { win ->
                            val lp = win.attributes
                            lp.screenBrightness = b.coerceIn(0.05f, 1f)
                            win.attributes = lp
                        }
                    },
                    battery = battery,
                    charging = charging,
                    onOpenSettings = {
                        openOrFocus("win_settings", "الإعدادات", "icon_settings", WindowKind.SETTINGS)
                    },
                    onSystem = { action -> w11OpenSystem(context, action) }
                )
            }

            // التقويم
            AnimatedVisibility(
                visible = panel == W11Panel.CALENDAR,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(96f),
                enter = fadeIn() + slideInVertically { it / 4 },
                exit = fadeOut() + slideOutVertically { it / 4 }
            ) {
                W11Calendar(time = time, date = date)
            }
        }

        // ───── شريط المهام ─────
        W11Taskbar(
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(100f),
            windows = windows,
            focusedId = focusedId,
            startOpen = panel == W11Panel.START,
            time = time,
            date = date,
            battery = battery,
            charging = charging,
            volIcon = volIcon,
            onStart = { togglePanel(W11Panel.START) },
            onSearch = {
                panel = W11Panel.START
                menuPos = null
            },
            onPinned = { p -> taskbarToggle(p.id, p.title, p.icon, p.kind, p.url) },
            onWindow = { w -> taskbarToggle(w.id, w.title, w.iconName, w.kind, w.url) },
            onTray = { togglePanel(W11Panel.QUICK) },
            onClock = { togglePanel(W11Panel.CALENDAR) },
            onShowDesktop = {
                for (i in windows.indices) windows[i] = windows[i].copy(isMinimized = true)
                panel = W11Panel.NONE
            }
        )
    }
}

// ───────────── شريط المهام ─────────────
@Composable
private fun W11Taskbar(
    windows: List<DesktopWindow>,
    focusedId: String?,
    startOpen: Boolean,
    time: String,
    date: String,
    battery: Int,
    charging: Boolean,
    volIcon: String,
    onStart: () -> Unit,
    onSearch: () -> Unit,
    onPinned: (W11Pinned) -> Unit,
    onWindow: (DesktopWindow) -> Unit,
    onTray: () -> Unit,
    onClock: () -> Unit,
    onShowDesktop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().height(44.dp),
        color = W11.Bar,
        border = BorderStroke(1.dp, Color(0x14FFFFFF))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // المنتصف: ابدأ + بحث + التطبيقات
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (startOpen) Color(0x26FFFFFF) else Color.Transparent)
                        .clickable(onClick = onStart),
                    contentAlignment = Alignment.Center
                ) {
                    StartLogoMark(sizeDp = 18)
                }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1AFFFFFF))
                        .clickable(onClick = onSearch)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔍", fontSize = 11.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("بحث", color = W11.Sub, fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(4.dp))

                W11_PINNED.forEach { p ->
                    val w = windows.firstOrNull { it.id == p.id }
                    W11TaskbarButton(
                        iconName = p.icon,
                        title = p.title,
                        running = w != null,
                        focused = w != null && w.id == focusedId && !w.isMinimized
                    ) { onPinned(p) }
                }
                windows.filter { w -> W11_PINNED.none { it.id == w.id } }.forEach { w ->
                    W11TaskbarButton(
                        iconName = w.iconName,
                        title = w.title,
                        running = true,
                        focused = w.id == focusedId && !w.isMinimized
                    ) { onWindow(w) }
                }
            }

            // اليمين: أيقونات النظام + الساعة
            Row(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onTray)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Win11AssetIcon(name = "icon_network", fallbackText = "NET", modifier = Modifier.size(14.dp))
                    Win11AssetIcon(name = volIcon, fallbackText = "VOL", modifier = Modifier.size(14.dp))
                    DynamicBatteryIndicator(level = battery, isCharging = charging)
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClock)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(time, color = Color.White, fontSize = 11.sp)
                    Text(date, color = Color(0xFFD0D0D0), fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .clickable(onClick = onShowDesktop)
                )
            }
        }
    }
}

@Composable
private fun W11TaskbarButton(
    iconName: String,
    title: String,
    running: Boolean,
    focused: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (focused) Color(0x1FFFFFFF) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Win11AssetIcon(name = iconName, fallbackText = title, modifier = Modifier.size(22.dp))
        if (running) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .width(if (focused) 14.dp else 5.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (focused) W11.Accent else Color(0x99FFFFFF))
            )
        }
    }
}

// ───────────── قائمة ابدأ ─────────────
@Composable
private fun W11AppIcon(entry: W11Entry, size: Dp) {
    val d = entry.drawable
    if (d != null) {
        val bmp = remember(d) { runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = entry.label, modifier = Modifier.size(size))
        } else {
            Spacer(modifier = Modifier.size(size))
        }
    } else {
        Win11AssetIcon(name = entry.iconName ?: "", fallbackText = entry.label, modifier = Modifier.size(size))
    }
}

@Composable
private fun W11StartMenu(
    entries: List<W11Entry>,
    query: String,
    onQuery: (String) -> Unit,
    onExit: () -> Unit
) {
    var showAll by remember { mutableStateOf(false) }
    val listMode = showAll || query.isNotBlank()
    val shown = remember(entries, query) {
        if (query.isBlank()) entries else entries.filter { it.label.contains(query, ignoreCase = true) }
    }

    Surface(
        modifier = Modifier.width(400.dp).height(290.dp),
        shape = RoundedCornerShape(12.dp),
        color = W11.Panel,
        border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp)) {
                // البحث
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1AFFFFFF))
                        .border(1.dp, W11.Stroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔍", fontSize = 11.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text("ابحث عن التطبيقات", color = W11.Sub, fontSize = 12.sp)
                                }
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
                    Text(
                        if (listMode) "كل التطبيقات" else "المثبّتة",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (showAll) "رجوع ›" else "كل التطبيقات ›",
                        color = W11.Accent,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                showAll = !showAll
                                onQuery("")
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))

                if (listMode) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(shown) { e ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { e.onClick() }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                W11AppIcon(e, 22.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(e.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries) { e ->
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { e.onClick() }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                W11AppIcon(e, 28.dp)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    e.label,
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // الشريط السفلي: المستخدم + الطاقة
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(Color(0x33000000))
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF0078D4)),
                        contentAlignment = Alignment.Center
                    ) { Text("👤", fontSize = 12.sp) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("المستخدم", color = Color.White, fontSize = 11.sp)
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onExit() },
                    contentAlignment = Alignment.Center
                ) { Text("⏻", color = Color.White, fontSize = 15.sp) }
            }
        }
    }
}

// ───────────── المركز السريع ─────────────
@Composable
private fun W11QuickSettings(
    volume: Float,
    onVolume: (Float) -> Unit,
    brightness: Float,
    onBrightness: (Float) -> Unit,
    battery: Int,
    charging: Boolean,
    onOpenSettings: () -> Unit,
    onSystem: (String) -> Unit
) {
    val tiles = listOf(
        Triple("الواي فاي", "📶", Settings.ACTION_WIFI_SETTINGS),
        Triple("البلوتوث", "🔷", Settings.ACTION_BLUETOOTH_SETTINGS),
        Triple("وضع الطيران", "✈️", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        Triple("توفير الطاقة", "🔋", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        Triple("الموقع", "📍", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        Triple("العرض", "🖥️", Settings.ACTION_DISPLAY_SETTINGS)
    )
    val sliderColors = SliderDefaults.colors(
        thumbColor = W11.Accent,
        activeTrackColor = W11.Accent,
        inactiveTrackColor = Color(0x33FFFFFF)
    )

    Surface(
        modifier = Modifier.width(300.dp),
        shape = RoundedCornerShape(12.dp),
        color = W11.Panel,
        border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tiles.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (label, glyph, action) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(W11.Card)
                                .border(1.dp, W11.Stroke, RoundedCornerShape(8.dp))
                                .clickable { onSystem(action) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(glyph, fontSize = 16.sp)
                            Text(label, color = Color.White, fontSize = 9.sp, maxLines = 1)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("☀", color = Color.White, fontSize = 14.sp)
                Slider(
                    value = brightness,
                    onValueChange = onBrightness,
                    valueRange = 0.05f..1f,
                    colors = sliderColors,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔊", fontSize = 14.sp)
                Slider(
                    value = volume,
                    onValueChange = onVolume,
                    valueRange = 0f..1f,
                    colors = sliderColors,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (charging) "🔋 $battery% ⚡" else "🔋 $battery%",
                    color = if (charging) Color(0xFF6CCB5F) else Color.White,
                    fontSize = 11.sp
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenSettings() },
                    contentAlignment = Alignment.Center
                ) { Text("⚙", color = Color.White, fontSize = 15.sp) }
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
        modifier = Modifier.width(290.dp),
        shape = RoundedCornerShape(12.dp),
        color = W11.Panel,
        border = BorderStroke(1.dp, W11.Stroke)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(time, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(date, color = W11.Sub, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("ح", "ن", "ث", "ر", "خ", "ج", "س").forEach {
                    Text(
                        it,
                        color = W11.Sub,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            rows.forEach { r ->
                Row(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    for (i in 0 until 7) {
                        val d = r.getOrNull(i) ?: 0
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (d > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (d == today) W11.Accent else Color.Transparent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "$d",
                                        color = if (d == today) Color.Black else Color.White,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ───────────── دوال مساعدة ─────────────
private fun w11Time(): String =
    runCatching { SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()) }.getOrDefault("")

private fun w11Date(): String =
    runCatching { SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date()) }.getOrDefault("")

private fun w11OpenSystem(context: Context, action: String) {
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun w11Launch(context: Context, pkg: String) {
    runCatching {
        val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}

@Suppress("DEPRECATION")
private fun w11LoadApps(context: Context): List<InstalledAppItem> = runCatching {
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
