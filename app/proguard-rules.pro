# Keep JavascriptInterface bridge methods
-keepclassmembers class com.youtubecontainer.tv.webview.JsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*
