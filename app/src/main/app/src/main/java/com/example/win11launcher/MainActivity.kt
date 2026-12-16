package com.example.win11launcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** أنواع النوافذ الأساسية (تستخدمها بقية ملفات اللانشر) */
enum class WindowKind {
    THIS_PC,
    SETTINGS,
    BROWSER,
    NOTEPAD
}

/** تطبيق مثبّت على الهاتف */
data class InstalledAppItem(
    val label: String,
    val packageName: String,
    val icon: Drawable?
)

// شاشة الإقلاع تظهر مرة واحدة فقط لكل تشغيل للتطبيق
private var booted = false

/** إشارة "زر Home" : كل ضغطة على Home أثناء فتح اللانشر ترفع العداد فتُغلق القوائم المفتوحة */
internal object W11Home {
    var tick by mutableIntStateOf(0)
}

/** مسجّل الأعطال: يحفظ سبب الانهيار ويعرضه عند التشغيل التالي حتى نعرف المشكلة بالضبط */
internal object W11Crash {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(app).writeText(
                    "Thread: ${t.name}\n" +
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL}\n\n" +
                        sw.toString()
                )
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? =
        runCatching { file(ctx).takeIf { it.exists() }?.readText() }.getOrNull()

    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        W11Crash.install(this)
        applyImmersiveBars()

        // اللانشر الرئيسي: زر الرجوع لا يغلقه
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* تجاهل */ }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AppEntryPoint(onExitLauncher = { finish() })
            }
        }
    }

    // الضغط على Home وهو مفتوح: نغلق قوائم ابدأ والإعدادات السريعة
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) W11Home.tick++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveBars()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveBars()
    }

    private fun applyImmersiveBars() {
        runCatching {
            // ملء الشاشة بالكامل حتى منطقة الكاميرا (النوتش)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                window.attributes = lp
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                window.insetsController?.let { controller ->
                    controller.hide(
                        android.view.WindowInsets.Type.statusBars() or
                            android.view.WindowInsets.Type.navigationBars()
                    )
                    controller.systemBarsBehavior =
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                    )
            }
        }
    }
}

@Composable
fun AppEntryPoint(onExitLauncher: () -> Unit) {
    val context = LocalContext.current
    var crash by remember { mutableStateOf(W11Crash.read(context)) }
    var done by remember { mutableStateOf(booted) }

    LaunchedEffect(Unit) {
        if (!done) {
            delay(1000L)
            done = true
            booted = true
        }
    }

    val report = crash
    if (report != null) {
        W11CrashScreen(
            report = report,
            onCopy = {
                runCatching {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("crash", report))
                }
            },
            onShare = {
                runCatching {
                    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                    context.startActivity(Intent.createChooser(i, "مشاركة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            onSafe = {
                runCatching {
                    context.getSharedPreferences("win11_launcher_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("safe_mode", true).apply()
                }
                W11Crash.clear(context)
                crash = null
            },
            onContinue = {
                W11Crash.clear(context)
                crash = null
            }
        )
    } else if (!done) {
        Win11BootScreen(onSkip = { done = true; booted = true })
    } else {
        Win11DesktopV2(onExitLauncher = onExitLauncher)
    }
}

@Composable
private fun CrashBtn(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xFF0078D4))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 12.sp) }
}

@Composable
internal fun W11CrashScreen(
    report: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSafe: () -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF202020)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("توقف اللانشر في المرة السابقة", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            "انسخ نص الخطأ وأرسله للمطوّر، أو جرّب الوضع الآمن (بدون خلفية وبدون حركات).",
            color = Color(0xFFB8B8B8), fontSize = 12.sp
        )
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF0C0C0C))
                .verticalScroll(rememberScrollState()).padding(8.dp)
        ) {
            Text(report.take(6000), color = Color(0xFFCCCCCC), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrashBtn("نسخ", onCopy)
            CrashBtn("مشاركة", onShare)
            CrashBtn("الوضع الآمن", onSafe)
            CrashBtn("متابعة", onContinue)
        }
    }
}

@Composable
fun Win11BootScreen(onSkip: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "boot")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinner"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030508))
            .clickable { onSkip() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            StartLogoMark(sizeDp = 56)

            Canvas(modifier = Modifier.size(22.dp)) {
                drawArc(
                    color = Color(0xFF38BDF8),
                    startAngle = angle,
                    sweepAngle = 250f,
                    useCenter = false,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            Text(
                text = "Windows 11",
                color = Color(0xFFF1F5F9),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** شعار ويندوز (4 مربعات) */
@Composable
fun StartLogoMark(sizeDp: Int = 16) {
    val half = (sizeDp / 2).coerceAtLeast(6)
    val gap = 2.dp
    val blue = Color(0xFF00A4EF)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .size(half.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(blue)
                    )
                }
            }
        }
    }
}

/** مؤشر البطارية في شريط المهام */
@Composable
fun DynamicBatteryIndicator(
    level: Int,
    isCharging: Boolean,
    modifier: Modifier = Modifier
) {
    val fillColor = when {
        isCharging -> Color(0xFF22C55E)
        level <= 20 -> Color(0xFFEF4444)
        else -> Color(0xFFE5E7EB)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .padding(horizontal = 2.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (isCharging) "$level%⚡" else "$level%",
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium
        )
        Canvas(modifier = Modifier.width(15.dp).height(8.5.dp)) {
            val bodyWidth = size.width - 2.dp.toPx()
            val bodyHeight = size.height
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset.Zero,
                size = Size(bodyWidth, bodyHeight),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                style = Stroke(width = 1.1.dp.toPx())
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(bodyWidth, bodyHeight * 0.3f),
                size = Size(1.8.dp.toPx(), bodyHeight * 0.4f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
            val pad = 1.5.dp.toPx()
            val innerMaxW = (bodyWidth - pad * 2).coerceAtLeast(0f)
            val fillW = innerMaxW * (level.coerceIn(0, 100) / 100f)
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(pad, pad),
                size = Size(fillW, (bodyHeight - pad * 2).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}
