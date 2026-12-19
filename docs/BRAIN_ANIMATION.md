# Dashboard Brain Animation

## Integration

- The dashboard now uses the pure-Canvas `JarvisAiCore` (in `AiCoreStage`) instead of the small reactor orb: rotating segmented rings, orbit particles, radial waveform bars fed by real microphone RMS, and a breathing geometric center. The existing `JarvisReactorOrb` remains available to the floating overlay and other screens, and `HolographicBrain` is retained for compatibility.
- `app/src/main/res/raw/brain_hologram.gif` is a cropped derivative of the user-provided GIF. The original attachment is unchanged. Cropping removes its baked-in 0% and activity labels so the app does not present stale progress as live status.
- Android's built-in `Movie` decoder renders the GIF. Compose draws a sparse neural connection layer and orbit particles above it; no additional image-animation dependency or GPU 3D framework is added.
- `OrbStateReducer` maps actual microphone, model request/stream, reasoning, TTS, vision, wake-word, offline-routing, error and command-chain state to the visual state. Wake updates use `OrbStateBus.applyWakePhase`, which only replaces idle/wake/error visuals so foreground chat and vision states win. The dashboard also applies `WakeWordPolicy` to foreground wake-service status and validates network connectivity.

## State mapping

| State | Source | Presentation |
|---|---|---|
| Idle | No active voice, generation, error or local task | Slow blue breathing and low intensity neural glow |
| Listening | Android speech recognizer or follow-up listening status | Cyan pulses scale with the recognizer RMS level |
| Wake-word | Wake service actively listening for the wake word (`WakeWordPolicy`) | Calm low-amplitude wake indicator without claiming command capture |
| Thinking | Cloud/brain request active before first token | Blue connections brighten gradually |
| Reasoning | Local/agent reasoning stage before streaming output | Subtle violet internal pulse |
| Processing | Tokens are arriving, research is running, or a command chain reports its current step | Faster GIF sampling and stronger neural/particle pulses |
| Responding | Voice output preparing a reply | Synchronized cyan energy movement |
| Speaking | TTS playback active (`VoiceOutputEngine.isSpeaking`) | Active speech waveform/energy |
| Vision | Camera active in `VisionCameraScreen` | Green/cyan scan-like energy |
| Analyzing | On-device frame analysis active | Scanning pulse between vision states |
| Offline | No validated internet or Cognitive Brain returns its offline route | Frozen, dim blue brain and live Offline badge |
| Error | Chat, voice or vision error state | Subtle orange ring and attention badge |

The dashboard shows the actual request/service status string. The animation does not invent percentages, task counts or completion claims.

## Rendering and verification

GIF frame updates are limited to about 8 fps in normal idle/voice states and 15 fps while processing. Low-power mode freezes the GIF and updates the light layer at about 5 fps. Offline/stopped states stop the animation ticker. Compose effects are scoped to the dashboard composition, so they stop when the screen leaves composition. The image is width-capped and preserves its source aspect ratio on narrow and wide screens.

`OrbStateTest` covers reducer transitions for listening, wake-word, thinking, reasoning, processing, responding/speaking, vision/analyzing, offline, error and wake-phase preservation, plus waveform clamping. `WakeWordPolicyTest` covers phase/orb/power policy. CI validates JVM tests, lint and APK packaging. This repository environment has no attached Android device/emulator for a thermal, frame-time or battery profile; runtime performance still needs measurement on target phones.
