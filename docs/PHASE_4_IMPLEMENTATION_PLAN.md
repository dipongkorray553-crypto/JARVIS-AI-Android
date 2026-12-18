# Phase 4 Implementation Plan — Advanced Voice, Real-Time Vision & Smart Interaction

Branch: `phase4/advanced-voice-vision` (based on Phase 3 `main` at `67baa63`).

This plan builds on the audited Phase 1–3 codebase without replacing working modules:
single CameraX analyzer, `VoiceRecognizerManager`, `VoiceOutputEngine`, `CognitiveBrain`,
`OrbStateBus`, and the existing wake-word foreground service remain the integration points.

## 1. Real-Time Vision (on-device only)

- Add the bundled ML Kit Object Detection & Tracking dependency
  (`com.google.mlkit:object-detection`) alongside the existing face detector and Latin OCR.
- Keep one CameraX `ImageAnalysis` analyzer using `STRATEGY_KEEP_ONLY_LATEST`, the existing
  single-thread executor, frame throttling, and a single `ImageProxy` release on every path.
- Add an in-flight guard so a frame is skipped and closed immediately while another
  analysis chain is running (no overlapping detection tasks).
- Map ML Kit results into a pure-Kotlin `SceneFrame` (`SceneObject`, normalized boxes, tracking
  ID, category label, optional confidence, explicit unknown/unclassified state).
- Chain detection sequentially per accepted frame: face detection → object detection/tracking →
  optional OCR (only when requested) → close proxy. OCR is attached only to the frame sequence it
  was measured on, with its own timestamp.
- Store only the latest current-frame observation in `CurrentFrameStore`. UI overlays draw face
  boxes and object boxes (label/confidence/tracking ID where available). Scene summaries are
  displayed and never presented as identity or emotion facts.
- `SceneUnderstandingEngine` (pure Kotlin, unit tested) answers English/Bengali/Hindi questions
  from the current frame only: scene summary, "Is anyone visible?", "Read this" (OCR routing),
  unknown objects, stale/absent observation handling. No fabricated object names.
- Camera stays off until the user starts it; stopping or disposing unbinds, clears the analyzer,
  closes ML Kit clients, releases the store, and stops any vision-owned microphone/TTS session.

## 2. Voice Interaction Lifecycle

- Add pure-Kotlin `VoiceSessionCoordinator` as the single microphone/speech state machine:
  owners (`CHAT`, `VISION`, `WAKE_WORD`), phases (`IDLE`, `LISTENING`, `PROCESSING`, `SPEAKING`,
  `ERROR`), monotonic session IDs, denial when another owner holds the mic, stale-callback
  rejection, session cancellation, and user-interruption tracking.
- Inject one coordinator instance into `VoiceRecognizerManager` and `VoiceOutputEngine`.
- Harden `VoiceRecognizerManager`: session tokens in every callback, destroy recognizers on
  error/result/stop, permission/availability errors, recoverable error messages, owner-scoped
  stop so the wake service cannot kill a foreground chat/vision session.
- Harden `VoiceOutputEngine`: TTS/media playback claims the speaking phase only when allowed
  (never over an active microphone), utterance-scoped completion, explicit
  `interruptByUser()` used by chat/vision barge-in and mute controls, clean stop/shutdown.
- `ChatViewModel` starts listening only after interrupting current speech, passes the `CHAT`
  owner, clears processing state when a turn finishes, and exposes session state to the UI.
- Route vision questions through `CognitiveBrain` → `SceneUnderstandingEngine` using the
  current-frame store (not a stale observation snapshot) and OCR freshness.

## 3. Wake Word Reliability & Battery Awareness

- Add a pure-Kotlin `WakeWordPolicy` covering phase mapping, orb state mapping, battery-saver
  cycle delays, wake-lock decisions, and listen gating (permission, mic ownership, speaking).
- `VoiceWakeWordService` uses `MicOwner.WAKE_WORD`, owner-scoped stop, coordinator denial
  handling, battery-saver adjustments (no wake lock and longer cycle delay in power-save mode),
  recoverable error handling without killing the loop, permission recovery, notification
  visibility, and clean stop/pause/cancel/restart. No unrestricted background-listening claim.

## 4. Offline Speech Assessment

- Add pure-Kotlin `OfflineSpeechCapability` describing measured TTS offline availability and the
  honest STT limitation: Android `SpeechRecognizer` offline availability is device/service
  dependent and no offline Bangla/Hindi STT model is bundled. Expose this in voice status,
  diagnostics, and documentation; never advertise unimplemented offline recognition.
- Document evaluated local models (size/license/runtime/memory/battery) as future work only.

## 5. Holographic Brain / Orb Sync

- Extend `OrbVisualState` with `WAKE_WORD` and `REASONING` (existing states preserved).
- `OrbStateReducer` keeps backwards-compatible defaults and adds optional wake-word, reasoning,
  vision and explicit speaking-state flags; ChatViewModel and wake service drive real states.
- `OrbStateBus.applyWakePhase` updates background orb visuals only when idle, avoiding conflict
  with foreground vision/chat states. Low-power mode keeps reduced particle counts/slower frame
  rates in both `HolographicBrain` and `JarvisReactorOrb`.

## 6. Tests

JVM tests (`testDebugUnitTest`) added/updated:
- Object mapping: normalization, clamping, unknown labels, optional confidence, tracking IDs.
- Scene summaries/answers: multiple objects, unknown/uncertain objects, stale observations,
  OCR routing and freshness, face count, Bengali/Hindi phrasing, no emotion/identity claims.
- Current frame store: sequence-scoped OCR attachment, clear, snapshot.
- Voice session coordinator: owner exclusion, session tokens, cancellation, stale callbacks,
  barge-in interruption while speaking, speaking denied while listening, error recovery.
- Wake-word policy: phase transitions, mic gating, battery-saver delays/wake lock, orb mapping.
- Offline speech capability: measured TTS used, STT offline never over-claimed.
- Orb reducer/bus: WAKE_WORD/REASONING/SPEAKING/VISION states, low-power preservation.
- Existing Phase 1–3 tests updated only where old "objects not integrated" expectations are now
  obsolete.

## 7. Verification & Documentation

- Open PR to run GitHub Actions (unit tests, Android lint, Debug APK) and fix all failures.
- Write `docs/PHASE_4_IMPLEMENTATION_REPORT.md`, `docs/PHASE_4_TEST_REPORT.md`,
  `docs/VOICE_SYSTEM_ARCHITECTURE.md`, `docs/REALTIME_VISION_ARCHITECTURE.md`, and update
  `docs/ULTIMATE_EVOLUTION_EXECUTION_PLAN.md`, `docs/VISION_CAMERA.md`,
  `docs/BRAIN_ANIMATION.md`, `docs/ARCHITECTURE.md`.
- Clearly separate implemented / CI-tested / not physically device-tested items.
