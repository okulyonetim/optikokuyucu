package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.text.TurkishText

/**
 * Names of the lessons of one exam, taken from the labels the teacher typed on the form.
 *
 * Lesson ids are technical ("answers-1"). They used to be translated with a fixed LGS table, so the
 * first area of every form was reported as "Türkçe" even when the teacher had called it Matematik.
 * The table is now applied only to forms that really have the LGS question layout.
 */
data class ExamLessonNames(
    private val labels: Map<String, String> = emptyMap(),
    private val lgsLayout: Boolean = true
) {
    fun nameOf(lessonId: String): String {
        labels[lessonId]?.let { return it }
        val number = GENERATED_AREA_ID.matchEntire(lessonId.trim())?.groupValues?.get(1)
        return if (number != null && !lgsLayout) "Ders $number" else examLessonDisplayName(lessonId)
    }

    /** What the teacher typed on the form for this area; null for unnamed areas and unknown forms. */
    internal fun typedName(areaId: String): String? = labels[areaId]

    /**
     * Names for a report whose lessons are official tests. A test that the form calls differently
     * ("Sosyal Bilgiler" in place of İnkılap) keeps the name the teacher knows.
     */
    internal fun forTests(testOfArea: Map<String, String>): ExamLessonNames {
        val renamed = testOfArea.entries.mapNotNull { (area, test) ->
            typedName(area)?.takeIf { name -> OfficialTests.testNamed(name).let { it != null && it != test } }?.let { test to it }
        }
        return if (renamed.isEmpty()) this else copy(labels = labels + renamed)
    }

    /** An exam on such a form gets an LGS score even when it is stored as a normal exam. */
    internal val hasLgsLayout: Boolean get() = lgsLayout

    /** The same for a form with the six LGS lessons in other question counts. */
    internal val hasLgsTests: Boolean get() = OfficialTests.hasLgsTests(labels.keys, this)

    companion object {
        /** Used where the form is unknown; keeps the readable names of built-in lesson ids. */
        val Default = ExamLessonNames()

        private val GENERATED_AREA_ID = Regex("^answers?[-_ ]?(\\d+)(?:-copy\\d+)?$", RegexOption.IGNORE_CASE)
        private val GENERIC_LABEL = Regex("^(ders|cevaplar|sorular|genel)?\\s*\\d*$")

        fun from(exam: Exam, document: DesignerDocument?): ExamLessonNames = from(exam.subjectName, document)

        fun from(subjectName: String, document: DesignerDocument?): ExamLessonNames {
            val groups = document?.components.orEmpty().filterIsInstance<QuestionGroupComponent>()
            val lessonIds = groups.map(::lessonIdOf).distinct()
            val subject = subjectName.trim()
            val labels = LinkedHashMap<String, String>()
            groups.forEach { group ->
                val label = group.label.trim()
                if (!GENERIC_LABEL.matches(TurkishText.searchKey(label))) labels.putIfAbsent(lessonIdOf(group), label)
            }
            if (subject.isNotBlank() && lessonIds.size <= 1) {
                labels[lessonIds.singleOrNull() ?: GENERAL_LESSON_ID] = subject
            }
            val questionIds = groups.flatMap { group ->
                List(group.questionCount) { offset ->
                    DesignerTemplateCompiler.questionReadId(group, group.startQuestion + offset)
                }
            }
            return ExamLessonNames(
                labels = labels,
                lgsLayout = OfficialTests.isLgsForm(questionIds, Default)
            )
        }

        fun load(context: Context, exam: Exam): ExamLessonNames = from(exam, loadDocument(context, exam))

        private fun loadDocument(context: Context, exam: Exam): DesignerDocument? {
            val selection = exam.templateSelection
            if (selection.source != ActiveTemplateSource.DESIGNER_DOCUMENT) return null
            return FileDesignerDocumentRepository(context).load(selection.templateId, selection.templateVersion)
                ?: DesignerStarterTemplates.all().firstOrNull {
                    it.id == selection.templateId && it.version == selection.templateVersion
                }
        }

        fun lessonIdOf(group: QuestionGroupComponent): String =
            group.questionIdPrefix.trim().ifBlank { GENERAL_LESSON_ID }
    }
}

internal const val GENERAL_LESSON_ID = "genel"

/** Label under a chart bar. A trailing number is kept, otherwise "Ders 1" and "Ders 2" look the same. */
internal fun shortLessonName(name: String): String {
    val number = name.takeLastWhile(Char::isDigit)
    val base = name.dropLast(number.length).trim()
    val short = SHORT_LESSON_NAMES.entries.firstOrNull { base.startsWith(it.key, ignoreCase = true) }?.value
        ?: base.take(5).trim()
    return listOf(short, number).filter(String::isNotEmpty).joinToString(" ")
}

private val SHORT_LESSON_NAMES = mapOf(
    "Türkçe" to "Tür",
    "İnkılap" to "İnk",
    "Din" to "Din",
    "Yabancı" to "Yab",
    "Matematik" to "Mat",
    "Fen" to "Fen",
    "Sosyal" to "Sos"
)
