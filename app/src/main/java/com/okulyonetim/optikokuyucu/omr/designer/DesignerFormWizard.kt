package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import com.okulyonetim.optikokuyucu.text.TurkishText

data class FormWizardLesson(val name: String, val questionCount: Int)

/** Everything the wizard asks for. Positions and sizes are not part of it; those are calculated. */
data class FormWizardSpec(
    val examPreset: DesignerExamPreset = DesignerExamPreset.CUSTOM,
    val title: String = "",
    val lessons: List<FormWizardLesson>,
    val choices: List<String> = CHOICES.take(4),
    /** 0 leaves the area out. */
    val studentNumberDigits: Int = 4,
    /** 1 leaves the booklet area out. */
    val bookletCount: Int = 1,
    val information: Set<DesignerPersonalizedField> = DEFAULT_INFORMATION,
    val paperSize: DesignerPaperSize = DesignerPaperSize.A4,
    val orientation: DesignerPageOrientation = DesignerPageOrientation.PORTRAIT,
    /** False: every lesson starts at 1, as in LGS and TYT. True: 1..20, 21..40, ... */
    val continuousNumbering: Boolean = false
) {
    val questionCount: Int get() = lessons.sumOf { it.questionCount }

    /** The first thing that has to be corrected, or null. */
    fun issue(): String? = when {
        lessons.isEmpty() -> "En az bir ders ekleyin."
        lessons.any { it.name.isBlank() } -> "Ders adı boş olamaz."
        lessons.any { it.questionCount !in 1..MAX_LESSON_QUESTIONS } ->
            "Bir derste 1–$MAX_LESSON_QUESTIONS soru olabilir."
        else -> null
    }

    companion object {
        const val MAX_LESSON_QUESTIONS = 100
        const val MAX_NUMBER_DIGITS = 11
        const val MAX_BOOKLETS = 4
        val CHOICES = listOf("A", "B", "C", "D", "E")

        /** Offered information fields in the order in which they are printed. */
        val INFORMATION_FIELDS = listOf(
            DesignerPersonalizedField.STUDENT_NAME,
            DesignerPersonalizedField.STUDENT_CLASS,
            DesignerPersonalizedField.STUDENT_NUMBER,
            DesignerPersonalizedField.EXAM_NAME,
            DesignerPersonalizedField.SCHOOL_NAME
        )
        val DEFAULT_INFORMATION = setOf(DesignerPersonalizedField.STUDENT_NAME, DesignerPersonalizedField.STUDENT_CLASS)

        /** Exams with a fixed question distribution, ready to use and still editable. */
        val PRESETS: List<Pair<String, FormWizardSpec>> = listOf(
            "Tek Ders" to FormWizardSpec(lessons = listOf(FormWizardLesson("Matematik", 20))),
            "LGS" to FormWizardSpec(
                examPreset = DesignerExamPreset.LGS,
                title = "LGS Denemesi",
                lessons = listOf(
                    FormWizardLesson("Türkçe", 20),
                    FormWizardLesson("İnkılap Tarihi", 10),
                    FormWizardLesson("Din Kültürü", 10),
                    FormWizardLesson("Yabancı Dil", 10),
                    FormWizardLesson("Matematik", 20),
                    FormWizardLesson("Fen Bilimleri", 20)
                ),
                bookletCount = 2
            ),
            "Bursluluk" to FormWizardSpec(
                examPreset = DesignerExamPreset.SCHOLARSHIP,
                title = "Bursluluk Denemesi",
                lessons = listOf("Türkçe", "Matematik", "Fen Bilimleri", "Sosyal Bilgiler").map { FormWizardLesson(it, 20) },
                bookletCount = 2
            ),
            "TYT" to FormWizardSpec(
                examPreset = DesignerExamPreset.TYT,
                title = "TYT Denemesi",
                lessons = listOf(
                    FormWizardLesson("Türkçe", 40),
                    FormWizardLesson("Sosyal Bilimler", 20),
                    FormWizardLesson("Matematik", 40),
                    FormWizardLesson("Fen Bilimleri", 20)
                ),
                choices = CHOICES,
                bookletCount = 2
            )
        )
    }
}

/** Builds a complete form from a list of lessons. Every part can be edited afterwards. */
object DesignerFormWizard {
    /** Replaces the contents of [base] but keeps its identity. Null when the page is too small. */
    fun build(spec: FormWizardSpec, base: DesignerDocument): DesignerDocument? {
        spec.issue()?.let { throw IllegalArgumentException(it) }
        val single = spec.lessons.size == 1
        val empty = base.copy(
            components = emptyList(),
            visualElements = emptyList(),
            formSpec = base.formSpec.copy(
                examMode = if (single) DesignerExamMode.SINGLE_LESSON else DesignerExamMode.MULTI_LESSON,
                examPreset = spec.examPreset
            )
        )
        var document = DesignerPageGeometry.apply(empty, spec.paperSize, spec.orientation)
        val order = mutableListOf<DesignerItemRef>()
        fun add(component: DesignerOmrComponent) {
            document = document.copy(components = document.components + component)
            order += DesignerItemRef.component(component.id)
        }
        fun add(element: DesignerVisualElement) {
            document = document.copy(visualElements = document.visualElements + element)
            order += DesignerItemRef.visual(element.id)
        }

        if (spec.title.isNotBlank()) add(title(spec.title.trim(), document))
        if (spec.studentNumberDigits > 0) {
            add(DesignerAreaCatalog.createNumberArea(document).copy(digits = spec.studentNumberDigits))
        }
        FormWizardSpec.INFORMATION_FIELDS.filter { it in spec.information }
            .forEach { add(informationLine(it, document)) }
        if (spec.bookletCount > 1) {
            add(DesignerAreaCatalog.createBookletArea(document).copy(choices = FormWizardSpec.CHOICES.take(spec.bookletCount)))
        }
        var nextQuestion = 1
        spec.lessons.forEach { lesson ->
            val id = lessonId(lesson.name, document)
            add(
                DesignerAreaCatalog.createAnswerArea(document).copy(
                    id = id,
                    questionIdPrefix = id,
                    startQuestion = nextQuestion,
                    questionCount = lesson.questionCount,
                    choices = spec.choices,
                    label = lesson.name.trim()
                )
            )
            if (spec.continuousNumbering) nextQuestion += lesson.questionCount
        }
        return DesignerAutoLayout.arrange(document, order)
    }

    private fun title(text: String, document: DesignerDocument): DesignerTextElement {
        val safe = DesignerPageGeometry.safeArea(document.space)
        return DesignerAreaCatalog.createDescriptionArea(document).copy(
            text = text,
            bounds = TemplateRect(safe.left, safe.top, safe.width, TITLE_FONT_SIZE * 1.6),
            fontSize = TITLE_FONT_SIZE,
            alignment = DesignerTextAlignment.CENTER,
            bold = true
        )
    }

    private fun informationLine(field: DesignerPersonalizedField, document: DesignerDocument): DesignerTextElement {
        val element = when (field) {
            DesignerPersonalizedField.STUDENT_NAME -> DesignerAreaCatalog.createStudentNameArea(document)
            DesignerPersonalizedField.STUDENT_CLASS -> DesignerAreaCatalog.createStudentClassArea(document)
            DesignerPersonalizedField.STUDENT_NUMBER -> DesignerAreaCatalog.createStudentNumberTextArea(document)
            DesignerPersonalizedField.EXAM_NAME -> DesignerAreaCatalog.createExamNameArea(document)
            DesignerPersonalizedField.SCHOOL_NAME -> DesignerAreaCatalog.createSchoolNameArea(document)
            DesignerPersonalizedField.STUDENT_IDENTITY_LINE -> error("Sihirbazda kullanılmaz.")
        }
        return element.copy(
            text = field.defaultLabel,
            bounds = element.bounds.copy(width = INFORMATION_WIDTH, height = INFORMATION_HEIGHT)
        )
    }

    /**
     * Readable ids ("matematik") instead of "answers-5": scoring recognises the lessons of LGS and
     * Bursluluk by them, whatever order the teacher puts them in.
     */
    private fun lessonId(name: String, document: DesignerDocument): String {
        val slug = TurkishText.searchKey(name)
            .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }.joinToString("")
            .split('-').filter(String::isNotEmpty).joinToString("-")
            .ifEmpty { "ders" }
        val used = document.components.mapTo(hashSetOf()) { it.id }
        return generateSequence(1) { it + 1 }.map { if (it == 1) slug else "$slug-$it" }.first { it !in used }
    }

    private const val TITLE_FONT_SIZE = 26.0
    private const val INFORMATION_WIDTH = 430.0
    private const val INFORMATION_HEIGHT = 38.0
}
