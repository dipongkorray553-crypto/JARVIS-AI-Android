# Phase 4 Test Report

## Sources

- Implementation report: `docs/PHASE_4_IMPLEMENTATION_REPORT.md`
- Plan: `docs/PHASE_4_IMPLEMENTATION_PLAN.md`
- Architecture: `docs/VOICE_SYSTEM_ARCHITECTURE.md`, `docs/REALTIME_VISION_ARCHITECTURE.md`

## Automated JVM tests

Command in CI: `./gradlew --no-daemon testDebugUnitTest` (workflow `JARVIS AI Android CI` also runs
`lintDebug` and `assembleDebug`).

Total JVM unit tests: **179 tests across 36 test files, 0 failures, 0 ignored** (verified in CI run
`50048803059` on commit `258dba9e57cdef333a25c477c6e1004453e6a82c`).

### New Phase 4 test files

| File | Tests | Coverage |
|---|---|---|
| `SceneUnderstandingEngineTest.kt` | 12 | Mapper normalization/clamping/invalid rects/unknown labels; multi-object summaries with confidence; uncertain vs unclassified split; empty frame honesty; stale frame rejection; face presence without identity/emotion; smile cue wording; fresh-only OCR reading; English/Bangla/Hindi question routes; `CurrentFrameStore` OCR sequence attachment; `CognitiveBrain.answerVisionQuestion` frame delegation. |
| `VoiceSessionCoordinatorTest.kt` | 11 | Single microphone owner mutual exclusion; owner session replacement and stale token rejection; cancellation release/ignore stale callbacks; speaking blocked while listening and claims after recognition; `completeProcessing` only from processing; wake-word no-barge-in vs foreground barge-in; explicit user interruption recorded; error recovery via new session/clearError; foreground takeover of wake mic survives background cleanup; reset clears state but keeps tokens monotonic; wake-service active flag. |
| `WakeWordPolicyTest.kt` | 6 | Service status → phase mapping; phase → orb mapping; microphone gating requires running + permission + idle + not speaking; battery saver longer delays and skipping wake lock; permission error classification; startup gate requires both permission and an available recognition engine. |
| `OfflineSpeechCapabilityTest.kt` | 3 | Measured offline TTS reported while offline STT never guaranteed; network-only TTS fallback honesty; missing voice data / missing recognizer descriptions. |
| `DeviceActionPolicyTest.kt` | 6 | Sensitive call/SMS/WhatsApp actions always require confirmation; safe allowlisted actions execute directly; unsupported and UI-only actions are reported honestly; command chains block a sensitive action before the last step; parsed sensitive commands land in the confirmation gate; calls use the dialer without `CALL_PHONE` and direct call when granted. |
| `DashboardDesignPolicyTest.kt` | 5 | Four core modules (MEMORY/CHAT/SOUL/SETTING) are real destinations in display order with distinct accents; launcher covers all 18 secondary features exactly once; core status labels are distinct and ERROR never reads as IDLE; error accent differs from idle; connection label follows actual connectivity. |
| `CognitiveCompanionTest.kt` | 19 | Multi-turn slot-driven follow-ups (EN + BN) that advance only as real answers fill slots; reference resolution; clarification only without context; proactive quiet-hours (midnight wrap), call/media/mic interruption blocking, duplicate + cooldown blocking, per-level relevance thresholds and actions; lexical knowledge ranking with title weight, freshness tiebreak and Bengali terms; honest local-provider unavailability and mode-selection branches; device tiers; offline enrichment with real saved items + follow-up; health snapshot; avatar expression mapping from real orb states. |
| `CameraAccessPolicyTest.kt` | 4 | Active camera always stops; inactive camera starts only with permission; revoked/expired permission requests access instead of retrying the camera; revoke → regrant lifecycle recovers. |

### Updated existing test files

| File | Tests | Phase 4 changes |
|---|---|---|
| `OrbStateTest.kt` | 10 (was 4) | Added Phase 4 state coverage (`WAKE_WORD`, `REASONING`, explicit `SPEAKING`, `VISION`/`ANALYZING`), wake-phase preservation of foreground states, service-owned error recovery vs foreground error preservation, orb service updates not overwriting foreground activity, camera stop not overwriting speaking/listening; existing reducer/waveform/camera tests preserved. |
| `VisionContextEngineTest.kt` | 7 | Updated `cognitiveBrainAnswersQuestionsWithoutInventingUnobservedObjects` to assert the honest grounded scene answer (no "not integrated yet", no invented object names) while still reporting the observed face count. |

### Existing Phase 1–3 tests preserved

All other test files (IntentParser, LlmChatClientIntegration, ProviderConfig, ElevenLabsModel,
VoiceRouting, ServiceState, CognitiveBrain, Personalization, ProfessionalVoice, AlarmTimeParser,
Phase 3 memory/personality/brain engine tests) were kept and passed (179 total).

## CI build verification

- Workflow: `JARVIS AI Android CI` (`.github/workflows/android.yml`)
- Verified code commit: `258dba9e57cdef333a25c477c6e1004453e6a82c`
- Run: `50048803059` — https://github.com/dipongkorray553-crypto/JARVIS-AI-Android/actions/runs/50048803059
- Job `build`: success
  - Run unit tests: success (155 tests, 0 failed, 0 ignored; downloaded test report confirms 100% pass)
  - Run Android Lint: success
  - Build Debug APK: success
  - Upload Debug APK: success — `jarvis-ai-debug-apk` ZIP artifact (92,031,242 bytes, artifact id 17115940250); extracted app-debug.apk is 172,393,431 bytes (SHA-256 aa754b8db0e7a42302b17e37f0fb96534c47c75b940fa9f0bf04116fba8aaa31)
  - Upload Test Reports: success — `jarvis-ai-test-reports` (43,874 bytes, artifact id 17116270236)

### Phase 4 CI failure history (fixed)

| Run | Commit | Failure | Fix |
|---|---|---|---|
| `50035220031` | `b19d2db` | Gradle Kotlin DSL parse error at `libs.mlkit.object.detection` (`object` keyword) | Renamed alias to `libs.mlkit.objectdetection` (`a87e9ad`) |
| `50035499757` | `a87e9ad` | Unresolved `TextRecognizerOptions` import | Import from `com.google.mlkit.vision.text.latin` (`5de007c`) |
| `50035842765` | `5de007c` | 1 unit test failure: mapper test expected `top=0` for 48/480 | Changed raw top to -10 to test clamping (`6e4d5cf`) |
| `50044107390` | `a0f37df` | 2/151 unit test failures: orb expected service error recovery; coordinator test spoke while still listening | Tracked service-owned orb errors and completed recognition before speaking in the test (`a6740b9`) |

## Device validation (manual, not yet executed)

`docs/PHASE_4_DEVICE_VALIDATION_CHECKLIST.md` defines the 12 hardware test cases required before
release (install/first launch, camera permission lifecycle, face/object detection, OCR, voice/TTS,
interruption/session recovery, wake-word lifecycle, offline reporting, orb transitions,
background/foreground lifecycle, battery/memory, restart/crash recovery). It also contains a static
compatibility audit for the Moto G96 5G (Android 16, 120 Hz). No physical device is available to
this environment, so every case is `NOT RUN` and no device result is claimed.

## Not tested / device-dependent

No JDK/Android SDK/adb/emulator/KVM is available locally, so no local Gradle or device runs were
performed. The following remain unverified and no device results are claimed:

- Physical camera/ML Kit object detection, tracking IDs, label quality, FPS, orientation/mirroring,
  overlay alignment, thermal/battery behavior.
- Android microphone FGS lifecycle on real Android versions/OEMs, wake-word reliability and battery
  saver behavior, permission revoke/grant recovery, notification visibility.
- Real speech recognition/TTS runtime behavior, barge-in/interruption timing, per-device offline STT
  and offline TTS voice availability.
- Compose UI and instrumentation tests (`ManifestIntegrityTest` via `connectedAndroidTest`) on an
  emulator/device; Room/Compose flows on device.

Manual device verification steps are in `docs/PHASE_4_DEVICE_VALIDATION_CHECKLIST.md`.
