# OpenAuto user guide

OpenAuto runs on radios and tablets with Android 4.1 or newer. The
[v0.19.0 release](https://github.com/JanRi3D/OpenAuto/releases/tag/v0.19.0)
includes Android Auto and experimental CarPlay in one APK.

[First run](#first-run) · [Android Auto](#connecting-a-phone) · [CarPlay](#carplay-experimental) · [Startup](#startup-and-phone-switching) ·
[Dashboard](#dashboard-and-projection) · [Track buttons](#track-buttons) · [Controls](#controls-and-gestures) ·
[Audio](#audio-and-calls) · [Wireless playback](#wireless-playback) · [Settings](#settings) ·
[Troubleshooting](#troubleshooting)

## First run

On every screen the large coloured button is the next step. It always sits in the same place.
Other choices are on the right.

1. Park the car and open OpenAuto. Tap **No phone here?** to check how well the radio
   decodes the bundled 480p, 720p and 1080p clips. You can run this without a phone.
2. Apply the suggested resolution and frame rate, or tap **Close** to keep your current settings.
   The test suggests 60 fps when the radio keeps up with it.
   Repeat the test anytime under **Settings › Video › Test video playback**.
3. Tap **Android phone** for Wi-Fi or choose **USB cable**. On Android 9 and later,
   **This device** runs Android Auto on the radio itself. **Skip setup** opens the dashboard.
   Reopen setup with **New phone** or under **Settings › General › Connect a new phone**.

Radios with saved settings open the dashboard directly. Plugging in a phone over USB can
start a connection even if you have yet to finish setup.

<p align="center">
  <img src="images/setup.png" width="48%" alt="Setup with Android phone as the main button and USB cable, This device and the video test beside it">
  <img src="images/video-test.png" width="48%" alt="Video playback test recommending 720p at 30 fps">
</p>

## Connecting a phone

For an iPhone, go to [CarPlay](#carplay-experimental). For Android Auto, choose
[USB](#wired-usb) for a cable connection or [Manual Wi-Fi](#wireless-by-ip-address) for an
existing network. [Automatic pairing](#automatic-wireless-experimental) uses Bluetooth
to set up Wi-Fi. [This device](#self-mode) runs both apps on one device (Self Mode).

### Wired (USB)

1. Check **Settings › Diagnostics** for **USB host › Yes**. Leave **Settings › General ›
   When a phone is plugged in** on. This default works independently of **When the radio
   starts** and **When OpenAuto opens**.
2. Unlock the phone and plug it into the radio with a USB data cable. If a USB notification
   appears, tap it. Choose **OpenAuto** and **Always** or **Use by default** on the radio.
   Android may ask again when the phone switches to accessory mode.
3. Next time, Android can bring OpenAuto to the front and start projection. USB takes priority
   while OpenAuto waits for a wireless phone. An active session stays connected.

To start manually, turn off **When a phone is plugged in**. The dashboard’s main button changes
to **Start Android Auto** while a phone is on the cable.
If the radio never offers an app chooser, select **File transfer** on the phone and reconnect.
A charging-only connection cannot trigger startup.

### Wireless by IP address

1. Join the phone’s hotspot or connect both devices to the same network. In setup, open
   **Android phone › Type the address**. In Settings, use **Wireless › Add a phone**.
2. On the phone, open Android Auto settings. Tap **Version** ten times and confirm developer
   mode. Open the menu and choose **Start head unit server**. See the
   [Android Auto head unit guide](https://developer.android.com/training/cars/testing/dhu).
3. Enter the phone’s IP address on the keypad. Keep port **5277** unless you changed it.
   For a phone hotspot, try **Hotspot address**. On shared Wi-Fi, find the phone’s
   address in its Wi-Fi details or use the search below.
4. Tap **Connect** to save the address and start projection. If the connection fails, the
   screen lists what to check. Choose **Try again** or **Change address**.

Typing the address only requires OpenAuto on the radio. To find it automatically, install
OpenAuto on both devices. With the phone’s head unit server running, open **Android phone ›
Search for the phone** on both devices. Tap **Share this phone** on the phone. When the radio
shows the matching name, tap **Connect**. Other devices on this network can see the
announcement for one minute or until you leave the screen. If the network blocks the search,
type the address.

<p align="center">
  <img src="images/phone-discovery.png" width="48%" alt="Searching for the phone, with three steps to do on the phone">
  <img src="images/wireless.png" width="48%" alt="Typing the phone’s IP address on the keypad">
</p>

### Automatic wireless (experimental)

1. Open **Android phone › Automatic pairing**. The guide checks Bluetooth and hotspot support.
   Grant the requested permissions. Depending on Android version, the hotspot may need
   [Nearby devices or location access](https://developer.android.com/develop/connectivity/wifi/localonlyhotspot).
2. Open **Bluetooth settings**, pair the phone and return to the guide. Choose a paired phone
   or leave **Any paired phone** selected. The dashboard remembers this choice.
3. Tap the main button to start the radio’s hotspot. If the list is empty, choose **Wait for a
   phone** and pair while OpenAuto listens. Keep Bluetooth and Wi-Fi on.

OpenAuto sends network details over Bluetooth, then listens on TCP port **5288**. By default
it tries paired phones every 20 seconds. Selecting one phone limits outgoing attempts to it.

Phones look for wireless Android Auto when a headset or car kit connects. If the radio has no
hands-free service of its own, OpenAuto poses as a headset until the phone is on Wi-Fi. A call
that arrives in those seconds can lose its sound. Turn off **Settings › Wireless › Wake the
phone** if that bothers you.

If the radio cannot host the network, tap **Type the address instead**.

**Expert › Pairing › Network** can create a temporary Wi-Fi Direct group. This
experimental option still uses Bluetooth and may disconnect shared Wi-Fi. On Android 10+
you can request 5 GHz first. The driver chooses the band.

### Self Mode

**This device** appears on the dashboard on Android 9 and later. Install OpenAuto and Android Auto
on the same device. Enable **Start head unit server** as described under
[Wireless by IP address](#wireless-by-ip-address), then tap **This device › Start**. The
connection stays on that device.

## CarPlay (experimental)

**Live iPhone projection over USB and Wi-Fi remains unverified.** Both modes require a
provisioned CarPlay accessory identity. The APK does not include one.

End any active Android Auto session, then open **Settings › CarPlay**.
The [local tests](DEVELOPMENT.md#carplay-checks), **Screen and touch** and **Receiver check**,
work without an iPhone or accessory identity. **iPhone** appears on the dashboard once a
certificate is saved.

### Import an accessory identity

If **Settings › CarPlay** shows **Connect your iPhone**, the radio has an identity. Otherwise, you’ll need
the two binary files for your own accessory. Keep them on trusted local storage such as a
USB drive. The import works in release builds without ADB or a computer.

1. Tap **Settings › CarPlay › Choose certificate**. Select `certificate.p7b`
   (one X.509 certificate in DER or PKCS#7 format, up to 4 KiB).
2. Tap **Choose private key** and select the matching `identity.pk8`
   (an unencrypted P-256 private key in binary PKCS#8 format, up to 16 KiB).
3. After OpenAuto confirms the import, tap **Receiver check**. **Certificate and private key**
   should have a tick. This checks local signing. An iPhone must still accept the accessory.

OpenAuto checks that the files match before saving them in private app storage. It leaves
the originals untouched. Keep the originals secure and remove any temporary copies from
shared storage. Clearing app data or uninstalling OpenAuto removes the imported identity.

If the picker is missing or cannot grant access, use an Android file manager that supports
the system file picker. Choose the binary files, as PEM text files are unsupported.

<p align="center">
  <img src="images/carplay-import.png" width="720" alt="CarPlay settings with Choose certificate on the left and the two local tests on the right">
</p>

### iPhone over USB

Connect the iPhone with a USB data cable and grant OpenAuto USB access when Android asks.
With **Settings › General › When a phone is plugged in** enabled, OpenAuto opens CarPlay
automatically when it recognises the iPhone’s USB interface. You can also tap
**iPhone › USB cable**. Android may show a VPN consent prompt for the USB link.

If the iPhone is the only phone attached, the dashboard’s main button opens CarPlay. When an
Android phone is connected as well, tap **iPhone**. Without a certificate, OpenAuto explains
what CarPlay needs and offers **Set up CarPlay**.

### Wireless CarPlay

1. Pair the iPhone in the radio’s Android Bluetooth settings.
2. On the dashboard, open **iPhone › Wireless** and select the paired iPhone.
3. Connect both devices to the same Wi-Fi network or turn on **Use the radio’s hotspot**.
   Enter the Wi-Fi name and password when prompted, then tap **Connect**.

Use **Settings › CarPlay › Connection log** to review an attempt. During CarPlay, tap the round
button in the lower left and choose **Disconnect** to end it.

## Startup and phone switching

The saved addresses and automatic pairing options below apply to Android Auto.

- The dashboard shows the last used phone. Hold the main button to choose among up to six saved
  addresses or paired phones. While driving, use **Quick settings › Switch phone**.
  **Settings › Wireless › Forget all addresses** clears the address list.
- To open OpenAuto automatically, choose **When the radio starts** or **When the screen turns
  on** under **General**, a paired phone under **Bluetooth**, or the current network under **Wireless**. Screen wake and Android 8+
  network events require the app process to be running. Android can hide network names or
  restrict background launches. Allow notifications for a tap-to-open prompt, or allow display
  over other apps for direct launch on compatible radios.
- **When the radio starts** also reacts when the ignition wakes a sleeping radio, if the radio
  announces that to its apps. OpenAuto knows signals of FYT, Microntek, MediaTek, Autochips and
  a few other systems. On Android 8+ its process may have to be running to receive them.
- To start projection when the app opens, save a manual address or automatic pairing choice,
  then enable **Settings › Wireless › When OpenAuto opens**. For a typed address, start the phone’s
  head unit server first. OpenAuto waits up to 15 seconds for Wi-Fi and tries the saved address
  once. Tap **Don’t connect** during the three-second countdown, open Settings or leave the
  dashboard to cancel.
- Changing phones, editing or forgetting the address or port, or saving automatic pairing
  switches **When OpenAuto opens** off. Enable it again for the new choice.

<p align="center">
  <img src="images/connect-on-launch.png" width="620" alt="Dashboard counting down to the connection, with Don’t connect at the upper right">
</p>

## Dashboard and projection

The left side says which phone OpenAuto will use. The large button below it connects, tries
again or returns to the map. The right side holds everything else, such as **USB cable**,
**This device** and **New phone**. While a phone is connected, it shows the current song,
track buttons and the audio mixer. If a connection fails, it lists what to check on the phone.

The sky follows the time of day. To keep OpenAuto light or dark, choose **Settings › Dashboard ›
Theme**. **Auto** matches the [night mode](#settings) of Android Auto.

OpenAuto uses the radio’s language if it knows it, and English otherwise. To pick another one, choose
**Settings › General › Language**: English, Deutsch, Français, Español, Italiano, Português, Nederlands or Polski.
**Settings › Dashboard** controls the theme, button colour, 24-hour clock, night dimming and shortcuts.

<p align="center">
  <img src="images/dashboard.png" width="48%" alt="Dashboard with the last used phone and the Connect button">
  <img src="images/dashboard-de.png" width="48%" alt="Dashboard with German labels">
</p>

- Hold the [mixer button](#audio-and-calls) during Android Auto projection or enable **Dashboard › Quick
  settings button** for a round button at the lower left. **Quick settings** covers the lower
  half and keeps the map visible. Change volume levels, dim the screen, show live stats,
  switch phones or end the session there.
- On supported Android 8+ devices, choose **Picture in picture** in **Quick settings**.
  Enable it in **Dashboard** to shrink the map automatically when you press Home.
- Enable **Floating button** and allow display over other apps to return from another app.
  Drag the button to move it. It disappears when projection ends.
- To use OpenAuto as the radio’s Home screen, enable **Use as home screen** and select
  OpenAuto in Android’s Home app settings. You can change the default there anytime.

<p align="center">
  <img src="images/quick-settings.png" width="720" alt="Quick settings below Android Auto, with volume levels on the left and shortcuts on the right">
</p>

### Return to OpenAuto by touch

1. In Android Auto, tap the **app grid**. If the taskbar shows a split-screen icon,
   tap it first to bring up the dashboard, then tap the grid.
2. Tap **Exit** (**Beenden** in German). OpenAuto shows its main menu and keeps the
   phone connected. You can now open **Settings**.
3. To resume, tap **Return to Android Auto**
   (**Zurück zu Android Auto**).

To disconnect completely, tap **Disconnect** on the dashboard. To do it from the map, enable
**Settings › Dashboard › Quick settings button**, tap the round button and choose **End connection**
(**Verbindung trennen**). You can also hold the mixer shortcut to open the same menu.
**Open dashboard** leaves the connection active.

On radios with a **Back** key, it disconnects by default. **Settings › Input › Back key**
can send it to the phone instead.

### YouTube while parked (experimental)

Google offers YouTube in Android Auto on phones with Android 17 or newer, and only for
[some cars](https://support.google.com/androidauto/answer/19093605). To try it with OpenAuto:

1. Open the [Expert settings](#expert-settings), turn on **Video › YouTube while parked** and confirm the warning.
2. Update Android Auto and YouTube on the phone, then reconnect it.
3. Open YouTube from Android Auto’s app grid.

**Only watch while parked.** OpenAuto doesn’t tell the phone when you’re driving, so a video can
keep playing on the road. Stop it before you drive off.

With this option on, OpenAuto reports itself as Google’s Desktop Head Unit. The phone may list the
radio as a new car and ask you to set it up again. YouTube appeared this way on a real phone, but
Google can change which cars get it at any time. Turn the option off and reconnect to go back.

## Track buttons

Park and disconnect the phone. Open **Settings › Input › Test next and previous**. Press Next
and Previous on the steering wheel once each.

| What the counters show | What to do |
|---|---|
| Android detects both buttons | Keep the default settings. |
| ADAYO detects a button Android misses | Keep **Steering wheel media keys** on, tap **Use ADAYO** and reconnect. If a press skips two tracks, turn ADAYO off on the same screen. |
| Neither counter changes | Try [Add a button](#controls-and-gestures). The radio may send another Android key or a message of its own, or handle the button entirely in firmware. |

ADAYO support is experimental and off by default. It listens to the HM4Q02D radio’s factory
key service and forwards track changes only during foreground projection. It never writes to
the CAN bus. Testing used a simulated dispatcher.

## Controls and gestures

- In **Settings › Input › Add a button**, press and release a steering wheel, radio or keyboard
  button and choose its action. Tap a saved button to edit or remove it. This works for Android
  keys and for the button messages of several radio makers, among them Microntek, NWD and Winca.
  Volume keeps its usual behaviour unless you map it.
- Call keys answer and end calls on the phone while **Steering wheel media keys** is on. For
  other buttons, choose **Answer call** or **Hang up** as the action.
- **Use the dial and arrow keys** is on by default. Turn the dial or use the arrow keys
  to navigate. Press the dial or Enter to select. Use **Reverse the direction** if needed.
- Enable **Two-finger edge swipes** and assign an action to each side. Start both fingers
  near the same edge and swipe inward. Pinch elsewhere to zoom.

<p align="center">
  <img src="images/controls.png" width="720" alt="Input settings with Back key, Test next and previous and Add a button">
</p>

## Radio GPS

**Settings › General › Share the radio’s GPS** is off by default. Turn on location, allow precise
access and reconnect over USB, automatic pairing or the saved address.
OpenAuto shares fresh location fixes only when the phone requests them and projection is in
the foreground. Leaving projection stops sharing. Self Mode always keeps sharing off.

<p align="center">
  <img src="images/gps.png" width="720" alt="Share the radio’s GPS at the lower left of General settings, switched off by default">
</p>

## Audio and calls

Open **Settings › Audio** to balance music, navigation and assistant speech, and system
sounds. While connected, the same levels are in **Quick settings** and under **Audio mixer**
on the dashboard. Changes take effect immediately without changing the radio’s master volume.
**Music during prompts** is relative to the music level. At 80% music and 50% during prompts,
music plays at 40% while the phone requests quieter playback. **Reset levels** restores all
three tracks to 100% and music during prompts to 25%.

Choose **Left** or **Right** under **Audio › Mixer button** to show the mixer shortcut during
projection, or [add a button](#controls-and-gestures) for **Audio mixer**. The shortcut is off
by default.

<p align="center">
  <img src="images/mixer.png" width="620" alt="Independent music, speech and system levels in the audio mixer">
</p>

- Under **Audio**, enable **Go quiet during calls** to mute projection audio and release the
  assistant microphone during a call. You can keep projection visible. The phone or existing
  Bluetooth hands-free connection handles the call.
- On Android 5+, **Show the song on the radio** shares title, artist and artwork with the radio’s
  Android media session. Both this and call handling are opt-in and disabled in Self Mode.
- For **Louder at speed**, first enable [radio GPS](#radio-gps). Speed is available
  only while the phone subscribes to GPS and projection is in the foreground.
- Under **Expert › Sound**, choose Android volume streams for music, spoken directions and
  system sounds. **Pause other audio** requests audio focus during playback. Under **Expert ›
  Microphone**, choose speech recognition, raw microphone or voice chat. Echo cancellation,
  noise suppression and gain control are optional. Support varies by radio firmware. Reconnect after changes.

## Wireless playback

For wireless Android Auto, start with **720p at 30 fps** on a shared network. On a strong 5 GHz
connection, **Video › Frame rate › 60 fps** makes the map and lists move more smoothly. Reconnect
after changing audio or video options.

OpenAuto holds video from Wi-Fi back by up to 40 ms, and only as long as the connection needs it, so
that frames which arrive in bursts are shown at an even pace.

- **Audio › Smooth out weak Wi-Fi** is on by default. It adjusts the music buffer for late
  packets and corrects timing gradually.
- **Wireless › Lower the picture quality** limits weak or detected 2.4 GHz links to 720p at
  30 fps and requests AAC on Android 5+. Repeated music gaps, buffer refills or decoder
  restarts can lower the next connection’s resolution for that phone, down to 480p.
  Your saved settings stay intact. Turn this option off for fixed quality.
- **Expert › Video › Compressed music over Wi-Fi** uses AAC, which reduces music bandwidth on compatible phones. This
  experimental switch is off by default. Adaptive quality can still request AAC. A decoder
  error triggers one reconnect with PCM. Voice and guidance keep using PCM.
- **Expert › Video › Codec over Wi-Fi** offers H.265 on compatible radios. OpenAuto retries with
  H.264 if the first picture fails after discovery. USB and Self Mode always use H.264.
- **Wireless › Resume the music** is off by default. With automatic reconnect
  enabled, OpenAuto can send one Play command if music was streaming immediately before a
  brief drop and has yet to resume. It checks the address or selected Bluetooth phone and
  the name and brand reported by Android Auto.

## Settings

**Settings** on the dashboard opens **General** with USB startup at the top.

| Category | What you can change or check |
|---|---|
| General | USB startup, launch triggers, language, new phone, keep screen on, radio GPS, full screen, minimize button, reset |
| Dashboard | Theme, button colour, clock, dimming, quick settings, picture in picture, floating button, home screen choice |
| Video | Resolution, frame rate, DPI, screen fit, day and night colours, playback test |
| Audio | Volume levels, mixer button, microphone, music, directions and assistant, weak Wi-Fi, song on the radio, calls |
| Input | Two-finger swipes, media keys, track button test, ADAYO support, Back key, your own buttons, rotary dial and arrow keys |
| Bluetooth | Adapter state, discoverability, open on Bluetooth connection, phone for wireless |
| Wireless | Saved phones, automatic pairing, add a phone, connect when OpenAuto opens, reconnect, open on this Wi-Fi network, lower quality on weak Wi-Fi, resume music, forget addresses |
| CarPlay | Certificate and private key, screen and touch test, receiver check, connection log |
| Diagnostics | Last Wi-Fi report, live playback stats, device information, decoder details and connection log |
| Expert | Video output and decoder, Wi-Fi codecs, YouTube while parked, audio routing and focus, microphone source and effects, Wi-Fi Direct and band preference |

<p align="center">
  <img src="images/settings.png" width="48%" alt="Video settings and category list">
  <img src="images/diagnostics.png" width="48%" alt="Diagnostics with live playback stats and device information">
</p>

**Video › Night mode** decides when Android Auto turns dark:

| Choice | Dark |
|---|---|
| Day, Night | Never, always |
| Clock | Between two full hours of your choice, 20:00 to 7:00 by default |
| Sunset | Until sunrise at the car’s position. OpenAuto keeps that position to about 10 km, on the radio only. Without location access it uses the hours of **Clock**. |
| System | When the radio’s own theme is dark |
| Light sensor | When little light reaches the radio for five seconds. Only shown if the radio has a sensor. |

| Picture setting | Default | When to change it |
|---|---|---|
| Video › Screen fit | Fill | Choose **Bars** to show the whole frame if the edges are cut off. |
| Expert › Video output | Auto | If the picture looks squeezed or shifted, try **Direct**, **Direct 2**, then **Compatible**. The Direct modes crop margins differently in hardware. Compatible draws the frame itself and can be slower on weak GPUs. |
| Expert › Decoder | Hardware | Try **Software** if the picture is corrupt or missing. |

### Expert settings

1. On the OpenAuto dashboard, tap **Settings**, then **Expert** at the top right.
2. Enter **`1001`** on the keypad. The controls open after the fourth digit.
3. Change one option at a time. Tap **Lock** to return to the previous category, then reconnect
   to try the change. Switching categories or leaving Settings also locks the controls.

Saved changes persist after the controls lock. To recover without a code, open
**General › Expert settings are changed**, confirm and reconnect. This option
appears once you save an expert setting. It keeps your saved phones and everyday settings.

[View the Expert settings screen](images/expert.png)

## Troubleshooting

For an iPhone, check the [CarPlay requirements](#carplay-experimental). The table below
covers Android Auto.

| Problem | What to try |
|---|---|
| “The phone accepted the connection but did not answer” | Stop and restart the head unit server in Android Auto’s developer settings. Keep the phone awake. |
| Sound cuts out or video slows down on Wi-Fi | Enable **Settings › Diagnostics › Live stats while driving**. Check the [wireless playback settings](#wireless-playback) and the last Wi-Fi report. |
| YouTube is missing in Android Auto | Turn on [YouTube while parked](#youtube-while-parked-experimental) and reconnect. The phone needs Android 17 or newer. |
| Squeezed or shifted picture, or low frame rate | Try **Video › Screen fit** first, then [Expert › Video output](#settings). |
| Corrupt or missing picture | Run **Video › Test video playback**, then try **Expert › Video › Decoder › Software**. |
| USB connects but the screen stays blank | OpenAuto requests a fresh frame after three seconds. If the screen stays blank, tap **Restart video** and check the USB video entries in **Diagnostics › Connection log**. |
| **Pair a new phone** cannot open a Bluetooth dialog | OpenAuto tries Android’s Bluetooth settings. If the radio lacks that screen, pair in its Bluetooth app or [type the address](#wireless-by-ip-address). |
| USB cannot find the phone | Check **Settings › Diagnostics › USB devices** to see whether OpenAuto recognises the phone. Use a data cable, select **File transfer** on the phone and reconnect. |
| “This radio has no USB for phones” | Android reports no USB host support. Tap **USB cable**, then **Use Wi-Fi instead**. |

The live overlay lets touches through. It shows frame rate and age, video and music data rates,
decoder queue depth and restarts, audio buffer and refills, app CPU usage (100% per core) and
Wi-Fi frequency and signal when available. A static map can have a low frame rate. Compare
audio gaps and refills with decoder restarts before lowering the resolution.

After disconnecting, share the last Wi-Fi report or include the final video, media and longest
gaps entries from **Diagnostics › Connection log** when reporting a problem.

For a detailed radio log, enable ADB over the network and connect the PC and radio to the
same network. In PowerShell, run the [collection script](../tools/collect-radio-logs.ps1)
from the project root and reproduce the issue during the 90-second recording.

```powershell
.\tools\collect-radio-logs.ps1 -Target (Read-Host 'Radio IP address')
```

The script saves logcat, display compositor state and CPU usage under `radio-logs/`.
Review the files for personal information before sharing.
