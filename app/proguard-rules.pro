# Keep JS bridge annotations and methods used by nav_engine.js
-keepattributes *Annotation*
-keepclassmembers class com.t9mini.browser.web.T9WebView$NavJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
