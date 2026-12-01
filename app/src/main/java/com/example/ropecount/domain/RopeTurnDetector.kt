package com.example.ropecount.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sign

/**
 * 用腕部相对肘部的角度累计变化来统计绳子圈数。
 *
 * 手腕绕肘部转动时，角度会跨越 ±π；解缠绕后累计满 2π 记一圈。
 * 左右手分别统计，再把两边的成圈事件按时间合并去重（间隔小于 minIntervalMs
 * 视为同一圈）。这样既能覆盖单手全程遮挡，也能覆盖两只手交替遮挡的情况——
 * 单纯取 max(left, right) 会在交替遮挡时把 4 圈漏成 2 圈。
 */
class RopeTurnDetector(private val cfg: Config = Config()) {

    data class Config(
        val minAngularSpeed: Float = 3f,      // 低于 3 rad/s（约 29 转/分）视为噪声
        val minIntervalMs: Long = 200L,       // 两次绳圈的最小间隔
        val resetGapMs: Long = 500L,          // 超过该间隔无有效姿态则清零累计角度
        val revolutionTolerance: Float = 0.98f // 浮点累计误差容差，避免整圈差一点而不计数
    )

    data class Result(
        val turns: Int,
        val leftTurns: Int,
        val rightTurns: Int,
        val confidence: Float
    )

    private class HandState {
        var lastAngle: Float? = null
        var lastMs = 0L
        var accumulated = 0f
        var lastTurnMs = 0L
        var turns = 0

        fun reset() {
            lastAngle = null
            lastMs = 0L
            accumulated = 0f
            lastTurnMs = 0L
            turns = 0
        }
    }

    private val left = HandState()
    private val right = HandState()
    private var fusedTurns = 0
    private var lastFusedTurnMs = -cfg.minIntervalMs

    init {
        // 首圈允许出现在任意时刻；否则高帧率下 200 ms 内成圈会被误判为重复
        left.lastTurnMs = -cfg.minIntervalMs
        right.lastTurnMs = -cfg.minIntervalMs
    }

    fun reset() {
        left.reset()
        right.reset()
        left.lastTurnMs = -cfg.minIntervalMs
        right.lastTurnMs = -cfg.minIntervalMs
        fusedTurns = 0
        lastFusedTurnMs = -cfg.minIntervalMs
    }

    /** 任一只手成圈时调用；两只手几乎同时成圈只记一次。 */
    private fun recordFusedTurn(nowMs: Long) {
        if (nowMs - lastFusedTurnMs >= cfg.minIntervalMs) {
            fusedTurns++
            lastFusedTurnMs = nowMs
        }
    }

    /**
     * @param aspect 图像宽高比，用于把归一化 x 还原到等比例坐标系后再算角度。
     */
    fun onFrame(
        nowMs: Long,
        leftWrist: Point?,
        leftElbow: Point?,
        rightWrist: Point?,
        rightElbow: Point?,
        aspect: Float = 1f
    ): Result {
        update(left, nowMs, leftWrist, leftElbow, aspect)
        update(right, nowMs, rightWrist, rightElbow, aspect)

        val confidence = when {
            fusedTurns == 0 -> 0.3f
            left.turns == 0 || right.turns == 0 -> 0.6f // 单手全程遮挡
            maxOf(left.turns, right.turns) >= fusedTurns -> 1f // 单手已覆盖全部圈数
            else -> 0.8f // 靠两只手拼接补全的交替遮挡
        }
        return Result(fusedTurns, left.turns, right.turns, confidence)
    }

    private fun update(state: HandState, nowMs: Long, wrist: Point?, elbow: Point?, aspect: Float) {
        if (wrist == null || elbow == null) {
            state.lastAngle = null
            return
        }

        val dx = (wrist.x - elbow.x) * aspect
        val dy = wrist.y - elbow.y
        val angle = atan2(dy, dx).toFloat()
        val previous = state.lastAngle
        state.lastAngle = angle
        if (previous == null) {
            state.lastMs = nowMs
            return
        }

        val dt = nowMs - state.lastMs
        state.lastMs = nowMs
        if (dt <= 0L) return
        if (dt > cfg.resetGapMs) {
            state.accumulated = 0f
            return
        }

        var delta = angle - previous
        val pi = Math.PI.toFloat()
        val fullCircle = 2f * pi
        while (delta > pi) delta -= fullCircle
        while (delta < -pi) delta += fullCircle

        val angularSpeed = abs(delta) * 1000f / dt
        if (angularSpeed >= cfg.minAngularSpeed) {
            state.accumulated += delta
        }

        if (abs(state.accumulated) >= fullCircle * cfg.revolutionTolerance) {
            if (nowMs - state.lastTurnMs >= cfg.minIntervalMs) {
                state.turns++
                state.lastTurnMs = nowMs
                recordFusedTurn(nowMs)
            }
            state.accumulated -= sign(state.accumulated) * fullCircle
        }
    }
}
