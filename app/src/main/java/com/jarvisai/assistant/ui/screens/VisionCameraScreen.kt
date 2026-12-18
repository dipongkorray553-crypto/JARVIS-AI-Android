@file:OptIn(androidx.camera.core.ExperimentalGetImage::class)

package com.jarvisai.assistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Paint
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.VisionObservation
import com.jarvisai.assistant.domain.vision.CameraAccessPolicy
import com.jarvisai.assistant.domain.vision.CameraButtonAction
import com.jarvisai.assistant.domain.vision.CurrentFrameStore
import com.jarvisai.assistant.domain.vision.ObjectDetectionMapper
import com.jarvisai.assistant.domain.vision.RawDetectedObject
import com.jarvisai.assistant.domain.vision.SceneFrame
import com.jarvisai.assistant.domain.vision.SceneObject
import com.jarvisai.assistant.domain.vision.SceneUnderstandingEngine
import com.jarvisai.assistant.ui.components.JarvisHudBackground
import com.jarvisai.assistant.ui.components.JarvisTopBar
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.koin.core.context.GlobalContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private data class FaceOverlay(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val trackingId: Int?
)

private data class OcrSnapshot(val text: String, val observedAtMillis: Long)

@Composable
fun VisionCameraScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val koin = remember { GlobalContext.get() }
    val voiceOutput: VoiceOutputEngine = remember(koin) { koin.get<VoiceOutputEngine>() }
    val voiceRecognizer: VoiceRecognizerManager = remember(koin) { koin.get<VoiceRecognizerManager>() }
    val cognitiveBrain: CognitiveBrain = remember(koin) { koin.get<CognitiveBrain>() }
    val settingsStore: AppSettingsStore = remember(koin) { koin.get<AppSettingsStore>() }
    val assistantSettings by settingsStore.settingsFlow.collectAsState(initial = com.jarvisai.assistant.data.preferences.JarvisSettings())
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var active by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(false) }
    var micListening by remember { mutableStateOf(false) }
    var cueIntervalSeconds by remember { mutableFloatStateOf(20f) }
    var status by remember { mutableStateOf("Camera is off. Start it when you are ready.") }
    var ocrText by remember { mutableStateOf("") }
    var faceCount by remember { mutableIntStateOf(0) }
    var objectCount by remember { mutableIntStateOf(0) }
    var latestCues by remember { mutableStateOf("") }
    var sceneSummary by remember { mutableStateOf("") }
    var faceOverlays by remember { mutableStateOf(emptyList<FaceOverlay>()) }
    var objectOverlays by remember { mutableStateOf(emptyList<SceneObject>()) }
    var frameWidth by remember { mutableIntStateOf(640) }
    var frameHeight by remember { mutableIntStateOf(480) }
    val lastSpokenAt = remember { AtomicLong(0L) }
    val phraseCounter = remember { AtomicInteger(0) }
    val spokenCuesEnabled = remember { AtomicBoolean(false) }
    val voiceQuestionActive = remember { AtomicBoolean(false) }
    val activeLanguage = remember { AtomicReference(assistantSettings.language.code) }
    val frameStore = remember { CurrentFrameStore() }
    val latestOcr = remember { AtomicReference<OcrSnapshot?>(null) }
    val lastAnalyzedAt = remember { AtomicLong(0L) }
    val analysisInFlight = remember { AtomicBoolean(false) }
    val frameSequence = remember { AtomicLong(0L) }
    val cueIntervalMillis = remember { AtomicLong(20_000L) }
    SideEffect { spokenCuesEnabled.set(voiceEnabled); voiceQuestionActive.set(micListening) }
    SideEffect { activeLanguage.set(assistantSettings.language.code) }
    SideEffect { cueIntervalMillis.set(cueIntervalSeconds.toLong() * 1_000L) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        if (allowed) { active = true; status = "Camera active · on-device analysis" }
        else status = "Camera permission was not granted."
    }
    val microphoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) beginVisionQuestion(
            voiceRecognizer, assistantSettings.language, cognitiveBrain, voiceOutput, frameStore,
            { micListening = it; voiceQuestionActive.set(it) }, { status = it }
        ) else status = "Microphone permission was not granted."
    }
    val faceDetector = remember {
        FaceDetection.getClient(FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .setMinFaceSize(0.12f)
            .build())
    }
    val objectDetector = remember {
        ObjectDetection.getClient(ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build())
    }
    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember(context) { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.PERFORMANCE } }
    val requestedOcr = remember { AtomicBoolean(false) }

    DisposableEffect(active, granted, frontCamera, lifecycleOwner, previewView) {
        var provider: ProcessCameraProvider? = null
        var boundPreview: Preview? = null
        var boundAnalysis: ImageAnalysis? = null
        var disposed = false
        if (active && granted) {
            frameStore.clear()
            latestOcr.set(null)
            OrbStateBus.setCameraStatus(active = true)
            status = "Camera active · on-device face and object tracking"
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (disposed) return@addListener
                runCatching {
                    provider = future.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setTargetResolution(Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy -> analyzeFrame(
                        proxy = proxy,
                        faceDetector = faceDetector,
                        objectDetector = objectDetector,
                        textRecognizer = textRecognizer,
                        requestedOcr = requestedOcr,
                        lastAnalyzedAt = lastAnalyzedAt,
                        analysisInFlight = analysisInFlight,
                        frameSequence = frameSequence,
                        frameStore = frameStore,
                        latestOcr = latestOcr,
                        voiceQuestionActive = voiceQuestionActive,
                        onScene = { scene, faces, objects, cues ->
                            faceCount = scene.faceCount
                            objectCount = scene.objects.size
                            faceOverlays = faces
                            objectOverlays = objects
                            frameWidth = scene.frameWidth.coerceAtLeast(1)
                            frameHeight = scene.frameHeight.coerceAtLeast(1)
                            latestCues = cues
                            sceneSummary = SceneUnderstandingEngine.summarize(
                                frame = scene,
                                nowMillis = System.currentTimeMillis(),
                                languageCode = activeLanguage.get()
                            ).spokenText
                            if (!voiceQuestionActive.get() && !voiceOutput.isSpeaking.value) {
                                status = when {
                                    scene.objects.isNotEmpty() && scene.faceCount > 0 ->
                                        "Tracking ${scene.objects.size} object${if (scene.objects.size == 1) "" else "s"} and ${scene.faceCount} face${if (scene.faceCount == 1) "" else "s"} · on device"
                                    scene.objects.isNotEmpty() ->
                                        "Tracking ${scene.objects.size} object${if (scene.objects.size == 1) "" else "s"} · on device"
                                    scene.faceCount > 0 ->
                                        "Tracking ${scene.faceCount} face${if (scene.faceCount == 1) "" else "s"} · on device"
                                    else -> "Scanning locally · no face or recognized object"
                                }
                                OrbStateBus.setCameraStatus(active = true)
                            }
                            val now = System.currentTimeMillis()
                            if (spokenCuesEnabled.get() && scene.faceCount > 0 && now - lastSpokenAt.get() > cueIntervalMillis.get()) {
                                val text = cognitiveBrain.respondToVision(
                                    VisionObservation(scene.faceCount, scene.smilingCue, scene.eyesClosedCue),
                                    activeLanguage.get(),
                                    phraseCounter.getAndIncrement()
                                )
                                if (text != null && !voiceQuestionActive.get()) {
                                    voiceOutput.speak(text)
                                    lastSpokenAt.set(now)
                                    if (voiceOutput.isSpeaking.value) OrbStateBus.setState(OrbVisualState.SPEAKING)
                                }
                            }
                        },
                        onOcr = { text ->
                            ocrText = text.ifBlank { "কোনো লেখা শনাক্ত হয়নি।" }
                            requestedOcr.set(false)
                            if (text.isNotBlank() && spokenCuesEnabled.get() && !voiceQuestionActive.get()) {
                                voiceOutput.speak("লেখাটি হলো: ${text.take(400)}")
                            }
                        },
                        onError = { error ->
                            // An errored frame must not leave old detections looking current.
                            frameStore.clear()
                            latestOcr.set(null)
                            faceOverlays = emptyList()
                            objectOverlays = emptyList()
                            faceCount = 0
                            objectCount = 0
                            sceneSummary = ""
                            status = "Vision analysis error: ${error.localizedMessage ?: "unknown"}"
                            OrbStateBus.setState(OrbVisualState.ERROR)
                        }
                    ) }
                    provider?.unbindAll()
                    provider?.bindToLifecycle(lifecycleOwner, if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    boundPreview = preview
                    boundAnalysis = analysis
                }.onFailure {
                    status = "Camera could not start: ${it.localizedMessage ?: "unavailable"}"
                    active = false
                    OrbStateBus.setState(OrbVisualState.ERROR)
                }
            }, ContextCompat.getMainExecutor(context))
        } else {
            OrbStateBus.setCameraStatus(active = false)
            faceOverlays = emptyList()
            objectOverlays = emptyList()
        }
        onDispose {
            disposed = true
            boundAnalysis?.clearAnalyzer()
            boundPreview?.let { provider?.unbind(it) }
            boundAnalysis?.let { provider?.unbind(it) }
            frameStore.clear()
            latestOcr.set(null)
            analysisInFlight.set(false)
            if (active) OrbStateBus.setCameraStatus(active = false)
        }
    }
    DisposableEffect(faceDetector, objectDetector, textRecognizer, executor) {
        onDispose {
            faceDetector.close()
            objectDetector.close()
            textRecognizer.close()
            executor.shutdown()
        }
    }
    DisposableEffect(voiceRecognizer, voiceOutput) {
        onDispose {
            voiceRecognizer.stopListening(MicOwner.VISION)
            voiceOutput.interruptByUser()
        }
    }

    JarvisHudBackground {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            JarvisTopBar("JARVIS VISION", "Private · on-device camera intelligence", onBack)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).background(if (active && granted) Color(0xFF50E3A4) else JarvisColors.WarningAmber, RoundedCornerShape(50)))
                Text(if (active && granted) "CAMERA ACTIVE · LOCAL PROCESSING" else "CAMERA OFF", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text("${faceCount} face${if (faceCount == 1) "" else "s"} · ${objectCount} object${if (objectCount == 1) "" else "s"}", color = JarvisColors.NeonCyan)
            }
            Box(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF06111D), RoundedCornerShape(22.dp))) {
                if (active && granted) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    Canvas(Modifier.fillMaxSize()) {
                        val imageW = frameWidth.toFloat()
                        val imageH = frameHeight.toFloat()
                        val scale = maxOf(size.width / imageW, size.height / imageH)
                        val cropX = (size.width - imageW * scale) / 2f
                        val cropY = (size.height - imageH * scale) / 2f
                        val labelPaint = Paint().apply {
                            color = android.graphics.Color.WHITE
                            textSize = 11.dp.toPx()
                            isAntiAlias = true
                        }
                        fun mirrorLeft(left: Float, right: Float): Pair<Float, Float> =
                            if (frontCamera) (1f - right) to (1f - left) else left to right

                        faceOverlays.forEachIndexed { index, box ->
                            val (leftNorm, rightNorm) = mirrorLeft(box.left, box.right)
                            val l = leftNorm * imageW * scale + cropX
                            val r = rightNorm * imageW * scale + cropX
                            val t = box.top * imageH * scale + cropY
                            val b = box.bottom * imageH * scale + cropY
                            val color = if ((box.trackingId ?: index) % 2 == 0) Color(0xFF47E7FF) else Color(0xFFFFA454)
                            drawRoundRect(color.copy(alpha = 0.16f), Offset(l, t), ComposeSize(r - l, b - t))
                            drawRoundRect(color, Offset(l, t), ComposeSize(r - l, b - t), cornerRadius = CornerRadius(18f), style = Stroke(2.dp.toPx()))
                            drawCircle(color, 4.dp.toPx(), Offset(l, t))
                        }
                        objectOverlays.forEachIndexed { index, box ->
                            val (leftNorm, rightNorm) = mirrorLeft(box.left, box.right)
                            val l = leftNorm * imageW * scale + cropX
                            val r = rightNorm * imageW * scale + cropX
                            val t = box.top * imageH * scale + cropY
                            val b = box.bottom * imageH * scale + cropY
                            val color = when {
                                box.isUnknown -> Color(0xFFFFB15C)
                                index % 2 == 0 -> Color(0xFF50E3A4)
                                else -> Color(0xFFB18CFF)
                            }
                            drawRoundRect(color.copy(alpha = 0.12f), Offset(l, t), ComposeSize(r - l, b - t))
                            drawRoundRect(color, Offset(l, t), ComposeSize(r - l, b - t), cornerRadius = CornerRadius(14f), style = Stroke(2.dp.toPx()))
                            val confidence = box.confidence?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                            val tracking = box.trackingId?.let { " #$it" }.orEmpty()
                            val label = "${box.displayLabel}$confidence$tracking"
                            val textWidth = labelPaint.measureText(label)
                            val labelY = (t - 6.dp.toPx()).coerceAtLeast(14.dp.toPx())
                            drawRect(Color(0xCC030A18), Offset(l, labelY - 11.dp.toPx()), ComposeSize(textWidth + 8.dp.toPx(), 15.dp.toPx()))
                            drawContext.canvas.nativeCanvas.drawText(label, l + 4.dp.toPx(), labelY, labelPaint)
                        }
                    }
                    Text("LIVE · PRIVATE", Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0xAA07111E), RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 6.dp), color = Color(0xFF50E3A4), style = MaterialTheme.typography.labelSmall)
                    if (faceOverlays.isEmpty() && objectOverlays.isEmpty()) Text("Looking for faces and objects…", Modifier.align(Alignment.Center), color = Color.White)
                } else {
                    Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Camera is stopped", color = JarvisColors.NeonCyan, fontWeight = FontWeight.Bold)
                        Text("No image is captured, stored, or uploaded until you start the camera.", color = JarvisColors.TextPrimary)
                    }
                }
            }
            Text(status, color = JarvisColors.NeonCyan, style = MaterialTheme.typography.bodySmall)
            if (sceneSummary.isNotBlank() && active) Text("Scene · $sceneSummary", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            if (latestCues.isNotBlank() && active) Text("Visible cues: $latestCues · not an emotion assessment", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodySmall)
            if (voiceEnabled && active) {
                Text("Spoken cue interval: ${cueIntervalSeconds.toInt()} seconds", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                Slider(value = cueIntervalSeconds, onValueChange = { cueIntervalSeconds = it }, valueRange = 10f..60f, steps = 9)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(modifier = Modifier.weight(1f), onClick = {
                    // Always use the live permission state; the cached flag can be stale after a
                    // revocation or a one-time grant expiry.
                    val cameraPermissionGranted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    when (CameraAccessPolicy.nextAction(active, cameraPermissionGranted)) {
                        CameraButtonAction.STOP -> {
                            active = false
                            granted = cameraPermissionGranted
                            status = "Camera stopped by you."
                            requestedOcr.set(false)
                            frameStore.clear()
                            latestOcr.set(null)
                            faceOverlays = emptyList()
                            objectOverlays = emptyList()
                            sceneSummary = ""
                            ocrText = ""
                            voiceRecognizer.stopListening(MicOwner.VISION)
                            micListening = false
                            voiceOutput.interruptByUser()
                        }
                        CameraButtonAction.START -> {
                            granted = true
                            active = true
                        }
                        CameraButtonAction.REQUEST_PERMISSION -> {
                            granted = false
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                }) { Icon(if (active) Icons.Default.Pause else Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(if (active) "Stop camera" else "Start camera") }
                IconButton(enabled = active, onClick = { frontCamera = !frontCamera }) { Icon(Icons.Default.Cameraswitch, "Switch camera", tint = JarvisColors.NeonCyan) }
                IconButton(enabled = active, onClick = { requestedOcr.set(true); status = "Reading text from the next camera frame…" }) { Icon(Icons.Default.TextFields, "Read visible text", tint = JarvisColors.NeonCyan) }
                IconButton(enabled = active, onClick = { voiceEnabled = !voiceEnabled }) { Icon(Icons.Default.VolumeUp, if (voiceEnabled) "Disable spoken cues" else "Enable spoken cues", tint = if (voiceEnabled) Color(0xFF50E3A4) else JarvisColors.TextSecondary) }
                IconButton(enabled = active, onClick = {
                    if (micListening) {
                        voiceRecognizer.stopListening(MicOwner.VISION)
                        micListening = false
                        status = "Microphone off."
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        beginVisionQuestion(voiceRecognizer, assistantSettings.language, cognitiveBrain, voiceOutput, frameStore,
                            { micListening = it; voiceQuestionActive.set(it) }, { status = it })
                    } else microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Icon(Icons.Default.Mic, if (micListening) "Stop voice question" else "Ask by voice", tint = if (micListening) Color(0xFFFFA454) else JarvisColors.NeonCyan) }
            }
            if (ocrText.isNotBlank()) Text("OCR · on device: $ocrText", color = JarvisColors.TextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            Text("MIC ${if (micListening) "ON" else "OFF"} · Frames stay on device. No identity or emotion recognition. Object labels come from the on-device ML Kit model.", color = JarvisColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
            Text(
                "AI provider image understanding is not available: the current provider layer sends text only, so JARVIS never claims to have 'seen' a picture. Faces, objects and text are analysed on device.",
                color = JarvisColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

private fun beginVisionQuestion(
    recognizer: VoiceRecognizerManager,
    language: com.jarvisai.assistant.data.preferences.AssistantLanguage,
    brain: CognitiveBrain,
    voiceOutput: VoiceOutputEngine,
    frameStore: CurrentFrameStore,
    onListening: (Boolean) -> Unit,
    onStatus: (String) -> Unit
) {
    onStatus("Listening for a camera question…")
    OrbStateBus.setState(OrbVisualState.LISTENING)
    // A user-initiated question interrupts current speech before the microphone opens.
    voiceOutput.interruptByUser()
    recognizer.startListening(language, onFinalResult = { question ->
        onListening(false)
        OrbStateBus.setCameraStatus(active = true, analyzing = true)
        val answer = brain.answerVisionQuestion(
            question = question,
            frame = frameStore.snapshot(),
            nowMillis = System.currentTimeMillis(),
            languageCode = language.code
        )
        onStatus(answer)
        voiceOutput.speak(answer)
        recognizer.markProcessingComplete()
        OrbStateBus.setState(if (voiceOutput.isSpeaking.value) OrbVisualState.SPEAKING else OrbVisualState.RESPONDING)
    }, onError = { error ->
        onListening(false)
        onStatus(error)
        recognizer.markProcessingComplete()
        OrbStateBus.setState(OrbVisualState.ERROR)
    }, owner = MicOwner.VISION)
    onListening(recognizer.session.value.phase == VoiceSessionPhase.LISTENING)
}

@OptIn(ExperimentalGetImage::class)
private fun analyzeFrame(
    proxy: ImageProxy,
    faceDetector: FaceDetector,
    objectDetector: ObjectDetector,
    textRecognizer: com.google.mlkit.vision.text.TextRecognizer,
    requestedOcr: AtomicBoolean,
    lastAnalyzedAt: AtomicLong,
    analysisInFlight: AtomicBoolean,
    frameSequence: AtomicLong,
    frameStore: CurrentFrameStore,
    latestOcr: AtomicReference<OcrSnapshot?>,
    voiceQuestionActive: AtomicBoolean,
    onScene: (SceneFrame, List<FaceOverlay>, List<SceneObject>, String) -> Unit,
    onOcr: (String) -> Unit,
    onError: (Exception) -> Unit
) {
    val now = System.currentTimeMillis()
    if (!requestedOcr.get() && now - lastAnalyzedAt.get() < 250) {
        proxy.close()
        return
    }
    if (!analysisInFlight.compareAndSet(false, true)) {
        // A previous frame is still being processed; never overlap ML Kit tasks.
        proxy.close()
        return
    }
    lastAnalyzedAt.set(now)
    val mediaImage = proxy.image
    if (mediaImage == null) {
        analysisInFlight.set(false)
        proxy.close()
        return
    }
    val rotation = proxy.imageInfo.rotationDegrees
    val width = if (rotation % 180 == 0) proxy.width else proxy.height
    val height = if (rotation % 180 == 0) proxy.height else proxy.width
    val input = try {
        InputImage.fromMediaImage(mediaImage, rotation)
    } catch (err: Exception) {
        analysisInFlight.set(false)
        proxy.close()
        onError(err)
        return
    }
    val doOcr = requestedOcr.getAndSet(false)
    val sequence = frameSequence.incrementAndGet()
    if (!voiceQuestionActive.get() && OrbStateBus.state.value != OrbVisualState.SPEAKING) {
        OrbStateBus.setCameraStatus(active = true, analyzing = true)
    }

    var faces: List<Face> = emptyList()
    var detectedObjects: List<DetectedObject> = emptyList()
    var reportedError: Exception? = null
    val finished = AtomicBoolean(false)

    fun finish() {
        if (finished.compareAndSet(false, true)) {
            runCatching { proxy.close() }
            analysisInFlight.set(false)
        }
    }

    fun emitScene() {
        try {
            val faceOverlays = faces.map { face ->
                val b = face.boundingBox
                FaceOverlay(
                    (b.left / width.toFloat()).coerceIn(0f, 1f),
                    (b.top / height.toFloat()).coerceIn(0f, 1f),
                    (b.right / width.toFloat()).coerceIn(0f, 1f),
                    (b.bottom / height.toFloat()).coerceIn(0f, 1f),
                    face.trackingId
                )
            }
            val objects = ObjectDetectionMapper.mapAll(
                detectedObjects.map { obj ->
                    val label = obj.labels.maxByOrNull { it.confidence ?: 0f }
                    val box = obj.boundingBox
                    RawDetectedObject(
                        label = label?.text,
                        confidence = label?.confidence,
                        trackingId = obj.trackingId,
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom
                    )
                },
                imageWidth = width,
                imageHeight = height
            )
            val smiling = faces.any { (it.smilingProbability ?: 0f) >= 0.72f }
            val eyesClosed = faces.any { face ->
                val left = face.leftEyeOpenProbability
                val right = face.rightEyeOpenProbability
                left != null && right != null && left < 0.25f && right < 0.25f
            }
            val cues = buildList {
                if (smiling) add("smile cue")
                if (eyesClosed) add("eyes closed")
                faces.firstOrNull()?.let { add("head angle yaw ${it.headEulerAngleY.toInt()}°, pitch ${it.headEulerAngleX.toInt()}°") }
                if (faces.any { it.allLandmarks.isNotEmpty() }) add("landmarks")
                if (objects.any { it.isUnknown }) add("${objects.count { it.isUnknown }} unclassified")
            }.joinToString(" · ")
            val observedAt = System.currentTimeMillis()
            val ocrSnapshot = latestOcr.get()?.takeIf {
                it.text.isNotBlank() && observedAt - it.observedAtMillis in 0..SceneUnderstandingEngine.DEFAULT_OCR_MAX_AGE_MS
            }
            val scene = SceneFrame(
                observedAtMillis = observedAt,
                sequence = sequence,
                cameraActive = true,
                objects = objects,
                faceCount = faces.size,
                smilingCue = smiling,
                eyesClosedCue = eyesClosed,
                ocrText = ocrSnapshot?.text.orEmpty(),
                ocrObservedAtMillis = ocrSnapshot?.observedAtMillis ?: 0L,
                frameWidth = width,
                frameHeight = height
            )
            frameStore.update(scene)
            onScene(scene, faceOverlays, objects, cues)
            reportedError?.let { onError(it) }
        } catch (err: Exception) {
            onError(err)
        } finally {
            finish()
        }
    }

    fun maybeAnalyzeOcr() {
        if (!doOcr) {
            emitScene()
            return
        }
        try {
            textRecognizer.process(input)
                .addOnSuccessListener { text ->
                    val observedAt = System.currentTimeMillis()
                    latestOcr.set(OcrSnapshot(text.text, observedAt))
                    onOcr(text.text)
                }
                .addOnFailureListener { err -> if (reportedError == null) reportedError = err }
                .addOnCompleteListener { emitScene() }
        } catch (err: Exception) {
            if (reportedError == null) reportedError = err
            emitScene()
        }
    }

    fun detectObjects() {
        try {
            objectDetector.process(input)
                .addOnSuccessListener { detectedObjects = it }
                .addOnFailureListener { err -> if (reportedError == null) reportedError = err }
                .addOnCompleteListener { maybeAnalyzeOcr() }
        } catch (err: Exception) {
            if (reportedError == null) reportedError = err
            maybeAnalyzeOcr()
        }
    }

    // Sequential chain: faces -> objects/tracking -> optional OCR -> close proxy exactly once.
    try {
        faceDetector.process(input)
            .addOnSuccessListener { faces = it }
            .addOnFailureListener { err -> if (reportedError == null) reportedError = err }
            .addOnCompleteListener { detectObjects() }
    } catch (err: Exception) {
        if (reportedError == null) reportedError = err
        detectObjects()
    }
}
