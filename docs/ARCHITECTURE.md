# Architecture Guide

JARVIS AI follows **MVVM + Clean Architecture** principles with unidirectional data flow (`StateFlow`).

## Package Breakdown
- `di/` — `AppModule.kt` configures Koin dependency injection for singletons and ViewModels.
- `security/` — `SecretStore.kt` wraps `AndroidKeyStore` (`AES/GCM/NoPadding`, 256-bit key) with isolated key slots per provider.
- `database/` — Room database (`JarvisDatabase`) storing conversations, messages, notes, reminders, user memory facts, and ElevenLabs voice profiles.
- `providers/` — Typed definitions for OpenAI, Groq, OpenRouter, DeepSeek, Mistral, Together AI, and Cerebras.
- `network/` — `LlmChatClient` (OkHttp SSE streaming + retries), `ElevenLabsClient`, `WebResearchClient`, and `OnlineTtsClient` (configurable cloud TTS with validated network checks).
- `domain/` — `CognitiveBrain` produces pure routing plans; `AssistantIntent` and `IntentParser` enforce strict client-side allowlists (never executing arbitrary AI model output).
- `domain/VisionContextEngine`, `domain/vision/SceneUnderstandingEngine` and CameraX/ML Kit — local face, object-detection/tracking and OCR observations feed cautious responses to `CognitiveBrain`; frame data is transient, camera activation is user initiated and frames are never uploaded. See `docs/REALTIME_VISION_ARCHITECTURE.md`.
- `voice/` — `VoiceRecognizerManager` (multilingual STT + RMS stream), `SpeechAndTtsEngine` (hybrid output), `TtsVoiceInspector` (installed voice measurement), pure `VoiceRouting` (routing decisions), `VoiceSessionCoordinator` (single microphone owner/session/interruption state machine), and `OfflineSpeechCapability` (honest measured offline TTS/STT status). See `docs/VOICE_SYSTEM_ARCHITECTURE.md`.
- `data/preferences/` — `AppSettingsStore` persists language, engine, voice, gestures, desired service state, and opt-in boot recovery.
- `automation/` — `PhoneAutomationManager` and `JarvisAccessibilityService`.
- `services/` — `FloatingOrbService` (`WindowManager` overlay), `VoiceWakeWordService` (foreground mic service driven by pure `WakeWordPolicy`), `JarvisNotificationListenerService`, `ServiceStatusBus` (shared explicit states), `JarvisServiceController` (single control path), `BatteryOptimizationHelper`, and opt-in `BootRecoveryReceiver`.
- `presentation/` — `MainActivity` and ViewModels (`ChatViewModel`, `SettingsViewModel`, `ProductivityViewModel`, `AutomationViewModel`).
- `ui/` — Material 3 theme, reusable HUD components, state-driven `HolographicBrain` and `JarvisReactorOrb`, `OrbStateBus` / `OrbStateReducer`, and Jetpack Compose screens including Service Diagnostics and Quick Actions.

## Shared State Boundaries
- **Voice:** `SpeechAndTtsEngine` publishes measured `VoiceStatusSnapshot` (including offline STT/TTS honesty fields) and the shared `VoiceSessionCoordinator` publishes `VoiceSessionSnapshot`; settings, diagnostics and voice/camera screens consume the same snapshots.
- **Vision:** `CurrentFrameStore` holds the transient latest `SceneFrame`; `SceneUnderstandingEngine` rejects stale frames/OCR and summarizes only on-device detections with unknown/uncertain distinctions.
- **Services:** `ServiceStatusBus` publishes `RUNNING`, `PAUSED`, `STOPPED`, or `PERMISSION_REQUIRED` plus runtime detail, last error, FGS/wake-lock flags, and update time.
- **Orb:** `OrbStateBus` publishes `IDLE`, `LISTENING`, `THINKING`, `REASONING`, `PROCESSING`, `RESPONDING`, `SPEAKING`, `WAKE_WORD`, `VISION`, `ANALYZING`, `ERROR`, `OFFLINE`, `STOPPED` and low-power mode; the in-app orb and floating overlay react to the same state. Wake-service updates use `applyWakePhase` and cannot overwrite active foreground chat/vision states.
- **Brain routing:** `CognitiveBrain` decides between a local allowlisted action, online research, an online specialist prompt, or a localized offline response. `NetworkAvailability` only reports validated internet; Android actions and network I/O stay outside the pure domain policy.

## Testability Rule
Decision logic that does not need Android APIs (`VoiceRouting`, `VoiceSessionCoordinator`, `OfflineSpeechCapability`, `WakeWordPolicy`, `SceneUnderstandingEngine`, `ObjectDetectionMapper`, `CurrentFrameStore`, `ServiceStateReducer`, orb state/waveform helpers) stays in pure Kotlin files under `src/main` and is covered by JVM unit tests. Android-facing wrappers remain thin.
