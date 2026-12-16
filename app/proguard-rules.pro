# Pertahankan nama class, method, dan baris kode aplikasi agar tidak dicurigai sebagai malware obfuscated oleh Google Play Protect
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keep class com.fiha.quran.test.** { *; }

# Hapus pemeriksaan null-parameter Kotlin agar dex lebih kecil.
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}
