# BouncyCastle: Android Auto uses only the lightweight TLS client API. The providers CarPlay creates are
# covered by app/src/carplay/proguard-rules.pro. BouncyCastle's optional integrations reference classes
# that do not exist on Android; they are never loaded.
-dontwarn javax.naming.**
-dontwarn java.sql.**
-dontwarn org.bouncycastle.**
-dontnote org.bouncycastle.**
