package com.example.ropecount.domain

/** 动作质量分析：按每次跳跃的腾空高度比例与落地屈膝角度评分。 */
class FormAnalyzer(private val cfg: Config = Config()) {

    data class Config(
        val idealHeightMin: Float = 0.040f,   // 腾空高度 / 身高，低于此值跳得过低
        val idealHeightMax: Float = 0.110f,   // 高于此值跳得过高
        val kneeDeep: Float = 120f,           // 膝角小于此值，蹲得过深
        val kneeShallow: Float = 168f,        // 膝角大于此值，几乎直腿落地
        val penaltyHigh: Int = 18,
        val penaltyLow: Int = 22,
        val penaltyDeep: Int = 18,
        val penaltyShallow: Int = 18
    )

    enum class Issue { GOOD, TOO_HIGH, TOO_LOW, SQUAT_DEEP, SQUAT_SHALLOW }

    data class Sample(val score: Int, val issue: Issue)

    data class Summary(
        val score: Int,
        val issue: Issue,
        val advice: String,
        val samples: Int
    )

    private val samples = mutableListOf<Sample>()

    /** 每次跳跃落地时调用一次。jumpHeightRatio = 跳起幅度 / 身高。 */
    fun record(jumpHeightRatio: Float, minKneeAngle: Float): Sample {
        val problems = mutableListOf<Pair<Int, Issue>>()
        if (jumpHeightRatio > cfg.idealHeightMax) problems += cfg.penaltyHigh to Issue.TOO_HIGH
        if (jumpHeightRatio in 0f..<cfg.idealHeightMin) problems += cfg.penaltyLow to Issue.TOO_LOW
        if (minKneeAngle < cfg.kneeDeep) problems += cfg.penaltyDeep to Issue.SQUAT_DEEP
        if (minKneeAngle > cfg.kneeShallow) problems += cfg.penaltyShallow to Issue.SQUAT_SHALLOW

        val dominant = problems.maxByOrNull { it.first }?.second ?: Issue.GOOD
        val score = (100 - problems.sumOf { it.first }).coerceIn(0, 100)
        val sample = Sample(score, dominant)
        samples += sample
        return sample
    }

    fun summary(): Summary {
        if (samples.isEmpty()) {
            return Summary(100, Issue.GOOD, "暂无动作样本", 0)
        }
        val average = samples.sumOf { it.score } / samples.size
        val dominant = samples.groupingBy { it.issue }.eachCount().maxByOrNull { it.value }?.key ?: Issue.GOOD
        val advice = when (dominant) {
            Issue.GOOD -> "节奏和高度都不错，继续保持"
            Issue.TOO_HIGH -> "跳得偏高，降低腾空高度更省力"
            Issue.TOO_LOW -> "跳得偏低，适当增加离地高度"
            Issue.SQUAT_DEEP -> "下蹲过深，落地时膝盖再抬一点"
            Issue.SQUAT_SHALLOW -> "几乎直腿落地，注意屈膝缓冲"
        }
        return Summary(average, dominant, advice, samples.size)
    }

    fun reset() {
        samples.clear()
    }
}
