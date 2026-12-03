# ProGuard rules for Atlas Browser Production Release Builds (R8)

# Firebase & Firestore keep rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.google.firebase.** { *; }
-keep class com.google.firestore.** { *; }

# AdMob & UMP keep rules
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.android.ump.** { *; }

# WebView & Javascript interfaces
-keepclassmembers class * extends android.webkit.WebView {
    public *;
}

# KotlinX Serialization & Remote Data Models
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}
-keep class com.google.firebase.firestore.DocumentId { *; }
-keep class com.google.firebase.firestore.ServerTimestamp { *; }

# Retain line numbers for safe crash reporting
-keepattributes SourceFile,LineNumberTable
