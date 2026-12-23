# BouncyCastle: Android Auto uses only the lightweight TLS client API. The providers CarPlay creates are
# covered by app/src/carplay/proguard-rules.pro. BouncyCastle's optional integrations reference classes
# that do not exist on Android; they are never loaded.
-dontwarn javax.naming.**
-dontwarn java.sql.**
-dontwarn org.bouncycastle.**
-dontnote org.bouncycastle.**

# Shorter class names: one package for everything that may be renamed.
-repackageclasses

# Kotlin's checks for null arguments that Java code might pass in. Real "!!" checks stay.
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
}
