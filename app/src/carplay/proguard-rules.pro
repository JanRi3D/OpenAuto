# Android Auto uses lightweight TLS. CarPlay Lockdown uses explicitly scoped BC/BCJSSE providers.
# BC registers these TLS primitives by constructed class names. R8 cannot infer those reflective
# constructors: without this, a shrunk APK builds but SSLContext.init fails on API 16 (SHA-512).
# The list holds what the Lockdown client asks for across every cipher suite, key exchange group and
# RSA signature it offers. A missing entry silently removes that option from the TLS client hello.
# Tables that map algorithm names to the classes below
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA1$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA224$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA256$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA384$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA512$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.AES$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.ChaCha$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.Poly1305$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.X509$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.RSA$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.EC$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.DH$Mappings { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.EdEC$Mappings { public <init>(...); }
# These tables build the names of their classes from the outer class at run time ("SHA1" + "$Digest").
-keepnames class org.bouncycastle.jcajce.provider.digest.SHA1
-keepnames class org.bouncycastle.jcajce.provider.digest.SHA224
-keepnames class org.bouncycastle.jcajce.provider.digest.SHA256
-keepnames class org.bouncycastle.jcajce.provider.digest.SHA384
-keepnames class org.bouncycastle.jcajce.provider.digest.SHA512
-keepnames class org.bouncycastle.jcajce.provider.symmetric.AES
-keepnames class org.bouncycastle.jcajce.provider.symmetric.ChaCha
-keepnames class org.bouncycastle.jcajce.provider.symmetric.Poly1305
# Hashes and record encryption
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA1$Digest { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA1$HashMac { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA224$Digest { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA224$HashMac { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA256$Digest { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA256$HashMac { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA384$Digest { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA384$HashMac { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.digest.SHA512$Digest { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.AES$ECB { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.AES$AlgParamsGCM { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.AES$AlgParamsCCM { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.ChaCha$Base7539 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.symmetric.Poly1305$Mac { public <init>(...); }
# Certificates, RSA keys and signatures
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.KeyPairGeneratorSpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.CipherSpi$PKCS1v1_5Padding { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.DigestSignatureSpi$noneRSA { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.DigestSignatureSpi$SHA256 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.PSSSignatureSpi$SHA256withRSA { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.PSSSignatureSpi$SHA384withRSA { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.rsa.PSSSignatureSpi$SHA512withRSA { public <init>(...); }
# Key exchange
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.ec.AlgorithmParametersSpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.ec.KeyFactorySpi$EC { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.ec.KeyPairGeneratorSpi$EC { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.ec.KeyAgreementSpi$DH { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.dh.AlgorithmParametersSpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.dh.KeyFactorySpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.dh.KeyPairGeneratorSpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.dh.KeyAgreementSpi { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyFactorySpi$X25519 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyFactorySpi$X448 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyPairGeneratorSpi$X25519 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyPairGeneratorSpi$X448 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyAgreementSpi$X25519 { public <init>(...); }
-keep,allowoptimization class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyAgreementSpi$X448 { public <init>(...); }

# Post-quantum certificate keys: Lockdown only uses RSA, and the provider registers them unasked.
-assumenosideeffects class org.bouncycastle.jce.provider.BouncyCastleProvider { private void loadPQCKeys(); }

# Dalvik's Random/SecureRandom constructors call setSeed before subclass fields are assigned.
# Preserve BC's defensive null checks; release optimization otherwise assumes the final source
# field is already initialized and crashes during the first TLS nonce-generator construction.
-keep class org.bouncycastle.crypto.prng.SP800SecureRandom { *; }
