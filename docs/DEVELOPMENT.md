# Building and testing OpenAuto

The [standard build](../README.md#building) targets Android 4.1 and later. The Gradle
wrapper supplies Gradle 9.5.0 and the project uses Android Gradle Plugin 9.3.3. Use JDK 21
and install SDK platform 36, NDK 23.2.8568313 and CMake 3.22.1 through the SDK manager.
Run the commands below from the repository root.

## Try projection without a phone

Start an Android emulator and install the [debug APK](../README.md#building).
The [scripted phone](../app/src/test/java/me/ri3d/openauto/aa/FakePhoneServerTest.java)
runs on the development machine. It accepts a session, streams video and counts incoming
touch events. A successful session verifies the receiver against this test peer.

In a Bash terminal, serve the included 720p test clip on the host’s loopback interface.

```bash
FAKE_PHONE_BIND=127.0.0.1 FAKE_PHONE_PORT=5277 \
FAKE_PHONE_VIDEO="$PWD/app/src/main/assets/trial/720.h264" \
./gradlew :app:testDebugUnitTest --tests '*FakePhoneServerTest*' --rerun -i
```

For PowerShell, use a separate terminal for the server so its environment variables
stay local to that session.

```powershell
$env:FAKE_PHONE_BIND = '127.0.0.1'
$env:FAKE_PHONE_PORT = '5277'
$env:FAKE_PHONE_VIDEO = (Resolve-Path .\app\src\main\assets\trial\720.h264).Path
.\gradlew.bat :app:testDebugUnitTest --tests '*FakePhoneServerTest*' --rerun -i
```

When the server reports that it is listening, run this in another terminal.

```sh
adb shell am start -n me.ri3d.openauto/.LauncherActivity --es connect_ip 10.0.2.2 --ei connect_port 5277
```

The Android emulator reaches the host through `10.0.2.2`. Look for the test pattern,
tap the picture, then press Back. The server logs the video and touch counts. It accepts
new sessions for 120 seconds by default. Change `FAKE_PHONE_SECONDS` to extend the window.

To try your own H.264 Annex B clip, point `FAKE_PHONE_VIDEO`
at its absolute path. The server loops the stream at about 30 fps. To start from the
dashboard, save the emulator address in **Manual Wi-Fi** and tap **Wireless**.
The [mixer shortcut](GUIDE.md#audio-and-calls) is off by default.

### Check a real Android phone

The [Android Auto screenshot](images/android-auto.png) shows a phone projecting over
Wi-Fi to OpenAuto on a 1280 × 720 Android emulator. The video resolution was 720p
with **Screen DPI** set to **200**.

Follow the [Manual Wi-Fi instructions](GUIDE.md#wireless-by-ip-address) to start the
phone’s head unit server. To exercise the production session on the development machine,
replace the example address with your phone’s address.

```bash
REAL_PHONE_HOST=192.0.2.1 ./gradlew :app:testDebugUnitTest --tests '*RealPhoneProbeTest*' --rerun -i
```

This opt-in probe traces protocol messages and counts media data. Review the output
for personal information before sharing it.

## How projection works

```mermaid
flowchart LR
    phone["Android phone"] <--> transport["USB or TCP"]
    transport <--> session["OpenAuto session"]
    session --> video["MediaCodec display"]
    session --> audio["AudioTrack playback"]
    controls["Touch, keys and microphone"] --> session
```

The phone renders the interface and sends encoded video and audio over the session.
The head unit reports its screen, input and audio capabilities. It decodes the streams
and sends touch, key and microphone events back. Each data type uses a separate channel
within the same connection.

| Source | Responsibility |
| --- | --- |
| [aa](../app/src/main/java/me/ri3d/openauto/aa/) | Plain Java framing, TLS, channels, session state and H.264 helpers |
| [transport](../app/src/main/java/me/ri3d/openauto/transport/) | USB accessory and TCP connections |
| [media](../app/src/main/java/me/ri3d/openauto/media/) | Video decoding, audio playback and microphone capture |
| [wireless](../app/src/main/java/me/ri3d/openauto/wireless/) | Address validation, Bluetooth setup and hotspot management |
| [ui](../app/src/main/java/me/ri3d/openauto/ui/), [settings](../app/src/main/java/me/ri3d/openauto/settings/), [diag](../app/src/main/java/me/ri3d/openauto/diag/) | Dashboard, preferences and diagnostics |
| [Native code](../app/src/main/cpp/) | JNI bridge to the system OpenSSL library on older Android versions |

See the [design notes](DESIGN.md) and [protocol reference](protocol-reference.md) for implementation details.

## Optional CarPlay build

The experimental receiver is separate from the standard download. Build it with

```sh
./gradlew -Pcarplay=true :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/carplay/outputs/apk/debug/app-debug.apk
```

**OpenAuto CP** installs alongside OpenAuto as `me.ri3d.openauto.carplay`. Tap **CarPlay**
on the setup screen or dashboard to run two checks without a phone.

1. Open **Receiver check**. Wait for the local checks to finish. Accessory authentication
   is skipped when the device has no provisioned identity. Tap **Close**.
2. Open **Screen and touch**. Check that the rendered frame count increases. Swipe across
   the sample video and lift your finger. The HID report count should increase and the
   touch status should read **Released**.

Live USB and wireless projection remain unverified. They require an iPhone and a provisioned
accessory identity, which the build does not include. See [component licenses](DEPENDENCIES.md#credits)
for the optional receiver and combined build.

## Release builds

`:app:assembleRelease` leaves the APK unsigned unless `keystore.properties` is next to
`settings.gradle.kts`. A local signing configuration uses `storeFile`, `storePassword`,
`keyAlias` and `keyPassword`. Keep the keystore and its properties private.

The [release workflow](../.github/workflows/release.yml) runs for `v*` tags. It builds
the standard APK using the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
`KEY_ALIAS` and `KEY_PASSWORD` and attaches it to the GitHub release.
