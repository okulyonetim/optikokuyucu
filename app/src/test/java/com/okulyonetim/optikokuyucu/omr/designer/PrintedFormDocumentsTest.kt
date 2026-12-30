package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.OfficialTests
import com.okulyonetim.optikokuyucu.omr.fiducial.PrintedForms
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintedFormDocumentsTest {
    @Test
    fun `the ready form is an LGS form with every official lesson`() {
        val form = PrintedFormDocuments.zafer()

        assertEquals(listOf(20, 10, 10, 10, 20, 20), form.components.filterIsInstance<QuestionGroupComponent>().map { it.questionCount })
        assertEquals(DesignerExamPreset.LGS, form.formSpec.examPreset)
        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.LGS, form))
        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.IOKBS, form))
    }

    @Test
    fun `any distribution of the sheet can be saved and is read back unchanged`() {
        val lessons = listOf(
            PrintedFormLesson("Türkçe", 15), PrintedFormLesson("Hayat Bilgisi", 20), PrintedFormLesson("Din Kültürü", 0),
            PrintedFormLesson("İngilizce", 1), PrintedFormLesson("Matematik", 20), PrintedFormLesson("Fen Bilimleri", 12)
        )
        val form = PrintedFormDocuments.zafer(lessons, id = "printed-1", name = "3. sınıf deneme")

        assertTrue(TemplateReadabilityAnalyzer.analyze(form).canSave)
        assertEquals(DesignerExamPreset.CUSTOM, form.formSpec.examPreset)
        assertEquals(68, DesignerTemplateCompiler.compile(form).bubbleRows.size)
        assertEquals(lessons, PrintedFormDocuments.zaferLessonsOf(form))
    }

    @Test
    fun `a saved or shared copy is still known as the bought sheet`() {
        val copy = DesignerDocumentCodec.decode(DesignerDocumentCodec.encode(PrintedFormDocuments.zafer(id = "printed-2")))

        assertSame(PrintedForms.ZAFER_LGS_20_20, copy.printedForm)
        assertSame(PrintedForms.ZAFER_LGS_20_20, PrintedForms.of(DesignerTemplateCompiler.compile(copy).fiducials))
        assertNull(DesignerStarterTemplates.questions20Abcd().printedForm)
    }

    @Test
    fun `number booklet grade and section are recognised`() {
        val bindings = OmrRecognitionBindingsResolver.fromTemplate(DesignerTemplateCompiler.compile(PrintedFormDocuments.zafer()))

        assertEquals("number-1", bindings.studentNumberGridId)
        assertEquals("booklet-1", bindings.bookletGridId)
        assertEquals("grade-1", bindings.classGridId)
        assertEquals("section-1", bindings.sectionGridId)
    }
}
