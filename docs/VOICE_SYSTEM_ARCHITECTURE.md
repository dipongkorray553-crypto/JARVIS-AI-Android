# Voice System Architecture (Phase 4)

This document describes the speech input, wake-word, and speech output architecture after Phase 4.
All decision logic that does not require Android APIs lives in pure Kotlin under `voice/` and
`services/`, covered by JVM unit tests; Android adapters stay thin.

## Components

| Component | Layer | Responsibility |
|---|---|---|
| `voice/VoiceSessionCoordinator.kt` | Pure Kotlin | Single state machine shared by recognizer, TTS output, wake-word service, chat UI and vision UI. Enforces one microphone owner (`NONE`, `CHAT`, `VISION`, `WAKE_WORD`), session/utterance tokens, phase transitions (`IDLE`, `LISTENING`, `PROCESSING`, `SPEAKING`, `ERROR`), user interruption and error recovery. |
| `voice/SpeechAndTtsEngine.kt` → `VoiceRecognizerManager` | Android adapter | `SpeechRecognizer` wrapper. Requests microphone ownership through the coordinator, validates every callback against its session token, reports RMS levels, exposes `session: StateFlow<VoiceSessionSnapshot>`, and releases the recognizer on owner-scoped stop/error/destroy. |
| `voice/SpeechAndTtsEngine.kt` → `VoiceOutputEngine` | Android adapter | Hybrid TTS (ElevenLabs / Android TTS / online TTS). Claims `SPEAKING` synchronously via the coordinator before playback starts, scopes playback callbacks to an utterance token, exposes `interruptByUser()`, `endSpeaking`, offline status fields and `session`. |
| `voice/VoiceRouting.kt` + `voice/OfflineSpeechCapability.kt` | Pure Kotlin | Voice routing decisions plus honest offline speech assessment (`OfflineSpeechStatus`), surfaced through `VoiceStatusSnapshot`. |
| `services/WakeWordPolicy.kt` | Pure Kotlin | Maps service status to `WakeWordPhase` (`OFF`, `STOPPED`, `PERMISSION_REQUIRED`, `WAITING`, `LISTENING`, `FOLLOW_UP`, `PROCESSING`, `PAUSED`, `ERROR`), orb visual state, microphone gating and battery-aware cycle delays/wake-lock policy. |
| `services/VoiceWakeWordService.kt` | Android FGS adapter | Foreground wake-word/command service. Uses `WakeWordPolicy` for gating and delays, requests `MicOwner.WAKE_WORD`, publishes explicit `ServiceStatusBus` state, and never claims unrestricted background listening. |
| `ui/components/OrbStateBus.kt` | Pure Kotlin state bus | Consumes real voice/chat/wake/vision states; `applyWakePhase` only updates the orb when it is idle/wake/error so foreground chat or vision activity wins. |

## Session ownership rules

1. **One microphone owner at a time.** `requestListening(owner, allowInterruptSpeech)` is denied if a
   different owner is currently `LISTENING`, except that an explicit foreground owner (`CHAT` or `VISION`)
   may take the microphone from `WAKE_WORD`. Wake-word monitoring never interrupts foreground use.
2. **Foreground barge-in over TTS.** Foreground listening requests are allowed while `SPEAKING` and mark
   the session `interruptedByUser = true`; the UI first calls `VoiceOutputEngine.interruptByUser()` so audio
   playback stops before the recognizer starts.
3. **Wake-word waits for TTS.** `WAKE_WORD` requests with `allowInterruptSpeech = false` are denied while
   `SPEAKING`. `VoiceOutputEngine.speak()` claims `SPEAKING` synchronously before launching its coroutine,
   closing the race where the wake loop could grab the microphone during TTS route resolution.
4. **Stale callbacks are no-ops.** Each listening session gets an incrementing `sessionId`; each TTS
   utterance gets a token. Recognizer callbacks check `isListeningSession(sessionId)` and TTS callbacks
   check `isSpeakingUtterance(utteranceId)`. Cancelling or replacing a session invalidates old callbacks.
5. **A chat turn stays `PROCESSING` until the reply is done.** After a final transcript the recognizer
   calls `completeRecognition(sessionId)` (`LISTENING` → `PROCESSING`, owner retained). The
   `ChatViewModel` keeps processing during OCR/QR/navigation/error paths and calls
   `markProcessingComplete()` on early exits; successful replies finish when TTS ends
   (`VoiceOutputEngine.endSpeaking` transitions `PROCESSING` → `IDLE`). TTS failures and user stops also
   call `markProcessingComplete()` so the microphone is never stuck.
6. **Error recovery.** Failures call `fail(sessionId?, message)` which records `ERROR` with `lastError`
   and releases the owner; `clearError()` returns to `IDLE`. Permission or missing-service errors surface
   as explicit messages rather than silent states.

## Lifecycle and permission handling

- **App background:** `MainActivity` observes `ON_STOP` and calls `ChatViewModel.handleAppBackground()`,
  which stops `CHAT` and `VISION` listening and interrupts TTS. `onCleared` does the same. Screens stop
  their own owner on dispose (`ChatScreen`/`VoiceAssistantScreen` stop `CHAT`; `VisionCameraScreen` stops
  `VISION`).
- **Wake-word service:** starting the service sets `wakeWordServiceActive = true` on the coordinator;
  pause/stop/destroy clear it. The loop calls `WakeWordPolicy.shouldListen(...)` (service running,
  microphone permission granted, no other microphone/listening session, assistant not speaking).
- **Permission loss:** if the microphone permission is missing, the service does not claim the microphone
  foreground-service type. It demotes to a visible notification with `PERMISSION_REQUIRED` state and an
  error orb state, clearing `_isRunning` and the coordinator active flag. This frees the FGS slot so a
  later user-initiated start can re-promote with the microphone type after permission is granted.
- **Recognition engine missing:** `WakeWordPolicy.startupStatus(permissionGranted, engineAvailable)` gates
  startup on both the microphone permission and `SpeechRecognizer.isRecognitionAvailable`. The service
  and `JarvisServiceController` report "Speech recognition unavailable" and refuse to claim wake-word
  listening instead of pretending the hotword works without a recognition engine.
- **Foreground-service start contract:** pause/stop/permission-loss paths may be reached from a
  `startForegroundService` request (notification actions, sticky restart). The service explicitly calls
  `startForeground` with the non-microphone special-use type when needed, then detaches or removes the
  notification, so Android does not raise `ForegroundServiceDidNotStartInTimeException`.
- **Stale-callback safety:** `VoiceSessionCoordinator.reset()` clears the snapshot but keeps session and
  utterance counters monotonic; a callback issued before the reset can never match a later session.
- **Battery awareness:** normal cycles use a short delay (`WakeWordPolicy.DEFAULT_CYCLE_DELAY_MS`) and may
  hold a partial wake lock; battery saver lengthens cycle/error delays and releases/skips the wake lock.
  Android may still restrict background microphone access or stop the service; JARVIS does not claim
  unrestricted background listening.
- **Notification visibility:** the foreground notification reflects running/paused/permission/error state
  through `ServiceStatusBus`.

## Voice turn flow (chat)

1. User taps the microphone; permission is requested if needed. `ChatViewModel` interrupts any active TTS
   and starts `VoiceRecognizerManager.startListening(owner = MicOwner.CHAT)`.
2. Recognizer requests the coordinator; if another foreground owner holds the microphone the request is
   denied with an explicit status message.
3. Final transcript → coordinator `PROCESSING`; `ChatViewModel` sends the message to the brain/provider.
4. Reply → `voiceOutput.speak(reply)` claims `SPEAKING` synchronously and plays audio.
5. Playback completion/stop/error clears `SPEAKING` and, when the session was `PROCESSING`, calls
   `completeProcessing()`; orb returns to `IDLE` and the wake loop may listen again.

## Offline speech honesty

`OfflineSpeechCapability.assess(...)` combines the measured Android TTS capability with the recognition
service installation status:

- **TTS offline:** reports whether an installed on-device voice exists for the selected language, and
  suggests installing voice data or falling back when not.
- **STT offline:** `sttOfflineGuaranteed` is always `false`. Android `SpeechRecognizer` may rely on the
  provider's network service; no offline recognition model (and no offline Bangla/Hindi model) is bundled.
  Without internet, speech input works only if the installed device recognizer supports offline speech for
  that language; otherwise an error is shown and typing remains available.

The measured summary and fallback hint are exposed in `VoiceStatusSnapshot` and shown in the Voice Console,
Holographic Orb screen, and Service Diagnostics.

## Orb integration

`OrbVisualState` now includes `WAKE_WORD` and `REASONING` in addition to `IDLE`, `LISTENING`, `THINKING`,
`PROCESSING`, `RESPONDING`, `SPEAKING`, `VISION`, `ANALYZING`, `ERROR`, `OFFLINE`, `STOPPED`.
`ChatViewModel` combines recognizer/TTS/chat/wake state to drive `OrbStateBus`; wake-service updates use
`applyWakePhase`, which cannot overwrite an active foreground chat/vision state. Service-owned errors are
tracked separately from foreground errors (a background error may recover, a foreground error is
preserved), and floating-orb start/stop updates use `applyServiceState` instead of forcing the orb state.
Low-power mode continues to reduce particle/frame work in `JarvisAiCore` and `JarvisReactorOrb`. The home dashboard core (`JarvisAiCore` inside `AiCoreStage`) is pure Canvas geometry driven by `OrbStateBus` state and microphone RMS — it never displays a static raster or simulated activity, and connection wording comes only from the validated-internet flow via `connectionStatusLabel`, so OFFLINE is never shown as ONLINE.

## Known limits (Phase 4)

- Physical device behavior (microphone foreground service on Android 14/15/16, barge-in latency, TTS
  interruption timing, battery-saver cycle behavior, permission revocation) is **not device-tested** in this
  environment; only JVM policy/state-machine tests and CI build checks are verified.
- Wake-word detection still uses the platform `SpeechRecognizer` loop, not a bundled hotword model; it
  therefore remains approximate and battery/service dependent.
- No bundled offline STT (including offline Bangla/Hindi STT) is implemented; this is reported honestly
  rather than advertised.
- Real VAD is not bundled; the existing RMS display is not a VAD model.
