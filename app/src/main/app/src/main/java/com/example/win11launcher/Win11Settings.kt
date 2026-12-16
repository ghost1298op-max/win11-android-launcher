package com.example.win11launcher

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import java.util.TimeZone

internal val W11_SETTING_PAGES = listOf(
    Triple("home", "🏠", "الرئيسية"),
    Triple("system", "⚙", "النظام"),
    Triple("devices", "🔷", "البلوتوث والأجهزة"),
    Triple("network", "📶", "الشبكة والإنترنت"),
    Triple("personal", "🎨", "التخصيص"),
    Triple("apps", "▦", "التطبيقات"),
    Triple("accounts", "👤", "الحسابات"),
    Triple("time", "🕒", "الوقت واللغة"),
    Triple("access", "♿", "سهولة الوصول"),
    Triple("privacy", "🔒", "الخصوصية والأمان"),
    Triple("about", "ⓘ", "حول")
)

@Composable
private fun SRow(glyph: String, title: String, desc: String = "", trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) { Text(glyph, fontSize = 16.sp) }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 12.sp, maxLines = 2)
            if (desc.isNotEmpty()) Text(desc, color = W11.Sub, fontSize = 10.sp, maxLines = 2)
        }
        Spacer(modifier = Modifier.width(8.dp))
        trailing()
    }
}

@Composable
private fun STitle(text: String, sub: String = "") {
    Column {
        Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (sub.isNotEmpty()) Text(sub, color = W11.Sub, fontSize = 11.sp)
    }
}

@Composable
private fun SH(text: String) { Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

@Composable
internal fun W11SettingsApp(env: W11Env) {
    var q by remember { mutableStateOf("") }
    val pages = W11_SETTING_PAGES.filter { q.isBlank() || it.third.contains(q, ignoreCase = true) }
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.width(158.dp).fillMaxHeight().background(Color(0x0DFFFFFF))
                .verticalScroll(rememberScrollState()).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(W11.AccentFill), contentAlignment = Alignment.Center) {
                    Text(env.p.userName.v.take(1), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(env.p.userName.v, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0x1AFFFFFF)).padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (q.isEmpty()) Text("🔍 بحث في الإعدادات", color = W11.Sub, fontSize = 10.sp)
                BasicTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                    cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth()
                )
            }
            pages.forEach { (key, glyph, label) ->
                val on = env.page == key
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                        .background(if (on) Color(0x1FFFFFFF) else Color.Transparent)
                        .clickable { env.page = key }.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (on) W11.Accent else Color.Transparent))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("$glyph  $label", color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (env.page) {
                "system" -> SSystem(env)
                "devices" -> SDevices(env)
                "network" -> SNetwork(env)
                "personal" -> SPersonal(env)
                "apps" -> SApps(env)
                "accounts" -> SAccounts(env)
                "time" -> STime(env)
                "access" -> SAccess(env)
                "privacy" -> SPrivacy(env)
                "about" -> SAbout(env)
                else -> SHome(env)
            }
        }
    }
}

@Composable
private fun SHome(env: W11Env) {
    val s = env.status
    STitle(env.p.userName.v, "حساب محلي")
    W11Card {
        SRow("📶", "الشبكة", if (s.wifi) "متصل بالواي فاي" else if (s.cellular) "بيانات الجوال" else "غير متصل") {
            W11Btn("فتح") { env.page = "network" }
        }
        SRow("🔋", "البطارية", "${env.battery}%" + if (env.charging) " • قيد الشحن" else "") {
            W11Btn("فتح") { env.page = "system" }
        }
        SRow("🎨", "التخصيص", "الخلفية والألوان وشريط المهام") { W11Btn("فتح") { env.page = "personal" } }
        SRow("🔒", "الأذونات", if (env.notifAccess && env.hasFiles) "كل شيء مفعّل" else "بعض الأذونات ناقصة") {
            W11Btn("فتح") { env.page = "privacy" }
        }
    }
}

@Composable
private fun SSystem(env: W11Env) {
    val p = env.p
    val ctx = LocalContext.current
    val (total, free) = remember {
        runCatching { val s = StatFs(Environment.getDataDirectory().path); s.totalBytes to s.availableBytes }.getOrDefault(0L to 0L)
    }
    STitle("النظام")
    W11Card {
        SH("الشاشة")
        W11SliderRow("☀", env.brightness, 0.05f..1f) { env.onBrightness(it) }
        SRow("📐", "حجم الواجهة", "تكبير أو تصغير كل عناصر اللانشر") {
            W11Chip("−", false) { p.uiScale.v = (p.uiScale.v - 0.05f).coerceAtLeast(0.7f) }
            Spacer(modifier = Modifier.width(4.dp))
            Text(String.format(Locale.US, "%.0f%%", p.uiScale.v * 100), color = Color.White, fontSize = 11.sp)
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("＋", false) { p.uiScale.v = (p.uiScale.v + 0.05f).coerceAtMost(1.4f) }
        }
        SRow("🖥", "إبقاء الشاشة مفتوحة", "يمنع انطفاء الشاشة أثناء استخدام اللانشر") {
            W11Switch(p.keepOn.v) { p.keepOn.v = it }
        }
        SRow("🛡", "الوضع الآمن", "يعطّل الخلفية والحركات إذا كان الجهاز بطيئاً أو يتوقف التطبيق") {
            W11Switch(p.safeMode.v) { p.safeMode.v = it }
        }
    }
    W11Card {
        SH("الصوت")
        W11SliderRow("🔊", env.volume, 0f..1f) { env.onVolume(it) }
    }
    W11Card {
        SH("البطارية")
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("${env.battery}%", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (env.charging) "قيد الشحن ⚡" else "غير موصول بالشاحن", color = W11.Sub, fontSize = 11.sp)
        }
        W11Bar(env.battery / 100f, if (env.battery <= 20 && !env.charging) Color(0xFFEF4444) else Color(0xFF6CCB5F))
        W11StatusRow("وضع توفير الطاقة", env.status.powerSave)
    }
    W11Card {
        SH("التخزين")
        W11Bar(if (total > 0) (total - free).toFloat() / total else 0f)
        Text("${w11FmtSize(free)} متاح من ${w11FmtSize(total)}", color = W11.Sub, fontSize = 11.sp)
    }
    W11Card {
        SH("تعدد المهام")
        SRow("🗔", "فتح النوافذ مكبّرة", "كل نافذة جديدة تفتح بملء الشاشة") { W11Switch(p.openMax.v) { p.openMax.v = it } }
        SRow("✨", "الحركات والانتقالات", "إيقافها يزيد السلاسة على الأجهزة الضعيفة") { W11Switch(p.animations.v) { p.animations.v = it } }
    }
}

@Composable
private fun SDevices(env: W11Env) {
    STitle("البلوتوث والأجهزة")
    W11Card {
        W11StatusRow("البلوتوث", env.status.bluetooth)
        W11Btn("فتح إعدادات البلوتوث") { env.onSystem(Settings.ACTION_BLUETOOTH_SETTINGS) }
    }
    W11Card {
        SH("الصوت")
        W11SliderRow("🔊", env.volume, 0f..1f) { env.onVolume(it) }
        W11Btn("لوحة الصوت") { env.onPanel(Settings.Panel.ACTION_VOLUME) }
    }
}

@Composable
private fun SNetwork(env: W11Env) {
    STitle("الشبكة والإنترنت")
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
}

@Composable
private fun SPersonal(env: W11Env) {
    val p = env.p
    STitle("التخصيص")
    W11Card {
        SH("الخلفية")
        W11_WALLS.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (key, title) ->
                    val on = p.wallpaper.v == key
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .background(if (on) W11.Select else Color(0x14FFFFFF))
                            .border(if (on) 2.dp else 1.dp, if (on) W11.Accent else W11.Stroke, RoundedCornerShape(6.dp))
                            .clickable { p.wallpaper.v = key }.padding(3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        W11IconCompat(key, title, Modifier.fillMaxWidth().height(54.dp), ContentScale.Crop)
                        Text(title, color = Color.White, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
        Text("ملاءمة الخلفية", color = Color.White, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            W11Chip("تمديد", p.fit.v == 2) { p.fit.v = 2 }
            W11Chip("ملء", p.fit.v == 0) { p.fit.v = 0 }
            W11Chip("ملاءمة", p.fit.v == 1) { p.fit.v = 1 }
        }
    }
    W11Card {
        SH("لون التمييز")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            W11_ACCENTS.forEachIndexed { i, pair ->
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(pair.first)
                        .border(if (p.accent.v == i) 3.dp else 1.dp, if (p.accent.v == i) Color.White else W11.Stroke, CircleShape)
                        .clickable { p.accent.v = i; w11SetAccent(i) }
                )
            }
        }
    }
    W11Card {
        SH("شريط المهام")
        SRow("↔", "محاذاة الأيقونات") {
            W11Chip("الوسط", p.tbCenter.v) { p.tbCenter.v = true }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("اليسار", !p.tbCenter.v) { p.tbCenter.v = false }
        }
        SRow("↕", "حجم الشريط", "صغير يعطي مساحة أكبر للنوافذ") {
            W11Chip("صغير", p.tbSize.v == 0) { p.tbSize.v = 0 }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("متوسط", p.tbSize.v == 1) { p.tbSize.v = 1 }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("كبير", p.tbSize.v == 2) { p.tbSize.v = 2 }
        }
        SRow("🔍", "إظهار البحث") { W11Switch(p.showSearch.v) { p.showSearch.v = it } }
        SRow("⧉", "زر عرض المهام") { W11Switch(p.showTaskView.v) { p.showTaskView.v = it } }
        SRow("🔋", "ودجت البطارية (يسار الشريط)") { W11Switch(p.showWidgets.v) { p.showWidgets.v = it } }
        SRow("🔔", "عدّاد الإشعارات بجانب الساعة") { W11Switch(p.notifBadge.v) { p.notifBadge.v = it } }
    }
    W11Card {
        SH("قائمة ابدأ")
        SRow("▦", "عدد الأعمدة") {
            listOf(5, 6, 7).forEach { n ->
                W11Chip("$n", p.startCols.v == n) { p.startCols.v = n }
                Spacer(modifier = Modifier.width(4.dp))
            }
        }
        SRow("🕘", "إظهار 'موصى به' (آخر ما فتحت)") { W11Switch(p.showRecent.v) { p.showRecent.v = it } }
    }
    W11Card {
        SH("سطح المكتب")
        SRow("🖼", "إظهار الأيقونات") { W11Switch(p.deskIcons.v) { p.deskIcons.v = it } }
        SRow("🔎", "حجم الأيقونات") {
            W11Chip("صغير", p.deskIconSize.v == 0) { p.deskIconSize.v = 0 }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("متوسط", p.deskIconSize.v == 1) { p.deskIconSize.v = 1 }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("كبير", p.deskIconSize.v == 2) { p.deskIconSize.v = 2 }
        }
    }
}

@Composable
private fun SApps(env: W11Env) {
    val p = env.p
    STitle("التطبيقات", "غيّر الاسم، وثبّت على الشريط أو ابدأ أو سطح المكتب")
    W11Card {
        SRow("🗔", "فتح تطبيقات الهاتف في نافذة عائمة", "يعمل على الأجهزة التي تدعم النوافذ الحرة، وإلا يُفتح التطبيق بملء الشاشة") {
            W11Switch(p.appWindows.v) { p.appWindows.v = it }
        }
        Text(
            "لتفعيلها: إعدادات الهاتف ← خيارات المطوّر ← فعّل (النوافذ الحرة Freeform) و(فرض تغيير حجم الأنشطة) ثم أعد تشغيل الهاتف.",
            color = W11.Sub, fontSize = 10.sp
        )
    }
    @Composable
    fun item(key: String, label: String, icon: @Composable () -> Unit, open: () -> Unit) {
        W11Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.width(10.dp))
                Text(p.names.get(key, label), color = Color.White, fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                W11Cmd("✎") { env.onRename(key, p.names.get(key, label)) }
                W11Cmd("↗") { open() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                W11Chip("الشريط", p.tbPins.has(key)) { p.tbPins.toggle(key) }
                W11Chip("ابدأ", p.startPins.has(key) || key.startsWith("b:")) { if (!key.startsWith("b:")) p.startPins.toggle(key) }
                W11Chip("سطح المكتب", p.deskPins.has(key)) { p.deskPins.toggle(key) }
            }
        }
    }
    SH("تطبيقات اللانشر")
    W11_BUILTIN.forEach { b ->
        item(b.key, b.title, { W11IconCompat(b.icon, b.title, Modifier.size(26.dp)) }) { env.openBuiltin(b.key) }
    }
    SH("تطبيقات الهاتف (${env.apps.size})")
    env.apps.forEach { a ->
        item(a.packageName, a.label, { W11DrawableImage(a.icon, 26.dp, a.packageName) }) { env.onLaunch(a.packageName) }
    }
}

@Composable
private fun SAccounts(env: W11Env) {
    var name by remember(env.p.userName.v) { mutableStateOf(env.p.userName.v) }
    STitle("الحسابات")
    W11Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(W11.AccentFill), contentAlignment = Alignment.Center) {
                Text(env.p.userName.v.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(env.p.userName.v, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("حساب محلي", color = W11.Sub, fontSize = 11.sp)
            }
        }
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
        W11Btn("حفظ الاسم", primary = true, enabled = name.isNotBlank() && name.trim() != env.p.userName.v) {
            env.p.userName.v = name.trim()
        }
    }
}

@Composable
private fun STime(env: W11Env) {
    STitle("الوقت واللغة")
    W11Card {
        SRow("🕒", "تنسيق 24 ساعة") { W11Switch(env.p.h24.v) { env.p.h24.v = it } }
        W11Kv("الوقت الآن", env.time)
        W11Kv("التاريخ", env.date)
        W11Kv("المنطقة الزمنية", TimeZone.getDefault().id)
        W11Kv("اللغة", Locale.getDefault().displayName)
        W11Btn("إعدادات التاريخ والوقت") { env.onSystem(Settings.ACTION_DATE_SETTINGS) }
        W11Btn("إعدادات اللغة") { env.onSystem(Settings.ACTION_LOCALE_SETTINGS) }
    }
}

@Composable
private fun SAccess(env: W11Env) {
    val p = env.p
    STitle("سهولة الوصول")
    W11Card {
        SRow("🔤", "حجم النص", String.format(Locale.US, "%.0f%%", p.textScale.v * 100)) {
            W11Chip("−", false) { p.textScale.v = (p.textScale.v - 0.05f).coerceAtLeast(0.8f) }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("＋", false) { p.textScale.v = (p.textScale.v + 0.05f).coerceAtMost(1.5f) }
        }
        SRow("📐", "حجم الواجهة", String.format(Locale.US, "%.0f%%", p.uiScale.v * 100)) {
            W11Chip("−", false) { p.uiScale.v = (p.uiScale.v - 0.05f).coerceAtLeast(0.7f) }
            Spacer(modifier = Modifier.width(4.dp))
            W11Chip("＋", false) { p.uiScale.v = (p.uiScale.v + 0.05f).coerceAtMost(1.4f) }
        }
        W11Btn("إعادة الضبط") { p.textScale.v = 1f; p.uiScale.v = 1f }
    }
}

@Composable
private fun SPrivacy(env: W11Env) {
    val ctx = LocalContext.current
    STitle("الخصوصية والأمان")
    W11Card {
        W11StatusRow("إدارة كل الملفات (مدير الملفات والرسام)", env.hasFiles)
        if (!env.hasFiles) W11Btn("منح الصلاحية", primary = true) { w11OpenAllFilesSettings(ctx) }
    }
    W11Card {
        W11StatusRow("قراءة الإشعارات (مركز الإشعارات)", env.notifAccess)
        if (!env.notifAccess) {
            Text("إذا ظهر 'الإعداد محظور': 1) افتح معلومات التطبيق 2) القائمة ⋮ بالأعلى 3) السماح بالإعدادات المقيّدة 4) ارجع واضغط منح الوصول.",
                color = W11.Sub, fontSize = 10.sp)
            W11Btn("1) معلومات التطبيق") { w11OpenAppInfo(ctx, ctx.packageName) }
            W11Btn("2) منح الوصول", primary = true) { env.onSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        }
    }
}

@Composable
private fun SAbout(env: W11Env) {
    val context = LocalContext.current
    val mem = remember {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            mi.totalMem to mi.availMem
        }.getOrDefault(0L to 0L)
    }
    STitle("حول")
    W11Card {
        W11Kv("الجهاز", "${Build.MANUFACTURER} ${Build.MODEL}")
        W11Kv("إصدار أندرويد", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        W11Kv("الذاكرة", "${w11FmtSize(mem.second)} متاح من ${w11FmtSize(mem.first)}")
        W11Kv("اللانشر", "Win11 Launcher 3.1")
    }
}
