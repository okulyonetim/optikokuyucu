package com.okulyonetim.optikokuyucu.school

import com.okulyonetim.optikokuyucu.exam.ExamFactory
import com.okulyonetim.optikokuyucu.exam.ExamScoringConfiguration
import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.WrongAnswerPolicy
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolCloudSyncTest {
    @Test
    fun `nothing runs again until the data changes`() {
        val gate = CloudSyncGate()

        assertTrue(gate.shouldRun(revision = 0, nowMs = 0))
        gate.onSuccess(0)
        assertFalse(gate.shouldRun(revision = 0, nowMs = 10_000))
        assertFalse(gate.shouldRun(revision = 0, nowMs = 10_000_000))
    }

    @Test
    fun `upload waits until scanning pauses`() {
        val gate = CloudSyncGate().apply { onSuccess(0) }

        assertFalse(gate.shouldRun(revision = 1, nowMs = 10_000))
        assertFalse(gate.shouldRun(revision = 4, nowMs = 20_000))
        assertTrue(gate.shouldRun(revision = 4, nowMs = 30_000))
    }

    @Test
    fun `uninterrupted scanning still uploads within the maximum wait`() {
        val gate = CloudSyncGate(maxWaitMs = 90_000).apply { onSuccess(0) }
        val firstRun = (1..20).first { step -> gate.shouldRun(revision = step.toLong(), nowMs = step * 10_000L) }

        assertEquals(10, firstRun)
    }

    @Test
    fun `an unreachable server is retried later and not every few seconds`() {
        val gate = CloudSyncGate(retryDelayMs = 60_000)

        assertTrue(gate.shouldRun(1, 0))
        gate.onFailure(0)
        assertFalse(gate.shouldRun(1, 10_000))
        assertTrue(gate.shouldRun(1, 60_000))
    }

    @Test
    fun `the uploaded wrong coefficient is the one used for scoring`() {
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Okul",
            templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1),
            examDateEpochDay = 1L,
            createdAtEpochMs = 1L
        )
        fun of(configuration: ExamScoringConfiguration, policy: WrongAnswerPolicy = WrongAnswerPolicy.KEEP_AS_IS) =
            SchoolWrongCoefficient.of(exam.copy(scoringConfiguration = configuration, wrongAnswerPolicy = policy))

        assertEquals(0, of(ExamScoringConfiguration()))
        assertEquals(4, of(ExamScoringConfiguration(), WrongAnswerPolicy.FOUR_WRONG_ONE_CORRECT))
        assertEquals(
            3,
            of(ExamScoringConfiguration(type = ExamScoringType.LGS, minimumScore = 100.0, maximumScore = 500.0))
        )
        assertEquals(
            2.5,
            of(ExamScoringConfiguration(type = ExamScoringType.CUSTOM, customWrongAnswerDivisor = 2.5))
        )
    }
}
