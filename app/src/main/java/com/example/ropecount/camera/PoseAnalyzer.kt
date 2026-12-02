package com.example.ropecount.camera

import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetector
import com.google.mlkit.vision.pose.PoseDetectorOptionsBase
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.pose.PoseLandmark
import com.example.ropecount.domain.Point
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.acos
import kotlin.math.hypot

data class Landmark(
    val type: Int,
    val x: Float,          // 归一化 [0,1]
    val y: Float,          // 归一化 [0,1]
    val likelihood: Float
)

data class PoseFrame(
    val landmarks: Map<Int, Landmark>,
    val imageWidth: Int,   // 旋转后的图像宽度
    val imageHeight: Int,  // 旋转后的图像高度
    val mirrored: Boolean = true
) {
    /** 返回髋部中心归一化 y 与是否有效。 */
    fun hipCenterY(): Pair<Float, Boolean> {
        val candidates = listOfNotNull(
            landmarks[PoseLandmark.LEFT_HIP],
            landmarks[PoseLandmark.RIGHT_HIP]
        ).filter { it.likelihood >= MIN_LIKELIHOOD }
        if (candidates.isEmpty()) return 0f to false
        // 关键点在分析器中已按旋转后的图像尺寸归一化，这里只需取均值
        val y = candidates.sumOf { it.y.toDouble() }.toFloat() / candidates.size
        return y to true
    }

    private fun aspect(): Float = imageWidth.toFloat() / imageHeight.coerceAtLeast(1)

    private fun vector(from: Landmark, to: Landmark): Pair<Float, Float> =
        (to.x - from.x) * aspect() to (to.y - from.y)

    /** 膝角（度）：hip-knee-ankle，用于判断落地屈膝深度。 */
    fun kneeAngle(kneeType: Int): Float? {
        val hipType = if (kneeType == PoseLandmark.LEFT_KNEE) PoseLandmark.LEFT_HIP else PoseLandmark.RIGHT_HIP
        val ankleType = if (kneeType == PoseLandmark.LEFT_KNEE) PoseLandmark.LEFT_ANKLE else PoseLandmark.RIGHT_ANKLE
        val knee = landmarks[kneeType] ?: return null
        val hip = landmarks[hipType] ?: return null
        val ankle = landmarks[ankleType] ?: return null
        if (minOf(knee.likelihood, hip.likelihood, ankle.likelihood) < MIN_LIKELIHOOD) return null

        val (ax, ay) = vector(knee, hip)
        val (bx, by) = vector(knee, ankle)
        val denominator = hypot(ax, ay) * hypot(bx, by)
        if (denominator < 1e-6f) return null
        val cosine = (ax * bx + ay * by) / denominator
        return (acos(cosine.coerceIn(-1f, 1f)) * 180f / Math.PI.toFloat())
    }

    fun minKneeAngle(): Float? = listOfNotNull(
        kneeAngle(PoseLandmark.LEFT_KNEE),
        kneeAngle(PoseLandmark.RIGHT_KNEE)
    ).minOrNull()

    /** 身高代理：鼻点到双脚中点的归一化距离，用于把跳起幅度换算成比例。 */
    fun bodyHeight(): Float? {
        val nose = landmarks[PoseLandmark.NOSE] ?: return null
        val ankles = listOfNotNull(
            landmarks[PoseLandmark.LEFT_ANKLE],
            landmarks[PoseLandmark.RIGHT_ANKLE]
        ).filter { it.likelihood >= MIN_LIKELIHOOD }
        if (nose.likelihood < MIN_LIKELIHOOD || ankles.isEmpty()) return null
        val ankleY = ankles.sumOf { it.y.toDouble() }.toFloat() / ankles.size
        val height = ankleY - nose.y
        return if (height > 0.2f) height else null
    }

    /** 手腕与肘部归一化坐标，供绳圈检测使用。 */
    fun wristAndElbow(wristType: Int): Pair<Point, Point>? {
        val elbowType = when (wristType) {
            PoseLandmark.LEFT_WRIST -> PoseLandmark.LEFT_ELBOW
            PoseLandmark.RIGHT_WRIST -> PoseLandmark.RIGHT_ELBOW
            else -> return null
        }
        val wrist = landmarks[wristType] ?: return null
        val elbow = landmarks[elbowType] ?: return null
        if (minOf(wrist.likelihood, elbow.likelihood) < MIN_LIKELIHOOD) return null
        return Point(wrist.x, wrist.y) to Point(elbow.x, elbow.y)
    }

    companion object {
        const val MIN_LIKELIHOOD = 0.5f
    }
}

/**
 * CameraX 帧分析器：ImageProxy → InputImage → ML Kit PoseDetector。
 * STREAM_MODE 适合视频流；busy 标志丢弃推理未完成时到达的帧。
 */
@OptIn(ExperimentalGetImage::class)
class PoseAnalyzer(
    private val onFrame: (PoseFrame) -> Unit
) : ImageAnalysis.Analyzer {

    /** 当前预览是否镜像（前置 true / 后置 false），供骨架叠加对齐。相机线程读、UI 线程写。 */
    @Volatile
    var mirrored: Boolean = true

    private val detector: PoseDetector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptionsBase.STREAM_MODE)
            .build()
    )

    private val busy = AtomicBoolean(false)

    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || !busy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        try {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val image = InputImage.fromMediaImage(mediaImage, rotation)
            val rotated = rotation == 90 || rotation == 270
            val width = if (rotated) imageProxy.height else imageProxy.width
            val height = if (rotated) imageProxy.width else imageProxy.height

            detector.process(image)
                .addOnSuccessListener { pose ->
                    val points = pose.allPoseLandmarks.associate { lm ->
                        lm.landmarkType to Landmark(
                            type = lm.landmarkType,
                            x = lm.position.x / width.coerceAtLeast(1),
                            y = lm.position.y / height.coerceAtLeast(1),
                            likelihood = lm.inFrameLikelihood
                        )
                    }
                    onFrame(PoseFrame(points, width, height, mirrored))
                }
                .addOnFailureListener { /* 单帧推理失败直接丢弃，不中断计数 */ }
                .addOnCompleteListener {
                    busy.set(false)
                    imageProxy.close()
                }
        } catch (e: Exception) {
            busy.set(false)
            imageProxy.close()
        }
    }

    fun close() {
        detector.close()
    }
}
