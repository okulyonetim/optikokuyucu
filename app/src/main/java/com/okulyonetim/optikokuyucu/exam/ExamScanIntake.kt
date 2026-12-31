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
import com.okulyonetim.optikokuyucu.student.StudentNumber
import com.okulyonetim.optikokuyucu.text.TurkishText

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
    ) : ScanIntakeResult {
        /** The number could not be read or belongs to nobody; the paper is stored, but without a student. */
        val lacksStudent: Boolean get() = row.studentName.isBlank()
    }

    /** The student already has a paper; storing the new one needs the teacher's decision. */
    data class AlreadyRead(val sheet: ScannedSheet, val existing: List<ExamPaperLink>) : ScanIntakeResult
}

/** Whom a paper without a readable number can be given to. */
data class ScanStudentChoices(
    /** Students of this exam whose paper has not been read yet. */
    val expected: List<ExamParticipant>,
    /** The rest of the school; only shown while searching. */
    val others: List<ExamParticipant>
) {
    val isEmpty: Boolean get() = expected.isEmpty() && others.isEmpty()

    fun matching(query: String): List<ExamParticipant> {
        val text = query.trim()
        if (text.isEmpty()) return expected
        fun List<ExamParticipant>.found() = filter {
            TurkishText.matches(it.studentName, text) || TurkishText.matches(it.className, text) || StudentNumber.normalize(it.studentNumber).startsWith(text)
        }
        return (expected.found() + others.found()).distinctBy { it.className to it.studentNumber }
    }
}

/** Stores camera sheets in an exam. Safe to call from the camera thread and a worker at once. */
class ExamScanIntake(context: Context, private val examId: String, private val template: OmrTemplate) {
    private val appContext = context.applicationContext
    private val exams = FileExamRepository(appContext)
    private val scans = FileScanRecordRepository(appContext)
    private val images = FileScanImageRepository(appContext)
    private val keys = FileAnswerKeyRepository(appContext)
    private val roster = FileStudentRosterRepository(appContext)
    private val registrar = ExamPaperRegistrar(exams, roster)
    private val cleaner = ExamStorageCleaner(appContext)
    private val nameless = NamelessSheets()

    fun accept(result: LiveOmrReadResult): ScanIntakeResult {
        val record = LiveScanRecorder.recordOf(template, result)
        val luma = result.canonicalLuma
        val image = if (luma != null && result.canonicalWidth > 0 && result.canonicalHeight > 0) {
            StoredScanImage(record.id, result.canonicalWidth, result.canonicalHeight, luma)
        } else null
        val sheet = ScannedSheet(record, image, result.repeatedInSession)
        val existing = existingPapers(record)
        if (existing.isNotEmpty()) return ScanIntakeResult.AlreadyRead(sheet, existing)
        // While the teacher picks the student, the sheet often leaves the picture and is read once more.
        val again = nameless.seenBefore(record)?.let { id -> requireNotNull(exams.load(examId)).paperForScan(id) }
        if (again != null) return ScanIntakeResult.AlreadyRead(sheet.copy(repeatedInSession = true), listOf(again))
        return store(sheet, emptyList()).also { if (it.lacksStudent) nameless.remember(record) }
    }

    fun studentChoices(): ScanStudentChoices {
        val exam = requireNotNull(exams.load(examId)) { "Sınav bulunamadı." }
        val expected = ExamPaperDeduplication.participantsWithoutPaper(exam)
        fun key(number: String, name: String) = StudentNumber.normalize(number) to TurkishText.searchKey(name)
        val participants = exam.participants.map { key(it.studentNumber, it.studentName) }.toSet()
        val others = roster.list()
            .filter { it.fullName.isNotBlank() && it.className.isNotBlank() && it.studentNumber.isNotBlank() && key(it.studentNumber, it.fullName) !in participants }
            .map { ExamParticipant(it.studentNumber, it.fullName, it.className) }
            .filter { ExamPaperDeduplication.matchingPapers(exam, it.studentNumber, it.className, it.studentName).isEmpty() }
            .sortedWith(compareBy<ExamParticipant, String>(TurkishText.CLASS_ORDER) { it.className }.thenBy(TurkishText.ORDER) { it.studentName })
        // Without a list of participants every student of the school may sit the exam.
        return if (exam.participants.isEmpty()) ScanStudentChoices(others, emptyList()) else ScanStudentChoices(expected, others)
    }

    /** Gives a stored paper to the student the teacher picked. */
    fun assign(scanRecordId: String, student: ExamParticipant): ScanIntakeResult.Saved {
        val exam = exams.update(examId) { exam ->
            ExamPaperMetadataEditor.update(
                exam = exam,
                scanRecordId = scanRecordId,
                studentName = student.studentName,
                className = student.className,
                studentNumber = student.studentNumber,
                bookletCode = requireNotNull(exam.paperForScan(scanRecordId)) { "Bu kağıt artık sınavda değil." }.bookletCode
            )
        }
        return savedAs(exam, requireNotNull(scans.load(scanRecordId)) { "Kağıdın okuması bulunamadı." })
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
        return savedAs(exam, record)
    }

    private fun savedAs(exam: Exam, record: ScanRecord): ScanIntakeResult.Saved {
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

/** Recognises a sheet without a student number when it comes before the camera again shortly after. */
internal class NamelessSheets(private val clock: () -> Long = System::currentTimeMillis) {
    private class Seen(val id: String, val answers: Map<String, String>, var at: Long)

    private val sheets = mutableListOf<Seen>()

    @Synchronized
    fun remember(record: ScanRecord) {
        sheets += Seen(record.id, answersOf(record), clock())
    }

    /** Two pupils can have the same answers, so only a sheet of the last moments counts. */
    @Synchronized
    fun seenBefore(record: ScanRecord): String? {
        val answers = answersOf(record)
        val now = clock()
        return sheets.lastOrNull { seen ->
            now - seen.at < SAME_SHEET_MS && answers.keys == seen.answers.keys &&
                answers.count { (question, answer) -> seen.answers[question] != answer } <= answers.size / QUESTIONS_PER_SLIP
        }?.also { it.at = now }?.id
    }

    private fun answersOf(record: ScanRecord): Map<String, String> = record.answers.associate { it.questionId to "${it.state} ${it.selectedChoice}" }

    private companion object {
        const val SAME_SHEET_MS = 45_000L
        const val QUESTIONS_PER_SLIP = 20
    }
}
