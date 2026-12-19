# Real-Time Vision Architecture (Phase 4)

This document describes the on-device real-time vision pipeline after Phase 4: camera analysis,
ML Kit face + object detection, optional OCR, scene understanding, UI overlays, voice questions, and
privacy boundaries.

## Pipeline overview

```
CameraX Preview + single ImageAnalysis (640×480, KEEP_ONLY_LATEST)
        │
        ▼
analyzeFrame() — 250 ms throttle, in-flight guard, no overlapping ML Kit tasks
        │
        ├─ ML Kit FaceDetection (fast mode, landmarks, classification, tracking)
        ├─ ML Kit ObjectDetection STREAM_MODE (multiple objects, classification, tracking IDs)
        ├─ optional ML Kit Latin TextRecognition (only when user requests OCR)
        ▼
ObjectDetectionMapper → SceneObject (normalized 0..1 boxes, optional label/confidence/trackingId)
        │
        ├─ CurrentFrameStore (latest SceneFrame with timestamp + sequence + OCR snapshot)
        ├─ VisionCameraScreen overlays (boxes, labels/confidence/IDs, classification counts)
        └─ SceneUnderstandingEngine & CognitiveBrain.answerVisionQuestion(...)
```

The analyzer guarantees the `ImageProxy` is closed exactly once on every path (throttle skip,
in-flight skip, null image, `InputImage` failure, ML Kit failure, synchronous exceptions). The
single-analyzer chain is sequential (`faces → objects → optional OCR → emit`) and `analysisInFlight`
prevents concurrent chains. ML Kit Face/Text recognizers and the object detector, plus the analysis
executor, are closed when the screen leaves composition.

## Model and library

- Added bundled `com.google.mlkit:object-detection:17.0.2` (declared in `gradle/libs.versions.toml` as
  `mlkit-objectdetection` to avoid the Kotlin `object` keyword in the generated accessor, and in
  `app/build.gradle.kts`).
- Configured in `STREAM_MODE`, `enableMultipleObjects()`, `enableClassification()`, which provides
  bounding boxes, multiple objects, best-label classification/confidence where the model returns it,
  and tracking IDs across stream frames where available.
- Object labels are normalized (`_` → space, trimmed); blank/`unknown` labels become
  `Unclassified object`. Confidence is clamped and NaN/infinite values are rejected. Invalid or
  non-positive rectangles are dropped. The mapper does not invent labels for unclassified objects.
- Existing ML Kit face detection (tracking, landmarks, classifications, head angles) and on-demand
  Latin-script OCR remain; OCR is triggered only by the explicit read-text action and attaches to the
  matching frame sequence/timestamp.

## Scene model and freshness

`domain/vision/SceneUnderstandingEngine.kt` (pure Kotlin, JVM-tested) defines:

- `RawDetectedObject` (raw detector fields) and `SceneObject` (normalized `[0..1]` box, optional
  label/confidence/trackingId, `isUnknown`, `displayLabel`).
- `SceneFrame`: timestamp, sequence, camera-active flag, objects, face count/cues, OCR text and OCR
  timestamp, frame size.
- `CurrentFrameStore`: thread-safe latest frame; OCR attaches only when the sequence matches.
- `SceneUnderstandingEngine`: routes questions (`TEXT_OCR`, `FACE_PRESENCE`, `OBJECT_SCENE`,
  `GENERAL_SCENE`; and `STALE_OBSERVATION` when rejected) in English, Bangla and Hindi.
  - **Freshness:** frames older than 2000 ms (or inactive/missing) are rejected as stale; OCR older than
    3000 ms is rejected for read requests.
  - **Confidence:** objects with confidence below 0.5 are reported as uncertain, distinct from
    unclassified/unknown objects; recognized labels with optional percentage and counts are summarized
    with a cap of 6 label phrases.
  - **Faces:** reports only visible cue counts and smile-closed-eye cues with explicit "not an emotion
    assessment"; never identifies a person or invents names/identity/emotions.
  - **Empty/unknown:** says no objects/faces are clearly recognized rather than guessing.

`CognitiveBrain.answerVisionQuestion` delegates to `SceneUnderstandingEngine` via a frame-aware
overload (`question, frame, nowMillis, languageCode`) with a legacy overload
(`question, observation, visibleText, languageCode`) that builds a synthetic fresh `SceneFrame` for
callers/tests that still pass the older observation type.

## Camera UI (`VisionCameraScreen`)

- Camera permission is requested only when the user taps **Start camera**; camera is off until then.
- Preview and analysis bind on the main thread via `ProcessCameraProvider` and unbind on stop/dispose.
- Overlays draw face boxes and object boxes in normalized coordinates scaled to the preview; object
  labels include display label, confidence percentage when available, and tracking ID when available.
  Boxes are mirrored for the front camera.
- Status text reports tracking counts or "no face or recognized object", and scene summary/cue lines
  are shown. Spoken face cues remain opt-in with adjustable interval and wording limited to visible cues.
- `CameraAccessPolicy` maps the live camera-permission check plus camera activity to
  stop/start/request-permission, so the screen never trusts a cached grant after revocation or
  one-time-permission expiry.
- Voice questions use `MicOwner.VISION` through the shared coordinator, interrupt current TTS first,
  and call `CognitiveBrain.answerVisionQuestion` with `CurrentFrameStore.snapshot()` and the current
  time; a stale/missing frame yields the honest stale-observation answer.
- Orb states follow real work via `OrbStateBus`: camera active/analyzing → `VISION`/`ANALYZING`
  (unless speaking or a voice question is active), voice listening → `LISTENING`, speaking →
  `SPEAKING`, errors → `ERROR`. Dispose/stop clears analyzer/store/OCR and sets camera inactive.
- A failed analysis frame clears the frame store, OCR snapshot, overlays and counts before publishing
  `ERROR`, so stale detections are never presented as current after a failure. The single in-flight
  guard is released and the `ImageProxy` is closed exactly once on every success/failure path.
- No frames are saved or uploaded; all detection/OCR is on-device.

## Privacy and honesty boundaries

- Frames are transient memory objects; never uploaded to an AI provider and never persisted.
- No face identity recognition, no emotion detection, no name inference from faces; smile/eye cues are
  described as visible cues only.
- Object labels come only from the on-device ML Kit model; unclassified objects remain unclassified.
- OCR uses the bundled Latin-script recognizer; Bangla-script OCR is not included.
- Hand gesture recognition and a MediaPipe hand model are **not implemented**; no gesture claim is made.
- Real VAD is **not implemented**; RMS levels are display-only.

## Verification and limitations

- JVM tests cover mapping/normalization/clamping/unknown handling/NaN rejection, summaries and splits
  (confident/uncertain/unclassified), empty frames, stale frames and stale OCR, face/identity/emotion
  wording, OCR/face/Bangla/Hindi routes, and frame store sequence attachment.
- Compilation, JVM tests, lint and Debug APK build are verified by CI.
- Physical device validation (camera preview orientation/tracking, object-detection accuracy and FPS,
  ML Kit model behavior on front/back cameras, thermal/battery impact) was **not performed** in this
  environment because no device/emulator/SDK is available locally. Device QA steps are listed in
  `docs/PHASE_4_IMPLEMENTATION_REPORT.md`.
