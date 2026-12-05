# Keep Room, Hilt, Ink native JNI, and Kotlin serialization classes
-keep class androidx.ink.** { *; }
-keep class com.archnote.app.** { *; }
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
