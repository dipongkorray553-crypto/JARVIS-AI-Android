# Camera Vision Companion

## Current flow

1. The user opens **Vision Camera** from the dashboard and taps **Start camera**. Android's camera permission is requested only at that point.
2. CameraX binds preview and analysis to the screen lifecycle. A single `ImageAnalysis` analyzer uses `STRATEGY_KEEP_ONLY_LATEST`, 640×480 target resolution, a 250 ms minimum interval, an in-flight guard so ML Kit work never overlaps, and closes each `ImageProxy` exactly once on every path.
3. ML Kit Face Detection and ML Kit Object Detection (`object-detection:17.0.2`, bundled, stream mode, multiple objects, classification, tracking IDs) run sequentially on-device. Face rectangles and object boxes with normalized coordinates are transient and drawn over the preview; object overlays show label, confidence and tracking ID where available. No face image or identity is stored.
4. Unlabeled or `unknown` objects are shown as "Unclassified object"; low-confidence labels (< 0.5) are treated as uncertain in spoken/typed summaries instead of being asserted. `SceneUnderstandingEngine` answers "What can you see?", "Read this." and "Is anyone visible?" in English, Bangla and Hindi from the latest `SceneFrame`, rejecting stale frames (> 2 s) and stale OCR (> 3 s).
5. The Holographic Brain follows actual camera work with `VISION`/`ANALYZING`, voice listening with `LISTENING`, and speech with `SPEAKING` states. Camera frames are never sent to an AI provider.
6. **Read visible text** runs on-device Latin-script OCR for one requested frame and attaches it to the matching frame sequence. QR scanning remains in the existing gallery scanner.
7. Voice questions use the existing Android speech recognizer with `MicOwner.VISION` after the user grants microphone permission, interrupt active TTS first, and send the current `CurrentFrameStore` snapshot to `CognitiveBrain.answerVisionQuestion`. Bengali/English/Hindi TTS follows app language settings.
8. Spoken face and scene cues are off by default and can be enabled with an adjustable 10–60 second interval. Smile and closed-eye signals are described as visible cues, never as a claim about a person's feelings.

## Controls and lifecycle

- **Stop camera** unbinds preview and analysis; changing routes also unbinds them through `DisposableEffect` and CameraX lifecycle binding.
- **Switch camera** rebinds the selected front/back lens.
- **Ask by voice** requests microphone permission separately. The status row reports whether the microphone is active.
- The image-analysis executor and ML Kit clients are closed when the screen leaves composition.

## Known limits

- Object labels come only from the on-device ML Kit object-detection model; labels can be generic, model-dependent or absent. Unclassified objects are labeled honestly and never guessed.
- OCR currently uses ML Kit's Latin recognizer; Bengali-script OCR is not included.
- Eyebrow raising, frowning and hand gestures are not inferred or implemented. The available face model supplies landmarks, head angles, smile probability, and eye-open probabilities only.
- Speech recognition behavior depends on the Android recognition service installed on the device and may use that provider's network service; offline speech recognition is not guaranteed. Camera images remain local.
- Physical device performance (object-detection accuracy/FPS, overlay alignment across front/back cameras, thermal/battery behavior) still requires a real-device QA pass; see `docs/PHASE_4_IMPLEMENTATION_REPORT.md`.

Full architecture: `docs/REALTIME_VISION_ARCHITECTURE.md`.
