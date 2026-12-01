package com.example.ropecount.domain

/** 归一化的二维点，x/y 均在 [0,1]。 */
data class Point(val x: Float, val y: Float)

/** 一次完整的训练记录，用于历史列表。 */
data class SessionRecord(
    val id: Long,
    val timestampMs: Long,
    val count: Int,
    val ropeTurns: Int,
    val durationMs: Long,
    val avgSpeed: Int,
    val calories: Double,
    val formScore: Int,
    val formAdvice: String
)
