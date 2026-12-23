package com.okulyonetim.optikokuyucu.ui

import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamFactory
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.exam.ExamParticipant
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeExamTest {
    private fun exam(id: String, day: Long, students: Int, papers: Int): Exam = ExamFactory.create(
        name = id,
        schoolName = "Okul",
        templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1),
        examDateEpochDay = day,
        id = id,
        createdAtEpochMs = day,
        participants = List(students) { ExamParticipant("${it + 1}", "Öğrenci $it", "8-A") }
    ).copy(papers = List(papers) { ExamPaperLink("$id-$it", linkedAtEpochMs = 1L) })

    @Test
    fun `the newest exam with missing sheets is offered first`() {
        val chosen = homeExam(listOf(exam("eski", 10, 3, 1), exam("eksik", 20, 3, 2), exam("tamam", 30, 3, 3)))
        assertEquals("eksik", chosen?.id)
    }

    @Test
    fun `when every sheet is read the newest exam is shown`() {
        val chosen = homeExam(listOf(exam("eski", 10, 2, 2), exam("yeni", 20, 2, 2)))
        assertEquals("yeni", chosen?.id)
    }

    @Test
    fun `an exam without participants counts as waiting only until its first sheet`() {
        assertEquals("boş", homeExam(listOf(exam("boş", 10, 0, 0), exam("okunan", 20, 0, 4)))?.id)
    }

    @Test
    fun `there is nothing to show without exams`() {
        assertNull(homeExam(emptyList()))
    }
}
