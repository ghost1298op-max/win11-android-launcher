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
import android.view.WindowManager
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class Panel { NONE, START, QUICK, CLOCK, WIDGETS }
private class Entry(val key: String, val label: String, val icon: String?, val drawable: Drawable?, val pkg: String?, val b: W11Builtin?)
private class Ctx(val kind: String, val pos: Offset?, val key: String = "")

@Composable
fun Win11DesktopV2(onExitLauncher: () -> Unit) {
    val context = LocalContext.current
    val p = remember { W11Prefs(context.getSharedPreferences("win11_launcher_prefs", Context.MODE_PRIVATE)) }
    val base = LocalDensity.current
    remember(p.accent.v) { w11SetAccent(p.accent.v) }
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalDensity provides Density(base.density * p.uiScale.v, base.fontScale * p.textScale.v)
    ) { Root(p, onExitLauncher) }
}

@Composable
private fun Pop(visible: Boolean, anim: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    if (anim) {
        AnimatedVisibility(
            visible = visible, modifier = modifier,
            enter = fadeIn() + slideInVertically { it / 4 }, exit = fadeOut() + slideOutVertically { it / 4 }
        ) { content() }
    } else if (visible) {
        Box(modifier = modifier) { content() }
    }
}

@Composable
private fun Root(p: W11Prefs, onExit: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val env = remember { W11Env(p) }
    val wins = env.wins
    val audio = remember { runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull() }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var ctx by remember { mutableStateOf<Ctx?>(null) }
    var query by remember { mutableStateOf("") }
    var zc by remember { mutableFloatStateOf(20f) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var curDesk by remember { mutableIntStateOf(0) }
    var deskCount by remember { mutableIntStateOf(1) }
    var taskView by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<Pair<String, String>?>(null) }
    val maxVol = remember(audio) { runCatching { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }.getOrDefault(15).coerceAtLeast(1) }

    // ── خدمات خلفية ──
    LaunchedEffect(audio) {
        while (true) {
            runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC)?.let { env.volume = it.toFloat() / maxVol } }
            delay(1500L)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            env.status = withContext(Dispatchers.IO) { w11ReadStatus(context) }
            env.notifAccess = runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
            }.getOrDefault(false)
            env.hasFiles = w11HasAllFiles()
            delay(2500L)
        }
    }
    var appsTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(appsTick) { env.apps = withContext(Dispatchers.IO) { w11LoadApps(context) } }
    DisposableEffect(context) {
        val rc = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { appsTick++ } }
        runCatching {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            }
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(rc, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION") context.registerReceiver(rc, f)
            }
        }
        onDispose { runCatching { context.unregisterReceiver(rc) } }
    }
    LaunchedEffect(W11Home.tick) {
        if (W11Home.tick > 0) { panel = Panel.NONE; ctx = null; taskView = false }
    }
    LaunchedEffect(p.h24.v) {
        while (true) {
            val loc = Locale.getDefault()
            env.time = runCatching { SimpleDateFormat(if (p.h24.v) "HH:mm" else "h:mm a", loc).format(Date()) }.getOrDefault("")
            env.date = runCatching { SimpleDateFormat("yyyy/MM/dd", loc).format(Date()) }.getOrDefault("")
            delay(10_000L)
        }
    }
    LaunchedEffect(p.keepOn.v) {
        (context as? Activity)?.window?.let {
            if (p.keepOn.v) it.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else it.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    DisposableEffect(context) {
        fun read(i: Intent?) {
            if (i == null) return
            val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (lv >= 0) env.battery = (lv * 100f / sc).roundToInt()
            val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            env.charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        }
        val rc = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { read(i) } }
        runCatching {
            val f = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(rc, f, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") context.registerReceiver(rc, f)
            read(sticky)
        }
        onDispose { runCatching { context.unregisterReceiver(rc) } }
    }

    // ── قياسات ──
    val barDp = when (p.tbSize.v) { 0 -> 34.dp; 2 -> 48.dp; else -> 40.dp }
    val barPx = with(density) { barDp.toPx() }
    val deskH = (area.height - barPx).coerceAtLeast(0f)
    fun nextZ(): Float { zc += 1f; return zc }

    fun fracs(id: String, kind: WindowKind): Pair<Float, Float> = when {
        id == "win_paint" -> 0.82f to 0.94f
        id == "win_calc" -> 0.30f to 0.94f
        id == "win_cmd" -> 0.64f to 0.84f
        id == "win_tasks" -> 0.50f to 0.80f
        id == "win_calendar" -> 0.56f to 0.94f
        id == "win_photos" -> 0.80f to 0.94f
        id == "win_player" -> 0.66f to 0.92f
        id == "win_games" -> 0.60f to 0.94f
        kind == WindowKind.SETTINGS -> 0.76f to 0.94f
        kind == WindowKind.NOTEPAD -> 0.60f to 0.84f
        else -> 0.82f to 0.94f
    }

    fun openWin(id: String, title: String, icon: String, kind: WindowKind, url: String) {
        val ex = wins.firstOrNull { it.id == id }
        if (ex != null) { ex.minimized = false; ex.z = nextZ(); curDesk = ex.desk }
        else {
            val (fw, fh) = fracs(id, kind)
            val sz = Size(area.width * fw, deskH * fh)
            val shift = (wins.size % 4) * with(density) { 16.dp.toPx() }
            val w = W11Win(
                id, title, icon, kind, url,
                Offset(((area.width - sz.width) / 2f + shift).coerceAtLeast(0f), ((deskH - sz.height) / 2f + shift / 2f).coerceAtLeast(0f)),
                sz, nextZ()
            )
            w.desk = curDesk
            w.maximized = p.openMax.v
            wins.add(w)
        }
        panel = Panel.NONE; ctx = null; taskView = false
    }

    fun openBuiltin(key: String) {
        val b = W11_BUILTIN.firstOrNull { it.key == key } ?: return
        p.recent.front(key, 10)
        openWin(key.removePrefix("b:"), p.names.get(key, b.title), b.icon, b.kind, b.url)
    }
    fun launchPkg(pkg: String) {
        p.recent.front(pkg, 10); panel = Panel.NONE; ctx = null
        val b = if (p.appWindows.v && area.width > 0) {
            val aw = area.width
            val ah = deskH.toInt()
            android.graphics.Rect((aw * 0.10f).toInt(), (ah * 0.05f).toInt(), (aw * 0.90f).toInt(), (ah * 0.95f).toInt())
        } else null
        w11Launch(context, pkg, b)
    }
    fun minimizeAll() { wins.forEach { it.minimized = true }; panel = Panel.NONE; ctx = null }

    fun snap(w: W11Win, code: Int) {
        val aw = area.width.toFloat(); val hw = aw / 2f; val hh = deskH / 2f
        val r = when (code) {
            0 -> floatArrayOf(0f, 0f, hw, deskH); 1 -> floatArrayOf(hw, 0f, hw, deskH)
            2 -> floatArrayOf(0f, 0f, aw, hh); 3 -> floatArrayOf(0f, hh, aw, hh)
            4 -> floatArrayOf(0f, 0f, hw, hh); 5 -> floatArrayOf(hw, 0f, hw, hh)
            6 -> floatArrayOf(0f, hh, hw, hh); else -> floatArrayOf(hw, hh, hw, hh)
        }
        w.maximized = false; w.minimized = false
        w.offset = Offset(r[0], r[1]); w.size = Size(r[2], r[3]); w.z = nextZ()
    }
    fun closeDesk(d: Int) {
        if (deskCount <= 1) return
        wins.forEach { w -> w.desk = if (w.desk == d) 0 else if (w.desk > d) w.desk - 1 else w.desk }
        deskCount -= 1
        curDesk = if (curDesk == d) 0 else if (curDesk > d) curDesk - 1 else curDesk
    }

    // ── ربط الدوال بالبيئة ──
    env.onVolume = { f ->
        val t = (f * maxVol).roundToInt().coerceIn(0, maxVol)
        env.volume = t.toFloat() / maxVol
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, t, 0) }
    }
    env.onBrightness = { b ->
        env.brightness = b
        (context as? Activity)?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = b.coerceIn(0.05f, 1f); w.attributes = lp }
    }
    env.onSystem = { a -> w11OpenSystem(context, a) }
    env.onPanel = { a -> w11OpenPanel(context, a) }
    env.onLaunch = { launchPkg(it) }
    env.openBuiltin = { openBuiltin(it) }
    env.closeWin = { wins.remove(it) }
    env.focusWin = { w -> w.minimized = false; w.z = nextZ(); curDesk = w.desk }
    env.onRename = { k, l -> rename = k to l }
    env.onExit = onExit

    // ── عناصر (تطبيقات اللانشر + تطبيقات الهاتف) بأسماء قابلة للتعديل ──
    val names = p.names.map.toMap()
    val entries = remember(env.apps, names) {
        W11_BUILTIN.map { b -> Entry(b.key, names[b.key] ?: b.title, b.icon, null, null, b) } +
            env.apps.map { a -> Entry(a.packageName, names[a.packageName] ?: a.label, null, a.icon, a.packageName, null) }
    }
    val byKey = remember(entries) { entries.associateBy { it.key } }
    fun launch(e: Entry) { if (e.b != null) openBuiltin(e.key) else launchPkg(e.pkg ?: return) }

    val focusedId = wins.filter { !it.minimized && it.desk == curDesk }.maxByOrNull { it.z }?.id
    fun barToggle(e: Entry) {
        val b = e.b
        if (b == null) { launch(e); return }
        val id = b.key.removePrefix("b:")
        val w = wins.firstOrNull { it.id == id }
        if (w != null && !w.minimized && id == focusedId) { w.minimized = true; panel = Panel.NONE } else openBuiltin(b.key)
    }

    fun appMenu(e: Entry): List<Pair<String, () -> Unit>> {
        val l = mutableListOf<Pair<String, () -> Unit>>()
        l.add("فتح" to { launch(e) })
        l.add("إعادة تسمية" to { rename = e.key to e.label; ctx = null })
        if (e.b == null) l.add((if (p.startPins.has(e.key)) "إلغاء التثبيت من ابدأ" else "تثبيت في ابدأ") to { p.startPins.toggle(e.key); ctx = null })
        l.add((if (p.tbPins.has(e.key)) "إلغاء التثبيت من الشريط" else "تثبيت على شريط المهام") to { p.tbPins.toggle(e.key); ctx = null })
        l.add((if (p.deskPins.has(e.key)) "إزالة من سطح المكتب" else "تثبيت على سطح المكتب") to { p.deskPins.toggle(e.key); ctx = null })
        val pk = e.pkg
        if (pk != null) {
            l.add("معلومات التطبيق" to { w11OpenAppInfo(context, pk); ctx = null })
            l.add("إلغاء التثبيت" to { w11Uninstall(context, pk); ctx = null })
        }
        return l
    }
    fun openSettings(page: String) { env.page = page; openBuiltin("b:win_settings") }
    fun menuFor(c: Ctx): List<Pair<String, () -> Unit>> = when (c.kind) {
        "desktop" -> listOf(
            "تخصيص" to { openSettings("personal") },
            "مستكشف الملفات" to { openBuiltin("b:win_pc") },
            "موجه الأوامر" to { openBuiltin("b:win_cmd") },
            "عرض المهام" to { taskView = true; ctx = null },
            "إظهار سطح المكتب" to { minimizeAll() }
        )
        "startbtn" -> listOf(
            "مستكشف الملفات" to { openBuiltin("b:win_pc") },
            "الإعدادات" to { openSettings("home") },
            "إدارة المهام" to { openBuiltin("b:win_tasks") },
            "موجه الأوامر" to { openBuiltin("b:win_cmd") },
            "عرض المهام" to { taskView = true; ctx = null },
            "إظهار سطح المكتب" to { minimizeAll() },
            "إغلاق اللانشر" to { onExit() }
        )
        "bar" -> listOf(
            "إعدادات شريط المهام" to { openSettings("personal") },
            "إدارة المهام" to { openBuiltin("b:win_tasks") },
            "إظهار سطح المكتب" to { minimizeAll() }
        )
        else -> byKey[c.key]?.let { appMenu(it) } ?: emptyList()
    }

    val gradient = Brush.linearGradient(listOf(Color(0xFF0B2A6B), Color(0xFF1E6FD9), Color(0xFF6FB7FF)))
    val wall = remember(p.wallpaper.v, area.width > 0, p.safeMode.v) {
        if (p.safeMode.v || area.width == 0) null else W11Img.get(context, p.wallpaper.v, maxOf(area.width, 900))
    }

    Box(modifier = Modifier.fillMaxSize().background(gradient).onSizeChanged { area = it }) {
        if (wall != null) {
            Image(
                bitmap = wall, contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = when (p.fit.v) { 0 -> ContentScale.Crop; 1 -> ContentScale.Fit; else -> ContentScale.FillBounds }
            )
        }
        Box(
            modifier = Modifier.fillMaxSize().padding(bottom = barDp).pointerInput(Unit) {
                detectTapGestures(
                    onTap = { panel = Panel.NONE; ctx = null },
                    onLongPress = { pos -> panel = Panel.NONE; ctx = Ctx("desktop", pos) }
                )
            }
        ) {
            if (p.deskIcons.v) {
                val isz = when (p.deskIconSize.v) { 0 -> 28.dp; 2 -> 44.dp; else -> 36.dp }
                Column(modifier = Modifier.align(Alignment.TopStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    p.deskPins.items.mapNotNull { byKey[it] }.forEach { e ->
                        DeskIcon(e, isz, { launch(e) }, { ctx = Ctx("deskicon", null, e.key) })
                    }
                }
            }
            wins.toList().forEach { w ->
                key(w.id) {
                    W11Window(
                        win = w, focused = w.id == focusedId, visible = !w.minimized && w.desk == curDesk,
                        areaW = area.width.toFloat(), areaH = deskH,
                        onFocus = { w.z = nextZ() }, onClose = { wins.remove(w) },
                        onSnap = { c -> snap(w, c) }, env = env
                    )
                }
            }
            val c = ctx
            if (c != null) {
                val items = menuFor(c)
                val pos = c.pos
                MenuPanel(
                    items = items,
                    modifier = if (c.kind == "desktop" && pos != null)
                        Modifier.offset {
                            IntOffset(
                                pos.x.roundToInt().coerceIn(0, (area.width - 210.dp.roundToPx()).coerceAtLeast(0)),
                                pos.y.roundToInt().coerceIn(0, (deskH.toInt() - (items.size * 34 + 16).dp.roundToPx()).coerceAtLeast(0))
                            )
                        }.zIndex(90002f)
                    else Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(90002f)
                )
            }
            val anim = p.animations.v && !p.safeMode.v
            Pop(panel == Panel.START, anim, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).zIndex(90000f)) {
                StartMenu(
                    entries = entries, pinned = W11_BUILTIN.mapNotNull { byKey[it.key] } + p.startPins.items.mapNotNull { byKey[it] },
                    recent = p.recent.items.mapNotNull { byKey[it] }.take(6), p = p, query = query, onQuery = { query = it },
                    onLaunch = { e -> launch(e) }, onLong = { e -> ctx = Ctx("app", null, e.key) },
                    onSettings = { openSettings("home") }, onAccount = { openSettings("accounts") },
                    onPage = { pg -> openSettings(pg) }, onExit = onExit,
                    width = with(density) { minOf((area.width - 16.dp.toPx()).toInt(), 540.dp.roundToPx()).toDp() },
                    height = with(density) { minOf((deskH - 12.dp.toPx()).toInt(), 360.dp.roundToPx()).toDp() }
                )
            }
            Pop(panel == Panel.QUICK, anim, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(90001f)) {
                QuickSettings(env, p, { openSettings("system") }, { openSettings("network") })
            }
            Pop(panel == Panel.CLOCK, anim, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).zIndex(90001f)) {
                ClockPanel(env, with(density) { (deskH - 12.dp.toPx()).toDp() }) { openSettings("privacy") }
            }
            Pop(panel == Panel.WIDGETS, anim, Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp).zIndex(90001f)) {
                Widgets(env)
            }
        }
        if (taskView) {
            TaskView(
                modifier = Modifier.fillMaxSize().padding(bottom = barDp).zIndex(99f),
                wins = wins.filter { it.desk == curDesk }, deskCount = deskCount, cur = curDesk,
                onPick = { w -> env.focusWin(w); taskView = false }, onCloseWin = { wins.remove(it) },
                onSwitch = { curDesk = it }, onNew = { deskCount += 1; curDesk = deskCount - 1 },
                onCloseDesk = { closeDesk(it) }, onDismiss = { taskView = false }
            )
        }
        Taskbar(
            env = env, p = p, barDp = barDp,
            pinned = p.tbPins.items.mapNotNull { byKey[it] },
            wins = wins.filter { it.desk == curDesk }, focusedId = focusedId, startOpen = panel == Panel.START,
            onStart = { panel = if (panel == Panel.START) Panel.NONE else Panel.START; ctx = null; query = "" },
            onStartLong = { panel = Panel.NONE; ctx = Ctx("startbtn", null) },
            onBarLong = { panel = Panel.NONE; ctx = Ctx("bar", null) },
            onSearch = { panel = Panel.START; ctx = null },
            onTaskView = { taskView = !taskView; panel = Panel.NONE; ctx = null },
            onWidgets = { panel = if (panel == Panel.WIDGETS) Panel.NONE else Panel.WIDGETS; ctx = null },
            onPinned = { e -> barToggle(e) },
            onWin = { w -> if (!w.minimized && w.id == focusedId) w.minimized = true else env.focusWin(w) },
            onTray = { panel = if (panel == Panel.QUICK) Panel.NONE else Panel.QUICK; ctx = null },
            onClock = { panel = if (panel == Panel.CLOCK) Panel.NONE else Panel.CLOCK; ctx = null },
            onShowDesktop = { minimizeAll() },
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(100f)
        )
        val rn = rename
        if (rn != null) {
            Box(modifier = Modifier.fillMaxSize().zIndex(200000f)) {
                W11NameDialog("إعادة تسمية", rn.second, "حفظ", onOk = { n -> p.names.set(rn.first, n); rename = null }, onDismiss = { rename = null })
            }
        }
    }
}

// ───────────── أجزاء الواجهة ─────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeskIcon(e: Entry, isz: Dp, onClick: () -> Unit, onLong: () -> Unit) {
    Column(
        modifier = Modifier.width(isz + 30.dp).clip(RoundedCornerShape(6.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EIcon(e, isz)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            e.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = TextStyle(shadow = Shadow(Color.Black, Offset(1f, 1f), 4f))
        )
    }
}

@Composable
private fun EIcon(e: Entry, size: Dp) {
    if (e.drawable != null || e.pkg != null) W11DrawableImage(e.drawable, size, e.pkg)
    else W11IconCompat(e.icon ?: "", e.label, Modifier.size(size))
}

@Composable
private fun MenuPanel(items: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.width(210.dp), shape = RoundedCornerShape(8.dp), color = Color(0xF22C2C2C), border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.padding(4.dp)) { items.forEach { (l, a) -> W11ListItem(l, onClick = a) } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Taskbar(
    env: W11Env, p: W11Prefs, barDp: Dp, pinned: List<Entry>, wins: List<W11Win>, focusedId: String?, startOpen: Boolean,
    onStart: () -> Unit, onStartLong: () -> Unit, onBarLong: () -> Unit, onSearch: () -> Unit, onTaskView: () -> Unit,
    onWidgets: () -> Unit, onPinned: (Entry) -> Unit, onWin: (W11Win) -> Unit, onTray: () -> Unit, onClock: () -> Unit,
    onShowDesktop: () -> Unit, modifier: Modifier = Modifier
) {
    val barLong by rememberUpdatedState(onBarLong)
    val btn = barDp - 6.dp
    val ic = (barDp - 18.dp).coerceAtLeast(16.dp)
    Surface(modifier = modifier.fillMaxWidth().height(barDp), color = W11.Bar, border = BorderStroke(1.dp, Color(0x14FFFFFF))) {
        Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { barLong() }) }) {
            if (p.showWidgets.v) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp).clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onWidgets).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) { Text("🔋 ${env.battery}%", color = Color.White, fontSize = 11.sp) }
            }
            Row(
                modifier = Modifier.align(if (p.tbCenter.v) Alignment.Center else Alignment.CenterStart)
                    .padding(start = if (p.tbCenter.v || p.showWidgets.v.not()) 0.dp else 80.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(btn).clip(RoundedCornerShape(6.dp))
                        .background(if (startOpen) Color(0x26FFFFFF) else Color.Transparent)
                        .combinedClickable(onClick = onStart, onLongClick = onStartLong),
                    contentAlignment = Alignment.Center
                ) { StartLogoMark(sizeDp = (ic.value * 0.9f).toInt()) }
                if (p.showSearch.v) {
                    Row(
                        modifier = Modifier.height(btn - 4.dp).clip(RoundedCornerShape(50)).background(Color(0x1AFFFFFF))
                            .clickable(onClick = onSearch).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) { Text("🔍 بحث", color = W11.Sub, fontSize = 11.sp) }
                }
                if (p.showTaskView.v) {
                    Box(modifier = Modifier.size(btn).clip(RoundedCornerShape(6.dp)).clickable(onClick = onTaskView), contentAlignment = Alignment.Center) {
                        Text("⧉", color = Color.White, fontSize = 17.sp)
                    }
                }
                pinned.forEach { e ->
                    val id = e.b?.key?.removePrefix("b:")
                    val w = if (id != null) wins.firstOrNull { it.id == id } else null
                    TbButton(e, btn, ic, w != null, w != null && w.id == focusedId && !w.minimized) { onPinned(e) }
                }
                wins.filter { w -> pinned.none { it.b?.key?.removePrefix("b:") == w.id } }.forEach { w ->
                    Box(
                        modifier = Modifier.size(btn).clip(RoundedCornerShape(6.dp))
                            .background(if (w.id == focusedId && !w.minimized) Color(0x1FFFFFFF) else Color.Transparent)
                            .clickable { onWin(w) },
                        contentAlignment = Alignment.Center
                    ) {
                        W11IconCompat(w.iconName, w.title, Modifier.size(ic))
                        Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).width(8.dp).height(3.dp)
                            .clip(RoundedCornerShape(2.dp)).background(W11.Accent))
                    }
                }
            }
            Row(modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onTray).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    W11IconCompat(
                        when { env.status.wifi -> "icon_network"; env.status.cellular -> "icon_network_signal"; else -> "icon_network_off" },
                        "NET", Modifier.size(14.dp)
                    )
                    W11IconCompat(
                        when { env.volume <= 0f -> "icon_vol_mute"; env.volume < 0.26f -> "icon_vol_low"; env.volume < 0.67f -> "icon_vol_mid"; else -> "icon_vol_high" },
                        "VOL", Modifier.size(14.dp)
                    )
                    DynamicBatteryIndicator(level = env.battery, isCharging = env.charging)
                }
                val n = W11Notifs.items.size
                if (n > 0 && p.notifBadge.v) Text("🔔$n", color = W11.Accent, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClock).padding(horizontal = 8.dp, vertical = 1.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(env.time, color = Color.White, fontSize = 11.sp, lineHeight = 12.sp)
                    Text(env.date, color = Color(0xFFD0D0D0), fontSize = 9.sp, lineHeight = 10.sp)
                }
                Box(modifier = Modifier.width(6.dp).fillMaxHeight().clickable(onClick = onShowDesktop))
            }
        }
    }
}

@Composable
private fun TbButton(e: Entry, btn: Dp, ic: Dp, running: Boolean, focused: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(btn).clip(RoundedCornerShape(6.dp)).background(if (focused) Color(0x1FFFFFFF) else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        EIcon(e, ic)
        if (running) {
            Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).width(if (focused) 14.dp else 5.dp).height(3.dp)
                .clip(RoundedCornerShape(2.dp)).background(if (focused) W11.Accent else Color(0x99FFFFFF)))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StartMenu(
    entries: List<Entry>, pinned: List<Entry>, recent: List<Entry>, p: W11Prefs, query: String, onQuery: (String) -> Unit,
    onLaunch: (Entry) -> Unit, onLong: (Entry) -> Unit, onSettings: () -> Unit, onAccount: () -> Unit,
    onPage: (String) -> Unit, onExit: () -> Unit, width: Dp, height: Dp
) {
    var showAll by remember { mutableStateOf(false) }
    val searching = query.isNotBlank()
    val found = remember(entries, query) { if (searching) entries.filter { it.label.contains(query, ignoreCase = true) } else emptyList() }
    val pages = if (searching) W11_SETTING_PAGES.filter { it.third.contains(query, ignoreCase = true) } else emptyList()
    Surface(modifier = Modifier.width(width).height(height), shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x1AFFFFFF))
                        .border(1.dp, W11.Stroke, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🔍", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp), cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (query.isEmpty()) Text("ابحث عن التطبيقات والإعدادات", color = W11.Sub, fontSize = 12.sp); inner() } }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                when {
                    searching -> LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(pages) { (k, g, l) -> W11ListItem("$g  $l (إعدادات)") { onPage(k) } }
                        items(found) { e -> StartRow(e, onLaunch, onLong) }
                    }
                    showAll -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("كل التطبيقات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("رجوع ›", color = W11.Accent, fontSize = 12.sp, modifier = Modifier.clickable { showAll = false })
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(entries) { e -> StartRow(e, onLaunch, onLong) }
                        }
                    }
                    else -> Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المثبّتة", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("كل التطبيقات ›", color = W11.Accent, fontSize = 12.sp, modifier = Modifier.clickable { showAll = true })
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        pinned.chunked(p.startCols.v).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                row.forEach { e -> Box(modifier = Modifier.weight(1f)) { StartCell(e, onLaunch, onLong) } }
                                repeat(p.startCols.v - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                        if (p.showRecent.v && recent.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("موصى به", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(4.dp))
                            recent.chunked(2).forEach { row ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    row.forEach { e -> Box(modifier = Modifier.weight(1f)) { StartRow(e, onLaunch, onLong) } }
                                    if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp).background(Color(0x33000000)).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onAccount).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(W11.AccentFill), contentAlignment = Alignment.Center) {
                        Text(p.userName.v.take(1), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(p.userName.v, color = Color.White, fontSize = 12.sp)
                }
                Row {
                    Box(modifier = Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).clickable { onSettings() }, contentAlignment = Alignment.Center) { Text("⚙", color = Color.White, fontSize = 16.sp) }
                    Box(modifier = Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).clickable { onExit() }, contentAlignment = Alignment.Center) { Text("⏻", color = Color.White, fontSize = 16.sp) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StartCell(e: Entry, onLaunch: (Entry) -> Unit, onLong: (Entry) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).combinedClickable(onClick = { onLaunch(e) }, onLongClick = { onLong(e) }).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EIcon(e, 34.dp)
        Spacer(modifier = Modifier.height(3.dp))
        Text(e.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StartRow(e: Entry, onLaunch: (Entry) -> Unit, onLong: (Entry) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).combinedClickable(onClick = { onLaunch(e) }, onLongClick = { onLong(e) }).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EIcon(e, 24.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Text(e.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RowScope.Tile(label: String, glyph: String, active: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(8.dp)).background(if (active) W11.Accent else W11.Card)
            .border(1.dp, if (active) Color.Transparent else W11.Stroke, RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(glyph, fontSize = 16.sp)
        Text(label, color = if (active) Color.Black else Color.White, fontSize = 9.sp, maxLines = 1)
    }
}

@Composable
private fun QuickSettings(env: W11Env, p: W11Prefs, onSystem: () -> Unit, onNet: () -> Unit) {
    val s = env.status
    Surface(modifier = Modifier.width(310.dp), shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile("الواي فاي", "📶", s.wifi) { env.onPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
                Tile("البلوتوث", "🔷", s.bluetooth) { env.onSystem(Settings.ACTION_BLUETOOTH_SETTINGS) }
                Tile("وضع الطيران", "✈️", s.airplane) { env.onPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile("توفير الطاقة", "🔋", s.powerSave) { onSystem() }
                Tile("الموقع", "📍", s.location) { env.onSystem(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
                Tile("إبقاء الشاشة", "🖥️", p.keepOn.v) { p.keepOn.v = !p.keepOn.v }
            }
            W11SliderRow("☀", env.brightness, 0.05f..1f) { env.onBrightness(it) }
            W11SliderRow("🔊", env.volume, 0f..1f) { env.onVolume(it) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("🔋 ${env.battery}%" + if (env.charging) " ⚡" else "", color = if (env.charging) Color(0xFF6CCB5F) else Color.White, fontSize = 11.sp)
                Row {
                    Box(modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).clickable { onNet() }, contentAlignment = Alignment.Center) { Text("📡", fontSize = 15.sp) }
                    Box(modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).clickable { onSystem() }, contentAlignment = Alignment.Center) { Text("⚙", color = Color.White, fontSize = 16.sp) }
                }
            }
        }
    }
}

@Composable
private fun Widgets(env: W11Env) {
    Surface(modifier = Modifier.width(260.dp), shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(env.time, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(env.date, color = W11.Sub, fontSize = 12.sp)
            W11Card {
                Text("البطارية ${env.battery}%", color = Color.White, fontSize = 12.sp)
                W11Bar(env.battery / 100f, Color(0xFF6CCB5F))
            }
            W11Card {
                Text(if (env.status.wifi) "📶 متصل بالواي فاي" else if (env.status.cellular) "📶 بيانات الجوال" else "📵 غير متصل", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CalendarCard(time: String, date: String) {
    val now = remember { Calendar.getInstance() }
    val today = now.get(Calendar.DAY_OF_MONTH)
    val offset = remember { (now.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }.get(Calendar.DAY_OF_WEEK) - 1 }
    val dayCount = now.getActualMaximum(Calendar.DAY_OF_MONTH)
    val title = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(now.time) }
    val rows = (List(offset) { 0 } + (1..dayCount).toList()).chunked(7)
    Surface(modifier = Modifier.width(280.dp), shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(time, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("$date  •  $title", color = W11.Sub, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("ح", "ن", "ث", "ر", "خ", "ج", "س").forEach { Text(it, color = W11.Sub, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
            rows.forEach { r ->
                Row(modifier = Modifier.fillMaxWidth().height(25.dp)) {
                    for (i in 0 until 7) {
                        val d = r.getOrNull(i) ?: 0
                        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (d > 0) Box(modifier = Modifier.size(23.dp).clip(CircleShape).background(if (d == today) W11.Accent else Color.Transparent), contentAlignment = Alignment.Center) {
                                Text("$d", color = if (d == today) Color.Black else Color.White, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockPanel(env: W11Env, maxH: Dp, onGrant: () -> Unit) {
    val ctx = LocalContext.current
    val list = W11Notifs.items
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        Surface(modifier = Modifier.width(280.dp).height(maxH), shape = RoundedCornerShape(12.dp), color = W11.Panel, border = BorderStroke(1.dp, W11.Stroke)) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("الإشعارات", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (list.isNotEmpty()) Text("مسح الكل", color = W11.Accent, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { W11Notifs.dismissAll() }.padding(6.dp))
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (!env.notifAccess) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text("لعرض الإشعارات هنا: 1) معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيّدة 2) منح الوصول.", color = W11.Sub, fontSize = 10.sp)
                        W11Btn("1) معلومات التطبيق") { w11OpenAppInfo(ctx, ctx.packageName) }
                        W11Btn("2) منح الوصول", primary = true) { env.onSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                    }
                } else if (list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("لا توجد إشعارات جديدة", color = W11.Sub, fontSize = 12.sp) }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.key }) { n ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(W11.Card)
                                    .clickable { W11Notifs.open(n); if (n.clearable) W11Notifs.dismiss(n) }.padding(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                W11DrawableImage(n.icon, 20.dp, n.pkg)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(n.app, color = W11.Sub, fontSize = 10.sp, maxLines = 1)
                                    if (n.title.isNotEmpty()) Text(n.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (n.text.isNotEmpty()) Text(n.text, color = Color(0xFFD0D0D0), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (n.clearable) Text("✕", color = W11.Sub, fontSize = 12.sp, modifier = Modifier.clickable { W11Notifs.dismiss(n) }.padding(4.dp))
                            }
                        }
                    }
                }
            }
        }
        CalendarCard(env.time, env.date)
    }
}

@Composable
private fun TaskView(
    modifier: Modifier, wins: List<W11Win>, deskCount: Int, cur: Int, onPick: (W11Win) -> Unit, onCloseWin: (W11Win) -> Unit,
    onSwitch: (Int) -> Unit, onNew: () -> Unit, onCloseDesk: (Int) -> Unit, onDismiss: () -> Unit
) {
    Box(modifier = modifier.background(Color(0xCC000000)).pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (wins.isEmpty()) Text("لا توجد نوافذ مفتوحة في سطح المكتب هذا", color = W11.Sub, fontSize = 13.sp)
                else Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    wins.forEach { w ->
                        Surface(modifier = Modifier.width(160.dp).height(108.dp).clickable { onPick(w) }, shape = RoundedCornerShape(8.dp), color = Color(0xFF2B2B2B), border = BorderStroke(1.dp, W11.Stroke)) {
                            Column {
                                Row(modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    W11IconCompat(w.iconName, w.title, Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(w.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("✕", color = W11.Sub, fontSize = 12.sp, modifier = Modifier.clickable { onCloseWin(w) }.padding(4.dp))
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { W11IconCompat(w.iconName, w.title, Modifier.size(44.dp)) }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until deskCount) {
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (i == cur) W11.AccentFill else Color(0x33FFFFFF)).clickable { onSwitch(i) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("سطح المكتب ${i + 1}", color = Color.White, fontSize = 11.sp)
                        if (deskCount > 1) Text("  ✕", color = Color(0xCCFFFFFF), fontSize = 11.sp, modifier = Modifier.clickable { onCloseDesk(i) })
                    }
                }
                Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x33FFFFFF)).clickable { onNew() }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("＋ سطح مكتب جديد", color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }
}
