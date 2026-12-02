package com.example.ropecount.domain

import kotlin.math.abs

/**
 * 纯 Kotlin 跳绳计数器：不依赖 Android / ML Kit，可直接做 JVM 单元测试。
 *
 * 输入 bodyY 是归一化后的髋部中心纵坐标（0 = 画面顶部，1 = 画面底部）。
 * 图像 y 轴向下，所以跳起时 y 变小、落地时 y 变大。
 */
class JumpCounter(private val cfg: Config = Config()) {

    data class Config(
        val upThreshold: Float = 0.035f,       // 起跳阈值：低于基线这么多视为腾空
        val downThreshold: Float = 0.013f,     // 落地阈值：回到该高度视为落地
        val minAmplitude: Float = 0.030f,      // 最小跳起幅度，过滤小幅晃动
        val minIntervalMs: Long = 220L,        // 两次计数的最小间隔，避免一次跳跃被重复计数
        val smoothFactor: Float = 0.35f,       // EMA 平滑系数
        val baselineLearnRate: Float = 0.02f,  // 基线缓慢自适应
        val poseTimeoutMs: Long = 300L,        // 姿态丢失超时
        val calibrationFrames: Int = 15        // 校准帧数（约 0.5 秒）
    )

    enum class Phase { IDLE, CALIBRATING, GROUND, AIR }

    data class Result(
        val count: Int,
        val phase: Phase,
        val baseline: Float,
        val smoothedY: Float,
        val amplitude: Float,
        val lastJumpAtMs: Long?
    )

    private var phase = Phase.IDLE
    private var calibrationLeft = cfg.calibrationFrames
    private var baseline = 0f
    private var smoothed = 0f
    private var peakY = Float.MAX_VALUE
    private var lastSampleAtMs = 0L
    private var lastJumpAtMs: Long? = null
    private var lastAmplitude = 0f   // 落地帧清零 peakY 后仍保留本次跳跃幅度，供动作评分使用
    private var count = 0

    fun reset() {
        phase = Phase.IDLE
        calibrationLeft = cfg.calibrationFrames
        baseline = 0f
        smoothed = 0f
        peakY = Float.MAX_VALUE
        lastSampleAtMs = 0L
        lastJumpAtMs = null
        lastAmplitude = 0f
        count = 0
    }

    /**
     * 画面取景突变（如翻转前后置镜头）后重新校准基线，但保留已计数值。
     * 接下来的校准帧会重新收敛 baseline，避免旧构图下的基线把新画面误判成一次跳跃。
     */
    fun recalibrate() {
        phase = Phase.CALIBRATING
        calibrationLeft = cfg.calibrationFrames
        peakY = Float.MAX_VALUE
    }

    /** 每收到一帧（约 30 FPS）调用一次。bodyY 为 null 或 visible=false 表示该帧姿态无效。 */
    fun onFrame(nowMs: Long, bodyY: Float?, visible: Boolean): Result {
        if (bodyY == null || !visible || !bodyY.isFinite()) {
            // 腾空期间丢失姿态太久：直接回地面状态，但不计数，避免幽灵计数
            if (phase == Phase.AIR && nowMs - lastSampleAtMs > cfg.poseTimeoutMs) {
                phase = Phase.GROUND
                peakY = Float.MAX_VALUE
            }
            return snapshot()
        }

        lastSampleAtMs = nowMs

        when (phase) {
            Phase.IDLE -> {
                phase = Phase.CALIBRATING
                calibrationLeft = cfg.calibrationFrames
                smoothed = bodyY
                baseline = bodyY
            }

            Phase.CALIBRATING -> {
                val n = cfg.calibrationFrames.coerceAtLeast(1)
                baseline += (bodyY - baseline) / n
                smoothed = bodyY
                calibrationLeft--
                if (calibrationLeft <= 0) phase = Phase.GROUND
            }

            Phase.GROUND -> {
                smoothed += cfg.smoothFactor * (bodyY - smoothed)
                // 只在接近基线时学习，避免把腾空高度吸收进基线
                if (abs(smoothed - baseline) < cfg.downThreshold * 2f) {
                    baseline += cfg.baselineLearnRate * (smoothed - baseline)
                }
                // 起跳沿不做不应期判断：高速连跳时仍要正确进入 AIR，
                // 不应期只放在落地计数处，避免相邻两次落地被重复计数。
                if (smoothed <= baseline - cfg.upThreshold) {
                    phase = Phase.AIR
                    peakY = smoothed
                }
            }

            Phase.AIR -> {
                smoothed += cfg.smoothFactor * (bodyY - smoothed)
                if (smoothed < peakY) peakY = smoothed
                if (smoothed >= baseline - cfg.downThreshold) {
                    val amplitude = baseline - peakY
                    if (ready(nowMs) && amplitude >= cfg.minAmplitude) {
                        count++
                        lastJumpAtMs = nowMs
                        lastAmplitude = amplitude
                    }
                    phase = Phase.GROUND
                    peakY = Float.MAX_VALUE
                }
            }
        }
        return snapshot()
    }

    private fun ready(nowMs: Long): Boolean =
        lastJumpAtMs?.let { nowMs - it >= cfg.minIntervalMs } ?: true

    private fun snapshot() = Result(
        count = count,
        phase = phase,
        baseline = baseline,
        smoothedY = smoothed,
        amplitude = if (peakY == Float.MAX_VALUE) lastAmplitude else baseline - peakY,
        lastJumpAtMs = lastJumpAtMs
    )
}
