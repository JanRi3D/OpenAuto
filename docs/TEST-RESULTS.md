# Test results

These results cover individual builds and test runs. The tables in sections 1 and 2
record historical APK sizes, lint results and JVM test counts. See the
[build instructions](../README.md#building) to run those checks on the current source.
The emulator and physical device sections describe which hardware each test exercised.

## 1. Build and static checks

| Check | Result | Command |
|---|---|---|
| Debug APK, minSdk 16, AGP 9.3.3 / Gradle 9.5.0 / JBR 21 | builds; `aapt2 dump badging` shows `minSdkVersion:'16'` | `gradlew :app:assembleDebug` |
| Android Lint (NewApi, MissingPermission fatal) | 0 errors, 14 warnings | `gradlew :app:lintDebug` |
| R8 shrinking, debug and release | 0.9.0-dev debug `classes.dex` 1.58 MiB, signed debug APK 1.35 MiB, unsigned release APK 1.10 MiB. Both contain the three decoder clips and four native ABIs. | `gradlew :app:clean :app:assembleDebug :app:assembleRelease` |
| Native shim `libsystls.so` (NDK 23.2.8568313, CMake 3.22.1) | builds for armeabi-v7a (8.1 KiB), arm64-v8a (12.3 KiB), x86 (9.4 KiB), x86_64 (11.9 KiB) | part of `assembleDebug` |

## 2. Unit and integration tests (JVM, `gradlew :app:testDebugUnitTest`)

| Test | What it proves | Result |
|---|---|---|
| ProtoCodecTest (5) | varint/string/message/fixed64 encoding against protobuf reference bytes; truncated and oversized input rejected | pass |
| FrameCodecTest (6) | reference VERSION_REQUEST bytes, chunking, encryption, truncation, malformed frames and independent reassembly of interleaved channels | pass |
| TlsEngineTest (2) | TLS 1.2 handshake with the head-unit client certificate against a JSSE server; records both ways | pass |
| FakePhoneTest (10) | full startup to PROJECTING, wired and wireless acknowledgement limits, delayed replies, AAC negotiation and errors, mic data, input binding, rotary and multi-touch events, sensor subscriptions and GPS trace privacy, ping, shutdown both ways, version mismatch, timeout, truncated frame | pass |
| ControlsTest (3) | default key behaviour, overrides, reserved keys, accumulation and reversal of dial steps | pass |
| GpsFixTest (4) | signed coordinates, wire units, stale or invalid readings, missing accuracy and optional measurements | pass |
| RadioGpsTest (2) | match the saved manual host and port, reject loopback and same-address peers on the connected socket | pass |
| NightModeTest (2) | system theme, fallback schedule and explicit day and night choices | pass |
| StreamStatsTest (3) | separate gaps, outstanding send timeout and per-interval rates | pass |
| DiscoveryTest (1) | filter unsuitable network addresses and ports before offering a result | pass |
| PlaybackRecoveryTest (3) | retry budget across failed redials and single-use music resume after a recent drop | pass |
| ManualAddressTest (5) | host and port validation, endpoint formatting and hotspot gateway hints | pass |
| WifiExchangeTest (3) | RFCOMM credential exchange bytes and error handling | pass |
| WirelessTriggerTest (4) | automatic wireless trigger without Bluetooth: "any paired phone" tries every bonded phone in order and nothing else, a chosen device is the only target; failed attempts never end the loop, a phone paired while waiting is tried in the next round, a phone that took the credentials ends its round, the loop stops once the phone is on Wi-Fi and wakes from its 20 s pause when stopped | pass |
| HotspotAddressTest (3) | the phone is sent the hotspot's address: with Wi-Fi client and hotspot running together the station on wlan0 loses to wlan1/ap0, wlan0 counts when it is the only access point, public, IPv6 and non-Wi-Fi addresses never count | pass |
| ResampleTest (2) | 48 kHz to 16 kHz microphone fallback | pass |
| PcmBufferTest (5) | byte-for-byte burst playback across packet sizes, wraparound, whole-frame overflow, reserve wait and short mono prompts | pass |
| PlayoutTest (3) | adaptive target, bounded rate correction and gaps between tracks | pass |
| AudioMixTest (3) | independent track gains, mute, limits and music reduction relative to the selected level | pass |
| ManualLaunchTest (4) | saved target eligibility, Wi-Fi readiness, the three-second countdown, loss of Wi-Fi, timeout and one connection attempt | pass |
| VideoTrialTest (2) | screen-aware recommendations, keyframes and access unit sizes in each bundled clip | pass |
| DecoderProgressTest (3) | restart after continuous input without output, ignore idle periods and stop repeated restarts | pass |
| VideoGeometryTest (3) | margins for the screen's shape (incl. the 1920x720 radio), the video view never leaves the screen, touch in content coordinates | pass |
| UsbKindsTest (3) | the radio's DAB tuner, hubs, storage, HID and audio devices are not phones; MTP, PTP, ADB, tethering and accessory mode are | pass |
| VideoQueueTest (7) | one acknowledgement per message, capacity for combined parameter sets and frames, retaining the first keyframe until a Surface exists, keyframe recovery, overflow and shutdown | pass |
| H264Test (5) | size and cropping read from a real phone's SPS and an x264 SPS with VUI and emulation prevention; margins written as cropping without disturbing the rest; inexact margins refused; keyframe detection | pass |

In the clean 0.9.0-dev run, 96 tests passed and three were skipped. The three opt-in
tests cover the fake phone server, the real phone probe and an SPS rewrite for ffprobe.

The fake phone is an independent re-implementation of the phone's half (own frame parser, JSSE
TLS). It validates this receiver's behaviour and encodings, not Google's app.

## 3. Emulator results (API 16, x86, 1024x600, 160 dpi, 340 MiB RAM minimum the emulator allows)

Head unit = this app on the emulator; phone = fake phone on the host, reached at 10.0.2.2:5277
(manual TCP mode), streaming a 6 s 800x480 H.264 baseline loop made with ffmpeg.

| Scenario | Result |
|---|---|
| Install and launch | OK; launcher, settings, diagnostics render |
| Layout at 800x480 (`am display-size 800x480`, compact dimension set) | launcher and settings fit, nothing clipped |
| Version exchange, TLS 1.2 handshake (TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256), discovery, 7 channel opens | OK |
| Sensors (driving status, night mode), input binding | OK |
| Video: decoder start, output format reported, frames rendered | OK; 64 s run: 1915 access units in (17.4 MiB), 1914 rendered, 29.7 fps average, 0 dropped, queue never backed up; app CPU ~9% (x86 software decoder, not representative of a radio) |
| Touch mapping | tap 512,300 on 1024x600 arrived as 400,240 in 800x480 |
| Microphone | emulator has no 16 kHz capture (`getMinBufferSize = -2`), fallback rates also fail; FAIL reported to the phone, session continues |
| Close button | phone received shutdown request; state IDLE |
| Surface destroyed (HOME) and recreated | phone received UNFOCUSED then FOCUSED; decoder stopped and restarted |
| 3 consecutive stop/start cycles | each reached PROJECTING and returned to IDLE |
| Process memory (dumpsys meminfo, PSS) | idle 7.0 MiB (Dalvik 1.9, native 2.0); projecting 16.0 MiB (Dalvik 4.3, native 2.0, unknown 2.3); after 3 cycles 16.4 MiB; 25 threads |
| Phone drops mid-session (fake phone closes the socket after 20 s) | "RECONNECTING: connection closed by the phone", retry after 2 s, READY, PROJECTING; projection screen stayed in front; second session ran 64 s at 29.7 fps |
| Repeated microphone activation | not testable: emulator has no capture device at any tried rate |
| Audio stalls (`FAKE_PHONE_AUDIO_STALL=400`: media audio stops for 400 ms every 5 s) | Before: a track that ran dry played each packet on arrival. AudioFlinger counted 52 underrun cycles in 40 s when the phone sent the held-back audio afterwards (`FAKE_PHONE_AUDIO_BURST=1`, all within the first 25 s) and 556 when it skipped it. Now a track that runs dry is paused until its 500 ms buffer is full again: 0-9 and 64-96 cycles (one refill every second stall, as each skip takes 400 ms out of the buffer). API 36 AVD: 0 underruns. A single 20 ms packet now plays; before, it waited for a full buffer and never did |

Not measurable on the emulator: hardware decoder behaviour (the emulator decoder is software),
audio audibility, CPU load representative of a radio, USB host, Bluetooth.

### 3a. After the first run on the radio (2026-10-03): 8:3 screen and native TLS

Same API 16 emulator started with `-skin 1280x480` (8:3, the radio's shape), fake phone streaming an
800x480 test pattern whose content area is 800x300 with a border and a square in it. Screenshots taken
on the host (`adb emu screenrecord screenshot`); `screencap` does not capture video layers there.

| Scenario | Result |
|---|---|
| Video output "Compatible" (default): TextureView with a crop transform, margins 0x180 | content area fills 1280x480 exactly, square stays square, 29.8 fps, 0 dropped |
| Touch in that mode | taps at 640,240 / 1279,479 / 320,120 arrived as 400,150 / 799,299 / 200,75 |
| Screen fit "Bars" (no margins) | whole 800x480 frame centred at 1:1, bars left and right, 30.0 fps |
| Video output "Direct": SurfaceView + `VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING` | **ignored by this emulator**: the whole frame is stretched over the screen (bars top and bottom, picture squeezed). Android 4.1 applies that crop only in a hardware composer, not when it composites with the GPU. This is why "Direct" is not the default |
| A SurfaceView smaller than the screen (first attempt at "Bars") | black screen although SurfaceFlinger listed the layer as visible and frames were rendered; not explained; that combination is no longer used by default |
| Microphone open requested by the phone | `AudioRecord.startRecording()` never returned on the emulator and froze the whole session (it ran on the protocol reader thread). Capture is now opened on its own thread; the session continued at 30 fps |
| System OpenSSL self-test at first connection | passes: "OpenSSL 1.0.1c 10 May 2012" |
| Session through the system library | TLSv1.2 ECDHE-RSA-AES256-GCM-SHA384 with the fake phone (JSSE), 29.8 fps |
| Encryption speed (Settings › Diagnostics) | system OpenSSL 43.0 MB/s (8 KiB records, encrypt and decrypt); Java engine AES-GCM 2.59 MB/s, ChaCha20-Poly1305 4.75 MB/s (encrypt only). x86 host CPU: the ratio matters, not the numbers |
| Self-test flagged as crashed (`native_tls_probing` left set) | "system OpenSSL not used", session runs on the Java engine at 30.0 fps |

Android 16 emulator (2992x1344, cutout), same build: TextureView 2829x1344, margins 0x100, 30.2 fps,
tap at 1500,700 arrived as 379,198; the system library is not tried there (Java engine, 0xCCA8).

### 3b. After the second run on the radio (2026-10-03): no dropped frames, keyframe recovery, crop modes

Fake phone now honours `max_unacked` and streams a 60 s clip with a single keyframe, like the real
phone. API 16 emulator 1280x480 unless stated.

| Scenario | Result |
|---|---|
| Flow control | `max_unacked 1` declared; 300 of 301 units rendered at 29.8 fps, 0 discarded. In a 346-frame session on the Android 16 emulator the fake phone had to wait for an acknowledgement 82 times and still delivered 29.9 fps |
| Stream starts before the decoder has a Surface (happened by itself after a cold boot) | 6 units discarded, "asking the phone to restart the stream with a keyframe", phone restarts, 300 frames at 29.9 fps, clean picture |
| HOME, then back to the projection | UNFOCUSED, FOCUSED, stream restarts from its keyframe, clean picture (screenshot) |
| Back key | shutdown request, IDLE |
| Video output Auto, software decoder | TextureView (as in §3a), correct picture |
| Video output Direct (SurfaceView, scaling-mode crop) | Android 16 emulator: correct picture and touch (379,198), 29.9 fps. API 16 emulator: stretched (§3a) |
| Video output Direct 2 (SurfaceView, margins written into the SPS) | Decoders accept it: API 16 reports `crop-top=90, crop-bottom=389`, ffmpeg decodes the rewritten streams as 800x300 and 800x380. But API 16 shows a software decoder's output uncropped, and the Android 16 emulator's decoder applies the size without the top offset (picture shifted down by the margin). Hence not the default |
| SurfaceView smaller than the screen (Bars with Direct) | still black on the API 16 emulator, unexplained (§3a); Auto does not use it there |

### 3c. Shared Wi-Fi playback

On 2026-12-12 the scripted phone streamed a 1280×720 H.264 test pattern at 30 fps and about
5 Mbit/s to OpenAuto's manual Wi-Fi client. Each run lasted about 16 seconds. The phone waited
an extra 65 ms before counting each acknowledgement and held back 300 ms of stereo PCM every
five seconds, then sent the backlog. Both APKs used the same simulator and per-device settings.

| Android emulator | Original average FPS | Updated average FPS | Original audio refills | Updated audio refills |
|---|---:|---:|---:|---:|
| API 16, OMX.google.h264.decoder | 12.9 | 30.1 | 6 | 0 |
| API 37, c2.goldfish.h264.decoder | 12.8 | 30.1 | 6 | 0 |

Both updated runs logged zero discarded video units, zero dropped PCM frames and zero audio
write errors. The sender respected the negotiated limits of three video messages and eight audio
packets, up from one each. In a separate burst test with 512-frame packets, 420 ms audio stalls
and no added acknowledgement delay, both emulators logged zero refills and zero dropped PCM frames.

The final APK also ran for about 46 seconds on each emulator with 512-frame audio packets,
420 ms stalls every five seconds and 65 ms of added acknowledgement delay together. Both
averaged 30.0 fps with no video discards, refills, dropped PCM frames or write errors.

To repeat the comparison, set OpenAuto to 720p and 30 fps, run the server with an absolute path
to a 30 fps Annex B stream and connect the emulator to `10.0.2.2:5277`.

```bash
FAKE_PHONE_BIND=127.0.0.1 FAKE_PHONE_PORT=5277 FAKE_PHONE_VIDEO=/path/to/720p.h264 \
FAKE_PHONE_ACK_DELAY_MS=65 FAKE_PHONE_AUDIO_FRAMES=1024 \
FAKE_PHONE_AUDIO_STALL=300 FAKE_PHONE_AUDIO_BURST=1 \
./gradlew :app:testDebugUnitTest --tests '*FakePhoneServerTest*' -i --rerun
```

These are decoder and playback counters from headless emulators over local TCP. Physical Wi-Fi
conditions, a real phone's response to the new limits and audible playback remain unverified.

### 3d. Wireless playback in 0.8.0

On 2026-12-12 the scripted phone streamed the 720p/30 H.264 pattern from §3c at about
5 Mbit/s. It delayed credit for each reply by 130 ms and held back 420 ms of music every
five seconds, then sent the backlog. Both formats used 1,024 samples per channel per
packet. The receiver advertised six video messages and sixteen packets per audio channel.

| Android emulator | Music | Duration | Average FPS | Longest music packet gap | Refills / dropped PCM frames |
|---|---|---:|---:|---:|---:|
| API 16 | PCM | 26 s | 30.0 | 451 ms | 0 / 0 |
| API 37 | PCM | 26 s | 30.0 | 445 ms | 0 / 0 |
| API 16 | AAC-LC | 21 s | 30.1 | 444 ms | 0 / 0 |
| API 37 | AAC-LC | 21 s | 30.1 | 439 ms | 0 / 0 |

All four sessions logged zero video discards and zero audio write errors. After enabling decoder
stall recovery, 26-second repeats with PCM on API 16 and AAC on API 37 averaged 30.0 and
30.1 fps respectively with zero video discards, refills, dropped PCM frames or write errors.
The measurements
come from headless emulators over local TCP. They cannot establish audible quality, hardware
decoder recovery, real phone AAC compatibility or performance on a physical Wi-Fi network.

- The API 16 receiver retried with PCM after the simulator supplied an incompatible 44.1 kHz
  AAC configuration. The second session played for 13 s at 30.1 fps.
- On API 37, disconnecting the simulator four seconds into music triggered a reconnect.
  The phone withheld music until the receiver sent Play. It received one press and release
  of key 126 and then sent 338 audio packets, all acknowledged.
- Two API 37 devices on the same virtual Wi-Fi network tested discovery separately. Selecting
  the name shown on the advertising phone filled in the correct address and port on the radio.
- Both 1280×720 emulators recommended 720p at 30 fps. Applying the recommendation during
  initial setup on API 16 and relaunching still showed the unfinished connection guide.

To repeat the timing test, use the §3c command with `FAKE_PHONE_ACK_DELAY_MS=130` and
`FAKE_PHONE_AUDIO_STALL=420`. For AAC, enable the option on the radio and set `FAKE_PHONE_AAC`
to a 48 kHz stereo AAC-LC file with seven-byte ADTS headers. The simulator removes the headers.
Set `FAKE_PHONE_BAD_AAC=1` for fallback. For resume, enable the option on the radio and set
`FAKE_PHONE_DROP_AFTER=4` and `FAKE_PHONE_WAIT_FOR_PLAY=1` in a separate run.

The local decoder trial uses FFmpeg test patterns. From `app/src/main/assets/trial`,
regenerate them with the following command.

```bash
for size in 800x480 1280x720 1920x1080; do
  ffmpeg -f lavfi -i "testsrc2=size=$size:rate=30" -frames:v 24 \
    -vf 'hue=s=0.28,eq=contrast=0.75:brightness=-0.08' -c:v libx264 -preset veryfast \
    -tune zerolatency -profile:v baseline -crf 32 -maxrate 2200k -bufsize 440k \
    -x264-params 'aud=1:keyint=24:threads=1' -f h264 "${size#*x}.h264"
done
```

### 3e. Controls, GPS and theme in 0.9.0-dev

The API 16 and API 37 emulators connected to a scripted phone at 720p and 30 fps over
local TCP. The tests used the saved Manual Wi-Fi address.

- Both emulators learned a button and kept it after leaving Settings. The phone received
  the mapped actions, Enter, Right and a tap. On API 37, F1 sent one Next press and release,
  F2 sent a +1 wheel step and a synthetic rotary event sent −2. API 16 sent −1 from F1.
- With **Share radio GPS** enabled and `FAKE_PHONE_GPS=1` added to the server command
  in §3c, the phone received three synthetic fixes on API 16 and two on API 37. Further
  fixes after Home produced no updates. The API 16 emulator's default fix was an hour old
  and was rejected. Fresh NMEA input used the guest clock. Missing accuracy falls back to 100 m.
  On API 37, approximate permission alone left sharing off.
- In a separate API 37 run without a GPS subscription, no location updates arrived.
  With **Night mode › System**, the phone received day, night and day in one connection.
  The decoder reported 300 rendered frames at 30.2 fps with zero discards at its last sample.
- After checking the actual TCP peer address as well as the saved endpoint, an API 37 repeat
  with GPS and theme changes delivered five location events before Home and none afterward.
  The decoder reported 300 rendered frames at 30.3 fps with zero discards.

Multi-touch was checked at the protocol level in `FakePhoneTest`. Pinch gestures, the radio's
steering wheel controls and navigation with a real phone still need physical testing.

### 3f. Audio mixer and connect on launch

The API 37 emulator used the saved Manual Wi-Fi endpoint. Tapping the countdown cancelled
the attempt. A separate launch connected to the scripted phone after three seconds. Changing
the saved port turned the option off and the next launch stayed on the dashboard. The API 16
emulator had no Wi-Fi association and stopped waiting after 15 seconds. Tapping **Wireless**
there connected over the emulator’s local TCP route.

Both emulators kept their mixer settings after relaunch. F1, mapped to **Audio mixer**, opened
the controls during projection. A second run used the left shortcut on API 16 and the right
shortcut on API 37. Moving the music slider from 80% to 40% changed both active stereo gains
from −1.9 to −8 dB in Android’s audio service on API 37. The speech, system and output port
levels stayed unchanged. `FakePhoneTest` verifies that the phone’s navigation focus request
lowers music and a subsequent gain request restores it.

The shortcut runs streamed 720p at 30 fps with the 130 ms acknowledgement delay and
420 ms PCM holds from §3d. Both sessions ended through Back after the mixer was closed.

| Screen | Video rendered | Average FPS | Longest music gap | Refills / dropped PCM frames |
|---|---:|---:|---:|---:|
| API 16, 800×480 | 430 of 430 | 30.1 | 440 ms | 0 / 0 |
| API 37, 1280×720 | 394 of 394 | 30.1 | 435 ms | 0 / 0 |

One more run mixed touch with hardware keys. A focusable shortcut consumed the first direction
key after a tap, so the scripted phone received three of six presses. With the shortcut excluded
from directional focus, both emulators delivered all six presses and releases in sequence
(Right, Left, open mixer by touch, close with F1, Up, Down, tap projection, Right, Left).
Both averaged 30.1 fps with zero decoder discards or music refills.

These headless tests verify the counters and gain changes. They cannot establish audible
quality or behaviour on a physical radio and a shared Wi-Fi network.

## 4. Physical radio and phone results

### 4a. Real phone, head unit side still emulated (2026-10-03)

Phone: Samsung SM-S948B running the Android Auto app with "Start head unit server" enabled, reached
over the LAN on TCP 5277 (the manual Wi-Fi mode). Head unit side: (1) the production `Session` run
from the build PC by `RealPhoneProbeTest` with full message tracing, (2) the app on the API 16
emulator. No physical radio was involved.

| Scenario | Result |
|---|---|
| Version exchange | phone answers protocol 1.7, status MATCH, to the 1.1 request |
| TLS 1.2 with the shipped head-unit certificate | accepted; TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256 |
| Service discovery, 7 channel opens, sensor start (driving status, night), input binding, video setup/focus/start | OK |
| Video content | a captured frame decodes to the genuine Android Auto dashboard at 800x480, H.264 Baseline level 3.1 |
| App on API 16 emulator, 30 fps selected | 982 units in, 980 rendered, 30.1 fps average, 0 dropped, ~7% CPU, PSS ~15.5 MiB |
| App on API 16 emulator, 60 fps selected | 2279 units in, 2278 rendered, 52.7 fps average, 0 dropped, ~9% CPU |
| Media audio | 48 kHz stereo PCM received and played (5.9 MiB in 30 s, 0 chunks dropped) |
| Pings | 8 of 8 answered once the request carries a timestamp |
| Stop from the head unit | SHUTDOWN_REQUEST answered by SHUTDOWN_RESPONSE; state IDLE |
| Touch | tap sent while projecting; the phone-side effect was not observed (nobody watching the phone) |

Defects found and fixed in this round, each now covered by a test:

1. The phone interleaves channels: audio frames arrive between the fragments of a large video
   message. The assembler followed aasdk and rejected that ("frame for channel 4 while assembling
   channel 3"). It now reassembles per channel (`interleavedChannelsAreReassembledIndependently`).
2. The phone ignores a ping without a timestamp; the session then killed itself after 15 s. Pings now
   carry a timestamp and liveness is judged by any received data.
3. The frame-rate enum is the reverse of aasdk's naming: value 1 gives ~60 fps, value 2 gives 30 fps.
4. A phone that accepts the TCP connection but never answers left the app waiting forever. Each
   startup phase now times out after 10 s with an actionable message (`silentPhoneTimesOutWithAnActionableReason`).

Observed but not explained: after one aborted attempt (a raw probe that closed right after the
version exchange) the phone's server accepted connections but stayed silent for several minutes; and
one attempt was reset by the phone right after the channel opens. Neither has recurred since.

Second round, same phone, head unit side on an Android 16 emulator (2992x1344, camera cutout,
gesture navigation), after the app crashed on touch and looked wrongly sized on a phone:

| Scenario | Before | After |
|---|---|---|
| Touching the projection | `NetworkOnMainThreadException` (touch written to the socket on the UI thread; Android 4.1 tolerated it) | all UI-originated sends go through a sender thread; taps and swipes work |
| Picture shape on a 20:9 screen | 800x480 stretched to full screen | margins 0x100 negotiated, content fills the screen undistorted, 30.2 fps |
| Touch position with margins | not applicable | tap on the app-grid button opened the app grid on the phone |
| Launcher and settings | ran under the navigation bar and the camera cutout | padded by system-bar and cutout insets |
| Projection chrome | close button covered the phone's status icons; navigation bar visible | immersive; nothing of ours over the video |
| Microphone permission not granted (Android 6+) | no mic channel declared, phone closed the connection after discovery | channel always declared; permission requested when projection opens |
| Android Auto's own Exit entry | ignored (always answered "focused") | returns to the launcher, session kept; tile shows "Connected, tap to return" |
| Back key or gesture | closed the screen but left the session running | disconnects (or goes to the phone if set so in Settings › Input) |

The same build on the API 16 emulator (1024x600): margins 0x12, 30.1 fps, taps, Back to idle.

### 4b. Physical radio, first run (2026-10-03)

Device, from `tools/collect-radio-logs.ps1` output: ADAYO AC822X, AutoChips AC8317 (4x Cortex-A7,
1.0 GHz, armeabi-v7a), Android 4.2.2 (API 17), 829 MiB RAM, 1920x720 at 240 dpi with an 88 px status
bar. H.264 decoders in the order the device lists them: `OMX.google.h264.decoder` (software),
`OMX.mtk.video.decoder.avc`, `OMX.mtkwfd.video.decoder.avc`. Build tested: commit d103e61.

The app installed, connected to the real phone and projected. Three defects showed up in use and
are visible in the logs:

| Symptom | Observed in the logs | Cause | Change |
|---|---|---|---|
| Very laggy | 1503 video units in, 1500 rendered, **14.4 fps average**, 0 dropped, decoder queue empty; thread `aa-reader` at 24% of four cores (one core saturated), decoder thread idle | Frames arrive late, they are not decoded late: the reader thread is CPU-bound. It does the TLS record decryption in pure Java under Dalvik. Inferred, not yet measured on the radio; the emulator shows a 17x gap between the two engines | TLS through the device's own OpenSSL (§3a); hardware decoder selected by name |
| USB shows a device although no phone is connected | USB device 16c0:05dc "DAB USB Dongle", class ff, interface ff/ff/ff | Every non-hub device counted as a phone | Only devices with an MTP, PTP, ADB or tethering interface, or already in accessory mode, count |
| Picture stretched, black bars at top and bottom | SurfaceView layer at (0,-215) size 1920x1152; hardware composer entry with source crop 0,0,800,480 and frame 0,-215,1920,937; `screencap` looks correct, the panel does not | The oversized, partly off-screen video layer is squeezed onto the screen by this composer instead of being clipped | The video view never leaves the screen; the crop is done by a TextureView transform (§3a) |

### 4c. Physical radio, second run (2026-10-03, build 01d54ba, phone on USB in accessory mode)

| Checked | Result |
|---|---|
| Lag | Fixed at the source: units now arrive at 30 per second (554 in 18.5 s, up to 462 KiB/s) and `aa-reader` uses 4% where it used 24% for a tenth of the data. Consistent with the system-OpenSSL engine being in use; its log line is outside the captured window |
| Picture shape | Fills 1920x720 undistorted (screenshots) |
| Wired mode | Works: phone re-enumerated as 18d1:2d00, session ran. First use of USB on a real device |
| Hardware decoder | `OMX.mtk.video.decoder.avc` is used and decodes |

Three new defects showed up in use and are visible in the logs:

| Symptom | Observed | Cause | Change |
|---|---|---|---|
| Heavy picture artifacts | `in 5916 units, dropped 2607, rendered 3300 (16.6 fps avg)`: 30 units/s in, 16.6 frames/s out, 13 units/s dropped; UI thread at 15% of four cores, decoder thread idle; screenshot full of decode errors | The TextureView path renders only 16.6 fps on this device (MTK decoder + Mali-400), and the decoder queue dropped the surplus coded frames. The phone sends one keyframe per stream (verified in a capture: 1 IDR, 2320 P), so every dropped frame damages all later pictures | No coded frame is dropped any more: frames are acknowledged when the decoder takes them, which makes the phone follow the decoder's pace (`max_unacked` = 1); an overflow or a late start discards up to the next keyframe and asks the phone for one. Video output "Auto" uses the SurfaceView path on old Android with a hardware decoder |
| Sound but no picture on USB | not in the captured window | Same root: when the stream starts before the decoder has a Surface, the only keyframe goes by unseen. Likely on USB, where Android's dialogs and the relaunch of the launcher delay the Surface | Same change; reproduced and fixed on the emulator (§3b) |
| First USB attempt waits for USB permission; closing and trying again works | permission for the accessory device is present afterwards | After the switch to accessory mode Android asks "open with this app?" itself (manifest device filter) and grants the permission with the answer; the app asked a second time and waited for a broadcast that did not come | The permission state is polled; the app asks only when no system dialog has taken the window focus. Not testable on an emulator (no USB host) |

The fixes in this section still need testing on the radio, including whether its hardware
composer handles the **Direct** crop mode correctly. If the picture looks squeezed, try
**Direct 2** or **Compatible** under [Expert › Video output](GUIDE.md#settings).

Still unexercised on the radio: Bluetooth/hotspot (automatic wireless), the microphone.

## Large Wi-Fi music packets in 0.12.0

With the bundled 720p/30 trial clip, FakePhoneServerTest, 2,048-frame PCM packets, 130 ms
acknowledgement delay and 420 ms audio holds followed by bursts, the API 16 emulator recorded
one refill in 17 seconds (longest gap 481 ms). The adaptive reserve now includes a packet
interval at startup for packets longer than 30 ms. A 21-second repeat showed 30.1 fps, 632
video acknowledgements, no video discards, audio refills, dropped PCM or write errors (longest
gap 461 ms). These were two short local TCP runs, not a radio or physical Wi-Fi measurement.

## Projection and audio in 0.13.0

A scripted phone streamed 720p at 30 fps over the emulator’s local TCP connection. The test
delayed acknowledgements by 130 ms and held music for 420 ms every five seconds, then sent
the backlog in a burst. Music used 1,024-frame stereo PCM blocks at 48 kHz. The AVC run
looped the bundled trial clip. The HEVC run used a synthetic one-second 720p test pattern
with repeated headers and no B-frames.

| Emulator and codec | Time | Rendered / received | Mean fps | Longest music gap | Music refills |
|---|---:|---:|---:|---:|---:|
| Android 4.1, AVC before mixer adjustment | 21 s | 635 / 636 | 30.1 | 445 ms | 1 |
| Android 4.1, AVC after mixer adjustment | 72 s | 2,151 / 2,151 | 30.0 | 444 ms | 0 |
| Android 17, AVC | 69 s | 2,067 / 2,068 | 30.0 | 443 ms | 0 |
| Android 17, HEVC | 58 s | 1,725 / 1,726 | 30.1 | 444 ms | 0 |

All four sessions reported zero discarded video units, dropped PCM frames and audio write
errors. Counts reflect the instant of disconnect. The first legacy run refilled once
during the first burst. For Android versions before 5.0, wireless adaptive music now
starts with up to 100 ms of extra audio based on the driver’s minimum buffer (47 ms here).
The player counts the actual frames queued before starting playback. Its target still
falls during stable playback.

On Android 17 the projection entered picture-in-picture from Quick settings and from Home
with AVC. With HEVC the emulator selected `c2.goldfish.hevc.decoder`, entered pinned mode
on Home and returned to full projection. The German dashboard and settings were checked
on both Android versions.

In a separate Android 4.1 check, pressing Home displayed the floating return button.
Tapping it reopened projection and removed the button. The peer logged video focus lost
and regained. Video paused for 9.48 s while the launcher was in front, so the session
average of 15.6 fps includes that intentional pause. Music continued with no refills.

These short tests measure decoder and player behaviour under repeatable stalls. They do
not measure real shared Wi-Fi congestion, audible quality, or a phone’s choice of encoder.
Automatic pairing, overlay behaviour on radio firmware, call audio, voice capture and
physical controls still need hardware testing.

## USB video startup and Bluetooth in 0.13.1

On an Android 17 emulator, a scripted phone announced video startup but withheld the first
stream. A test build used the USB playback settings, including a one-message video window,
over local TCP. Before the fix the screen kept waiting until the app lost and regained focus.
With the fix the receiver requested a new keyframe after three seconds. It rendered 375 of
376 units at 30.0 fps by disconnect, acknowledged all 376 and recorded zero audio refills.

With two silent starts, **Restart video** restored the picture. With only H.264 headers arriving,
the receiver tried a second decoder once and then offered diagnostics. The protocol tests
also check that an early surface cannot request video before channel setup.

The standard Bluetooth prompt requested 120 seconds of visibility. Simulating a missing
prompt opened the Bluetooth settings. Simulating both screens missing displayed manual
pairing instructions. These checks do not cover a physical USB link or vendor radio firmware.

## USB startup and settings in 0.14.0

The Android 17 emulator displayed the English and German settings at 1280×720 and the German
layout at 800×480. Disabling USB startup removed OpenAuto from Android’s list of USB handlers.
The choice survived an app restart. Enabling the switch or resetting settings restored the handler.

The expert keypad opened the advanced controls on Android 4.1 and Android 17. On Android 17,
an incorrect code left them locked. Switching categories or leaving OpenAuto locked them again.
Restoring expert defaults cleared the video output and software decoder overrides while preserving
the disabled USB startup setting.

JVM tests exercise the packaged USB filter’s source XML against MTP, PTP, ADB, RNDIS and both
accessory-mode IDs. They also check that the radio’s DAB tuner and unrelated peripherals do not
match, and that an active session takes priority. The emulator has no USB host. Switching from
the radio app to a real phone on cable attachment still needs a physical test.

## ADAYO track buttons (experimental)

The HM4Q02D system backup contains a dispatcher with a synchronous callback carrying media
source, key type, state and an optional Bundle. Its key types 22 and 23 mean Next and Previous.
They are dispatcher ordinals. The backup does not establish a raw CAN identifier. The factory
unregister method also removes the shared listener, so OpenAuto unbinds locally and leaves its
single callback inactive until the next test or projection. The callback returns false.

On an API 16 x86 emulator, the test dialog counted Android keys with the service absent.
With a simulated dispatcher it counted Next and Previous independently. A scripted phone over
local TCP received one press and release of button 87 for Next and 88 for Previous. Sending
the same tap through both Android and the dispatcher in either order produced one pair per tap.
Volume, isolated long events and presses after Home produced no further track commands.

These checks use synthetic events. Whether the vehicle delivers both buttons to a third-party
app and whether the factory player also acts on them remain unverified.
