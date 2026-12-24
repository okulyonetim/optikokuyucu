package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswer
import com.okulyonetim.optikokuyucu.omr.results.RecordedAnswerState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.results.ScanSource
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKey
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeySource
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Forms made by hand have areas "answers-1", "answers-2" …; only the typed names tell the lessons apart. */
class OfficialTestsTest {
    private val officialOrder = listOf(
        "Türkçe" to 20, "İnkılap Tarihi" to 10, "Din Kültürü" to 10, "İngilizce" to 10, "Matematik" to 20, "Fen Bilimleri" to 20
    )

    /** Correct answers per lesson of one student; the lessons have clearly different weights. */
    private val student = mapOf(
        "Türkçe" to 18, "İnkılap Tarihi" to 4, "Din Kültürü" to 9, "İngilizce" to 2, "Matematik" to 7, "Fen Bilimleri" to 12
    )

    @Test
    fun `an LGS score does not depend on the order in which the areas were added`() {
        val official = report(officialOrder, ExamScoringType.LGS, listOf(student)).rows.single()
        val schoolOrder = listOf(4, 5, 0, 1, 2, 3).map(officialOrder::get)
        val shuffled = report(schoolOrder, ExamScoringType.LGS, listOf(student)).rows.single()

        // 187.8131 + 18 * 4.1820 + 4 * 1.6816 + 9 * 1.9259 + 2 * 1.6157 + 7 * 4.9812 + 12 * 3.8347
        assertEquals(371.2648, requireNotNull(official.points), 0.0001)
        assertEquals(official.points, shuffled.points)
        assertEquals(official.lessons, shuffled.lessons)
    }

    @Test
    fun `a form without lesson names keeps the order of the LGS booklet`() {
        val unnamed = officialOrder.mapIndexed { index, (_, count) -> "Ders ${index + 1}" to count }
        val answers = officialOrder.mapIndexed { index, (name, _) -> "Ders ${index + 1}" to student.getValue(name) }.toMap()

        assertEquals(371.2648, requireNotNull(report(unnamed, ExamScoringType.LGS, listOf(answers)).rows.single().points), 0.0001)
    }

    @Test
    fun `a hand made scholarship form with four lessons gets a score`() {
        val lessons = listOf("Matematik" to 20, "Türkçe" to 20, "Sosyal Bilgiler" to 20, "Fen Bilimleri" to 20)
        val report = report(
            lessons,
            ExamScoringType.IOKBS,
            listOf(
                mapOf("Matematik" to 4, "Türkçe" to 6, "Sosyal Bilgiler" to 8, "Fen Bilimleri" to 5),
                mapOf("Matematik" to 10, "Türkçe" to 12, "Sosyal Bilgiler" to 14, "Fen Bilimleri" to 11),
                mapOf("Matematik" to 16, "Türkçe" to 18, "Sosyal Bilgiler" to 20, "Fen Bilimleri" to 17)
            )
        )

        assertEquals(listOf(100.0, 300.0, 500.0), report.rows.map { requireNotNull(it.points) })
        assertEquals(16, report.rows.last().lessons.single { it.lessonId == "matematik" }.correct)
    }

    @Test
    fun `every lesson offered by the app is recognised`() {
        assertEquals(
            listOf("turkce", "matematik", "fen", "inkilap", "din", "yabanci"),
            AppSettings.DEFAULT_SUBJECTS.map(OfficialTests::testNamed)
        )
    }

    @Test
    fun `common spellings are recognised and other lessons are not`() {
        mapOf(
            "TÜRKÇE TESTİ" to "turkce", "İNKILAP" to "inkilap", "İnk. Tarihi" to "inkilap", "T.C. İnk. Tar." to "inkilap",
            "MATEMATİK" to "matematik", "Mat." to "matematik", "FEN BİLİMLERİ" to "fen", "Fen ve Teknoloji" to "fen",
            "DİN KÜLTÜRÜ" to "din", "İNGİLİZCE" to "yabanci", "Yabancı Dil" to "yabanci", "SOSYAL BİLGİLER" to "sosyal",
            "Kimya" to null, "Coğrafya" to null, "answers-1" to null, "Ders 1" to null, "genel" to null
        ).forEach { (name, test) -> assertEquals(name, test, OfficialTests.testNamed(name)) }
    }

    @Test
    fun `social studies stand in for revolution history and keep their name`() {
        val lessons = officialOrder.map { (name, count) -> (if (name == "İnkılap Tarihi") "Sosyal Bilgiler" else name) to count }
        val answers = student.mapKeys { (name, _) -> if (name == "İnkılap Tarihi") "Sosyal Bilgiler" else name }
        val report = report(lessons, ExamScoringType.LGS, listOf(answers))

        assertEquals(371.2648, requireNotNull(report.rows.single().points), 0.0001)
        assertEquals("Sosyal Bilgiler", report.lessonName("inkilap"))
        assertEquals("Matematik", report.lessonName("matematik"))
    }

    @Test
    fun `a missing test gives no score but keeps every lesson and the full net`() {
        val lessons = listOf("Türkçe" to 20, "Matematik" to 20, "Fen Bilimleri" to 20)
        val report = report(lessons, ExamScoringType.IOKBS, listOf(mapOf("Türkçe" to 10, "Matematik" to 5, "Fen Bilimleri" to 3)))
        val row = report.rows.single()

        assertNull(row.points)
        assertTrue(row.scoreNote, row.scoreNote.endsWith("eksik test bölümü: Sosyal Bilgiler/Sosyal Bilimler."))
        assertEquals(18.0, requireNotNull(row.net), 0.0001)
        assertEquals(lessons.map { it.first }, row.lessons.map { report.lessonName(it.lessonId) })
    }

    @Test
    fun `questions are found again under the lesson they were scored in`() {
        val report = report(officialOrder.reversed(), ExamScoringType.LGS, listOf(student))

        assertEquals("fen", report.lessonIdOf("answers-1:1"))
        assertEquals("turkce", report.lessonIdOf("answers-6:3"))
        assertEquals("answers-2", report(officialOrder.take(3), ExamScoringType.NORMAL, listOf(student)).lessonIdOf("answers-2:1"))
    }

    @Test
    fun `a normal exam is treated as LGS only when its lesson names agree`() {
        assertEquals(ExamScoringType.LGS, report(officialOrder, ExamScoringType.NORMAL, listOf(student)).scoringType)

        val science = listOf("Kimya" to 20, "Fizik" to 10, "Biyoloji" to 10, "Coğrafya" to 10, "Matematik" to 20, "Tarih" to 20)
        val normal = report(science, ExamScoringType.NORMAL, listOf(science.associate { it.first to 5 }))
        assertEquals(ExamScoringType.NORMAL, normal.scoringType)
        assertNotNull(normal.rows.single().points)

        // Never recognised by its ids before, so it stays what the teacher chose.
        val otherOrder = report(officialOrder.reversed(), ExamScoringType.NORMAL, listOf(student))
        assertEquals(ExamScoringType.LGS, report(officialOrder.reversed(), ExamScoringType.LGS, listOf(student)).scoringType)
        assertEquals(ExamScoringType.NORMAL, otherOrder.scoringType)
    }

    @Test
    fun `missing tests are known before the exam is saved`() {
        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.LGS, form(officialOrder)))
        assertEquals(listOf("Sosyal Bilgiler"), OfficialTests.missingOnForm(ExamScoringType.IOKBS, form(officialOrder.filter { it.first != "İnkılap Tarihi" })))
        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.NORMAL, form(officialOrder.take(1))))
    }

    private fun form(lessons: List<Pair<String, Int>>): DesignerDocument =
        lessons.fold(DesignerDocument(id = "form", version = 1, name = "Form")) { document, (label, count) ->
            val area = DesignerAreaCatalog.createAnswerArea(document).copy(label = label, startQuestion = 1, questionCount = count)
            document.copy(components = document.components + area)
        }

    /** Every right answer is A; the other questions stay blank. */
    private fun report(
        lessons: List<Pair<String, Int>>,
        type: ExamScoringType,
        students: List<Map<String, Int>>
    ): ExamReport {
        val form = form(lessons)
        val areas = form.components.filterIsInstance<QuestionGroupComponent>()
        val selection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, form.id, form.version)
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Okul",
            templateSelection = selection,
            examDateEpochDay = 1L,
            id = "exam",
            createdAtEpochMs = 1L
        ).copy(
            scoringConfiguration = ExamScoringConfiguration.forType(type),
            papers = students.indices.map { ExamPaperLink("scan-$it", linkedAtEpochMs = 1L) }
        )
        val records = students.mapIndexed { index, correct ->
            ScanRecord(
                id = "scan-$index",
                templateId = form.id,
                templateVersion = form.version,
                capturedAtEpochMs = 1L,
                source = ScanSource.LIVE_CAMERA,
                sourceWidth = 1000,
                sourceHeight = 1414,
                pageConfidence = 0.95,
                decisionConfidence = 0.9,
                elapsedMs = 1.0,
                answers = areas.flatMap { area ->
                    List(area.questionCount) { question ->
                        val marked = question < correct.getValue(area.label)
                        RecordedAnswer(
                            questionId = DesignerTemplateCompiler.questionReadId(area, area.startQuestion + question),
                            state = if (marked) RecordedAnswerState.MARKED else RecordedAnswerState.BLANK,
                            selectedChoice = "A".takeIf { marked },
                            confidence = 0.9,
                            choiceScores = if (marked) mapOf("A" to 0.5) else emptyMap()
                        )
                    }
                },
                markGrids = emptyList()
            )
        }
        val key = StoredAnswerKey(
            answerKey = AnswerKey(form.id, form.version, records.first().answers.associate { it.questionId to "A" }),
            createdAtEpochMs = 1L,
            source = AnswerKeySource.MANUAL,
            examId = exam.id
        )
        return ExamReportBuilder.build(exam, records, listOf(key), 1L, ExamLessonNames.from(exam, form))
    }
}
