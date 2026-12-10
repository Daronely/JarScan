# R8 / ProGuard rules for JarScan.
# Not active in v0.1.x (isMinifyEnabled = false) - kept ready for when shrinking is enabled.

# --- Tesseract4Android (JNI bridge) ---
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }

# --- ML Kit ---
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }

# --- Kotlin coroutines ---
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

# --- App model classes used via reflection-free APIs (kept for safety) ---
-keep class app.jarscan.ocr.** { *; }
