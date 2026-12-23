package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import com.okulyonetim.optikokuyucu.exam.outcome.FileExamOutcomeRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanImageRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository

/**
 * Removes exams and papers together with everything that belongs to them. Deleting only the exam
 * file left scans, sheet images and answer keys of children on the phone with no way to reach them.
 */
class ExamStorageCleaner(context: Context) {
    private val appContext = context.applicationContext
    private val exams = FileExamRepository(appContext)
    private val scans = FileScanRecordRepository(appContext)
    private val images = FileScanImageRepository(appContext)
    private val keys = FileAnswerKeyRepository(appContext)
    private val outcomes = FileExamOutcomeRepository(appContext)
    private val confirmations = ExamReviewConfirmationStore(appContext)

    /** Returns false when the exam file itself could not be removed; nothing else is touched then. */
    fun deleteExam(examId: String): Boolean {
        val exam = exams.load(examId)
        if (!exams.delete(examId)) return false
        keys.deleteForExam(examId)
        outcomes.delete(examId)
        deleteScans(exam?.papers.orEmpty().map { it.scanRecordId })
        return true
    }

    /** Deletes scan data that no exam on this device refers to any more. */
    fun deleteScans(scanRecordIds: Collection<String>) {
        if (scanRecordIds.isEmpty()) return
        val stillLinked = exams.listAllAccounts()
            .flatMapTo(hashSetOf()) { exam -> exam.papers.map { it.scanRecordId } }
        val orphans = scanRecordIds.filterNot { it in stillLinked }
        orphans.forEach { id ->
            scans.delete(id)
            images.delete(id)
        }
        confirmations.forget(orphans)
    }
}
