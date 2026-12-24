package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import com.okulyonetim.optikokuyucu.camera.LiveOmrReadResult
import com.okulyonetim.optikokuyucu.omr.results.FileScanImageRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.results.LiveScanRecorder
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.results.StoredScanImage
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.template.OmrTemplate
import com.okulyonetim.optikokuyucu.storage.AppLog
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository

/** A sheet read by the camera that has not been stored yet. */
data class ScannedSheet(val record: ScanRecord, val image: StoredScanImage?, val repeatedInSession: Boolean)

/** How far the reading of one exam has come. [expected] is 0 when no participants were chosen. */
data class ExamScanProgress(val read: Int, val expected: Int) {
    val label: String get() = if (expected > 0) "$read/$expected okundu" else "$read kağıt okundu"

    companion object {
        fun of(exam: Exam): ExamScanProgress = if (exam.participants.isEmpty()) {
            ExamScanProgress(exam.papers.size, 0)
        } else {
            val missing = ExamPaperDeduplication.participantsWithoutPaper(exam).size
            ExamScanProgress(exam.participants.size - missing, exam.participants.size)
        }
    }
}

sealed interface ScanIntakeResult {
    data class Saved(
        val row: ExamReportRow,
        val reviewReasons: List<String>,
        val progress: ExamScanProgress
    ) : ScanIntakeResult

    /** The student already has a paper; storing the new one needs the teacher's decision. */
    data class AlreadyRead(val sheet: ScannedSheet, val existing: List<ExamPaperLink>) : ScanIntakeResult
}

/** Stores camera sheets in an exam. Safe to call from the camera thread and a worker at once. */
class ExamScanIntake(context: Context, private val examId: String, private val template: OmrTemplate) {
    private val appContext = context.applicationContext
    private val exams = FileExamRepository(appContext)
    private val scans = FileScanRecordRepository(appContext)
    private val images = FileScanImageRepository(appContext)
    private val keys = FileAnswerKeyRepository(appContext)
    private val registrar = ExamPaperRegistrar(exams, FileStudentRosterRepository(appContext))
    private val cleaner = ExamStorageCleaner(appContext)

    fun accept(result: LiveOmrReadResult): ScanIntakeResult {
        val record = LiveScanRecorder.recordOf(template, result)
        val luma = result.canonicalLuma
        val image = if (luma != null && result.canonicalWidth > 0 && result.canonicalHeight > 0) {
            StoredScanImage(record.id, result.canonicalWidth, result.canonicalHeight, luma)
        } else null
        val sheet = ScannedSheet(record, image, result.repeatedInSession)
        val existing = existingPapers(record)
        return if (existing.isEmpty()) store(sheet, emptyList()) else ScanIntakeResult.AlreadyRead(sheet, existing)
    }

    /** Looks the old papers up again: the exam may have changed while the question was on screen. */
    fun replace(sheet: ScannedSheet): ScanIntakeResult.Saved =
        store(sheet, existingPapers(sheet.record).map { it.scanRecordId })

    private fun existingPapers(record: ScanRecord): List<ExamPaperLink> {
        val exam = requireNotNull(exams.load(examId)) { "Sınav bulunamadı." }
        return registrar.existingPapers(exam, record)
    }

    private fun store(sheet: ScannedSheet, replacedIds: List<String>): ScanIntakeResult.Saved {
        val record = sheet.record
        scans.save(record)
        val exam = try {
            registrar.register(examId = examId, record = record, replaceScanRecordIds = replacedIds)
        } catch (error: Throwable) {
            scans.delete(record.id)
            throw error
        }
        sheet.image?.let { image ->
            runCatching { images.save(image) }
                .onFailure { AppLog.warn("ExamScanIntake", "Kağıt görüntüsü saklanamadı", it) }
        }
        cleaner.deleteScans(replacedIds)

        // The camera shows exactly what the report will show, so the two can never disagree.
        val storedKeys = keys.list()
        val single = exam.copy(papers = exam.papers.filter { it.scanRecordId == record.id })
        val report = ExamReportBuilder.build(
            exam = single,
            records = listOf(record),
            answerKeys = storedKeys,
            lessonNames = ExamLessonNames.load(appContext, exam)
        )
        val review = ExamReviewQueue.build(single, listOf(record), storedKeys, report)
        return ScanIntakeResult.Saved(
            row = report.rows.single(),
            reviewReasons = review.flatMap { it.reasons },
            progress = ExamScanProgress.of(exam)
        )
    }
}
