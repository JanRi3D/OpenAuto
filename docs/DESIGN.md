# Design notes

OpenAuto runs one projection session at a time. The notes below describe Android Auto
unless they explicitly mention the [experimental CarPlay receiver](DEVELOPMENT.md#carplay-checks).

Constraints and decisions behind the implementation. Statements are marked by how they are known:
**fact** (checked on a device, an emulator or in source), **observed** (behaviour of
reverse-engineered projects or of a real phone, not documented by Google), **assumption** (still to
be confirmed on hardware).

## 1. Protocol and authentication

- **Observed.** Google does not document the head-unit protocol. The wire format used here (frame
  header, channel ids, message ids, protobuf field numbers, startup order) comes from aasdk, openauto,
  WirelessAndroidAutoDongle, aa-proxy-rs and headunit, plus what a real phone was seen to do.
  [Wire.java](../app/src/main/java/me/ri3d/openauto/aa/Wire.java) holds the ids and constants.
- **Observed.** The session is TLS inside the framing: the head unit is the TLS client, the phone the
  server; the head unit presents a client certificate and does not verify the phone. Handshake
  records travel in plain `SSL_HANDSHAKE` messages; afterwards each frame payload is one TLS record.
- **Fact.** A real phone negotiated TLS 1.2 with `TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256`.
- **Fact, with a caveat about provenance.** The phone accepts only client certificates issued by
  Google's "Google Automotive Link" CA. The one publicly available pair is embedded in aasdk
  (`src/Messenger/Cryptor.cpp`): subject *JVC Kenwood*, valid 2014 to 2045. aasdk does not say where
  it comes from; every open-source receiver uses it. It is kept as a replaceable asset
  (`app/src/main/assets/tls/`). Its legal status is not something this project can settle.

## 2. TLS on Android 4.1

- **Fact.** `SSLEngine` on Android 4.1–4.3 is the Harmony engine and speaks TLS 1.0 only.
  `SSLSocket` can do TLS 1.2, but its handshake parses the peer certificate with a strict DER parser
  that rejects the BER-style dates in these certificates. Neither can be used.
- **Decision.** TLS runs on BouncyCastle's non-blocking client (pure Java, identical on every API
  level and on the JVM). Under Dalvik that is too slow for video, so Android 4.1–5.1 use the
  device's own OpenSSL 1.0.1 through a small JNI shim after it has passed a self-test. Details and
  measurements: [DEPENDENCIES.md](DEPENDENCIES.md).

## 3. Platform APIs

- **Fact.** Available on API 16 and used: USB host (`bulkTransfer` without offset, 16 KiB per
  transfer), `MediaCodec` with input/output buffer arrays and Surface output, `MediaCodecList`,
  `AudioTrack`, `AudioRecord`, Bluetooth RFCOMM server sockets.
- **Fact.** Avoided: AndroidX (needs minSdk 21+), font resources, `TextClock`,
  `MediaCodec.Callback`, `VideoCapabilities`. The UI is plain activities, XML layouts, shape
  drawables, a Canvas-drawn icon view and three Barlow TTFs loaded from assets. The one vector
  drawable, `ic_mark`, is also packaged as PNGs for Android before 5.0.
- **Fact.** Lint's `NewApi` check is fatal in the build; every newer API sits behind a version check.

## 4. USB

- **Fact.** The radio must expose USB host mode to Android (`FEATURE_USB_HOST`). Some radios route
  the USB port to a separate controller that Android never sees; Diagnostics shows which it is.
- **Observed.** Accessory negotiation: `GET_PROTOCOL` (51) returns 1 or 2, six `SEND_STRING` (52)
  requests, `START` (53); the phone re-enumerates as 18D1:2D00/2D01 with two bulk endpoints.
- **Fact.** OpenAuto checks USB interfaces to distinguish an Android phone from devices
  such as the test radio's DAB tuner. Apple devices with a USBMUX interface go to CarPlay.
  When both kinds of phone are attached, the dashboard’s main button selects the Android
  phone. **iPhone** opens CarPlay.
- **Fact.** After the switch to accessory mode Android itself asks whether to open the app for the
  device (manifest device filter) and grants permission with the answer.

## 5. Wireless

- The [experimental CarPlay receiver](GUIDE.md#carplay-experimental) uses Bluetooth to
  request a Wi-Fi connection from the iPhone selected under **iPhone › Wireless**.
  The Android Auto connection modes below have their own settings.
- **Fact.** By IP address: the phone's "Start head unit server" developer setting listens on TCP
  5277 and the head unit connects to it. Both only need to share a network.
- Manual Wi-Fi sessions request a [Wi-Fi lock](https://developer.android.com/reference/android/net/wifi/WifiManager#WIFI_MODE_FULL_LOW_LATENCY)
  for low latency on API 29+ or high performance on older radios. This can use more power.
  The projection service releases it on shutdown. Hotspot, USB and Self Mode skip the lock.
- Manual setup optionally uses [Android network service discovery](https://developer.android.com/develop/connectivity/wifi/use-nsd).
  The phone advertises a temporary OpenAuto name and port under `_openauto._tcp.` when asked.
  The radio resolves names one at a time. Selecting a result fills the form for review.
  Leaving the screen or reaching 60 seconds ends each operation. Android Auto’s head unit
  server still needs to be started independently on the phone.
- Opting into **When OpenAuto opens** arms a single timer on an explicit launcher start.
  The dashboard checks Wi-Fi association while visible and gives the user three seconds to
  cancel. Losing Wi-Fi restarts the countdown within a 15-second wait budget. A USB phone
  takes precedence. Entering setup, leaving the dashboard or starting a session cancels the timer.
- Both wireless modes allow 200 ms of outstanding video (six messages at 30 fps, twelve at 60)
  and sixteen packets per audio channel, 171 ms for 512-frame packets at 48 kHz.
  A combined parameter set and video frame can occupy two decoder slots. USB and Self Mode
  allow two video messages at 30 fps and three at 60, and a single audio packet. With one video
  message the phone skips a frame whenever an answer takes longer than a frame.
- A Wi-Fi socket write pending for eight seconds triggers a disconnect. Closing the transport
  first lets blocked writers exit. Manual retries wait 2, 4 and 6 seconds, including after a
  failed redial. Thirty seconds of projection restores the retry budget. A deliberate shutdown
  cancels retries. Automatic mode can keep listening on the existing hotspot.
- Optional music resume remembers recent media packets (within 1.2 seconds) until a stop
  indication or disconnect. Three seconds after reconnecting, OpenAuto can send one Play key
  press and release if the connection matches, input is bound and no music has arrived.
  This expires after a minute. Matching the endpoint, reported phone details and, in hotspot
  mode, the selected Bluetooth device is a heuristic.
- **Observed.** Automatic: the phone connects to the head unit over Bluetooth RFCOMM (UUID
  `4de17a00-52cb-11e6-bdf4-0800200c9a66`), receives Wi-Fi credentials and the head unit's address,
  joins that network and opens the session on TCP 5288. Open-source dongles also advertise a headset
  profile "to trick the phone into recognizing a wireless Android Auto head unit" (aa-proxy-rs).
- An app cannot join Android's own headset profile, but it can offer and call the same RFCOMM services.
  [HandsFree](../app/src/main/java/me/ri3d/openauto/wireless/HandsFree.java) offers a plain headset
  (`1108`) and calls the phone's headset gateway (`1112`), or its hands-free gateway (`111F`) with the
  opening exchange of the Hands-Free Profile. It is left out when the radio's Bluetooth stack offers
  hands-free itself, and for iPhones. No call audio can pass, so the link and the service close when
  the phone reaches TCP. By default, WirelessAndroidAutoDongle turns Bluetooth off at that point.
- **Fact.** Android 4.1 has no public hotspot API (the hidden `setWifiApEnabled` works by reflection
  on many devices before Android 8). Many radios also keep Bluetooth in a module that Android apps
  cannot reach. The app reports each missing piece instead of pretending.
- **Fact.** Android 17 accepts the link as a connected headset (checked between two emulators, `1112`
  only).
- **Assumption.** A phone then starts wireless Android Auto as it does for a dongle. Not yet tested
  with a real phone.
- Ignition and quick-boot signals differ by maker. `Startup.IGNITION` and the manifest hold the same
  list. Android 8+ rarely delivers them to a manifest receiver, so the app also registers at runtime.
- Radio button messages have no common format.
  [RadioKeys](../app/src/main/java/me/ri3d/openauto/input/RadioKeys.java) uses the whole message as the
  button's name and acts only on buttons the user has taught it.

## 6. Self Mode

- **Fact.** Android Auto and the receiver on one device over loopback TCP 5277. It needs the Android
  Auto app, hence Android 9+, and is unavailable on older radios.

## 7. Video

- **Fact.** API 16 cannot ask a decoder for its limits, so the Resolution setting configures a real
  decoder at each size and disables the ones it rejects.
- **Fact.** A device may list its software decoder first (the test radio does); decoders are chosen
  by name, hardware first.
- **Fact.** Google documents YouTube in Android Auto for Android 17 phones and a
  [list of cars](https://support.google.com/androidauto/answer/19093605), without saying how the phone
  recognises them. **YouTube while parked** reports `Google` / `Desktop Head Unit` as the make and model of
  the car and the head unit, and OpenAuto as the display name.
- **Observed.** With that identity, YouTube appears in Android Auto on a real phone.
  [9to5Google](https://9to5google.com/2026/12/25/android-auto-youtube-app-workaround/) saw the same on an
  unsupported car, with an adapter that is recognised as a Desktop Head Unit.
- The driving status stays unrestricted with this option, as without it. Nothing stops a video while
  driving, so the switch is an Expert setting, asks first and is off by default.
- The optional video test feeds the projection decoder 72 frames per size at up to 75 fps.
  It recommends the highest display-appropriate resolution sustaining 30 fps, at 60 fps if the
  decoder keeps up with that too, and leaves the choice to the user. It runs offline with a separate
  Surface.
- One thread feeds the decoder and another collects its pictures. A single thread that did both
  noticed a finished picture only when the next frame arrived or after 20 ms.
- **Observed** (Android 17 emulator). The system shows one frame per screen refresh and drops the older
  of two that are due in the same one.
  [ScreenClock](../app/src/main/java/me/ri3d/openauto/media/ScreenClock.java) therefore hands over at
  most one per refresh. It is off before Android 5.0, where decoders have no picture buffer to spare:
  holding frames back cut the Android 4.1 emulator from 60 to 48 fps.
- [FramePacer](../app/src/main/java/me/ri3d/openauto/media/FramePacer.java) spaces frames from Wi-Fi by
  the phone's timestamps. It delays them just enough for 95 % to be on time, by at most 40 ms, and
  waits before the decoder, where frames are small. The unit of the timestamps is an
  **assumption**; unless they advance like a clock in microseconds they are ignored.
- **Observed** (Android 17 emulator). The system may slow the screen to the frame rate it guesses for a video. The
  decoder asks for 60 Hz on Android 11 and later, or ScreenClock would follow and confirm a wrong guess.
- Wi-Fi projection restarts a decoder after 2.5 seconds of continuous input attempts without
  rendered output. A 500 ms gap in attempts breaks that interval. Two consecutive restarts
  are allowed until the decoder has rendered another 150 frames. Music stays on its own thread.
- **Observed.** A real phone sends one keyframe per stream and only predicted frames after it. A
  coded frame must therefore never be dropped. Frames are acknowledged when the decoder has taken
  them, which makes the phone follow the decoder's pace (`max_unacked`). The queue holds the first
  keyframe while Android creates the Surface. If a keyframe is missing or the queue overflows,
  `VideoQueue` asks the phone to restart through a video focus change and skips to the next keyframe.
- Discarded frames are acknowledged over the network. When a Surface goes away this must not happen on
  the UI thread. **Observed.** The Android 17 emulator refuses it there, which closed the app in 0.18.0
  and 0.19.0. The Android 4.1 emulator allowed it.
- **Observed.** With video margins the phone lays out for the screen's shape and leaves the rest of
  the frame black. Three ways to crop the margins exist before Android 10 and none is honoured
  everywhere, so the method is a setting: a TextureView transform, the codec's scaling mode, or
  cropping fields written into the stream's SPS.
- On Android 10 and later **Auto** uses a layer inside the SurfaceView
  ([VideoLayer](../app/src/main/java/me/ri3d/openauto/ui/VideoLayer.java)) that the system's compositor
  crops. A TextureView draws the video through the app's own window and shows at most one frame per
  redraw. Checked on the Android 17 emulator only, not yet on a radio or on Android 10 to 16.
- On that emulator a scripted phone sent 720p at 60 fps with up to 40 ms of uneven delivery. The
  system's compositor counted 60 displayed frames per second, up from 42 to 49 in 0.18.0. With replies
  delayed by 120 ms it was 60 instead of 38.

## 8. Playback and memory

- Video uses 24 pooled units with storage allocated on demand. Fixed audio mode uses a
  600 ms PCM ring and a 500 ms cushion above the platform minimum in AudioTrack.
- By default Wi-Fi music uses a 1.4 second PCM ring and a 180 ms AudioTrack cushion above the
  minimum. The combined target above that minimum starts at 500 ms. Packet gaps and underruns
  can raise it to 800 ms. Stable playback lowers it by 40 ms every eight seconds to a floor
  of 240 ms. The player adjusts [playback rate](https://developer.android.com/reference/android/media/AudioTrack#setPlaybackRate(int))
  by up to 0.5% where supported. Only the player waits for the reserve to fill.
- Optional AAC-LC decodes on a separate [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec)
  worker using 64 reusable 4 KiB input buffers and feeds the same PCM ring. Incompatible
  configuration, sustained lack of decoder progress or overflow triggers a PCM reconnect.
  The preference stays unchanged for the next user-initiated session.
- The mixer sets a [linear gain for each AudioTrack](https://developer.android.com/reference/android/media/AudioTrack#setVolume(float)).
  Android 4.1–4.4 uses the same gain on both stereo channels. A transient or navigation focus request
  multiplies only the music gain by the prompt setting. When the request ends, playback returns to
  the latest music level. AAC and PCM share the same music output.
