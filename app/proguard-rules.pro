# SVIP: WebView JavaScript bridge memakai nama metode yang direfleksikan.
-keepclassmembers class com.arbdevai.svip.** {
    @android.webkit.JavascriptInterface <methods>;
}

# GeckoView: jangan obfuscate/hapus kelas mesin Gecko.
-keep class org.mozilla.** { *; }
-dontwarn org.mozilla.**
-keep class org.mozilla.geckoview.** { *; }
