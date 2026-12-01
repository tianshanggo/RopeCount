package com.example.ropecount.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class JumpCounterTest {

    private val jumpWave = listOf(
        0.60f, 0.59f, 0.56f, 0.53f, 0.55f,
        0.58f, 0.60f, 0.60f, 0.60f, 0.60f
    )

    private fun feed(counter: JumpCounter, timeMs: Long, ys: List<Float>, stepMs: Long = 35L): Long {
        var t = timeMs
        ys.forEach { y ->
            counter.onFrame(t, y, true)
            t += stepMs
        }
        return t
    }

    private fun calibratedCounter(): Pair<JumpCounter, Long> {
        val counter = JumpCounter()
        val t = feed(counter, 0L, List(20) { 0.60f }, 33L)
        return counter to t
    }

    @Test
    fun `counts three clean jumps`() {
        val (counter, start) = calibratedCounter()
        var t = start
        repeat(3) { t = feed(counter, t, jumpWave) }
        assertEquals(3, counter.onFrame(t, 0.60f, true).count)
    }

    @Test
    fun `ignores small body sway`() {
        val (counter, start) = calibratedCounter()
        val sway = List(40) { if (it % 2 == 0) 0.60f else 0.59f }
        feed(counter, start, sway)
        assertEquals(0, counter.onFrame(start + 1400L, 0.60f, true).count)
    }

    @Test
    fun `refractory period suppresses double count`() {
        val (counter, start) = calibratedCounter()
        // 两次落地沿只相隔约 150ms：第二次应被 220ms 不应期拦截
        val doubleLanding = listOf(
            0.60f, 0.49f, 0.60f, 0.60f, 0.60f, 0.60f,
            0.49f, 0.60f, 0.60f, 0.60f
        )
        val t = feed(counter, start, doubleLanding, 25L)
        assertEquals(1, counter.onFrame(t, 0.60f, true).count)
    }

    @Test
    fun `pose loss in air resets without counting`() {
        val (counter, start) = calibratedCounter()
        var t = feed(counter, start, jumpWave.subList(0, 5)) // 进入 AIR
        assertEquals(JumpCounter.Phase.AIR, counter.onFrame(t, 0.53f, true).phase)

        repeat(10) {
            counter.onFrame(t, null, false)
            t += 50L
        }
        val afterLoss = counter.onFrame(t, 0.60f, true)
        assertEquals(JumpCounter.Phase.GROUND, afterLoss.phase)
        assertEquals(0, afterLoss.count)

        val resumed = feed(counter, t, jumpWave)
        assertEquals(1, counter.onFrame(resumed, 0.60f, true).count)
    }

    @Test
    fun `landing frame keeps jump amplitude for form analysis`() {
        val (counter, start) = calibratedCounter()
        var landing: JumpCounter.Result? = null
        jumpWave.forEachIndexed { index, y ->
            landing = counter.onFrame(start + index * 35L, y, true)
        }
        val result = landing!!
        assertEquals(1, result.count)
        org.junit.Assert.assertTrue(result.amplitude > 0.02f)
    }
}
