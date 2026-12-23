package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTextPresets
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamPersonalizedFormsTest {
    @Test
    fun createsOnePersonalizedPagePerParticipantAndPrefillsNumber() {
        var document = DesignerDocument(id = "personalized", version = 1, name = "Kişisel Form")
        val name = DesignerAreaCatalog.createStudentNameArea(document)
        document = document.copy(visualElements = document.visualElements + name)
        val clazz = DesignerAreaCatalog.createStudentClassArea(document)
        document = document.copy(visualElements = document.visualElements + clazz)
        val numberText = DesignerAreaCatalog.createStudentNumberTextArea(document)
        document = document.copy(visualElements = document.visualElements + numberText)
        val examName = DesignerAreaCatalog.createExamNameArea(document)
        document = document.copy(visualElements = document.visualElements + examName)
        val schoolName = DesignerAreaCatalog.createSchoolNameArea(document)
        document = document.copy(visualElements = document.visualElements + schoolName)
        val numberGrid = DesignerAreaCatalog.createNumberArea(document)
        document = document.copy(components = document.components + numberGrid)

        val exam = ExamFactory.create(
            name = "Deneme 1",
            schoolName = "Örnek Ortaokulu",
            templateSelection = ActiveTemplateSelection(
                ActiveTemplateSource.DESIGNER_DOCUMENT,
                document.id,
                document.version
            ),
            examDateEpochDay = 21000L,
            participants = listOf(
                ExamParticipant("16", "Örnek Öğrenci", "8-A"),
                ExamParticipant("235", "İkinci Öğrenci", "8-B")
            ),
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val pages = ExamPersonalizedForms.pages(exam, document)
        assertEquals(2, pages.size)
        assertEquals("Ad Soyad: Örnek Öğrenci", pages[0].textOverrides[name.id])
        assertEquals("Sınıf: 8-A", pages[0].textOverrides[clazz.id])
        assertEquals("Öğrenci No: 16", pages[0].textOverrides[numberText.id])
        assertEquals("Sınav: Deneme 1", pages[0].textOverrides[examName.id])
        assertEquals("Okul: Örnek Ortaokulu", pages[0].textOverrides[schoolName.id])
        assertEquals("16".padStart(numberGrid.digits, '0'), pages[0].numericHeaderValues[numberGrid.id])
        assertEquals(numberGrid.digits, pages[0].filledMarks.size)
        assertTrue(pages[0].filledMarks.any { it.columnId == numberGrid.digits.toString() && it.markId == "6" })
    }

    @Test
    fun `combined student identity is rendered without labels`() {
        var document = DesignerDocument(id = "combined-identity", version = 1, name = "Tek Satır")
        val source = DesignerAreaCatalog.createDescriptionArea(document)
        val identity = DesignerTextPresets.studentIdentityLine(document, source).copy(showPersonalizedLabel = true)
        document = document.copy(visualElements = listOf(identity))
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Örnek Okulu",
            templateSelection = ActiveTemplateSelection(
                ActiveTemplateSource.DESIGNER_DOCUMENT,
                document.id,
                document.version
            ),
            examDateEpochDay = 21000L,
            participants = listOf(ExamParticipant("88", "ALİ İMRAN KARAGÖZ", "3/A")),
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val page = ExamPersonalizedForms.pages(exam, document).single()

        assertEquals("ALİ İMRAN KARAGÖZ - 88 - 3/A", page.textOverrides[identity.id])
    }

    @Test
    fun assignsBookletsDeterministicallyFromFormChoicesAndPrefillsTheirMarks() {
        var document = DesignerDocument(id = "booklet-personalized", version = 1, name = "Kitapçıklı Form")
        val booklet = DesignerAreaCatalog.createBookletArea(document).copy(choices = listOf("K", "L", "M"))
        document = document.copy(components = listOf(booklet))
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Örnek Okulu",
            templateSelection = ActiveTemplateSelection(
                ActiveTemplateSource.DESIGNER_DOCUMENT,
                document.id,
                document.version
            ),
            examDateEpochDay = 21000L,
            participants = listOf(
                ExamParticipant("101", "Birinci Öğrenci", "7-A"),
                ExamParticipant("102", "İkinci Öğrenci", "7-A"),
                ExamParticipant("103", "Üçüncü Öğrenci", "7-A")
            ),
            bookletCount = 2,
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val pages = ExamPersonalizedForms.pages(exam, document)
        val bookletMarks = pages.map { page ->
            page.filledMarks.single { it.gridId == booklet.id }
        }

        assertEquals(listOf("K", "L", "K"), bookletMarks.map { it.markId })
        assertTrue(bookletMarks.all { it.columnId == "value" })
    }

    @Test
    fun rejectsMoreExamBookletsThanTheSelectedFormCanRepresent() {
        var document = DesignerDocument(id = "limited-booklet", version = 1, name = "İki Kitapçıklı Form")
        val booklet = DesignerAreaCatalog.createBookletArea(document)
        document = document.copy(components = listOf(booklet))
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Örnek Okulu",
            templateSelection = ActiveTemplateSelection(
                ActiveTemplateSource.DESIGNER_DOCUMENT,
                document.id,
                document.version
            ),
            examDateEpochDay = 21000L,
            participants = listOf(ExamParticipant("42", "Örnek Öğrenci", "7-A")),
            bookletCount = 3,
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val error = runCatching { ExamPersonalizedForms.pages(exam, document) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("yalnız 2 kitapçık seçeneği"))
    }

    @Test
    fun optionalIdentityLabelCanBeHiddenWithoutChangingAutoFilledValue() {
        var document = DesignerDocument(id = "plain-personalized", version = 1, name = "Etiketsiz Form")
        val name = DesignerAreaCatalog.createStudentNameArea(document).copy(showPersonalizedLabel = false)
        document = document.copy(visualElements = listOf(name))
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Örnek Okulu",
            templateSelection = ActiveTemplateSelection(
                ActiveTemplateSource.DESIGNER_DOCUMENT,
                document.id,
                document.version
            ),
            examDateEpochDay = 21000L,
            participants = listOf(ExamParticipant("42", "Örnek Öğrenci", "7-A")),
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val page = ExamPersonalizedForms.pages(exam, document).single()

        assertEquals("Örnek Öğrenci", page.textOverrides[name.id])
    }

    @Test
    fun `a number that does not fit the form is reported instead of being cut`() {
        val empty = DesignerDocument(id = "short-number", version = 1, name = "Kısa Numara")
        val grid = DesignerAreaCatalog.createNumberArea(empty)
        val document = empty.copy(components = listOf(grid))
        val exam = ExamFactory.create(
            name = "Deneme",
            schoolName = "Okul",
            templateSelection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, document.id, 1),
            examDateEpochDay = 21000L,
            participants = listOf(ExamParticipant("1".repeat(grid.digits + 1), "Uzun Numara", "8-A")),
            personalizedFormsEnabled = true,
            createdAtEpochMs = 1L
        )

        val error = runCatching { ExamPersonalizedForms.pages(exam, document) }.exceptionOrNull()

        assertTrue(error?.message.orEmpty().contains("Uzun Numara"))
    }
}
