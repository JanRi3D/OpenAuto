# Dependencies

OpenAuto targets Android 4.1 and later (minSdk 16). One APK contains the Android Auto
implementation and the experimental [CarPlay receiver](../app/src/carplay/). The receiver
uses Kotlin, Concentus, Bouncy Castle and a [native USB helper](../app/src/carplay/cpp/legacy_usb.c)
for older radios. The [CarPlay tests](../app/src/carplayTest/) run with the Android Auto tests.

Unless they name CarPlay, the TLS details below describe Android Auto, which uses the Android
platform APIs, Java, Bouncy Castle and a small native OpenSSL shim. The size measurements predate
the combined APK.

## Native shim over the device's own OpenSSL (`app/src/main/cpp/systls.c`, about 300 lines of C)

- **Why it is necessary.** On the real head unit (Cortex-A7, Android 4.2.2, Dalvik) the protocol
  reader thread saturated a core and video arrived at 14 fps. That thread's
  only heavy work is TLS record decryption, done by BouncyCastle in pure Java. On the API 16 emulator
  the same Java engine encrypts 2.6 MB/s where the system's OpenSSL does 43 MB/s.
- **Why the platform APIs are insufficient.** The Java TLS APIs of Android 4.x cannot be used at all
  (see the BouncyCastle section), and `javax.crypto` has no AES-GCM there. The system does contain a
  complete native TLS 1.2 implementation, OpenSSL 1.0.1, in `libssl.so` / `libcrypto.so`; it just has
  no usable Java face. The shim opens those libraries with `dlopen`, resolves 34 functions by name and
  runs the TLS client over two memory BIOs.
- **Size.** The shim uses the device's OpenSSL library and adds 8 to 12 KiB per ABI
  (armeabi-v7a, arm64-v8a, x86, x86_64).
- **Compatibility and safety net.** Used only on Android 4.1 to 5.1 (API 16–22), where the system
  library is OpenSSL 1.0.1 and apps may open it; Android 6 switched to BoringSSL and Android 7 closed
  these libraries to apps, and there ART runs the Java engine fast enough. `libssl.so` is not a public
  NDK API, so nothing is assumed: before first use the engine must pass a loopback self-test (complete
  ECDHE-RSA handshake with the shipped certificate plus a record round trip). A missing symbol, a
  failed self-test, a failed handshake with a phone, or a self-test that never returned (flag kept on
  disk, so a crash inside a vendor's library cannot repeat) each leave BouncyCastle in charge.
  Settings › Diagnostics › "Encryption speed" shows which engine is active.
- **Build dependency.** NDK 23.2.8568313 (the last NDK that still targets API 16) and CMake 3.22.1,
  both from the Android SDK manager; pinned in `app/build.gradle.kts`.
- **Security note.** OpenSSL 1.0.1c is old. It is the library the device's own TLS already uses, the
  link is to the user's own phone over USB or a private network, and the head unit side of this
  protocol does not authenticate the phone in any implementation.
- **Alternative rejected.** Bundling mbedTLS (Apache-2.0): the same on every device and also fast on
  Android 6+, but roughly 150–250 KiB per ABI and several megabytes of vendored source. Worth doing
  only if a device turns up whose system library fails the self-test and whose Java engine is too slow.

## BouncyCastle TLS (`org.bouncycastle:bctls-jdk15to18`, `bcprov-jdk15to18`, transitively `bcutil-jdk15to18`), 1.86

- **Why it is necessary.** The head-unit protocol carries TLS 1.2 records inside its own frames; the
  receiver must act as a TLS client with a client certificate and move records in and out as byte
  arrays.
- **Why the platform is insufficient (measured, not assumed).**
  - Android 4.1's `SSLEngine` is the Harmony implementation and speaks TLS 1.0 only.
  - Android 4.1's `SSLSocket` (OpenSSL-backed) can do TLS 1.2, and a loopback-socket adapter was built
    and worked on the JVM. On the API 16 emulator it failed twice for reasons that cannot be fixed from
    app code: `getInputStream()` starts the handshake by itself, and the native handshake callback
    parses the *peer's* certificate with the strict Harmony DER parser, which rejects BER-style
    `UTCTime` values (the head-unit certificate itself uses `-0700` offsets; whether the phone's does
    is unknown) and threw a `RuntimeException` inside the handshake thread.
  - BouncyCastle's non-blocking `TlsClientProtocol` is pure Java, parses certificates itself, and makes
    the record-to-frame mapping deterministic (`offerInput`/`readInput`, `writeApplicationData`/`readOutput`).
- **API 16 compatibility.** The `jdk15to18` artifacts are built for Java 5–8 bytecode and use no
  Java 8 library APIs that need desugaring. Android Auto uses only the lightweight API, verified by
  running the full session on the API 16 x86 emulator. CarPlay also creates the JCE and JSSE
  providers for its USB Lockdown connection. Neither registers a provider for the whole process.
- **Versions.** The [version catalog](../gradle/libs.versions.toml) pins the `org.bouncycastle`
  artifacts from Maven Central.
- **Sizes recorded in October 2026.** The JARs measured 7.0 MiB for bcprov and 0.8 MiB each for
  bctls and bcutil. After R8 shrinking, the app's `classes.dex` measured 1.46 MiB. The debug
  APK grew from 0.47 MiB to 0.94 MiB when BouncyCastle was added. The estimated heap cost
  for the TLS session and loaded classes was a few hundred KiB.
- **Shrinking.** Both debug and release builds use R8 because unshrunk BouncyCastle exceeds
  the single-dex method limit and API 16 has no native multidex. The
  [CarPlay rules](../app/src/carplay/proguard-rules.pro) keep only the algorithms that the USB Lockdown
  client offers. In December 2026 the TLS client hello and every cipher suite, key exchange group and
  RSA signature gave the same results with and without this limit on Android 4.1 and 17. Compare them
  again after a BouncyCastle update, then run **Settings › CarPlay › Receiver check** in a release build.
  Only release builds rename classes, so a missing name rule does not show in tests or debug builds.
  For Android Auto,
  [AesTlsCrypto](../app/src/main/java/me/ri3d/openauto/aa/AesTlsCrypto.java) leaves out ciphers that
  the client never offers.
- **Alternative rejected.** Keeping the platform `SSLSocket` adapter as default with BouncyCastle as a
  fallback would have doubled the TLS code paths for a path known to crash on the primary target.
- **Role since the native shim exists.** For Android Auto, BouncyCastle is the engine on Android 6 and
  newer, on the JVM (all tests), and the fallback on older devices whose system library cannot be
  used. CarPlay does not use the shim. It relies on BouncyCastle for USB Lockdown TLS, AirPlay
  encryption and accessory signing.

## Credits

OpenAuto's Android Auto implementation uses the
[GNU Affero General Public License v3.0](../LICENSE). Versions `v0.7.0` to `v0.16.0` were
released under the MIT License. The protocol knowledge comes from [aasdk](https://github.com/f1xpl/aasdk),
[openauto](https://github.com/f1xpl/openauto), [WirelessAndroidAutoDongle](https://github.com/nisargjhaveri/WirelessAndroidAutoDongle),
[aa-proxy-rs](https://github.com/manio/aa-proxy-rs) and [headunit](https://github.com/mikereidis/headunit).

- [Bouncy Castle](https://github.com/bcgit/bc-java) supplies `bcprov`, `bctls` and `bcutil`
  under the MIT-style Bouncy Castle License from Legion of the Bouncy Castle Inc.
- The [Barlow Project Authors](https://github.com/jpt/barlow) provide Barlow under the
  [SIL Open Font License 1.1](../app/src/main/assets/fonts/OFL.txt). The bundled files keep every
  character but drop hinting and unused features such as small capitals. Their hyphen also serves as the
  non-breaking one (U+2011), which keeps "Wi-Fi" on one line. They were made with
  `pyftsubset <font>.ttf --unicodes="*" --no-hinting --layout-features=kern,mark,mkmk,ccmp,locl,liga --name-IDs=0,1,2,3,4,5,6,13,14`.
- The Android Auto head-unit TLS certificate and key come from aasdk. The
  [design notes](DESIGN.md#1-protocol-and-authentication) document their provenance.

The CarPlay receiver in `v0.6.0-carplay1` was released under GPL-3.0.
The current build includes the [GPL-3.0](../app/src/carplay/licenses/carplay-GPL-3.0.txt)
receiver and tests restored from [OpenAuto 21f1013](https://github.com/JanRi3D/OpenAuto/commit/21f101374fe41a50f274f94fa79b6526f8cb7e9b).
The protocol code adapts [DiPlay 143f467](https://github.com/shihabal3amri/DiPlay/tree/143f4674b60b564a16baae5110b3b90fb7277631)
and [xcertplay](https://github.com/shilapi/xcertplay). DiPlay credits LIVI and Showcase for
protocol research. OpenAuto changes cover Android integration, USB, Wi-Fi discovery, session
startup, rendering and local checks. When distributing the combined build, preserve the
component notices and provide the corresponding source.

- [Concentus 3885c4e](https://github.com/lostromb/concentus/tree/3885c4e46513ef0fc81fca100189e54f1714c6ca)
  supplies software Opus support under its [BSD license](../app/src/carplay/java/org/concentus/LICENSE).
- The [Kotlin standard library](https://github.com/JetBrains/kotlin) 2.3.21 uses the
  [Apache License 2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt).
- Tests use [JUnit](https://github.com/junit-team/junit4) 4.13.2 (EPL 1.0). The CarPlay test
  suite also uses [Robolectric](https://github.com/robolectric/robolectric) 4.18.1.
