# Conserve les méthodes du pont JavascriptInterface utilisées par la WebView
-keepclassmembers class fr.mesarrets.app.MainActivity$AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}
