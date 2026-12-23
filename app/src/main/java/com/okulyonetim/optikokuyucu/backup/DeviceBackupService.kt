package com.okulyonetim.optikokuyucu.backup

import android.content.Context
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamCodec
import com.okulyonetim.optikokuyucu.exam.ExamPaperDeduplication
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.outcome.FileExamOutcomeRepository
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanImageRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.school.SchoolFormOwnershipStore
import com.okulyonetim.optikokuyucu.storage.AtomicFiles
import com.okulyonetim.optikokuyucu.storage.LocalDataRevision
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class BackupSummary(val exams: Int, val papers: Int, val students: Int)

data class RestoreSummary(
    val createdAtEpochMs: Long,
    val newExams: Int,
    val extendedExams: Int,
    val newPapers: Int,
    val newStudents: Int,
    val newForms: Int,
    /** Restored exams that belong to another account and stay hidden until that account signs in. */
    val hiddenExams: Int
)

/**
 * Saves the signed-in account's exams with their sheets, answer keys and forms into one file, and
 * brings them back. Okul Yönetim only receives results, so without this file a lost phone meant lost
 * sheets and keys.
 *
 * Restoring only adds: nothing that already exists on the phone is overwritten or removed.
 */
class DeviceBackupService(context: Context) {
    private val appContext = context.applicationContext
    private val exams = FileExamRepository(appContext)
    private val scans = FileScanRecordRepository(appContext)
    private val images = FileScanImageRepository(appContext)
    private val keys = FileAnswerKeyRepository(appContext)
    private val outcomes = FileExamOutcomeRepository(appContext)
    private val forms = FileDesignerDocumentRepository(appContext)
    private val ownership = SchoolFormOwnershipStore(appContext)

    fun export(output: OutputStream, onProgress: (Int, Int) -> Unit): BackupSummary {
        val visibleExams = exams.list()
        val examIds = visibleExams.mapTo(hashSetOf()) { it.id }
        val scanIds = visibleExams.flatMap { exam -> exam.papers.map { it.scanRecordId } }.distinct()
        val students = folderFiles(BackupArchive.STUDENTS)
        val items = buildList {
            visibleExams.forEach { add(BackupItem(BackupArchive.EXAMS, exams.storedFile(it.id))) }
            scanIds.forEach { id ->
                scans.storedFiles(id).forEach { add(BackupItem(BackupArchive.SCANS, it)) }
                add(BackupItem(BackupArchive.IMAGES, images.storedFile(id)))
            }
            keys.list().filter { it.examId == null || it.examId in examIds }
                .forEach { add(BackupItem(BackupArchive.ANSWER_KEYS, keys.storedFile(it))) }
            examIds.forEach { add(BackupItem(BackupArchive.OUTCOMES, outcomes.storedFile(it))) }
            forms.list().forEach { add(BackupItem(BackupArchive.FORMS, forms.storedFile(it))) }
            students.forEach { add(BackupItem(BackupArchive.STUDENTS, it)) }
            folderFiles(BackupArchive.CLASSES).forEach { add(BackupItem(BackupArchive.CLASSES, it)) }
        }.filter { it.file.isFile }.distinct()

        BackupArchive.write(items, ownership.exportRecords(), System.currentTimeMillis(), output, onProgress)
        return BackupSummary(visibleExams.size, scanIds.size, students.size)
    }

    fun restore(input: InputStream, onProgress: (Int, Int) -> Unit): RestoreSummary {
        val staging = File(appContext.cacheDir, "backup-restore/${UUID.randomUUID()}").apply { mkdirs() }
        try {
            return apply(BackupArchive.unpack(input, staging), onProgress)
        } finally {
            staging.parentFile?.deleteRecursively()
        }
    }

    private fun apply(backup: BackupArchive.Unpacked, onProgress: (Int, Int) -> Unit): RestoreSummary {
        val incomingExams = stagedFiles(backup, BackupArchive.EXAMS).map { ExamCodec.decode(it.readBytes()) }
        val other = BackupArchive.FOLDERS - BackupArchive.EXAMS
        val total = other.sumOf { stagedFiles(backup, it).size } + incomingExams.size
        var done = 0
        val added = other.associateWith { folder ->
            stagedFiles(backup, folder).count { file -> addIfMissing(folder, file).also { onProgress(++done, total) } }
        }
        ownership.importMissing(backup.formOwnership)

        // Exams come last: a paper must never point to a scan that has not been copied yet.
        val visibleBefore = exams.list().mapTo(hashSetOf()) { it.id }
        var newExams = 0
        var extended = 0
        var newPapers = 0
        incomingExams.forEach { incoming ->
            val gained = exams.mergeFromBackup(incoming)
            when {
                gained == null -> newExams += 1
                gained > 0 -> extended += 1
            }
            newPapers += gained ?: incoming.papers.size
            onProgress(++done, total)
        }
        LocalDataRevision.bump()
        val visibleAfter = exams.list().mapTo(hashSetOf()) { it.id }
        return RestoreSummary(
            createdAtEpochMs = backup.createdAtEpochMs,
            newExams = newExams,
            extendedExams = extended,
            newPapers = newPapers,
            newStudents = added.getValue(BackupArchive.STUDENTS),
            newForms = added.getValue(BackupArchive.FORMS),
            hiddenExams = incomingExams.count { it.id !in visibleAfter && it.id !in visibleBefore }
        )
    }

    private fun addIfMissing(folder: String, source: File): Boolean {
        val directory = File(appContext.filesDir, folder).apply { mkdirs() }
        return synchronized(AtomicFiles.lockFor(directory)) {
            val target = File(directory, source.name)
            if (target.exists()) return@synchronized false
            AtomicFiles.writeBytes(target, source.readBytes())
            true
        }
    }

    private fun stagedFiles(backup: BackupArchive.Unpacked, folder: String): List<File> =
        File(backup.root, folder).listFiles().orEmpty().filter(File::isFile)

    private fun folderFiles(folder: String): List<File> =
        File(appContext.filesDir, folder).listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".tmp") }
}

/** Pure merge rule: the phone's own exam settings win, papers missing on the phone are added. */
internal object ExamBackupMerge {
    fun merge(local: Exam, backup: Exam): Exam {
        if (local.templateSelection != backup.templateSelection) return local
        val known = local.papers.mapTo(hashSetOf()) { it.scanRecordId }
        val missing = backup.papers.filter { paper ->
            paper.scanRecordId !in known &&
                ExamPaperDeduplication
                    .matchingPapers(local, paper.studentNumber, paper.className, paper.studentName).isEmpty()
        }
        return if (missing.isEmpty()) local else local.copy(papers = local.papers + missing)
    }
}
