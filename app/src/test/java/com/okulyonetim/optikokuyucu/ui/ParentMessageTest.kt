package com.okulyonetim.optikokuyucu.ui

import com.okulyonetim.optikokuyucu.exam.ExamRankPlacement
import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.StudentLessonResultPresentation
import com.okulyonetim.optikokuyucu.exam.StudentResultPresentation
import org.junit.Assert.assertEquals
import org.junit.Test

class ParentMessageTest {
    private val result = StudentResultPresentation(
        examId = "e", examName = "Deneme 1", schoolName = "Örnek Ortaokulu", scoringType = ExamScoringType.NORMAL, scanRecordId = "s",
        studentName = "ALİ DEMİR", className = "8-A", studentNumber = "15", bookletCode = "A", correct = 11, wrong = 6, blank = 3,
        net = 9.0, score = 45.0, maximumScore = 100.0, scoreLabel = "Puan", scoreNote = "",
        overallRank = ExamRankPlacement(3, 40), classRank = ExamRankPlacement(1, 20),
        lessons = listOf(StudentLessonResultPresentation("m", "Matematik", 6, 3, 1, 5.0, null, 60.0, 30.0))
    )

    @Test
    fun `the message holds one fact a line`() {
        assertEquals(
            """
            Sayın Velimiz Ayşe Demir,
            ALİ DEMİR, Deneme 1 sonucu:

            Puan: 45,00
            Net: 9,00
            Genel sıra: 3/40
            Sınıf sırası: 1/20
            11 doğru, 6 yanlış, 3 boş

            Matematik: 5,00 net

            Örnek Ortaokulu
            """.trimIndent(),
            parentMessage(result, "Ayşe Demir", includeScore = true, includeRank = true, includeDyb = true, includeLessons = true)
        )
    }

    @Test
    fun `parts that were switched off leave no empty lines`() {
        assertEquals(
            "Sayın Velimiz,\nALİ DEMİR, Deneme 1 sonucu:\n\nMatematik: 5,00 net\n\nÖrnek Ortaokulu",
            parentMessage(result, " ", includeScore = false, includeRank = false, includeDyb = false, includeLessons = true)
        )
    }
}
