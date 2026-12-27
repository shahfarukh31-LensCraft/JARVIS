# Preserve line numbers for readable stack traces in release builds.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve annotations used by Firebase Firestore and AndroidX.
-keepattributes *Annotation*
-keepattributes Signature

# Keep classes/members marked with @androidx.annotation.Keep (Firestore models).
-keep @androidx.annotation.Keep class * { *; }
-keepclasseswithmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Preserve JARVIS Firestore data models for CustomClassMapper deserialization.
-keep class com.example.data.ConversationMessage { *; }
-keep class com.example.data.JarvisPreferences { *; }
-keep class com.example.data.LanguageMode { *; }

# Keep Firebase Firestore document annotations.
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}
