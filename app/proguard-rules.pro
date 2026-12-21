# T9Mini Browser R8 / ProGuard rules
# Keep OEM keycode reflection lookups intact
-keep class android.view.KeyEvent {
    public static int keyCodeFromString(java.lang.String);
}

# Keep JavascriptInterface bridge methods for bounded blob downloads
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
