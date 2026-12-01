package com.example.ropecount.domain

/**
 * 卡路里估算：MET × 3.5 × 体重(kg) / 200 × 分钟数。
 * 跳绳 MET 随速度分档，属于群体估算值，不是医疗级测量。
 */
object CalorieCalculator {

    fun met(speedPerMin: Int): Double = when {
        speedPerMin < 80 -> 9.0
        speedPerMin <= 120 -> 11.8
        else -> 14.0
    }

    fun perMinute(weightKg: Double, speedPerMin: Int): Double =
        met(speedPerMin) * 3.5 * weightKg.coerceIn(25.0, 200.0) / 200.0

    /** 按时间片累加，避免速度变化时整场使用同一 MET。 */
    fun increment(weightKg: Double, speedPerMin: Int, deltaMs: Long): Double =
        perMinute(weightKg, speedPerMin) * deltaMs.coerceAtLeast(0L) / 60_000.0
}
