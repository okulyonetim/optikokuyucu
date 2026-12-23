package com.okulyonetim.optikokuyucu.exam

data class StudentProgressPoint(
    val examName: String,
    val examDateEpochDay: Long,
    /** Net as a share of the questions, 0..100. */
    val percent: Double,
    /** Average of everyone scored in the same exam; shows whether the exam itself was hard. */
    val examAveragePercent: Double
)

object StudentProgress {
    /**
     * Exams differ in length and scoring, so scores cannot be compared directly. Net divided by the
     * number of questions is the one measure that means the same in each of them.
     */
    fun build(results: List<Pair<Exam, Pair<ExamReport, ExamReportRow>>>): List<StudentProgressPoint> =
        results.mapNotNull { (exam, reportAndRow) ->
            val (report, row) = reportAndRow
            val percent = netPercent(row) ?: return@mapNotNull null
            StudentProgressPoint(
                examName = exam.name,
                examDateEpochDay = exam.examDateEpochDay,
                percent = percent,
                examAveragePercent = report.rows.mapNotNull(::netPercent).average()
            )
        }.sortedBy { it.examDateEpochDay }

    private fun netPercent(row: ExamReportRow): Double? {
        val net = row.net ?: return null
        val questions = listOfNotNull(row.correct, row.wrong, row.blank, row.suspicious).sum()
        return if (questions == 0) null else (net * 100.0 / questions).coerceIn(0.0, 100.0)
    }
}
