# Keep JNI native bridge methods intact
-keep class dev.margbug.mydouyin.core.RustCoreBridge { *; }
-keep class dev.margbug.mydouyin.core.HgBridge { *; }
-keep class dev.margbug.mydouyin.tv.core.CoreBridge { *; }
-keepclassmembers class dev.margbug.mydouyin.core.DouyinWebBridge$JsBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep kotlinx.serialization models & serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.margbug.mydouyin.data.model.** { *; }
-keepclassmembers class dev.margbug.mydouyin.data.model.** { *; }
