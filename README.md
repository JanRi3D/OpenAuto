<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="88" alt="OpenAuto icon">
</p>

<h1 align="center">OpenAuto</h1>

<p align="center">
  Android Auto on the Android car radio you already have, even an old and slow one.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-4.1%2B-3ddc84" alt="Android 4.1+">
  <img src="https://img.shields.io/badge/minSdk-16-blue" alt="minSdk 16">
  <img src="https://img.shields.io/badge/APK-~1%20MB-ff9955" alt="APK about 1 MB">
  <img src="https://img.shields.io/badge/language-Java-orange" alt="Java">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="License: MIT"></a>
</p>

<p align="center">
  <img src="docs/images/launcher.png" width="760" alt="OpenAuto launcher">
</p>

OpenAuto is an Android Auto receiver. Install it on an Android head unit, connect a phone, and the
phone's Android Auto interface appears on the radio's screen with touch, music, navigation prompts
and the microphone.

It is written from scratch in Java against the plain platform APIs: no AndroidX, no Kotlin, no
frameworks. That keeps the APK at about 1 MB and lets it run on Android 4.1 with a few hundred
megabytes of RAM, the kind of radio that never got Android Auto from its manufacturer.

> Not affiliated with or endorsed by Google. Android Auto is a trademark of Google LLC. Google does
> not document the head-unit protocol; this implementation follows what open-source projects have
> worked out, see [docs/protocol-reference.md](docs/protocol-reference.md).

## Contents

[Features](#features) · [Quick start](#quick-start) · [Connecting a phone](#connecting-a-phone) ·
[Track buttons](#track-buttons-in-0150) · [Dashboard](#dashboard-and-projection-in-0130) · [Audio](#sound-and-calls-in-0120) ·
[Startup](#automatic-startup-and-phone-switching-in-0110) · [Playback](#wireless-playback-in-0100) ·
[Controls](#controls-location-and-colours) ·
[Settings](#settings) · [How it works](#how-it-works) · [Status](#status) ·
[Troubleshooting](#troubleshooting) · [Building](#building) · [Development](#development) ·
[License](#license)

## Features

In **0.15.0**, [Test track buttons](#track-buttons-in-0150) shows whether Android
or the ADAYO radio detects Next and Previous on your steering wheel. Experimental support
for forwarding ADAYO track buttons during projection is off by default.

| | |
|---|---|
| **Three ways to connect** | USB cable, Wi-Fi by IP address, or automatic wireless over Bluetooth with a hotspot or Wi-Fi Direct (experimental) |
| **Self Mode** | Runs against Android Auto on the same device (Android 9+) |
| **Video** | H.264, optional H.265 over Wi-Fi, 480p to 1080p at 30 or 60 fps |
| **Any screen shape** | The phone lays out for the radio's aspect ratio, so wide 8:3 screens are filled without stretching |
| **Audio** | Music, navigation, assistant and microphone, with adaptive buffering and optional AAC for Wi-Fi music |
| **Controls** | Multi-touch, two-finger edge swipes, media keys, button mapping and rotary navigation |
| **Fast on old hardware** | Encryption runs through the system's own OpenSSL on Android 4.1–5.1 |
| **Robust** | Reconnects after a dropped connection; clean stop from either side |
| **Diagnostics** | Optional live playback stats, a video test, device details, USB devices and a connection log |

<p align="center">
  <img src="docs/images/settings.png" width="49%" alt="Video settings">
  <img src="docs/images/diagnostics.png" width="49%" alt="Diagnostics">
</p>

## Quick start

1. [Download the signed v0.15.0 APK](https://github.com/JanRi3D/OpenAuto/releases/download/v0.15.0/openauto-0.15.0-release.apk)
   and install it on the radio.
2. Open OpenAuto. **Test video playback** runs short clips at 480p, 720p and 1080p on the radio.
   Apply the suggested resolution at 30 fps or close to keep your settings. You can repeat this under **Settings › Video**.
   Choose **Wireless**, **Wired** or **Self Mode** to connect. **Skip setup** opens the dashboard.
3. Use **Settings › General › Connection setup** to reopen the guide. On radios with existing settings,
   the dashboard opens directly. USB attachment and scripted connection launches bypass the guide.

Earlier release builds are available in [dist/](dist/).

<p align="center">
  <img src="docs/images/setup.png" width="48%" alt="First run with wireless, wired and Self Mode choices">
  <img src="docs/images/video-test.png" width="48%" alt="Decoder test recommending 720p at 30 fps">
</p>

## Connecting a phone

The launcher highlights the active connection, or **Wired** when it detects a phone on USB.
Tap **Video**, **Audio** or **Bluetooth** beside the clock to open those settings directly.
The gear opens all settings. If a connection fails, tap **Details** for the full message.

### Wired (USB)

1. Check that the radio reports **USB host › Yes** in Diagnostics. Leave **Settings › General ›
   Start on USB connection** on (the default). This works independently of **Open after boot**
   and the wireless **Connect on launch** setting.
2. Unlock the phone and plug it in with a data cable. On the radio, choose **OpenAuto** and
   **Always** or **Use by default** when Android asks. If you see a USB notification instead,
   tap it first. Android may ask again when the phone switches to accessory mode.
3. On later connections, Android can bring OpenAuto to the front from the radio app and start
   projection. USB takes priority while OpenAuto is waiting for a wireless phone. It leaves an
   active connection alone. To start manually, turn the option off and tap **Wired** on the dashboard.

If nothing opens, select **File transfer** on the phone and reconnect. A charging-only connection
without a recognised USB interface cannot trigger startup. If the radio does not offer a USB app
chooser, open OpenAuto and tap **Wired**.

### Wireless by IP address

1. Choose **Wireless › Manual Wi-Fi** in the guide, or **Settings › Wireless › Manual Wi-Fi**.
   Open **Wi-Fi settings** and join the phone’s hotspot or the same Wi-Fi network as your phone.
2. On the phone, open Android Auto settings. Tap **Version** ten times and confirm developer mode.
   Open the menu and choose **Start head unit server**. See the [Android Auto head unit guide](https://developer.android.com/training/cars/testing/dhu).
3. Enter the phone’s IP address or hostname. Leave the port at **5277** unless you changed it.
   If the phone is hosting the network, tap the suggested gateway address when available.
   On shared Wi-Fi, use the IP in the phone’s Wi-Fi details or use the optional discovery step below.
4. **Save** stores the address for the Wireless tile. **Connect** saves it and starts the session.
   After a failed attempt, choose **Try again** or **Wireless setup**. To clear saved addresses,
   open **Settings › Wireless › Forget all Wi-Fi addresses**.

**Find a phone on Wi-Fi** can fill in the address and port for you. This option needs OpenAuto on
both devices. After starting Android Auto’s head unit server, open **Manual Wi-Fi › Find a phone on Wi-Fi**
on each device. On the phone, tap **Share this phone**. Select the matching name on the radio,
check the address and tap **Connect**. Other devices on this network can see the announcement
for one minute or until you leave the screen. If the network blocks discovery, enter the IP manually.
Manual entry only requires OpenAuto on the radio.

<p align="center">
  <img src="docs/images/phone-discovery.png" width="48%" alt="Choosing the name displayed on the phone">
  <img src="docs/images/wireless.png" width="48%" alt="Manual Wi-Fi with the discovered address and port">
</p>

### Automatic wireless (experimental)

1. Open **Wireless › Automatic pairing**. The guide checks Bluetooth and hotspot support and asks for
   the permissions required by this Android version. Android uses [Nearby devices or location access](https://developer.android.com/develop/connectivity/wifi/localonlyhotspot)
   for a local hotspot.
2. Open **Bluetooth settings**, pair the phone and return to the guide. Choose a paired phone or
   leave **Any paired phone** selected. **Save** keeps this choice for the Wireless tile.
3. Tap **Connect** to start the radio’s hotspot. With no paired devices you can choose **Wait for phone**
   and pair while listening. If the radio cannot host the network, choose **Use manual Wi-Fi**.

The radio sends the network details over Bluetooth and listens on TCP 5288. By default it tries
paired phones every 20 seconds. Choosing a specific phone limits outgoing attempts to that phone.
Commercial dongles also expose a Bluetooth headset profile. An app cannot register that profile
using public APIs, so automatic pairing still needs verification on a physical radio and phone.

### Self Mode

Android Auto and OpenAuto on the same device over loopback. Needs Android 9 or newer and the
**Start head unit server** developer setting. Unavailable on older radios, and the app says so.

### While projecting

Back disconnects and returns to the launcher. Android Auto’s own Exit entry keeps the connection.
Enable **Settings › Diagnostics › Live playback stats** to see frame rate, video and music data rate,
buffered music and, when available, the shared Wi-Fi signal. The overlay passes touches through.

### Smoother wireless playback

- **Settings › Audio › Adaptive Wi-Fi audio** is on by default. It adjusts the music buffer to
  absorb late packets and corrects timing gradually. For a shared network, start with 720p at 30 fps.
- **AAC music over Wi-Fi** under Expert is experimental. The switch is off by default, but
  **Adaptive Wi-Fi quality** can request AAC on a limited link. It reduces music
  bandwidth on compatible phones. A decoder error triggers one reconnect with PCM.
  Voice and guidance keep using PCM. Reconnect after changing either audio setting.
- **Settings › Wireless › Resume music after reconnecting** is off by default. With automatic
  reconnect enabled, OpenAuto can send one Play command if music was streaming immediately before
  a brief drop and has not restarted. It checks the address or selected Bluetooth phone and
  the name and brand reported by Android Auto.

## Track buttons in 0.15.0

Park and disconnect the phone. Open **Settings › Input › Test track buttons** and tap Next
and Previous on the steering wheel once each.

- If both **Android** counters increase, keep the default settings.
- If **ADAYO** detects a button Android misses, leave **Hardware media keys** on, tap
  **Enable ADAYO** and reconnect. If a button skips two tracks, disable ADAYO on the same screen.
- If neither counter changes, try [Map a button](#controls-location-and-colours) in case the
  radio sends a different Android key.

The experimental ADAYO option uses the HM4Q02D radio’s factory key service and never writes
to the CAN bus. It forwards track changes only during foreground projection.

## Dashboard and projection in 0.13.0

Choose **System**, **English** or **Deutsch** in **Settings › General › Language**.
Open **Settings › Dashboard** for the accent colour, 24-hour clock, night dimming and shortcuts.

- Hold the mixer button during projection or enable the **Quick settings button** at the lower
  left. From there you can change brightness, show live stats, switch phones or end a session.
- On supported Android 8+ devices, choose **Picture-in-picture** in Quick settings. Enable
  it in Dashboard to shrink the map automatically when you press Home.
- Under **Settings › Input**, enable **Two-finger edge swipes** and assign an action to each
  side. Start both fingers close to the same edge and swipe inward. Pinch elsewhere to zoom.
- Enable **Floating launcher** to return from another app. Allow display over other apps when
  Android asks. Drag the button to move it. It disappears when projection ends.
- To use OpenAuto as the radio’s Home screen, enable **Use as car launcher** and choose
  OpenAuto in Android’s Home app settings. You can switch back there at any time.

<p align="center">
  <img src="docs/images/dashboard-de.png" width="760" alt="German dashboard on an Android 17 emulator">
</p>

## Sound and calls in 0.12.0

Under **Settings › Expert**, music, spoken directions and alerts can each use a different Android
volume stream. **Pause other audio** asks for audio focus during playback. These settings depend
on the radio firmware. The microphone can use speech recognition, raw microphone or voice chat
input, with optional echo cancellation, noise suppression and gain control. Reconnect after changes.

Under **Settings › Audio**, enable **Make room for calls** to mute projection audio and release the assistant microphone during
a phone call. Optionally keep the projection visible. Call sound remains on the phone or the existing
Bluetooth hands-free connection. **Android media controls** shares title, artist and artwork with the
radio’s Android media session on Android 5+. Both features are opt-in and exclude Self Mode.
For speed-dependent music volume, first enable radio GPS sharing. Speed is used only while the
phone has subscribed to GPS and projection is in the foreground.

## Automatic startup and phone switching in 0.11.0

- Hold **Wireless** on the dashboard to switch between up to six saved addresses or paired phones.
  Changing the phone disables **Connect on launch**. **Forget all Wi-Fi addresses** clears the list.
- **General** can open OpenAuto at boot or on screen wake. **Bluetooth** can trigger on a selected
  paired device. Under **Wireless**, remember the current network to trigger when it connects.
  Screen wake and Android 8+ network events require the app process to be alive. Android may
  hide network names or restrict background starts. Allow notifications for the tap-to-open
  fallback, or grant display-over-apps access for direct launch on compatible radios.
- **Connect on launch** also works with automatic pairing. Enable it separately to start
  projection when OpenAuto opens. The dashboard offers three seconds to cancel.
- **Expert › Automatic pairing network** can create a temporary Wi-Fi Direct group in place
  of the hotspot. It still uses Bluetooth. Android 10+ can request 5 GHz first. Actual band
  selection is up to the driver. This experimental mode may disconnect shared Wi-Fi.
  Keep **Manual Wi-Fi** for an existing shared network.

## Wireless playback in 0.10.0

**Wireless › Adaptive Wi-Fi quality** limits a weak or detected 2.4 GHz connection to at most
720p/30 and requests AAC on Android 5 and newer. It preserves your saved video settings.
After repeated music gaps, buffer refills or decoder restarts, the next connection to that
endpoint tries a lower resolution, down to 480p. Turn the option off to use fixed settings.
Under **Expert › Wi-Fi video codec**, H.265 is optional on compatible radios. OpenAuto retries
with H.264 if the first picture fails after discovery. USB and Self Mode stay on H.264.

**Diagnostics** offers a shareable last Wi-Fi playback report. The live overlay shows frame age,
decoder queue depth and restarts, audio buffer and refills, app CPU usage (100% per core),
and station frequency and signal where available. A static map can have a low frame rate.
Compare audio gaps and refills with decoder restarts before changing resolution.

## New in 0.9.0

Version 0.9.0 adds the controls and settings below to the wireless changes in 0.8.0.

### Connect on launch

Save your phone’s address in **Manual Wi-Fi**, then turn on **Settings › Wireless › Connect on launch**.
OpenAuto waits up to 15 seconds for Wi-Fi when you open it from the app icon. Tap the countdown
to cancel, or let OpenAuto try the saved address once after three seconds. The phone’s head unit
server must already be running. Changing the address or port, forgetting it or saving automatic
pairing switches this option off. Opening Settings or leaving the dashboard cancels a pending attempt.

### Audio mixer

Use **Settings › Audio › Audio mixer** to balance music, navigation and assistant speech, and
system sounds. Changes take effect immediately and leave the radio’s master volume alone.
**Music during prompts** is a percentage of the music level. With music at 80% and prompts
at 50%, music plays at 40% of its original level while the phone requests quieter playback.
**Reset levels** restores all three tracks to 100% and music during prompts to 25%.

For access during projection, choose **Left** or **Right** under **Audio › Mixer button** or
map a physical button to **Audio mixer**. The on-screen shortcut is off by default.

<p align="center">
  <img src="docs/images/connect-on-launch.png" width="48%" alt="Dashboard with a three-second countdown and Cancel button">
  <img src="docs/images/mixer.png" width="48%" alt="Audio mixer with independent levels and music reduced during prompts">
</p>

### Controls, location and colours

- Open **Settings › Input › Map a button**. Press and release a steering wheel, radio or keyboard
  button, then choose its action. Tap a saved button to edit or remove it. Only keys Android
  delivers to the app can be mapped. Volume keeps its usual behaviour unless you map it.
- **Rotary and direction keys** are on by default. Turn the dial or use the arrow keys to
  navigate and press the dial or Enter to select. Use **Reverse dial direction** if needed.
  Touchscreens can also send multi-finger gestures such as pinch to zoom.
- **Settings › General › Share radio GPS** is off by default. To use it, turn on location,
  grant precise access and reconnect over USB, automatic wireless or the saved Manual Wi-Fi
  address. OpenAuto sends fresh fixes only when the phone requests them and projection is in
  the foreground. Leaving projection stops sharing. Sharing is disabled in Self Mode.
- **Settings › Video › Night mode › System** follows the radio’s light or dark theme.
  **Auto** keeps the existing schedule with night colours from 20:00 to 07:00.

<p align="center">
  <img src="docs/images/controls.png" width="48%" alt="Input settings with button mapping and dial controls">
  <img src="docs/images/gps.png" width="48%" alt="Share radio GPS in General settings">
</p>

## Settings

The gear opens **General** with USB startup at the top. The dashboard shortcuts still open their
own categories. **Expert** requires a four-digit code each time you enter. Changes persist after
you leave, but the controls lock when you switch categories or leave Settings.

If a change affects video, audio or pairing, choose **General › Help and reset › Restore expert
defaults** and reconnect before reporting an issue. This option appears when expert settings
have been saved. It works without the code and keeps saved phones and everyday settings.

| Category | What it holds |
|---|---|
| General | USB auto-start, startup triggers, language, connection setup, keep screen on, radio GPS, system bars, minimize button, reset |
| Dashboard | Colours, clock, dimming, quick settings, picture-in-picture, floating launcher, Home app choice |
| Video | Resolution, frame rate, DPI, screen fit, day and night colours, playback test |
| Audio | Call handling, media session, mixer and shortcut, media, adaptive Wi-Fi audio, navigation and assistant audio, microphone |
| Input | Two-finger swipes, media keys, track button test, ADAYO support, Back key behaviour, button mapping, rotary and direction keys |
| Bluetooth | Adapter state, discoverable, phone for wireless |
| Wireless | Adaptive quality, saved phones, guided setup, manual Wi-Fi, connect on launch, phone discovery, automatic pairing, reconnect, resume music, forget address |
| Diagnostics | Last Wi-Fi report, live playback stats, device information, decoder details and connection log |
| Expert | Video output and decoder, Wi-Fi codecs, audio routing and focus, microphone source and effects, Wi-Fi Direct and band preference |

These picture settings can help with differences between head units.

| Setting | Default | Change it when |
|---|---|---|
| Screen fit: Fill / Bars | Fill | the phone's layout is cut off: Bars shows the whole frame |
| Video output: Auto / Direct / Direct 2 / Compatible | Auto | the picture is squeezed or shifted: try the next one. Direct and Direct 2 use the display hardware (fast) and differ in how the margins are cropped; Compatible draws the frame itself (always right, slower on weak GPUs) |
| Decoder: Hardware / Software | Hardware | the picture is corrupt or missing |

## How it works

```mermaid
flowchart LR
    phone["Phone<br>Android Auto"]
    subgraph unit["Head unit: OpenAuto"]
        direction LR
        transport["USB accessory<br>or TCP"] --- session["Framing, TLS,<br>session"]
        session --> video["Video"] --> codec["MediaCodec<br>to the screen"]
        session --> audio["Audio"] --> track["AudioTrack"]
        mic["Microphone"] --> session
        touch["Touch, keys"] --> session
    end
    phone <--> transport
```

The phone is the server and does the heavy lifting: it renders its interface, encodes it as H.264 or H.265
and sends it together with audio (PCM by default). The head unit authenticates with TLS, announces its screen,
audio and input capabilities, decodes what arrives and sends touch and microphone data back. Each
kind of data has its own channel inside one multiplexed, encrypted connection.

The protocol core in [`aa/`](app/src/main/java/me/ri3d/openauto/aa) is plain Java without Android
dependencies. More in the [design notes](docs/DESIGN.md) and the
[protocol reference](docs/protocol-reference.md).

## Status

| | |
|---|---|
| Wi-Fi by IP address | Works |
| Wired USB | Connects and projects on a real radio (ADAYO AC822X, Android 4.2.2, 1920x720) |
| Video, touch, media audio | Work; 30 fps on the emulators |
| Automatic wireless | Implemented, not yet verified with a phone |
| Microphone | Channel works; capture not yet exercised with the assistant |
| Button mapping, rotary controls, multi-touch, radio GPS and system theme | [Tested with a scripted phone](docs/TEST-RESULTS.md#3e-controls-gps-and-theme-in-090-dev) in 0.9.0 |
| Audio mixer and connect on launch | [Tested on emulators](docs/TEST-RESULTS.md#3f-audio-mixer-and-connect-on-launch) in 0.9.0 |
| Boot and Bluetooth triggers, call handling | Implemented, awaiting radio testing |
| Picture-in-picture and H.265 | [Tested with a scripted phone](docs/TEST-RESULTS.md#projection-and-audio-in-0130) on Android 17 |

The latest wireless changes have been tested with a scripted phone on Android emulators.
Testing on a physical radio is still open. See [feature status](docs/STATUS.md)
and [measurements and limitations](docs/TEST-RESULTS.md#projection-and-audio-in-0130).

## Troubleshooting

| Problem | What to do |
|---|---|
| "The phone accepted the connection but did not answer" | Stop and start the head unit server in Android Auto's developer settings and keep the phone awake |
| Sound cuts out or video slows down on Wi-Fi | Turn on **Settings › Diagnostics › Live playback stats**. After disconnecting, include the final video, media and longest gaps entries from **Connection log** when reporting the issue. |
| Squeezed or shifted picture, or low frame rate | Try **Video › Screen fit** first. Video output overrides are in **Expert**. |
| Corrupt or missing picture | Run the playback test in **Video**. The Software decoder is in **Expert**. |
| Android Auto is active but USB shows no picture | OpenAuto requests a fresh frame after three seconds. If the picture stays blank, tap **Restart video** or open **Diagnostics** and check the USB video entries in the connection log. |
| **Make discoverable** cannot open the Bluetooth dialog | OpenAuto tries the system Bluetooth settings. If the radio also lacks that screen, pair the phone in the radio’s Bluetooth app or use **Manual Wi-Fi**. |
| The phone is not found on USB | Settings › Diagnostics lists each USB device with a "phone / not a phone" verdict; switch the phone to file transfer |
| Wired says "USB unavailable" | Android does not report USB host support. Tap **Wired**, then **Wireless setup** to set up Wi-Fi |

To report a problem, collect logs while reproducing it:

```bash
powershell -ExecutionPolicy Bypass -File tools\collect-radio-logs.ps1 <radio-ip>
```

The script gathers logcat, compositor state and CPU usage over ADB into `radio-logs/`.

## Building

Android Gradle Plugin 9.3.3, Gradle 9.5.0 (wrapper), JDK 21 (the Android Studio JBR works), compileSdk
36, minSdk 16, NDK 23.2.8568313 and CMake 3.22.1 from the SDK manager (they build a small JNI shim,
see [docs/DEPENDENCIES.md](docs/DEPENDENCIES.md)).

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Install the debug build with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
Debug and GitHub release builds use different signing keys, so a debug APK cannot update an
installed GitHub release in place. `assembleRelease` signs the APK when a
`keystore.properties` file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) sits next to
`settings.gradle.kts`; without it the release build stays unsigned.

Pushing a `v*` tag runs [the release workflow](.github/workflows/release.yml), which builds the signed
APK from the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` repository secrets
and attaches it to the GitHub release.

## Development

The protocol core is tested on the JVM against a scripted phone, which can also serve an emulator:

```bash
# a scripted phone on port 5277 that streams an H.264 Annex B file
FAKE_PHONE_PORT=5277 FAKE_PHONE_VIDEO=stream.h264 ./gradlew :app:testDebugUnitTest --tests '*FakePhoneServerTest*' -i
# an emulator connects to it
adb shell am start -n me.ri3d.openauto/.LauncherActivity --es connect_ip 10.0.2.2 --ei connect_port 5277
```

`REAL_PHONE_HOST=<ip> ./gradlew :app:testDebugUnitTest --tests '*RealPhoneProbeTest*' -i` runs the
production session against a real phone from the build machine and traces every message.

| Path | Contents |
|---|---|
| `aa/` | framing, TLS, channels, session state machine, H.264 helpers |
| `transport/` | USB accessory and TCP transports |
| `media/` | video decoder, audio output, microphone |
| `wireless/` | Manual address validation, automatic setup checks, Bluetooth credential exchange, hotspot |
| `ui/`, `settings/`, `diag/` | views, settings rows, diagnostics |
| `src/main/cpp/` | JNI shim over the system's OpenSSL |

Documentation: [design notes](docs/DESIGN.md) · [dependencies](docs/DEPENDENCIES.md) ·
[protocol reference](docs/protocol-reference.md) · [feature status](docs/STATUS.md) ·
[test results](docs/TEST-RESULTS.md)

## Known limitations

- No way of cropping the video margins works on every device, which is why Video output is a
  setting (docs/TEST-RESULTS.md §3a, §3b).
- Some radios handle steering wheel buttons entirely in firmware. ADAYO support has been
  [tested with a simulated dispatcher](docs/TEST-RESULTS.md#adayo-track-buttons-experimental)
  and still needs a test on the physical radio.
- The client certificate the phone requires is the one all open-source receivers embed; see
  docs/DESIGN.md §1. It is a replaceable asset under `app/src/main/assets/tls/`.
- Menus are available in English and German. Technical logs and some device details remain in English.

## Acknowledgements

The protocol knowledge comes from [aasdk](https://github.com/f1xpl/aasdk) and
[openauto](https://github.com/f1xpl/openauto) by f1xpl,
[WirelessAndroidAutoDongle](https://github.com/nisargjhaveri/WirelessAndroidAutoDongle),
[aa-proxy-rs](https://github.com/manio/aa-proxy-rs) and
[headunit](https://github.com/mikereidis/headunit). The implementation is independent of them; the
head-unit certificate is the one aasdk publishes.
Fonts: Barlow (SIL Open Font License). TLS: Bouncy Castle.

## License

OpenAuto is released under the [MIT License](LICENSE). It covers the source in this repository and
every release except one. You may share the APK, for example as a mirror, as long as the license
text goes with it.

The exception is the v0.6.0-carplay1 release, together with the commits that carried its CarPlay
receiver. That code was adapted from DiPlay/xcertplay and stays under GPL-3.0. CarPlay has since
been removed, and the current source and later releases contain no GPL code.

Bouncy Castle and the Barlow fonts keep their own licenses, and the head-unit TLS certificate is
the one aasdk publishes; see [third-party notices](THIRD_PARTY_NOTICES.md). Android Auto is a
trademark of Google LLC; the license grants no rights to the name.
