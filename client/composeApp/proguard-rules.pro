# Keep Navigation Compose type-safe destination classes for R8/Kotlinx Serialization
-keep class fr.passerelle.client.ui.AppDestination { *; }
-keep class fr.passerelle.client.ui.AppDestination$* { *; }

# Keep kotlinx.serialization DTOs and annotations
-keepattributes *Annotation*, InnerClasses
-keep class fr.passerelle.client.core.data.remote.dto.** { *; }

# Strip Kotlin null-check intrinsics in release builds
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}
