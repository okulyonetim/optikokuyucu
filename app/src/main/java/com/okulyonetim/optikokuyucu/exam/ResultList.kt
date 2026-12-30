package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.text.TurkishText
import kotlin.math.round

/** Right and wrong answers and the net of one lesson or of the whole paper. Averages have decimals. */
data class ResultListCounts(val correct: Double, val wrong: Double, val net: Double)

data class ResultListRow(
    /** Place inside this list; null while the paper has no final score. */
    val rank: Int?,
    val name: String,
    val className: String,
    /** One entry per lesson of the list; null when the paper has no result for it. */
    val lessons: List<ResultListCounts?>,
    val score: Double?,
    val total: ResultListCounts?
)

/**
 * The list that is pinned to the notice board: students in order of their score, right, wrong and
 * net of every lesson beside each other, score and total, and the averages in the last line.
 */
data class ResultList(
    val school: String,
    val title: String,
    val lessons: List<String>,
    val scoreLabel: String,
    /** Only needed when students of several classes are mixed. */
    val showsClass: Boolean,
    /** One lesson is the total itself. */
    val showsTotal: Boolean,
    val rows: List<ResultListRow>,
    val lessonAverages: List<ResultListCounts?>,
    val scoreAverage: Double?,
    val totalAverage: ResultListCounts?,
    val notes: List<String>
) {
    companion object {
        /** [title] replaces the automatic heading when it is not blank. */
        fun of(
            report: ExamReport,
            rows: List<ExamReportRow>,
            selectedLessonIds: Set<String> = emptySet(),
            title: String = ""
        ): ResultList {
            val lessonIds = lessonOrder(report, rows).filter { selectedLessonIds.isEmpty() || it in selectedLessonIds }
            val ranks = ranks(rows)
            val listed = rows.map { row ->
                val scores = row.lessons.associateBy { it.lessonId }
                ResultListRow(
                    rank = ranks[row.scanRecordId],
                    name = row.studentName.ifBlank {
                        row.studentNumber.takeIf(String::isNotBlank)?.let { "Öğrenci $it" } ?: "İsimsiz"
                    },
                    className = row.className,
                    lessons = lessonIds.map { id ->
                        scores[id]?.let { ResultListCounts(it.correct.toDouble(), it.wrong.toDouble(), it.net) }
                    },
                    score = row.points,
                    total = if (row.correct == null || row.wrong == null || row.net == null) null
                    else ResultListCounts(row.correct.toDouble(), row.wrong.toDouble(), row.net)
                )
            }
            return ResultList(
                school = report.schoolName.trim().uppercase(TurkishText.LOCALE),
                title = title.trim().ifBlank { titleOf(report, rows) }.uppercase(TurkishText.LOCALE),
                lessons = lessonIds.map(report::lessonName),
                scoreLabel = when (report.scoringType) {
                    ExamScoringType.LGS -> "LGS Puanı"
                    ExamScoringType.IOKBS -> "İOKBS Puanı"
                    else -> "Puan"
                },
                showsClass = classesOf(rows).size > 1,
                showsTotal = lessonIds.size != 1 || rows.any { it.lessons.size > 1 },
                rows = listed,
                lessonAverages = lessonIds.indices.map { index -> average(listed.mapNotNull { it.lessons[index] }) },
                scoreAverage = listed.mapNotNull { it.score }.averageOrNull(),
                totalAverage = average(listed.mapNotNull { it.total }),
                notes = listOfNotNull(
                    "Sırası yazılmayan öğrencinin kağıdı kontrol bekliyor.".takeIf { listed.any { row -> row.rank == null } },
                    "LGS puanı tahminidir, resmî MEB sonucu değildir.".takeIf { report.scoringType == ExamScoringType.LGS },
                    "Bursluluk puanı bu sınava girenlere göre hesaplanır, resmî MEB sonucu değildir."
                        .takeIf { report.scoringType == ExamScoringType.IOKBS }
                )
            )
        }

        /** "7. SINIF ZAFER DENEME SONUÇLARI" */
        fun titleOf(report: ExamReport, rows: List<ExamReportRow>): String {
            val listed = classesOf(rows)
            val grades = listed.mapNotNull(::gradeOf).distinct().sorted()
            var name = report.examName.trim()
            // The class is written in front, so "7. Sınıf" inside the exam name would appear twice.
            GRADE_IN_NAME.find(name)?.takeIf { it.groupValues[1].toInt() in grades }?.let { name = name.removeRange(it.range) }
            name = name.replace(Regex("\\s+"), " ").trim(' ', '-', '–', ',')
            val ending = "Sonuçları".takeUnless { TurkishText.searchKey(name).contains("sonuc") }
            return listOfNotNull(classLabel(listed, classesOf(report.rows)), name, ending)
                .filter(String::isNotBlank).joinToString(" ").uppercase(TurkishText.LOCALE)
        }

        private fun classLabel(listed: List<String>, all: List<String>): String? {
            val grades = listed.map { gradeOf(it) }.distinct()
            return when {
                listed.isEmpty() -> null
                grades.singleOrNull() != null -> {
                    val grade = grades.single()
                    // A part of the grade is named by its classes, a whole grade by its number.
                    if (all.filter { gradeOf(it) == grade }.all { it in listed }) "$grade. sınıf"
                    else enumerate(listed) + if (listed.size == 1) " sınıfı" else " sınıfları"
                }
                null in grades -> listed.singleOrNull()?.let { "$it sınıfı" }
                else -> enumerate(grades.filterNotNull().sorted().map(Int::toString)) + ". sınıflar"
            }
        }

        private fun enumerate(names: List<String>): String =
            if (names.size == 1) names.single() else names.dropLast(1).joinToString(", ") + " ve " + names.last()

        private fun classesOf(rows: List<ExamReportRow>): List<String> =
            rows.map { it.className.trim() }.filter(String::isNotBlank).distinct().sortedWith(TurkishText.CLASS_ORDER)

        private fun gradeOf(className: String): Int? = className.takeWhile(Char::isDigit).toIntOrNull()

        /** Türkçe, Matematik, Fen, Sosyal, Din, language; other lessons follow in the order of the form. */
        private fun lessonOrder(report: ExamReport, rows: List<ExamReportRow>): List<String> =
            rows.flatMap { row -> row.lessons.map { it.lessonId } }.distinct().sortedBy { id ->
                LESSON_ORDER.indexOf(OfficialTests.testNamed(report.lessonName(id))).takeIf { it >= 0 } ?: LESSON_ORDER.size
            }

        /** Equal scores share a place, as in the ranking of the exam page. */
        private fun ranks(rows: List<ExamReportRow>): Map<String, Int> {
            val scores = rows.filter { it.status == ExamReportRowStatus.SCORED }
                .mapNotNull { row -> row.points?.let { row.scanRecordId to round(it * 100) } }
            return scores.associate { (id, score) -> id to scores.count { it.second > score } + 1 }
        }

        private fun average(counts: List<ResultListCounts>): ResultListCounts? = if (counts.isEmpty()) null else ResultListCounts(
            correct = counts.map { it.correct }.average(),
            wrong = counts.map { it.wrong }.average(),
            net = counts.map { it.net }.average()
        )

        private fun List<Double>.averageOrNull(): Double? = takeIf { it.isNotEmpty() }?.average()

        private val LESSON_ORDER = listOf(
            OfficialTests.TURKCE, OfficialTests.MATEMATIK, OfficialTests.FEN, OfficialTests.INKILAP,
            OfficialTests.SOSYAL, OfficialTests.DIN, OfficialTests.YABANCI
        )
        private val GRADE_IN_NAME = Regex("\\b(\\d{1,2})\\s*\\.?\\s*[sS][ıiIİ][nN][ıiIİ][fF](?:[lL][aA][rR])?(?!\\p{L})")
    }
}

/** How the rows are spread over the pages; the averages take one more line on the last page. */
internal data class ResultListPages(val rowHeight: Float, val sizes: List<Int>) {
    companion object {
        /** One page as long as the lines stay readable, otherwise pages that are equally full. */
        fun of(rowCount: Int, height: Float): ResultListPages {
            val lines = rowCount + 1
            if (height / lines >= MIN_ROW) return ResultListPages((height / lines).coerceAtMost(MAX_ROW), listOf(rowCount))
            val perPage = (height / PAGED_ROW).toInt()
            val pages = (lines + perPage - 1) / perPage
            val sizes = List(pages) { index -> lines * (index + 1) / pages - lines * index / pages }
            return ResultListPages((height / sizes.max()).coerceAtMost(MAX_ROW), sizes.dropLast(1) + (sizes.last() - 1))
        }

        const val MIN_ROW = 13f
        const val MAX_ROW = 29f
        const val PAGED_ROW = 17f
    }
}
