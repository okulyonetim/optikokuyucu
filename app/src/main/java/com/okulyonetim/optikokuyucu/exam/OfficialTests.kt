package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.text.TurkishText

/**
 * Decides which official test (Türkçe, Matematik …) each answer area of a form is.
 *
 * LGS and İOKBS weigh every test differently, so this mapping decides the score. The name the
 * teacher typed on the form counts; ids such as "answers-3" only say in which order the areas were
 * added. That order is used just for areas without a recognisable name, because such forms were
 * made after the LGS booklet.
 */
internal object OfficialTests {
    const val TURKCE = "turkce"
    const val INKILAP = "inkilap"
    const val DIN = "din"
    const val YABANCI = "yabanci"
    const val MATEMATIK = "matematik"
    const val FEN = "fen"
    const val SOSYAL = "sosyal"

    /** In the order of the LGS booklet. */
    val LGS = listOf(TURKCE, INKILAP, DIN, YABANCI, MATEMATIK, FEN)
    val IOKBS = listOf(TURKCE, MATEMATIK, FEN, SOSYAL)

    fun of(type: ExamScoringType): List<String>? = when (type) {
        ExamScoringType.LGS -> LGS
        ExamScoringType.IOKBS -> IOKBS
        ExamScoringType.NORMAL, ExamScoringType.SINGLE_SUBJECT, ExamScoringType.CUSTOM -> null
    }

    /** Area id to official test. Areas that belong to none of [tests] are left out. */
    fun assign(areaIds: Iterable<String>, tests: List<String>, names: ExamLessonNames): Map<String, String> {
        val areas = areaIds.distinct()
        val named = areas.associateWith { area -> names.typedName(area)?.let(::testNamed) ?: testNamed(area) }
        val result = LinkedHashMap<String, String>()
        areas.forEach { area -> named[area]?.takeIf { it in tests }?.let { result[area] = it } }

        tests.filter { it !in result.values }.forEach { test ->
            val substitute = SUBSTITUTES[test] ?: return@forEach
            areas.filter { named[it] == substitute }.forEach { result[it] = test }
        }

        if (tests == LGS) {
            val taken = result.values.toSet()
            areas.filter { named[it] == null }.forEach { area ->
                positionOf(area)?.let(LGS::getOrNull)?.takeIf { it !in taken }?.let { result[area] = it }
            }
        }
        return result
    }

    /** Names of the tests [type] needs but [document] lacks; such an exam gets nets but no score. */
    fun missingOnForm(type: ExamScoringType, document: DesignerDocument): List<String> {
        val tests = of(type) ?: return emptyList()
        val areas = document.components.filterIsInstance<QuestionGroupComponent>().map(ExamLessonNames::lessonIdOf)
        return missing(tests, assign(areas, tests, ExamLessonNames.from("", document))).map(::examLessonDisplayName)
    }

    /** Sosyal Bilgiler for İnkılap and the other way round; null when a test has no other name. */
    fun substituteOf(test: String): String? = SUBSTITUTES[test]

    fun missing(tests: List<String>, assigned: Map<String, String>): List<String> =
        tests.filter { it !in assigned.values }

    /** True when the form really has the six LGS tests with their official question counts. */
    fun isLgsForm(questionIds: Iterable<String>, names: ExamLessonNames): Boolean {
        val areaOfQuestion = questionIds.map(String::trim).filter(String::isNotBlank).distinct()
            .map { questionLessonPrefix(it) ?: return false }
        val areas = areaOfQuestion.distinct()
        // A typed name that is no LGS lesson (Kimya, Coğrafya) means another exam of the same size.
        if (areas.any { area -> names.typedName(area)?.let { testNamed(it) == null } == true }) return false
        val tests = assign(areas, LGS, names)
        return areaOfQuestion.groupingBy { tests[it] }.eachCount() == LGS_QUESTION_COUNTS
    }

    /**
     * True when the areas are the six LGS lessons and nothing else, whatever their question counts:
     * a trial exam of grade 5, 6 or 7. Every lesson must be known by its name, not by its position.
     */
    fun hasLgsTests(areaIds: Iterable<String>, names: ExamLessonNames): Boolean {
        val areas = areaIds.distinct()
        return areas.size == LGS.size &&
            areas.all { area -> testNamed(names.typedName(area) ?: area) != null } &&
            missing(LGS, assign(areas, LGS, names)).isEmpty()
    }

    fun hasLgsTests(document: DesignerDocument): Boolean = hasLgsTests(
        document.components.filterIsInstance<QuestionGroupComponent>().map(ExamLessonNames::lessonIdOf),
        ExamLessonNames.from("", document)
    )

    fun testNamed(name: String): String? {
        val key = TurkishText.searchKey(name).filter { it.isLetterOrDigit() }
        return when {
            // Before Türkçe: "T.C. İnkılap Tarihi ve Atatürkçülük" contains "türk" as well.
            "inkilap" in key || "ataturk" in key || key.startsWith("ink") || key.startsWith("tcink") -> INKILAP
            // "Türk Dili" is the lesson, "Türkiye Geneli Deneme Sınavı" is not.
            "turk" in key.replace("turkiye", "") || "edebiyat" in key || key == "tur" -> TURKCE
            "matematik" in key || key.startsWith("mat") -> MATEMATIK
            key.startsWith("fen") -> FEN
            key.startsWith("din") || "ahlak" in key -> DIN
            "yabanci" in key || "foreign" in key || "english" in key || key.startsWith("ing") -> YABANCI
            OTHER_LANGUAGES.any { it in key } -> OTHER_LANGUAGE
            "sosyal" in key -> SOSYAL
            else -> null
        }
    }

    private fun positionOf(area: String): Int? =
        GENERATED_AREA_ID.matchEntire(area.trim())?.groupValues?.get(1)?.toIntOrNull()?.minus(1)

    private val GENERATED_AREA_ID = Regex("^answers?[-_ ]?(\\d+)$", RegexOption.IGNORE_CASE)

    private const val OTHER_LANGUAGE = "diger-dil"
    private val OTHER_LANGUAGES = listOf("almanca", "fransizca", "arapca", "ispanyolca", "italyanca", "rusca")

    /** The same test under another name: grades 5-7 have Sosyal Bilgiler where grade 8 has İnkılap. */
    private val SUBSTITUTES = mapOf(INKILAP to SOSYAL, SOSYAL to INKILAP, YABANCI to OTHER_LANGUAGE)

    private val LGS_QUESTION_COUNTS = mapOf<String?, Int>(
        TURKCE to 20, INKILAP to 10, DIN to 10, YABANCI to 10, MATEMATIK to 20, FEN to 20
    )
}
