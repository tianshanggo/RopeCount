package com.example.ropecount.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FormAnalyzerTest {

    @Test
    fun `ideal form scores full marks`() {
        val analyzer = FormAnalyzer()
        val sample = analyzer.record(0.07f, 145f)
        assertEquals(100, sample.score)
        assertEquals(FormAnalyzer.Issue.GOOD, sample.issue)
    }

    @Test
    fun `detects too high jump and deep squat`() {
        val analyzer = FormAnalyzer()
        val high = analyzer.record(0.15f, 145f)
        assertEquals(FormAnalyzer.Issue.TOO_HIGH, high.issue)
        assertEquals(82, high.score)

        val deep = analyzer.record(0.07f, 110f)
        assertEquals(FormAnalyzer.Issue.SQUAT_DEEP, deep.issue)
        assertEquals(82, deep.score)
    }

    @Test
    fun `summary reports dominant issue`() {
        val analyzer = FormAnalyzer()
        analyzer.record(0.07f, 145f)
        analyzer.record(0.15f, 150f)
        analyzer.record(0.16f, 152f)
        val summary = analyzer.summary()
        assertEquals(88, summary.score)
        assertEquals(FormAnalyzer.Issue.TOO_HIGH, summary.issue)
        assertEquals(3, summary.samples)
    }
}
