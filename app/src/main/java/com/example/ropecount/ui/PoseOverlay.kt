package com.example.ropecount.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.example.ropecount.camera.Landmark
import com.example.ropecount.camera.PoseFrame
import com.google.mlkit.vision.pose.PoseLandmark

private val CONNECTIONS = listOf(
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
    PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
    PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
    PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_WRIST,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_WRIST
)

/** 在预览上绘制骨架。PreviewView 使用 FILL_CENTER，因此按 cover 方式计算缩放与偏移。 */
@Composable
fun PoseOverlay(frame: PoseFrame?, modifier: Modifier = Modifier) {
    if (frame == null) return
    Canvas(modifier) {
        val imageW = frame.imageWidth.coerceAtLeast(1).toFloat()
        val imageH = frame.imageHeight.coerceAtLeast(1).toFloat()
        val scale = maxOf(size.width / imageW, size.height / imageH)
        val drawnW = imageW * scale
        val drawnH = imageH * scale
        val offsetX = (size.width - drawnW) / 2f
        val offsetY = (size.height - drawnH) / 2f

        fun pointOf(landmark: Landmark): Offset {
            // 前置摄像头预览已镜像，叠加层同步翻转 x
            val x = if (frame.mirrored) 1f - landmark.x else landmark.x
            return Offset(offsetX + x * drawnW, offsetY + landmark.y * drawnH)
        }

        CONNECTIONS.forEach { (from, to) ->
            val a = frame.landmarks[from] ?: return@forEach
            val b = frame.landmarks[to] ?: return@forEach
            if (a.likelihood < PoseFrame.MIN_LIKELIHOOD || b.likelihood < PoseFrame.MIN_LIKELIHOOD) return@forEach
            drawLine(
                color = Color(0xFF35D0BA),
                start = pointOf(a),
                end = pointOf(b),
                strokeWidth = 4f
            )
        }

        frame.landmarks.values.forEach { lm ->
            if (lm.likelihood >= PoseFrame.MIN_LIKELIHOOD) {
                drawCircle(color = Color(0xFFFFD166), radius = 5f, center = pointOf(lm))
            }
        }
    }
}
