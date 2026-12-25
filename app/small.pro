# Fewer and shorter names in the APK.
-repackageclasses
-allowaccessmodification

# Kotlin's own checks for nulls coming from Java: nobody outside calls this code.
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    static void check*(...);
    static void throw*(...);
}
