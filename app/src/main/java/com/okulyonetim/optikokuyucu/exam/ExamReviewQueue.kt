package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.student.StudentNumber

/** One paper a person should look at, with the reasons in plain words. */
data class ExamReviewItem(
    val scanRecordId: String,
    val studentLabel: String,
    val reasons: List<String>,
    /**
     * True when nothing is missing for scoring and the teacher may simply confirm the reading, for
     * example a student who really did mark two choices.
     */
    val canConfirm: Boolean
) {
    /** Changes with the reasons, so a confirmed paper comes back if something new turns up. */
    val signature: String get() = reasons.joinToString("|")
}

object ExamReviewQueue {
    fun build(
        exam: Exam,
        records: List<ScanRecord>,
        answerKeys: List<StoredAnswerKey>,
        report: ExamReport
    ): List<ExamReviewItem> {
        val recordsById = records.associateBy { it.id }
        val rowsById = report.rows.associateBy { it.scanRecordId }
        val examKeys = answerKeys.filter { it.examId == exam.id }
        val missingFrom = exam.participants.isNotEmpty()

        return exam.papers.mapNotNull { link ->
            val row = rowsById[link.scanRecordId] ?: return@mapNotNull null
            val record = recordsById[link.scanRecordId]
            val blocking = mutableListOf<String>()
            val confirmable = mutableListOf<String>()

            if (record == null) {
                blocking += "Tarama kaydı bulunamadı"
            } else {
                when {
                    row.studentNumber.isBlank() -> blocking += "Öğrenci numarası okunamadı"
                    row.studentName.isBlank() -> confirmable += "${row.studentNumber} numarası öğrenci listesinde yok"
                    missingFrom && exam.participants.none { it.matches(exam, link) } ->
                        confirmable += "Bu sınavın katılımcı listesinde değil"
                }
                val bindings = OmrRecognitionBindingsResolver.fromRecord(record)
                val read = bindings.studentNumber(record).orEmpty()
                val places = bindings.studentNumberGridId?.let(record::grid)?.columns?.size ?: 0
                if (row.studentNumber in StudentNumber.withoutFilledZeros(read, places)) {
                    confirmable += "Kağıtta $read yazıyor, ${row.studentNumber} numaralı öğrenci sayıldı"
                }
                if (row.status == ExamReportRowStatus.NO_ANSWER_KEY && examKeys.isNotEmpty()) {
                    val hasBookletArea = bindings.bookletGridId != null
                    blocking += if (hasBookletArea && row.bookletCode.isBlank()) {
                        "Kitapçık türü okunamadı"
                    } else {
                        "${row.bookletCode.ifBlank { "Bu" }} kitapçığının cevap anahtarı yok"
                    }
                }
                row.suspicious?.takeIf { it > 0 }?.let { blocking += "$it şüpheli işaret" }
                row.doubleMark?.takeIf { it > 0 }?.let { confirmable += "$it soruda birden fazla işaret" }
            }

            val reasons = blocking + confirmable
            if (reasons.isEmpty()) return@mapNotNull null
            ExamReviewItem(
                scanRecordId = link.scanRecordId,
                studentLabel = row.studentName.ifBlank {
                    row.studentNumber.takeIf(String::isNotBlank)?.let { "Öğrenci $it" } ?: "İsimsiz Öğrenci"
                },
                reasons = reasons,
                canConfirm = blocking.isEmpty()
            )
        }.sortedBy { it.canConfirm }
    }

    private fun ExamParticipant.matches(exam: Exam, link: ExamPaperLink): Boolean =
        ExamPaperDeduplication.matchingPapers(exam, studentNumber, className, studentName)
            .any { it.scanRecordId == link.scanRecordId }
}

/** Remembers which papers the teacher has looked at and accepted as they are. */
class ExamReviewConfirmationStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isConfirmed(item: ExamReviewItem): Boolean =
        item.canConfirm && prefs.getString(item.scanRecordId, null) == item.signature

    fun confirm(item: ExamReviewItem) {
        require(item.canConfirm) { "Eksik bilgisi olan kağıt onaylanamaz." }
        prefs.edit().putString(item.scanRecordId, item.signature).apply()
    }

    fun forget(scanRecordIds: Collection<String>) {
        prefs.edit().apply { scanRecordIds.forEach(::remove) }.apply()
    }

    private companion object {
        const val PREFS_NAME = "omr-review-confirmations"
    }
}
