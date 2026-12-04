package com.gazectrl.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class EyeLandmark(val x: Float, val y: Float, val z: Float)

internal data class TrackedEye(
    val iris: EyeLandmark,
    val innerCorner: EyeLandmark,
    val outerCorner: EyeLandmark,
    val upperLid: EyeLandmark,
    val lowerLid: EyeLandmark,
    val blinkScore: Float,
)

internal data class TrackedFace(
    val leftEye: TrackedEye,
    val rightEye: TrackedEye,
    val transform: List<Float>,
)

internal data class EyeTrackingFrame(
    val timestampMs: Long,
    val imageWidth: Int,
    val imageHeight: Int,
    val face: TrackedFace?,
) {
    val trackingValid: Boolean get() = face != null
}

internal class EyeTrackingSession(
    context: Context,
    rotation: Int,
    private val onFrame: (EyeTrackingFrame) -> Unit,
    private val onError: () -> Unit,
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val analysis = ImageAnalysis.Builder()
        .setTargetRotation(rotation)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .build()

    @Volatile
    private var closed = false

    // CameraX is bound on the main thread. The detector belongs to the analyzer thread.
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraState: LiveData<CameraState>? = null
    private val cameraObserver = Observer<CameraState> { state ->
        state.error?.let { reportError(it.cause ?: IllegalStateException("CameraX error ${it.code}")) }
    }
    private var detector: FaceLandmarker? = null
    private var lastTimestampMs = -1L

    fun start(owner: LifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(appContext)
        analysis.setAnalyzer(worker, ::analyze)
        future.addListener({
            if (!closed) {
                try {
                    val provider = future.get()
                    cameraProvider = provider
                    val camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                    cameraState = camera.cameraInfo.cameraState.also { it.observe(owner, cameraObserver) }
                } catch (error: Exception) {
                    reportError(error)
                }
            }
        }, appContext.mainExecutor)
    }

    private fun analyze(image: ImageProxy) {
        try {
            image.use { frame ->
                if (closed) return
                val timestampMs = TimeUnit.NANOSECONDS.toMillis(frame.imageInfo.timestamp)
                if (timestampMs <= lastTimestampMs) return
                lastTimestampMs = timestampMs
                val bitmap = frame.toBitmap()
                try {
                    val rotation = frame.imageInfo.rotationDegrees
                    // Keep inference unmirrored so left and right describe the person.
                    val upright = if (rotation == 0) bitmap else Bitmap.createBitmap(
                        bitmap, 0, 0, bitmap.width, bitmap.height,
                        Matrix().apply { postRotate(rotation.toFloat()) }, true,
                    )
                    try {
                        val width = upright.width
                        val height = upright.height
                        val landmarker = detector ?: createDetector().also { detector = it }
                        val sample = BitmapImageBuilder(upright).build().use { input ->
                            val result = landmarker.detectForVideo(input, timestampMs)
                            EyeTrackingFrame(timestampMs, width, height, result.trackedFace())
                        }
                        mainHandler.post { if (!closed) onFrame(sample) }
                    } finally {
                        if (upright !== bitmap) upright.recycle()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (error: Exception) {
            reportError(error)
        } catch (error: LinkageError) {
            reportError(error)
        }
    }

    private fun createDetector(): FaceLandmarker {
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(1)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .build()
        return FaceLandmarker.createFromOptions(appContext, options)
    }

    private fun reportError(error: Throwable) {
        mainHandler.post {
            if (!closed) {
                Log.e("EyeTrackingSession", "Unable to track eyes", error)
                onError()
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        analysis.clearAnalyzer()
        cameraState?.removeObserver(cameraObserver)
        cameraProvider?.unbind(analysis)
        worker.execute { detector?.close() }
        worker.shutdown()
    }
}

private fun FaceLandmarkerResult.trackedFace(): TrackedFace? {
    val landmarks = faceLandmarks().firstOrNull() ?: return null
    val scores = faceBlendshapes().orElse(emptyList()).firstOrNull() ?: return null
    val transform = facialTransformationMatrixes().orElse(emptyList()).firstOrNull() ?: return null
    if (landmarks.size < 478 || transform.size != 16) return null

    val leftBlink = scores.firstOrNull { it.categoryName() == "eyeBlinkLeft" }?.score() ?: return null
    val rightBlink = scores.firstOrNull { it.categoryName() == "eyeBlinkRight" }?.score() ?: return null

    return TrackedFace(
        leftEye = TrackedEye(
            iris = landmarks[473].point(),
            innerCorner = landmarks[362].point(),
            outerCorner = landmarks[263].point(),
            upperLid = landmarks[386].point(),
            lowerLid = landmarks[374].point(),
            blinkScore = leftBlink,
        ),
        rightEye = TrackedEye(
            iris = landmarks[468].point(),
            innerCorner = landmarks[133].point(),
            outerCorner = landmarks[33].point(),
            upperLid = landmarks[159].point(),
            lowerLid = landmarks[145].point(),
            blinkScore = rightBlink,
        ),
        transform = transform.toList(),
    )
}

private fun NormalizedLandmark.point() = EyeLandmark(x(), y(), z())
