# SVIP: WebView JavaScript bridge memakai nama metode yang direfleksikan.
-keepclassmembers class com.arbdevai.svip.** {
    @android.webkit.JavascriptInterface <methods>;
}
