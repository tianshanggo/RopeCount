package com.example.ropecount.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RopeTurnDetectorTest {

    private val elbow = Point(0.5f, 0.5f)

    private fun circlePoint(phase: Double, radius: Float = 0.08f): Point = Point(
        x = elbow.x + (kotlin.math.cos(phase) * radius).toFloat(),
        y = elbow.y + (kotlin.math.sin(phase) * radius).toFloat()
    )

    @Test
    fun `counts three full wrist revolutions`() {
        val detector = RopeTurnDetector()
        var now = 0L
        // 首帧只建立角度基准；每圈 13 个采样点，第 14 个点才累计满 2π
        for (i in 0 until 40) {
            val point = circlePoint(i * (2 * Math.PI / 13))
            val result = detector.onFrame(now, point, elbow, point, elbow, 1f)
            now += 30L
            if (i == 39) {
                assertEquals(3, result.turns)
                assertEquals(3, result.leftTurns)
                assertEquals(3, result.rightTurns)
                assertEquals(1f, result.confidence)
            }
        }
    }

    @Test
    fun `ignores wrist jitter without full revolution`() {
        val detector = RopeTurnDetector()
        var now = 0L
        repeat(60) { i ->
            val point = circlePoint(if (i % 2 == 0) 0.1 else -0.1, 0.001f)
            detector.onFrame(now, point, elbow, point, elbow, 1f)
            now += 30L
        }
        assertEquals(0, detector.onFrame(now, elbow, elbow, elbow, elbow, 1f).turns)
    }

    @Test
    fun `uses other hand when one is occluded`() {
        val detector = RopeTurnDetector()
        var now = 0L
        for (i in 0 until 27) {
            val point = circlePoint(i * (2 * Math.PI / 13))
            val result = detector.onFrame(now, null, null, point, elbow, 1f)
            now += 30L
            if (i == 26) {
                assertEquals(2, result.turns)
                assertEquals(0, result.leftTurns)
                assertEquals(2, result.rightTurns)
                assertTrue(result.confidence < 1f)
            }
        }
    }

    @Test
    fun `single hand occlusion still counts every revolution`() {
        val detector = RopeTurnDetector()
        var now = 0L
        var result = detector.onFrame(0L, null, null, circlePoint(0.0), elbow, 1f)
        now += 30L
        for (i in 1 until 40) {
            val point = circlePoint(i * (2 * Math.PI / 13))
            result = detector.onFrame(now, null, null, point, elbow, 1f)
            now += 30L
        }
        assertEquals(3, result.turns)
        assertEquals(0, result.leftTurns)
        assertEquals(3, result.rightTurns)
    }

    @Test
    fun `recovers all turns when hands are occluded alternately`() {
        val detector = RopeTurnDetector()
        var now = 0L
        // 前 2 圈只有左手可见，后 2 圈只有右手可见：真实 4 圈
        for (i in 0 until 27) {
            val point = circlePoint(i * (2 * Math.PI / 13))
            detector.onFrame(now, point, elbow, null, null, 1f)
            now += 30L
        }
        var result = detector.onFrame(now, null, null, circlePoint(0.0), elbow, 1f)
        now += 30L
        for (i in 1 until 27) {
            val point = circlePoint(i * (2 * Math.PI / 13))
            result = detector.onFrame(now, null, null, point, elbow, 1f)
            now += 30L
        }
        // 旧逻辑取 max(left, right) 只会得到 2，融合后应为 4
        assertEquals(4, result.turns)
        assertEquals(2, result.leftTurns)
        assertEquals(2, result.rightTurns)
        assertEquals(0.8f, result.confidence)
    }
}
