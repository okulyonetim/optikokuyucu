package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertEquals
import org.junit.Test

class ExamLessonNamesTest {
    private val empty = DesignerDocument(id = "form", version = 1, name = "Form")

    private fun exam(subject: String = "") = ExamFactory.create(
        name = "Deneme",
        schoolName = "Okul",
        templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1),
        examDateEpochDay = 1L,
        createdAtEpochMs = 1L
    ).copy(subjectName = subject)

    private fun formWith(vararg labels: String): Pair<DesignerDocument, List<String>> {
        var document = empty
        val ids = labels.map { label ->
            val area = DesignerAreaCatalog.createAnswerArea(document) as QuestionGroupComponent
            document = document.copy(components = document.components + area.copy(label = label))
            ExamLessonNames.lessonIdOf(area)
        }
        return document to ids
    }

    @Test
    fun `the label typed on the form is the lesson name`() {
        val (document, ids) = formWith("Matematik", "Fen Bilimleri")
        val names = ExamLessonNames.from(exam(), document)

        assertEquals(listOf("Matematik", "Fen Bilimleri"), ids.map(names::nameOf))
    }

    @Test
    fun `an unnamed area is not presented as an LGS lesson`() {
        val (document, ids) = formWith("", "Matematik")

        assertEquals("Ders 1", ExamLessonNames.from(exam(), document).nameOf(ids.first()))
    }

    @Test
    fun `a single lesson exam uses the subject chosen for the exam`() {
        val (document, ids) = formWith("Cevaplar")

        assertEquals("İngilizce", ExamLessonNames.from(exam("İngilizce"), document).nameOf(ids.single()))
    }

    @Test
    fun `short names under the chart stay distinguishable`() {
        assertEquals(
            listOf("Mat", "Ders 1", "Ders 2", "Mat 2", "İngil"),
            listOf("Matematik", "Ders 1", "Ders 2", "Matematik 2", "İngilizce").map(::shortLessonName)
        )
    }
}
