# OpenAuto

**[Download v0.19.0 APK](https://github.com/JanRi3D/OpenAuto/releases/download/v0.19.0/openauto-0.19.0-release.apk)** · [Releases](https://github.com/JanRi3D/OpenAuto/releases) · [User guide](docs/GUIDE.md) · [Discord](https://discord.gg/YvdFxxcmeg) · [Telegram](https://t.me/+6EHun1vSMP00MTgy)

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="160" alt="OpenAuto logo">
</p>

OpenAuto brings Android Auto to car radios and tablets running **Android 4.1 or newer**.
Connect an Android phone over USB or Wi-Fi for maps, music and voice directions.
Control playback with the touchscreen, a rotary dial or supported steering wheel buttons.

The signed v0.19.0 APK includes Android Auto and [experimental CarPlay](#carplay-experimental).
Live CarPlay requires your radio’s accessory identity. Menus are in English, German, French,
Spanish, Italian, Portuguese, Dutch and Polish.

[Screenshots](#screenshots) · [How to use](#how-to-use) · [Settings and Expert mode](#settings-and-expert-mode) · [Known issues](#known-issues) · [Building](#building)

## Screenshots

<img src="docs/images/dashboard.png" width="1280" alt="OpenAuto dashboard with the last used phone and one large Connect button">

<img src="docs/images/android-auto.png" width="1280" alt="Android Auto projected from a phone over Wi-Fi, with Beenden in the upper left of the app grid">

<img src="docs/images/quick-settings.png" width="1280" alt="Quick settings below Android Auto, with volume levels on the left and shortcuts on the right">

<img src="docs/images/expert.png" width="1280" alt="OpenAuto Expert settings showing video output, decoder and Wi-Fi codec choices">

## How to use

Install OpenAuto on the radio and open it while parked. The large coloured button is always
the next step. Everything else is on the right.

To check 480p, 720p and 1080p without a phone, tap **No phone here?** Apply the suggested
resolution and frame rate or keep your current settings. You can repeat the test under
**Settings › Video › Test video playback**.

### Wired USB

1. Unlock your Android phone and connect it to the radio with a USB data cable.
2. Select **OpenAuto** when Android asks which app to open. Choose **Always** to start automatically next time.
3. Tap **USB cable** if projection doesn’t start. If it says **USB unavailable**, check [USB host support](docs/GUIDE.md#wired-usb) or use Wi-Fi.

### Wireless

- **[Manual Wi-Fi](docs/GUIDE.md#wireless-by-ip-address)** works on a shared network or a phone hotspot.
  Start the head unit server in Android Auto’s developer settings on the phone. On the radio, choose
  **Android phone › Type the address**, enter the phone’s IP address, keep port **5277** and tap **Connect**.
- **[Automatic pairing](docs/GUIDE.md#automatic-wireless-experimental)** uses Bluetooth to set up Wi-Fi.
  Pair the phone with the radio, then choose **Android phone › Automatic pairing**. This mode is experimental.
- **[Self Mode](docs/GUIDE.md#self-mode)** runs both apps on one Android 9+ device.
  Start the head unit server on that device and tap **This device › Start**.

The dashboard remembers the last phone. Hold **Connect** to [switch between saved phones](docs/GUIDE.md#startup-and-phone-switching).

### CarPlay (experimental)

Open **Settings › CarPlay**. Try **Screen and touch** or **Receiver check** without a phone.
For USB or wireless CarPlay, [import your radio’s certificate and key](docs/GUIDE.md#import-an-accessory-identity)
there. **iPhone** then appears on the dashboard. The APK contains no accessory credentials. Live iPhone projection remains unverified.

### Return to the main menu

Open Android Auto’s app grid and tap **Exit** (**Beenden** in German). OpenAuto returns
to the dashboard and keeps the phone connected. Tap **Return to Android Auto** to resume.

To disconnect, tap **Disconnect** on the dashboard. To do it without leaving the map, enable **Settings › Dashboard › Quick settings button**. During
projection, tap the round button in the lower left and choose **End connection**
(**Verbindung trennen**). You can also hold the [mixer shortcut](docs/GUIDE.md#audio-and-calls)
to open the same menu.

## Settings and Expert mode

Tap **Settings** on the OpenAuto dashboard. **Video** controls resolution and frame rate.
In **Audio**, lower **Music during prompts** to hear directions more clearly.
To check the steering wheel controls, open **Input › [Test next and previous](docs/GUIDE.md#track-buttons)**.

**The Expert code is `1001`.** Tap **Expert** in the top right and enter the code to change
the decoder, audio routing or wireless options. Tap **Lock** to go back and reconnect
to apply changes.

If a change causes trouble, choose **General › Expert settings are changed**.
This works without the code and keeps your saved phones and everyday settings.
See [Expert settings and recovery](docs/GUIDE.md#expert-settings). The experimental switch for
[YouTube while parked](docs/GUIDE.md#youtube-while-parked-experimental) is there too.

## Known issues

- If the picture stutters or music cuts out over Wi-Fi, enable **Settings › Diagnostics › Live playback stats** and check the [wireless playback guide](docs/GUIDE.md#wireless-playback).

[Troubleshooting](docs/GUIDE.md#troubleshooting)

## Building

Use JDK 21, Android SDK 36, NDK 23.2.8568313 and CMake 3.22.1. Run these commands from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `.\gradlew.bat`. The debug and signed release APKs use different signing keys.

[Development guide](docs/DEVELOPMENT.md) · [Design](docs/DESIGN.md)

## License

Copyright © 2026 Jan Ried. OpenAuto’s Android Auto code uses the [GNU Affero General Public License v3.0](LICENSE). See [component licenses](docs/DEPENDENCIES.md#credits) for CarPlay and dependencies.

Android Auto and YouTube are trademarks of Google LLC. OpenAuto is independent of Google.
