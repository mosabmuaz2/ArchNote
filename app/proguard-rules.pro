# ==============================================================================
# ArchNote Production R8 / ProGuard Rules (Phase 6D)
# ==============================================================================

# 1. Room (Entities, DAOs, Database classes, TypeConverters, and Migrations)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * extends androidx.room.migration.Migration { *; }
-keep class com.archnote.core.data.db.** { *; }

# 2. Kotlinx Serialization, Backup manifest.json, Room JSON converters, & Gson
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep,includedescriptorclasses class com.archnote.**$$serializer { *; }
-keepclassmembers class com.archnote.** {
    *** Companion;
}
-keepclasseswithmembers class com.archnote.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.archnote.** { *; }
-keep class com.archnote.core.model.** { *; }
-keep class com.archnote.core.data.BackupManifest { *; }
-keep class com.archnote.core.data.BackupManifest** { *; }
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**

# 3. AndroidX Ink API (native JNI hooks & brush/stroke serialization)
-keep class androidx.ink.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# 4. mXparser & ArchNote Symbolic Calculus / ClassWiz Math Engine
-keep class org.mariuszgromada.math.mxparser.** { *; }
-dontwarn org.mariuszgromada.math.mxparser.**
-keep class com.archnote.core.math.** { *; }

# 5. ML Kit Digital Ink Recognition & Google Play Services
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# 6. PDFBox-Android (fonts, CMaps, resource loaders, & optional BouncyCastle)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn com.tom_roush.harmony.**
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# 7. App entry points & Navigation Compose Serializable routes
-keep class com.archnote.app.** { *; }

# 8. Strip verbose/debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
