package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.exam.ExamScoringType
import com.okulyonetim.optikokuyucu.exam.OfficialTests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignerFormWizardTest {
    private val base = DesignerPageGeometry.apply(DesignerDocument("form", 3, "Form"))

    private fun preset(name: String) = FormWizardSpec.PRESETS.first { it.first == name }.second
    private fun DesignerDocument.lessons() = components.filterIsInstance<QuestionGroupComponent>()

    @Test
    fun `every ready distribution fits on A4 in both directions and can be saved`() {
        FormWizardSpec.PRESETS.forEach { (name, spec) ->
            DesignerPageOrientation.entries.forEach { orientation ->
                val form = DesignerFormWizard.build(spec.copy(orientation = orientation), base)

                assertNotNull("$name $orientation", form)
                assertTrue(name, TemplateReadabilityAnalyzer.analyze(form!!).canSave)
                assertTrue(name, DesignerConflicts.find(form, DesignerTemplateCompiler.compile(form)).isEmpty())
                assertEquals(spec.lessons.map { it.name to it.questionCount }, form.lessons().map { it.label to it.questionCount })
                assertTrue(form.lessons().all { it.bubbleRadius == DesignerEditorLayout.STANDARD_BUBBLE_RADIUS })
                assertEquals("form" to 3, form.id to form.version)
            }
        }
    }

    @Test
    fun `LGS form is recognised as LGS whatever the lesson order`() {
        val spec = preset("LGS")
        val form = DesignerFormWizard.build(spec.copy(lessons = spec.lessons.reversed()), base)!!

        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.LGS, form))
        assertEquals(DesignerExamPreset.LGS, form.formSpec.examPreset)
        assertEquals(DesignerExamMode.MULTI_LESSON, form.formSpec.examMode)
    }

    @Test
    fun `the full name of the revolution history lesson is not taken for Turkish`() {
        val spec = preset("LGS")
        val lessons = spec.lessons.map {
            if (it.name == "İnkılap Tarihi") it.copy(name = "T.C. İnkılap Tarihi ve Atatürkçülük") else it
        }
        val form = DesignerFormWizard.build(spec.copy(lessons = lessons), base)!!

        assertEquals(emptyList<String>(), OfficialTests.missingOnForm(ExamScoringType.LGS, form))
    }

    @Test
    fun `equal lesson names get separate ids and numbering can continue`() {
        val spec = FormWizardSpec(
            lessons = listOf(FormWizardLesson("Şıklı Test", 10), FormWizardLesson("Şıklı Test", 15)),
            continuousNumbering = true
        )
        val lessons = DesignerFormWizard.build(spec, base)!!.lessons()

        assertEquals(listOf("sikli-test", "sikli-test-2"), lessons.map { it.id })
        assertEquals(listOf(1, 11), lessons.map { it.startQuestion })
    }

    @Test
    fun `a page that is too small is reported and a fitting one is found`() {
        fun build(size: DesignerPaperSize, orientation: DesignerPageOrientation) =
            DesignerFormWizard.build(preset("LGS").copy(paperSize = size, orientation = orientation), base)

        assertNull(build(DesignerPaperSize.A5, DesignerPageOrientation.PORTRAIT))
        assertEquals(
            DesignerPaperSize.A4 to DesignerPageOrientation.PORTRAIT,
            DesignerAutoLayout.firstFittingPage(DesignerPageOrientation.PORTRAIT, ::build)
        )
    }

    @Test
    fun `incomplete input is explained`() {
        assertEquals("En az bir ders ekleyin.", FormWizardSpec(lessons = emptyList()).issue())
        assertEquals("Ders adı boş olamaz.", FormWizardSpec(lessons = listOf(FormWizardLesson(" ", 10))).issue())
        assertNotNull(FormWizardSpec(lessons = listOf(FormWizardLesson("Fen", 0))).issue())
        assertNull(FormWizardSpec(lessons = listOf(FormWizardLesson("Fen", 20))).issue())
    }
}
