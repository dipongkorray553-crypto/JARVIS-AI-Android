# Phase 4 Device Validation Checklist

Manual validation plan for the Phase 4 Debug APK on the target phone. No physical device was
available in the development environment, so this checklist contains **no device results**: every
case is marked `NOT RUN` until a person executes it on hardware.

- **Target device:** Moto G96 5G, Android 16, 120 Hz display
- **Branch / PR:** `phase4/advanced-voice-vision` / PR #1
- **Code commit:** `258dba9`
- **Package under test:** `com.jarvisai.assistant.debug` (debug application-id suffix)
- **Version:** `2.0.0` (versionCode `2`)
- **APK artifact:** `jarvis-ai-debug-apk` → `app-debug.apk`
- **Artifact ZIP size:** 92,031,242 bytes (artifact id: `17115940250`)
- **Extracted APK filename:** app-debug.apk
- **Extracted APK size:** 172,393,431 bytes
- **APK SHA-256:** aa754b8db0e7a42302b17e37f0fb96534c47c75b940fa9f0bf04116fba8aaa31
- **Install command:** `adb install -r app-debug.apk`
- **Log capture:** `adb logcat -v time > jarvis-device.log`

Record for every case: device build number, Android security patch, APK SHA-256, timestamp, and
whether the app was in the foreground.

| Field | Value |
|---|---|
| Device / build | |
| Android version / patch | |
| APK SHA-256 | |
| Tester / date | |

Legend: `PASS` = expected result observed; `FAIL` = different or crashing behavior (attach log);
`NOT RUN` = not yet executed on a device.

## Static compatibility audit (Moto G96 5G, Android 16, 120 Hz)

This audit is based on the code, manifest and dependency versions; it is **not** device testing.

| Area | Finding | Status |
|---|---|---|
| Android 16 (API 36) | App compiles/targets SDK 35 and minSdk 26, so it runs on Android 16 with Android 15 compatibility behaviors. No API 36-only code paths are required. | Needs device verification |
| 120 Hz display | UI/animation is Compose frame-clock driven with no fixed-60 fps assumption; low-power mode reduces particle/frame work. No frame-timing measurement exists without the device. | Needs device verification |
| Camera permission | `CAMERA` declared; requested only when the user starts Vision. `uses-feature camera` is `required=false`. | Compatible by design |
| Microphone permission | `RECORD_AUDIO` declared; requested for chat/vision capture and the wake foreground service. Android 14+ while-in-use rules are handled by demoting instead of claiming the microphone FGS when permission is missing. | Compatible by design |
| Foreground service | `VoiceWakeWordService` declares `microphone|specialUse`; `FloatingOrbService` declares `specialUse`, each with the matching permissions and subtype property. Start/stop/pause paths satisfy Android's `startForeground` contract. | Compatible by design |
| Background starts | Boot receiver only records intent; restoration happens at app launch. `resumeWake`/`restartWake` are user-initiated (UI/notification). No unrestricted background listening is claimed. | Needs device verification |
| Battery optimization | Only a partial wake lock, skipped in power-saver mode; the app does not request battery-optimization exemption. OEM/Doze may still stop the wake service. | Needs device verification |
| CameraX / ML Kit | CameraX 1.4.1 (Camera2 backend) with ML Kit face 16.1.7, object detection 17.0.2, Latin OCR 16.0.1, barcode 17.3.0. All are bundled on-device SDKs compatible with API 26+. | Needs device verification |
| Memory / CPU | Single analysis executor, sequential face→object→OCR chain, in-flight guard, 640×480 analysis, 250 ms throttle and guaranteed `ImageProxy` close. Bundled ML Kit models make the 92 MB APK large; runtime footprint must be measured with `dumpsys meminfo`. | Needs device verification |
| Known limitations | Latin OCR only (no Bangla script OCR); platform `SpeechRecognizer` wake-word loop (no bundled hotword model); offline STT not bundled; hand gestures and real VAD not implemented. | Documented limitation |

## Test cases

### 1. Fresh installation and first launch

Steps:
1. Uninstall any previous build: `adb uninstall com.jarvisai.assistant.debug`.
2. Install the APK, clear logcat, launch the app from the launcher.
3. Wait for the dashboard, open each main tab once, rotate/return to the app.

Expected result: app installs and launches without a crash or ANR; no "unfortunately stopped" dialog;
no camera or microphone capture starts by itself; permissions are requested only when a feature that
needs them is opened.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 2. Camera permission grant, deny and revoke

Steps:
1. Open Vision Camera with camera permission denied; press Start camera; deny.
2. Press Start again; grant.
3. Start the camera, then revoke `CAMERA` in system settings while it is running.
4. Return to the app, press Start again, and re-grant.

Expected result: denial shows "Camera permission was not granted." and no preview. Granting starts
the camera only after the user starts it. Revocation stops/errors the camera without a crash, and a
later Start re-requests permission.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 3. Face and object detection

Steps:
1. Start the back camera; point at a face, a cup/bottle, and an empty wall.
2. Cover the lens, then switch to the front camera and repeat.
3. Leave it running for 2 minutes and watch counts/overlays.

Expected result: face and object boxes align with the preview (mirrored correctly on the front
camera); labels show confidence and tracking IDs when available; unknown objects show
"Unclassified object" and are never given an invented name; empty/covered scenes show "no face or
recognized object" instead of stale boxes; counts update; no crash, freeze or overlapping-task error;
CPU/memory remain stable.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 4. OCR

Steps:
1. Point at a printed English sign or page and tap "Read visible text".
2. Repeat with a Bangla-script page.
3. Stop the camera and confirm OCR text clears.

Expected result: English/Latin text appears in the OCR line within the next frame; the request is
consumed once (not repeated on every frame); Bangla script is honestly not read (no invented text);
stopping clears OCR text and no further OCR requests run.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 5. Voice input and TTS

Steps:
1. Open chat, tap the microphone, grant `RECORD_AUDIO`, say a short question.
2. Let JARVIS answer aloud; try Bengali and Hindi settings if voices are installed.
3. Disable network (airplane mode) and repeat; open Voice Console/Diagnostics.

Expected result: one final transcript appears; the reply is spoken with the configured engine; the
orb shows listening → thinking/processing → speaking; offline reporting states that TTS works only
with installed offline voices and that offline STT is never guaranteed; when no engine/language is
available an explicit message is shown and typing remains possible.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 6. Voice interruption and session recovery

Steps:
1. While JARVIS is speaking, tap the microphone (barge-in) and speak again.
2. Tap mute/stop during speech.
3. Trigger a recognition error (cover the mic, stay silent), then retry.
4. Background the app during listening, then return.

Expected result: the mic tap interrupts speech and starts listening; mute stops speech immediately;
errors show an explicit message and the next attempt works; backgrounding stops the microphone and
TTS; there is never more than one active microphone session.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 7. Wake-word lifecycle

Steps:
1. Enable wake word; grant microphone and notifications; verify the notification appears.
2. Say "Hey Jarvis" plus a short command; then say only "Hey Jarvis" and wait for the follow-up.
3. Pause, resume, restart and stop from the UI/notification.
4. Revoke the microphone permission and try to start; restore it and start again.
5. On a device with no speech-recognition service (or after disabling it), try to start.
6. Enable battery saver and observe cycles.

Expected result: the service runs as a visible foreground service with a working stop/pause action;
the wake phrase opens a follow-up window and commands execute without pulling the app forward; the
microphone is released while chat/vision or TTS owns it; missing permission demotes to a visible
notification with `PERMISSION_REQUIRED` (no microphone FGS claim) and a later start recovers;
without a recognition engine it reports "Speech recognition unavailable" instead of pretending to
listen; battery saver visibly slows cycles and releases/skips the wake lock. No duplicate listening
loops after repeated starts.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 8. Offline speech capability reporting

Steps:
1. With network, open Voice Console, Orb screen and Service Diagnostics.
2. Enable airplane mode and reopen them; try TTS and STT.

Expected result: offline TTS availability is reported from the installed voices; offline STT is
never claimed as guaranteed; messages explain the per-language fallback and that speech input may
fail without a device offline recognizer; no screen claims offline Bangla/Hindi recognition.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 9. Holographic brain state transitions

Steps:
1. Observe the orb while idle, listening, thinking, streaming, speaking, using Vision, and with
   wake word active.
2. Force an error (deny permission or stop the camera mid-analysis).
3. Enable low-power mode.

Expected result: the orb reflects the real current work (`IDLE`, `LISTENING`, `THINKING`,
`PROCESSING`, `RESPONDING`, `SPEAKING`, `WAKE_WORD`, `REASONING`, `VISION`, `ANALYZING`, `ERROR`,
`OFFLINE`, `STOPPED`); background wake/service updates never overwrite an active foreground
chat/vision state; a foreground error is not cleared by background updates; low-power mode reduces
animation work.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 10. Background/foreground lifecycle

Steps:
1. Start voice listening, then press Home.
2. Start the camera, then press Home and return.
3. Start wake word, lock the screen for a few minutes, unlock.
4. Open the app from the notification and from recents.

Expected behaviour: `ON_STOP` stops chat/vision listening and TTS; wake-word behavior follows its
foreground-service policy; returning restores the UI without duplicate sessions; the notification
opens a single `MainActivity` instance (`singleTop`).

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 11. Battery and memory behavior

Steps:
1. Note baseline `adb shell dumpsys batterystats` and `adb shell dumpsys meminfo com.jarvisai.assistant.debug`.
2. Run Vision for 10 minutes, then stop; repeat 3 start/stop cycles.
3. Run wake word for 10 minutes, pause, stop; check `adb shell dumpsys power | grep -i wake`.
4. Check battery-saver cycles and thermal status (`adb shell dumpsys thermalservice`).

Expected result: no wake lock remains held after pause/stop; memory returns near baseline after camera cycles (no growing bitmap/proxy leak); no ANR; acceptable battery drain and no thermal throttling complaints; 120 Hz rendering remains smooth.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

### 12. App restart and crash recovery

Steps:
1. Force-stop the app, then reopen it; verify settings/conversations persist.
2. While wake word is active, swipe the app from recents and observe the service.
3. Reboot the phone with wake word enabled; open the app once.
4. Simulate a crash during camera analysis (e.g., revoke camera permission) and reopen.

Expected result: the app restarts cleanly with persisted settings; no orphaned microphone loop or
duplicate notification; boot recovery is opt-in and restoration happens at app launch; after a
crash/restart the camera and microphone are released and the next use works.

PASS/FAIL: `NOT RUN` — [ ] PASS [ ] FAIL

Notes / evidence:

## Release sign-off

| Gate | Result |
|---|---|
| Automated JVM tests (CI) | PASS — 155 tests, 0 failed |
| Android Lint (CI) | PASS |
| Debug APK build/upload (CI) | PASS |
| Manual device cases 1–12 | NOT RUN |
| Overall release readiness | Blocked on physical-device validation |

A case may only be marked PASS/FAIL on real hardware. Until then the Phase 4 build is
**CI-verified but not device-validated**, and release should wait for this checklist to be executed.
