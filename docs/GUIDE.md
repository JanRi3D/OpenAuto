# OpenAuto user guide

OpenAuto runs on radios and tablets with Android 4.1 or newer. The
[v0.16.0 release](https://github.com/JanRi3D/OpenAuto/releases/tag/v0.16.0)
includes Android Auto and experimental CarPlay in one APK.

[First run](#first-run) · [Android Auto](#connecting-a-phone) · [CarPlay](#carplay-experimental) · [Startup](#startup-and-phone-switching) ·
[Dashboard](#dashboard-and-projection) · [Track buttons](#track-buttons) · [Controls](#controls-and-gestures) ·
[Audio](#audio-and-calls) · [Wireless playback](#wireless-playback) · [Settings](#settings) ·
[Troubleshooting](#troubleshooting)

## First run

1. Park the car and open OpenAuto. Tap **Test video playback** to check how well the radio
   decodes the bundled 480p, 720p and 1080p clips. You can run this without a phone.
2. Apply the suggested resolution at 30 fps, or tap **Close** to keep your current settings.
   Repeat the test anytime under **Settings › Video**.
3. Choose **Wired** or **Wireless** for Android Auto, or **CarPlay** for an iPhone.
   On Android 9 and later, **Self Mode** runs Android Auto on the radio itself.
   **Skip setup** opens the dashboard. Reopen setup under **Settings › General › Connection setup**.

Radios with saved settings open the dashboard directly. Plugging in a phone over USB can
start a connection even if you have yet to finish setup.

<p align="center">
  <img src="images/setup.png" width="48%" alt="OpenAuto setup with Android Auto and CarPlay connection choices">
  <img src="images/video-test.png" width="48%" alt="Video playback test recommending 720p at 30 fps">
</p>

## Connecting a phone

For an iPhone, go to [CarPlay](#carplay-experimental). For Android Auto, choose
[USB](#wired-usb) for a cable connection or [Manual Wi-Fi](#wireless-by-ip-address) for an
existing network. [Automatic pairing](#automatic-wireless-experimental) uses Bluetooth
to set up Wi-Fi. [Self Mode](#self-mode) runs both apps on one device.

### Wired (USB)

1. Check **Settings › Diagnostics** for **USB host › Yes**. Leave **Settings › General ›
   Start on USB connection** on. This default works independently of **Open after boot**
   and **Connect on launch**.
2. Unlock the phone and plug it into the radio with a USB data cable. If a USB notification
   appears, tap it. Choose **OpenAuto** and **Always** or **Use by default** on the radio.
   Android may ask again when the phone switches to accessory mode.
3. Next time, Android can bring OpenAuto to the front and start projection. USB takes priority
   while OpenAuto waits for a wireless phone. An active session stays connected.

To start manually, turn off **Start on USB connection** and tap **Wired** on the dashboard.
If the radio never offers an app chooser, select **File transfer** on the phone and reconnect.
A charging-only connection cannot trigger startup.

### Wireless by IP address

1. Open **Wireless › Manual Wi-Fi** in the guide or **Settings › Wireless › Manual Wi-Fi**.
   Tap **Wi-Fi settings**. Join the phone’s hotspot or connect both devices to the same network.
2. On the phone, open Android Auto settings. Tap **Version** ten times and confirm developer
   mode. Open the menu and choose **Start head unit server**. See the
   [Android Auto head unit guide](https://developer.android.com/training/cars/testing/dhu).
3. Enter the phone’s IP address or hostname. Keep port **5277** unless you changed it.
   For a phone hotspot, try the suggested gateway address. On shared Wi-Fi, find the phone’s
   address in its Wi-Fi details or use discovery below.
4. Tap **Connect** to save the address and start projection. **Save** stores the address for
   the **Wireless** tile. If the connection fails, choose **Try again** or **Wireless setup**.

Manual entry only requires OpenAuto on the radio. For automatic address discovery, install
OpenAuto on both devices. With the phone’s head unit server running, open **Manual Wi-Fi ›
Find a phone on Wi-Fi** on both devices. Tap **Share this phone** on the phone. On the radio,
select the matching name, check the address and tap **Connect**. Other devices on this network
can see the announcement for one minute or until you leave the screen. If the network blocks
discovery, enter the address manually.

<p align="center">
  <img src="images/phone-discovery.png" width="48%" alt="Selecting the name shown on the phone">
  <img src="images/wireless.png" width="48%" alt="Manual Wi-Fi with the discovered IP address and port">
</p>

### Automatic wireless (experimental)

1. Open **Wireless › Automatic pairing**. The guide checks Bluetooth and hotspot support.
   Grant the requested permissions. Depending on Android version, the hotspot may need
   [Nearby devices or location access](https://developer.android.com/develop/connectivity/wifi/localonlyhotspot).
2. Open **Bluetooth settings**, pair the phone and return to the guide. Choose a paired phone
   or leave **Any paired phone** selected. **Save** remembers this choice for the **Wireless** tile.
3. Tap **Connect** to start the radio’s hotspot. If the list is empty, choose **Wait for phone**
   and pair while OpenAuto listens. Keep Bluetooth and Wi-Fi on.

OpenAuto sends network details over Bluetooth, then listens on TCP port **5288**. By default
it tries paired phones every 20 seconds. Selecting one phone limits outgoing attempts to it.
Automatic pairing still needs testing on a physical radio and phone. If the radio cannot host
the network, tap **Use manual Wi-Fi**.

**Expert › Automatic pairing network** can create a temporary Wi-Fi Direct group. This
experimental option still uses Bluetooth and may disconnect shared Wi-Fi. On Android 10+
you can request 5 GHz first. The driver chooses the band.

### Self Mode

The **Self Mode** tile appears on Android 9 and later. Install OpenAuto and Android Auto
on the same device. Enable **Start head unit server** as described under
[Manual Wi-Fi](#wireless-by-ip-address), then tap **Self Mode**. The connection stays on that device.

## CarPlay (experimental)

**Live iPhone projection over USB and Wi-Fi remains unverified.** Both modes require a
provisioned CarPlay accessory identity. The APK does not include one.

End any active Android Auto session, then open **CarPlay** during setup or on the dashboard.
The [local tests](DEVELOPMENT.md#carplay-checks), **Screen and touch** and **Receiver check**,
work without an iPhone or accessory identity.

### Import an accessory identity

If **USB** and **Wireless** already appear, the radio has an identity. Otherwise, you’ll need
the two binary files for your own accessory. Keep them on trusted local storage such as a
USB drive. The import works in release builds without ADB or a computer.

1. Tap **CarPlay › Import identity › Choose certificate**. Select `certificate.p7b`
   (one X.509 certificate in DER or PKCS#7 format, up to 4 KiB).
2. Tap **Choose key** and select the matching `identity.pk8`
   (an unencrypted P-256 private key in binary PKCS#8 format, up to 16 KiB).
3. After OpenAuto confirms the import, tap **Receiver check**. Look for **PASS   Accessory identity**.
   This checks local signing. An iPhone must still accept the accessory.

OpenAuto checks that the files match before saving them in private app storage. It leaves
the originals untouched. Keep the originals secure and remove any temporary copies from
shared storage. Clearing app data or uninstalling OpenAuto removes the imported identity.

If the picker is missing or cannot grant access, use an Android file manager that supports
the system file picker. Choose the binary files, as PEM text files are unsupported.

<p align="center">
  <img src="images/carplay-import.png" width="720" alt="CarPlay setup with Import identity above the two local tests">
</p>

### iPhone over USB

Connect the iPhone with a USB data cable and grant OpenAuto USB access when Android asks.
With **Settings › General › Start on USB connection** enabled, OpenAuto opens CarPlay
automatically when it recognises the iPhone’s USB interface. You can also tap
**CarPlay › USB**. Android may show a VPN consent prompt for the USB link.

If the iPhone is the only phone attached, **Wired** can also open CarPlay. When an Android
phone is connected as well, use **CarPlay** to select the iPhone.

### Wireless CarPlay

1. Pair the iPhone in the radio’s Android Bluetooth settings.
2. Open **CarPlay › Wireless** and select the paired iPhone. The dashboard’s **Wireless**
   tile sets up Android Auto.
3. Connect both devices to the same Wi-Fi network or select **Start radio hotspot**.
   Enter the Wi-Fi name and password when prompted, then tap **Connect**.

Use **Connection log** on the CarPlay screen to review an attempt. Tap **Disconnect**
to end it.

## Startup and phone switching

The saved addresses and automatic pairing options below apply to Android Auto.

- Hold **Wireless** on the dashboard to choose among up to six saved addresses or paired phones.
  **Settings › Wireless › Forget all Wi-Fi addresses** clears the address list.
- To open OpenAuto automatically, choose boot or screen wake under **General**, a paired phone
  under **Bluetooth**, or the current network under **Wireless**. Screen wake and Android 8+
  network events require the app process to be running. Android can hide network names or
  restrict background launches. Allow notifications for a tap-to-open prompt, or allow display
  over other apps for direct launch on compatible radios.
- To start projection when the app opens, save a manual address or automatic pairing choice,
  then enable **Settings › Wireless › Connect on launch**. For Manual Wi-Fi, start the phone’s
  head unit server first. OpenAuto waits up to 15 seconds for Wi-Fi and tries the saved address
  once. Tap the three-second countdown, open Settings or leave the dashboard to cancel.
- Changing phones, editing or forgetting the address or port, or saving automatic pairing
  switches **Connect on launch** off. Enable it again for the new choice.

<p align="center">
  <img src="images/connect-on-launch.png" width="620" alt="Dashboard with a three-second countdown and Cancel button">
</p>

## Dashboard and projection

The dashboard highlights the active connection. **Wired** detects the phone over USB.
**CarPlay** opens the iPhone controls and local tests.
Tap **Video**, **Audio** or **Bluetooth** beside the clock to jump to that category. The gear
opens all settings. Tap **Details** after a failed connection to see the full message.

Choose **System**, **English** or **Deutsch** in **Settings › General › Language**.
**Settings › Dashboard** controls the accent colour, 24-hour clock, night dimming and shortcuts.

<p align="center">
  <img src="images/dashboard.png" width="48%" alt="OpenAuto dashboard and settings shortcuts">
  <img src="images/dashboard-de.png" width="48%" alt="Dashboard with German labels">
</p>

- Hold the [mixer button](#audio-and-calls) during Android Auto projection or enable **Dashboard › Quick
  settings button** for a shortcut at the lower left. Change brightness, show playback stats,
  switch phones or end the session from **Quick settings**.
- On supported Android 8+ devices, choose **Picture-in-picture** in **Quick settings**.
  Enable it in **Dashboard** to shrink the map automatically when you press Home.
- Enable **Floating launcher** and allow display over other apps to return from another app.
  Drag the button to move it. It disappears when projection ends.
- To use OpenAuto as the radio’s Home screen, enable **Use as car launcher** and select
  OpenAuto in Android’s Home app settings. You can change the default there anytime.

### Return to OpenAuto by touch

1. In Android Auto, tap the **app grid**. If the taskbar shows a split-screen icon,
   tap it first to bring up the dashboard, then tap the grid.
2. Tap **Exit** (**Beenden** in German). OpenAuto shows its main menu and keeps the
   phone connected. You can now open the **gear** to change settings.
3. To resume, tap the highlighted tile marked **Return to Android Auto**
   (**Zurück zu Android Auto**).

To disconnect completely, enable **Settings › Dashboard › Quick settings button**.
During projection, tap the sliders at the lower left and choose **End connection**
(**Verbindung trennen**). You can also hold the mixer shortcut to open the same menu.
**Open dashboard** leaves the connection active.

On radios with a **Back** key, it disconnects by default. **Settings › Input › Back key
during projection** can send it to the phone instead.

## Track buttons

Park and disconnect the phone. Open **Settings › Input › Test track buttons**. Press Next
and Previous on the steering wheel once each.

| What the counters show | What to do |
|---|---|
| Android detects both buttons | Keep the default settings. |
| ADAYO detects a button Android misses | Keep **Hardware media keys** on, tap **Enable ADAYO** and reconnect. If a press skips two tracks, tap **Disable ADAYO** on the same screen. |
| Neither counter changes | Try [Map a button](#controls-and-gestures). The radio may send another Android key or handle the button entirely in firmware. |

ADAYO support is experimental and off by default. It listens to the HM4Q02D radio’s factory
key service and forwards track changes only during foreground projection. It never writes to
the CAN bus. [Testing used a simulated dispatcher](TEST-RESULTS.md#adayo-track-buttons-experimental).

## Controls and gestures

- In **Settings › Input › Map a button**, press and release a steering wheel, radio or keyboard
  button and choose its action. Tap a saved button to edit or remove it. Only keys delivered
  by Android can be mapped. Volume keeps its usual behaviour unless you map it.
- **Rotary and direction keys** are enabled by default. Turn the dial or use the arrow keys
  to navigate. Press the dial or Enter to select. Use **Reverse dial direction** if needed.
- Enable **Two-finger edge swipes** and assign an action to each side. Start both fingers
  near the same edge and swipe inward. Pinch elsewhere to zoom.

<p align="center">
  <img src="images/controls.png" width="720" alt="Input settings with Test track buttons, Back key during projection and Map a button">
</p>

## Radio GPS

**Settings › General › Share radio GPS** is off by default. Turn on location, allow precise
access and reconnect over USB, automatic wireless or the saved Manual Wi-Fi address.
OpenAuto shares fresh location fixes only when the phone requests them and projection is in
the foreground. Leaving projection stops sharing. Self Mode always keeps sharing off.

<p align="center">
  <img src="images/gps.png" width="720" alt="Share radio GPS in General settings, switched off by default">
</p>

## Audio and calls

Open **Settings › Audio › Audio mixer** to balance music, navigation and assistant speech,
and system sounds. Changes take effect immediately without changing the radio’s master volume.
**Music during prompts** is relative to the music level. At 80% music and 50% during prompts,
music plays at 40% while the phone requests quieter playback. **Reset levels** restores all
three tracks to 100% and music during prompts to 25%.

Choose **Left** or **Right** under **Audio › Mixer button** to show the mixer shortcut during
projection, or [map a button](#controls-and-gestures) to **Audio mixer**. The shortcut is off
by default.

<p align="center">
  <img src="images/mixer.png" width="620" alt="Independent music, speech and system levels in the audio mixer">
</p>

- Under **Audio**, enable **Make room for calls** to mute projection audio and release the
  assistant microphone during a call. You can keep projection visible. The phone or existing
  Bluetooth hands-free connection handles the call.
- On Android 5+, **Android media controls** shares title, artist and artwork with the radio’s
  Android media session. Both this and call handling are opt-in and disabled in Self Mode.
- For speed-dependent music volume, first enable [radio GPS](#radio-gps). Speed is available
  only while the phone subscribes to GPS and projection is in the foreground.
- Under **Expert**, choose Android volume streams for music, spoken directions and alerts.
  **Pause other audio** requests audio focus during playback. For microphone input, choose
  speech recognition, raw microphone or voice chat. Echo cancellation, noise suppression and
  gain control are optional. Support varies by radio firmware. Reconnect after changes.

## Wireless playback

For wireless Android Auto, start with **720p at 30 fps** on a shared network. Reconnect
after changing audio or video options.

- **Audio › Adaptive Wi-Fi audio** is on by default. It adjusts the music buffer for late
  packets and corrects timing gradually.
- **Wireless › Adaptive Wi-Fi quality** limits weak or detected 2.4 GHz links to 720p at
  30 fps and requests AAC on Android 5+. Repeated music gaps, buffer refills or decoder
  restarts can lower the next connection’s resolution for that phone, down to 480p.
  Your saved settings stay intact. Turn this option off for fixed quality.
- **Expert › AAC music over Wi-Fi** reduces music bandwidth on compatible phones. This
  experimental switch is off by default. Adaptive quality can still request AAC. A decoder
  error triggers one reconnect with PCM. Voice and guidance keep using PCM.
- **Expert › Wi-Fi video codec** offers H.265 on compatible radios. OpenAuto retries with
  H.264 if the first picture fails after discovery. USB and Self Mode always use H.264.
- **Wireless › Resume music after reconnecting** is off by default. With automatic reconnect
  enabled, OpenAuto can send one Play command if music was streaming immediately before a
  brief drop and has yet to resume. It checks the address or selected Bluetooth phone and
  the name and brand reported by Android Auto.

## Settings

The dashboard gear opens **General** with USB startup at the top.

| Category | What you can change or check |
|---|---|
| General | USB startup, launch triggers, language, connection setup, keep screen on, radio GPS, system bars, minimize button, reset |
| Dashboard | Colours, clock, dimming, quick settings, picture-in-picture, floating launcher, Home app choice |
| Video | Resolution, frame rate, DPI, screen fit, day and night colours, playback test |
| Audio | Calls, media controls, mixer and shortcut, music, adaptive Wi-Fi audio, navigation and assistant audio, microphone |
| Input | Two-finger swipes, media keys, track button test, ADAYO support, Back key behaviour, button mapping, rotary and direction keys |
| Bluetooth | Adapter state, discoverability, open on Bluetooth connection, phone for wireless |
| Wireless | Adaptive quality, saved phones, guided setup, manual Wi-Fi with phone discovery, connect on launch, automatic pairing, open on this Wi-Fi network, reconnect, resume music, forget addresses |
| Diagnostics | Last Wi-Fi report, live playback stats, device information, decoder details and connection log |
| Expert | Video output and decoder, Wi-Fi codecs, audio routing and focus, microphone source and effects, Wi-Fi Direct and band preference |

<p align="center">
  <img src="images/settings.png" width="48%" alt="Video settings and category list">
  <img src="images/diagnostics.png" width="48%" alt="Diagnostics with live playback stats and device information">
</p>

**Video › Night mode › System** follows the radio’s light or dark theme. **Auto** uses night
colours from 20:00 to 07:00.

| Picture setting | Default | When to change it |
|---|---|---|
| Video › Screen fit | Fill | Choose **Bars** to show the whole frame if the edges are cut off. |
| Expert › Video output | Auto | If the picture looks squeezed or shifted, try **Direct**, **Direct 2**, then **Compatible**. The Direct modes crop margins differently in hardware. Compatible draws the frame itself and can be slower on weak GPUs. |
| Expert › Decoder | Hardware | Try **Software** if the picture is corrupt or missing. |

### Expert settings

1. On the OpenAuto dashboard, tap the **gear**. In Settings, tap **Expert** at the top right.
2. Enter **`1001`** on the keypad. The controls open after the fourth digit.
3. Change one option at a time. Tap **Lock** to return to the previous category, then reconnect
   to try the change. Switching categories or leaving Settings also locks the controls.

Saved changes persist after the controls lock. To recover without a code, open
**General › Help and reset › Restore expert defaults**, confirm and reconnect. This option
appears once you save an expert setting. It keeps your saved phones and everyday settings.

[View the Expert settings screen](images/expert.png)

## Troubleshooting

For an iPhone, check the [CarPlay requirements](#carplay-experimental). The table below
covers Android Auto.

| Problem | What to try |
|---|---|
| “The phone accepted the connection but did not answer” | Stop and restart the head unit server in Android Auto’s developer settings. Keep the phone awake. |
| Sound cuts out or video slows down on Wi-Fi | Enable **Settings › Diagnostics › Live playback stats**. Check the [wireless playback settings](#wireless-playback) and the last Wi-Fi report. |
| Squeezed or shifted picture, or low frame rate | Try **Video › Screen fit** first, then [Expert › Video output](#settings). |
| Corrupt or missing picture | Run **Video › Test video playback**, then try **Expert › Decoder › Software**. |
| USB connects but the screen stays blank | OpenAuto requests a fresh frame after three seconds. If the screen stays blank, tap **Restart video** and check the USB video entries in **Diagnostics › Connection log**. |
| **Make discoverable** cannot open a Bluetooth dialog | OpenAuto tries Android’s Bluetooth settings. If the radio lacks that screen, pair in its Bluetooth app or use [Manual Wi-Fi](#wireless-by-ip-address). |
| USB cannot find the phone | Check **Settings › Diagnostics › USB devices** to see whether OpenAuto recognises the phone. Use a data cable, select **File transfer** on the phone and reconnect. |
| Wired shows “USB unavailable” | Android reports no USB host support. Tap **Wired**, then **Wireless setup**. |

The live overlay lets touches through. It shows frame rate and age, video and music data rates,
decoder queue depth and restarts, audio buffer and refills, app CPU usage (100% per core) and
Wi-Fi frequency and signal when available. A static map can have a low frame rate. Compare
audio gaps and refills with decoder restarts before lowering the resolution.

After disconnecting, share the last Wi-Fi report or include the final video, media and longest
gaps entries from **Diagnostics › Connection log** when reporting a problem. See the
[feature status](STATUS.md) and [test results](TEST-RESULTS.md) for what has been verified.

For a detailed radio log, enable ADB over the network and connect the PC and radio to the
same network. In PowerShell, run the [collection script](../tools/collect-radio-logs.ps1)
from the project root and reproduce the issue during the 90-second recording.

```powershell
.\tools\collect-radio-logs.ps1 -Target (Read-Host 'Radio IP address')
```

The script saves logcat, display compositor state and CPU usage under `radio-logs/`.
Review the files for personal information before sharing.
