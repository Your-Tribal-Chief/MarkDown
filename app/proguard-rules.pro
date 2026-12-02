# The WebView bridges (Markdown reader and TeX engine) are called from JavaScript by method name.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# Readable crash reports from the in-app crash reporter.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: keep generated serializers of our @Serializable models.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class dev.markforge.** {
    *** Companion;
}
-keepclasseswithmembers class dev.markforge.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class dev.markforge.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
