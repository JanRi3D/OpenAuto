# Feature status

Legend: **done** = implemented and verified as stated in Evidence; **built** = implemented, not yet
verified against a real phone; **partial**; **blocked** (reason); **planned**.

"Fake phone" = `FakePhone` in `app/src/test`, a scripted peer written independently of the production
framing code with a JSSE TLS server. It proves this side of the protocol, not Google's behaviour.

| Area | Status | Evidence |
|---|---|---|
| Launcher and guided connection setup | done on emulators | First run, skip, reopen, manual address validation, saved mode and retries checked on API 16 and API 37. [Welcome](images/setup.png) and [Wi-Fi](images/wireless.png) |
| [Settings](GUIDE.md#settings) with eight sidebar categories including Dashboard and Diagnostics, plus a separate Expert button | done | [Settings and keypad checks](TEST-RESULTS.md#usb-startup-and-settings-in-0140) on Android 4.1 and 17 emulators |
| Diagnostics screen (+ connection log) | done | Values read from platform APIs on API 16 emulator |
| Decoder capability probe (gates resolution choices) | done | Emulator software decoder accepts 480p/720p/1080p |
| Protocol framing + protobuf codec | done | JVM tests: round trips, splitting, encryption per frame, malformed/truncated rejection |
| TLS 1.2 client with client certificate (BouncyCastle) | done vs real phone | Real phone accepted the certificate (ECDHE-RSA-AES128-GCM) from the API 16 emulator; JVM interop test vs JSSE |
| Fast TLS through the device's own OpenSSL (Android 4.1–5.1, JNI shim, self-test, automatic fallback to BouncyCastle) | done vs fake phone on emulator; on the radio with a real phone the reader thread fell from 24% to 4% CPU at ten times the data | API 16 emulator: OpenSSL 1.0.1c, ECDHE-RSA-AES256-GCM-SHA384, 30 fps; 43 MB/s vs 2.6 MB/s for the Java engine (TEST-RESULTS §3a, §4c) |
| Control channel (version, auth, discovery, ping, audio/navigation focus, shutdown both ways) | done vs fake phone | JVM FakePhoneTest; API 16 emulator session log |
| Manual TCP transport (phone head-unit server, port 5277) | done vs real phone | API 16 emulator projected a Samsung SM-S948B over the LAN (TEST-RESULTS §4a) |
| USB AOA transport (host role, permission, AOA strings, re-enumeration, detach) | works on the radio on the second attempt; first-attempt permission wait fixed, not yet re-run | TEST-RESULTS §4c. No USB host on the emulator |
| USB phone detection | tested with simulated devices | Android phones use Android Auto. Apple devices need a USBMUX interface with both bulk directions to open CarPlay. Tests cover two phones, missing permissions, stale attachments and unrelated peripherals. See [USB tests](../app/src/test/java/me/ri3d/openauto/UsbPhoneDetectionTest.java). |
| [CarPlay](GUIDE.md#carplay-experimental) | experimental | The local receiver, H.264 playback and touch tests passed on API 16 and 37. Live USB and wireless projection still need an iPhone and a provisioned accessory identity. |
| Video (MediaCodec to Surface, SPS/PPS as codec config) | done vs real phone | API 16 emulator: 980 of 982 real Android Auto units rendered at 30.1 fps, 0 dropped |
| Video flow control and keyframe recovery (acknowledge on decode, never drop a coded frame, ask for a keyframe after a late start or overflow) | done vs fake phone; not yet run against a real phone | A real radio showed heavy artifacts and audio-only sessions without it (TEST-RESULTS §4c); `VideoQueueTest`, emulator §3b |
| Hardware decoder chosen by name, software as fallback or by setting | done on the radio | `OMX.mtk.video.decoder.avc` in use (TEST-RESULTS §4c); the radio lists its software decoder first |
| Single-finger input in content coordinates | done vs real phone | A tap on the Android 16 emulator opened the phone's app grid. See protocol-reference §14.15 for mapping with margins. |
| Multi-touch in 0.9.0 | built | FakePhoneTest receives both contacts, stable IDs, action indices and cancellation. Pinch behaviour in Maps needs a real phone. |
| Button mapping and rotary navigation | built | Tested in 0.9.0 with a scripted phone on API 16 and 37. The radio must pass the key or dial event to Android. See [Input settings](GUIDE.md#controls-and-gestures). |
| Optional radio GPS | built | Tested in 0.9.0 with synthetic fixes on API 16 and 37. Sharing stopped after Home. Real phone navigation remains untested. See [Radio GPS](GUIDE.md#radio-gps). |
| System day and night colours in 0.9.0 | built | The scripted phone followed two theme changes in one API 37 session. See [test details](TEST-RESULTS.md#3e-controls-gps-and-theme-in-090-dev). |
| Media / speech / system audio (AudioTrack) | media done vs real phone | 48 kHz stereo music played on the emulator, 0 chunks dropped; guidance/assistant audio not exercised |
| Microphone (channel always declared; AudioRecord 16 kHz, resampled when needed) | declared: done vs real phone; capture: built | The phone drops a head unit without a mic channel; capture itself not exercised (no assistant use during tests) |
| Clean stop from the head unit (shutdown request/response) | done vs real phone | Back key: SHUTDOWN_REQUEST answered, state IDLE |
| Aspect-correct video on any landscape screen (video margins; cropped by a TextureView transform, by the codec's scaling mode, or through the stream's SPS; chosen by "Video output") | TextureView: done on emulators and on the radio (right shape, but 16.6 fps there). SurfaceView + scaling mode: done on the Android 16 emulator, expected on the radio, not yet run there | No single method is honoured everywhere (TEST-RESULTS §3a, §3b, §4b, §4c) |
| Navigation status channel (next turn: status, road, maneuver, Maps' PNG arrow, distance), passed on as the sticky broadcast `me.ri3d.openauto.NAV` for OpenDashboard | done vs real phone (stationary) | Samsung SM-S948B over Wi-Fi on the API 16 emulator: channel opened, status, turn with a 256 x 256 PNG arrow and a distance event arrived, no other message types; countdown while driving not yet seen. JVM FakePhoneTest. Layouts from aasdk/openauto (openDsh fork) |
| Android Auto's Exit entry (native video focus request) | done vs real phone | Returns to the launcher, session kept, tile returns to projection |
| Edge-to-edge insets and immersive projection on modern Android | done | Android 16 emulator screenshots |
| System bars setting (keep the notch clear, status bar only, full screen, normal) on every screen | done on Android 16 and 4.1 emulators; the Android 4.4–10 path is unverified | Android 4.1–4.3 can only hide the status bar |
| Minimize button on the start screen (minimize, end the session and close, or hidden) | done | Android 16 and 4.1 emulators |
| Reconnect after unexpected drop (USB/TCP: 3 attempts, 2/4/6 s; wireless: keep hotspot, wait again) | done vs fake phone (TCP) | Emulator: drop -> RECONNECTING -> PROJECTING within ~4 s, screen stays up |
| Memory pressure logging (onTrimMemory) | built | |
| Automatic wireless (Bluetooth, hotspot, TCP 5288) | experimental | API 37 emulator verified Nearby devices permission, Bluetooth setup and fallback to manual Wi-Fi after a hotspot failure. API 16 emulator verified fallback without Bluetooth. JVM tests cover the RFCOMM exchange, outgoing trigger and address selection. Pairing and projection on physical devices remain unverified (see DESIGN §5) |
| Self Mode (loopback 5277 on Android 9+) | built | Needs a device with the Android Auto app |
| Real phone acceptance, manual Wi-Fi mode | done on emulator | 30.1 fps, audio, pings, clean stop; four defects found and fixed |
| Adaptive Wi-Fi audio, optional AAC and live playback stats | tested with a scripted phone | 720p at 30 fps on API 16 and 37 emulators. See [measurements and limitations](TEST-RESULTS.md#3d-wireless-playback-in-080). Physical Wi-Fi testing is still open. |
| Video test in setup and Settings | tested on emulators | API 16 and 37 played the three local clips and recommended 720p at 30 fps for 1280×720. |
| Shared Wi-Fi address discovery | tested on emulators | Two API 37 devices with OpenAuto. Choosing a temporary phone name populated the manual form. |
| Music resume after a drop | tested with a scripted phone | A simulated abrupt drop on API 37 triggered a reconnect and a single Play command. Off by default. |
| Connect on launch in 0.9.0 | tested on emulators | API 37 tested [cancellation](images/connect-on-launch.png) and connecting to the saved endpoint. API 16 tested waiting without Wi-Fi and manual connection. |
| Live audio mixer in 0.9.0 | tested with a scripted phone | [Mixer](images/mixer.png) during projection on API 16 and 37. The API 37 audio service confirmed independent music level changes. See [measurements](TEST-RESULTS.md#3f-audio-mixer-and-connect-on-launch). |
| Wireless stall recovery | unit tested | Tests cover blocked sends and stalled decoder progress, quiet streams and bounded retries. Recovery from a hardware codec hang needs a physical test. |
| Real phone acceptance on a physical radio | two runs done; speed, picture shape and wired mode confirmed; fixes for video artifacts, audio-only sessions and the USB permission wait not yet confirmed there | TEST-RESULTS §4b, §4c. Automatic wireless and the microphone are still unexercised there |
| Startup triggers and phone switching | built | See 0.11.0 below. |
| Call status and audio handoff | built | See 0.12.0 below. The phone or existing hands-free connection handles the call. |
| Dashboard, gestures and picture-in-picture | built | See 0.13.0 below. |


### 0.10.0

The JVM tests cover HEVC configuration, Annex B queueing and Wi-Fi profile selection. Phone encoder negotiation, hardware decoding, link behaviour and automatic fallback still need radio testing.

### 0.11.0

The JVM suite checks trigger matching, saved phone order, incoming pairing selection and Wi-Fi
Direct readiness. The app opened on the Android 4.1 emulator. Real boot and Bluetooth events,
Wi-Fi Direct group formation and physical switching still need radio testing.

### 0.12.0

Unit tests exercise call and track updates, volume limits and source selection. The Android 4.1
emulator ran the playback test described in TEST-RESULTS. Call handoff, audio focus with FM,
effects and metadata from a real phone still need hardware testing.

### 0.13.0

One APK includes both English and German. The [German dashboard](images/dashboard-de.png)
and settings were exercised on API 16 and 37. A scripted phone streamed AVC and HEVC to API 37,
including resizing into picture-in-picture and returning. On API 16 the floating launcher returned to the ongoing session.
The gesture tests cover direction,
timing, cancellation and keeping normal pinches available to the phone. Head unit launchers,
overlay permissions and physical touch panels vary by manufacturer. See the
[playback results](TEST-RESULTS.md#projection-and-audio-in-0130).

### 0.14.0

The redesigned settings and expert keypad ran on Android 4.1 and 17. USB startup can now
match phones before accessory negotiation. The [USB startup and settings checks](TEST-RESULTS.md#usb-startup-and-settings-in-0140)
cover the filters, registration and connection priorities. A real head unit and phone are still
needed to verify the USB chooser and automatic switch from the radio app.

### 0.15.0

**Settings › Input › Test track buttons** counts Android and ADAYO events separately.
The [emulator tests](TEST-RESULTS.md#adayo-track-buttons-experimental) verified next and
previous track commands and duplicate suppression with a simulated dispatcher. Forwarding is
opt-in. Delivery from the physical steering wheel still needs confirmation on an HM4Q02D radio.

### 0.16.0

The APK includes Android Auto and experimental CarPlay. On the API 37 emulator, the
[identity import](GUIDE.md#import-an-accessory-identity) accepted a synthetic certificate
and key through Android’s file picker. The local receiver check passed after restarting
the app. Live USB and wireless CarPlay still need verification with a physical iPhone.
