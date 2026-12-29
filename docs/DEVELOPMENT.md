# Building and testing OpenAuto

The [build commands](../README.md#building) produce one OpenAuto APK (`me.ri3d.openauto`)
for Android 4.1 and later. The APK includes Android Auto and experimental CarPlay. The
debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

The wrapper supplies Gradle 9.5.0 and the project uses Android Gradle Plugin 9.3.3.
Use JDK 21 and install SDK platform 36, NDK 23.2.8568313 and CMake 3.22.1 through
the SDK manager. Run the commands below from the repository root.

## Try projection without a phone

Start an Android emulator and install the [debug APK](../README.md#building).
For CarPlay, skip to the [local checks](#carplay-checks).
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
at its absolute path. The server loops the stream at about 30 fps. `FAKE_PHONE_FPS=60` doubles
the rate, `FAKE_PHONE_JITTER_MS=40` delivers frames unevenly like a busy Wi-Fi network and
`FAKE_PHONE_ACK_DELAY_MS` delays the replies. To start from the
dashboard, save the emulator address under **Type the address** and tap **Connect**.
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

Android Auto uses the following path from the phone to the radio.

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

The dashboard, connection and setup screens share
[ScenePage](../app/src/main/java/me/ri3d/openauto/ui/ScenePage.java), which keeps the main
button in one place. [Skin](../app/src/main/java/me/ri3d/openauto/ui/Skin.java) holds the
colours for each time of day. Display sizes are covered by `scene.xml` and `dimens.xml` in the
`values` folders, from short displays to 1280 × 720.

See the [design notes](DESIGN.md) for implementation details.

## CarPlay checks

The build includes the [receiver](../app/src/carplay/) and runs its
[tests](../app/src/carplayTest/) as part of `:app:testDebugUnitTest`.
To check the installed app without a phone, open **Settings › CarPlay**.

1. Open **Receiver check**. Wait for the local checks to finish. The certificate is marked as
   not added yet when the device has no provisioned identity. Tap **Close**.
2. Open **Screen and touch**. Check that the frame count at the lower right increases. Swipe
   across the sample video with one or two fingers. The rings should sit under your fingers.

[Live USB and wireless projection](GUIDE.md#carplay-experimental) remain unverified.
Both require an iPhone and a provisioned accessory identity. The APK does not supply one.
See the [component licenses](DEPENDENCIES.md#credits) before distributing a build.

### Provision a CarPlay identity on a debug build

The [in-app import](GUIDE.md#import-an-accessory-identity) works in both debug and release
builds. For a debug radio without a compatible file picker, you can also use ADB.

Use a trusted local emulator or USB-connected radio with your OpenAuto debug APK installed.
Keep the credentials outside the checkout. The [provisioning script](../tools/provision-carplay-identity.ps1)
uses only these two files from the same directory.

| File | Format |
| --- | --- |
| `identity.pk8` | Unencrypted DER PKCS#8 private key for P-256, up to 16 KiB |
| `certificate.p7b` | Matching DER X.509 certificate or PKCS#7 containing one certificate, up to 4 KiB for iAP2 |

In PowerShell 7.3 or later, run `adb devices` and substitute the intended serial and directory.

```powershell
.\tools\provision-carplay-identity.ps1 -Serial emulator-5554 -IdentityDir "$HOME\Downloads\mfi_identity"
```

The script checks the pair and uses `adb run-as` to install both files in the app’s private
`files/carplay-identity/` directory. It leaves an existing identity untouched. Clearing app
data or uninstalling OpenAuto removes the identity. Reopen **CarPlay › Receiver check**
and look for **PASS   Accessory identity**. Only a real iPhone can confirm acceptance.

## Translations

Each language has a `values-xx` folder in both `app/src/main/res` and `app/src/carplay/res`. To add one, copy
the German folders, translate the texts and add the language to `LANGUAGES` and `LANGUAGE_NAMES` in
[LocalizedActivity](../app/src/main/java/me/ri3d/openauto/LocalizedActivity.java). If it writes dates in
another order, extend `datePatterns` in [ClockView](../app/src/main/java/me/ri3d/openauto/ui/ClockView.java).
Lint reports missing texts and wrong placeholders. A language adds about 38 KB to the APK.

Barlow has Latin letters only. Android draws other alphabets in its own font.

French, Spanish, Italian, Portuguese, Dutch and Polish were translated by machine. Corrections from native
speakers are welcome.

## Release builds

`:app:assembleRelease` leaves the APK unsigned unless `keystore.properties` is next to
`settings.gradle.kts`. A local signing configuration uses `storeFile`, `storePassword`,
`keyAlias` and `keyPassword`. Keep the keystore and its properties private.

The [release workflow](../.github/workflows/release.yml) runs for `v*` tags. It builds
the OpenAuto APK using the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
`KEY_ALIAS` and `KEY_PASSWORD` and attaches it to the GitHub release.
