package com.example.win11launcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.Log
import android.os.Build
import android.os.Bundle
import android.view.View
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyImmersiveBars()

        // اللانشر الرئيسي: زر الرجوع لا يغلقه
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* تجاهل */ }
        })

        // يحفظ سبب أي انهيار ويعرضه بالفتحة التالية بدل ما يقفل بصمت
        val sp = getSharedPreferences("w11_crash", MODE_PRIVATE)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { sp.edit().putString("trace", Log.getStackTraceString(e).take(8000)).commit() }
            prev?.uncaughtException(t, e)
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var crash by remember { mutableStateOf(sp.getString("trace", null)) }
                val c = crash
                if (c != null) {
                    CrashScreen(c, onContinue = { sp.edit().remove("trace").apply(); crash = null })
                } else {
                    AppEntryPoint(onExitLauncher = { finish() })
                }
            }
        }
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
    var done by remember { mutableStateOf(booted) }

    LaunchedEffect(Unit) {
        if (!done) {
            delay(1500L)
            done = true
            booted = true
        }
    }

    if (!done) {
        Win11BootScreen(onSkip = { done = true; booted = true })
    } else {
        Win11DesktopV2(onExitLauncher = onExitLauncher)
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

@Composable
fun CrashScreen(trace: String, onContinue: () -> Unit) {
    val ctx = LocalContext.current
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101418)).padding(12.dp)) {
        Text("صار خطأ باللانشر. صوّر هذه الشاشة وأرسلها", color = Color(0xFFFBBF24), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF0078D4)).clickable {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("crash", trace))
                }.padding(horizontal = 14.dp, vertical = 6.dp)
            ) { Text("نسخ", color = Color.White, fontSize = 12.sp) }
            Box(
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF374151))
                    .clickable { onContinue() }.padding(horizontal = 14.dp, vertical = 6.dp)
            ) { Text("متابعة", color = Color.White, fontSize = 12.sp) }
        }
        Text(
            trace, color = Color(0xFFE5E7EB), fontSize = 9.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
        )
    }
}
