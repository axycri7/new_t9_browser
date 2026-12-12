# Keep JS bridge methods used by nav_engine.js
-keepclassmembers class com.t9mini.browser.web.T9WebView$NavJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
