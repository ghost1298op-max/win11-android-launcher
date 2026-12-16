# قواعد R8 للنسخة Release
# الخدمات والأنشطة المذكورة في الـ Manifest تُحفظ تلقائياً.
-keep class com.example.win11launcher.W11NotificationService { *; }
-keep class com.example.win11launcher.MainActivity { *; }

# WebView و VideoView
-keepclassmembers class * extends android.webkit.WebViewClient { *; }
-keepclassmembers class * extends android.webkit.WebChromeClient { *; }

# حفظ أرقام الأسطر لتقارير الأعطال
-keepattributes SourceFile,LineNumberTable
-dontwarn kotlin.**
