package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.fiducial.PrintedForm
import com.okulyonetim.optikokuyucu.omr.fiducial.PrintedForms
import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint

/** The bought form behind this document, or null when the form was designed in the app. */
val DesignerDocument.printedForm: PrintedForm?
    get() = PrintedForms.of(fiducials)

/** True for a form that was bought and is only read, never printed or laid out by the app. */
val DesignerDocument.isBought: Boolean
    get() = taughtForm != null || printedForm != null

/** One lesson column of a bought form; its place is fixed, its name and used questions are not. */
data class PrintedFormLesson(val name: String, val questionCount: Int)

/**
 * Turns a bought form into the document the rest of the app works with. The sheet always has the same
 * bubbles; an exam uses the first [PrintedFormLesson.questionCount] rows of every lesson.
 */
object PrintedFormDocuments {
    const val ZAFER_ID = "printed-zafer-lgs-20-20"

    /** Rows printed under every lesson. */
    const val ZAFER_ROWS = 20

    private class Column(val id: String, val x: Double, val names: List<String>)

    private val ZAFER_COLUMNS = listOf(
        Column("turkce", 0.0, listOf("Türkçe")),
        // The sheet prints all three names above this column.
        Column("inkilap", 7.0, listOf("İnkılap Tarihi", "Sosyal Bilgiler", "Hayat Bilgisi")),
        Column("din", 14.0, listOf("Din Kültürü")),
        Column("ingilizce", 21.0, listOf("İngilizce")),
        Column("matematik", 30.0, listOf("Matematik")),
        Column("fen", 37.0, listOf("Fen Bilimleri"))
    )

    /** Names the teacher can choose for each lesson column, in sheet order. */
    val zaferLessonNames: List<List<String>> = ZAFER_COLUMNS.map { it.names }

    /** Question counts of the LGS booklets. */
    val zaferLgsLessons: List<PrintedFormLesson> =
        ZAFER_COLUMNS.zip(listOf(20, 10, 10, 10, 20, 20)) { column, count -> PrintedFormLesson(column.names.first(), count) }

    fun zafer(
        lessons: List<PrintedFormLesson> = zaferLgsLessons,
        id: String = ZAFER_ID,
        name: String = PrintedForms.ZAFER_LGS_20_20.name
    ): DesignerDocument {
        require(lessons.size == ZAFER_COLUMNS.size)
        require(lessons.all { it.questionCount in 0..ZAFER_ROWS }) { "Bir derste en çok $ZAFER_ROWS soru olabilir." }
        require(lessons.any { it.questionCount > 0 }) { "En az bir derste soru olmalı." }
        val form = PrintedForms.ZAFER_LGS_20_20
        val radius = form.bubbleRadius
        val answers = ZAFER_COLUMNS.zip(lessons).filter { (_, lesson) -> lesson.questionCount > 0 }.map { (column, lesson) ->
            QuestionGroupComponent(
                id = "answers-${column.id}",
                startQuestion = 1,
                questionCount = lesson.questionCount,
                choices = listOf("A", "B", "C", "D"),
                columns = 1,
                firstChoiceX = form.x(column.x),
                topY = form.y(FIRST_QUESTION_ROW),
                bubbleRadius = radius,
                choiceGap = form.step,
                rowGap = form.step,
                columnGap = 7.0 * form.step,
                questionIdPrefix = column.id,
                label = lesson.name
            )
        }
        val sheet = listOf(
            NumericGridComponent(
                id = "number-1",
                digits = 6,
                startX = form.x(-1.0),
                topY = form.y(19.0),
                bubbleRadius = radius,
                columnGap = form.step,
                rowGap = form.step,
                label = "Öğrenci No"
            ),
            SingleChoiceComponent(
                id = "booklet-1",
                choices = listOf("A", "B"),
                start = TemplatePoint(form.x(15.0), form.y(14.0)),
                bubbleRadius = radius,
                gap = 2.0 * form.step,
                label = "Kitapçık"
            ),
            SingleChoiceComponent(
                id = "grade-1",
                choices = (1..8).map(Int::toString),
                start = TemplatePoint(form.x(19.0), form.y(0.0)),
                bubbleRadius = radius,
                gap = form.step,
                axis = ChoiceAxis.VERTICAL,
                label = "Sınıf",
                showLabel = false
            ),
            SingleChoiceComponent(
                id = "section-1",
                choices = SECTION_LETTERS.map(Char::toString),
                start = TemplatePoint(form.x(20.0), form.y(0.0)),
                bubbleRadius = radius,
                gap = form.step,
                axis = ChoiceAxis.VERTICAL,
                label = "Şube",
                showLabel = false
            )
        )
        val official = lessons.map { it.questionCount } == zaferLgsLessons.map { it.questionCount }
        return DesignerDocument(
            id = id,
            version = 1,
            name = name,
            space = form.space,
            fiducials = form.fiducials,
            components = sheet + answers,
            formSpec = DesignerFormSpec.forSpace(form.space).copy(
                examMode = DesignerExamMode.MULTI_LESSON,
                examPreset = if (official) DesignerExamPreset.LGS else DesignerExamPreset.CUSTOM
            )
        )
    }

    /** The lesson settings a document was made with; lessons left out come back with 0 questions. */
    fun zaferLessonsOf(document: DesignerDocument): List<PrintedFormLesson> {
        val groups = document.components.filterIsInstance<QuestionGroupComponent>().associateBy { it.questionIdPrefix }
        return ZAFER_COLUMNS.map { column ->
            val group = groups[column.id]
            PrintedFormLesson(group?.label ?: column.names.first(), group?.questionCount ?: 0)
        }
    }

    private const val FIRST_QUESTION_ROW = 35.0
    private const val SECTION_LETTERS = "ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ"
}
