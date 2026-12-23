package com.okulyonetim.optikokuyucu.exam

import android.content.Context
import com.okulyonetim.optikokuyucu.school.SchoolContentAccess
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.storage.AtomicFiles
import java.io.File
import java.security.MessageDigest
import com.okulyonetim.optikokuyucu.storage.LocalDataRevision
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.backup.ExamBackupMerge

internal object ExamTemplateBindingPolicy {
    fun validateUpdate(stored: Exam, incoming: Exam) {
        require(stored.id == incoming.id) { "Sınav kimliği değiştirilemez." }
        require(stored.ownerUid.isBlank() || incoming.ownerUid == stored.ownerUid) {
            "Sınav sahibi değiştirilemez."
        }
        if (stored.templateSelection != incoming.templateSelection) {
            require(stored.papers.isEmpty() && incoming.papers.isEmpty()) {
                "Okunmuş kağıdı bulunan sınavın optik formu değiştirilemez. Önce bağlı kağıtları kaldırın."
            }
        }
    }
}

interface ExamRepository {
    fun save(exam: Exam)
    fun load(id: String): Exam?
    fun list(): List<Exam>
    fun delete(id: String): Boolean

    /**
     * Read-modify-write as one step. The camera thread, the "Güncelle" dialog and cloud sync can all
     * change the same exam; separate load/save calls let the slower one overwrite a paper that the
     * other had just added.
     */
    fun update(id: String, transform: (Exam) -> Exam): Exam {
        val updated = transform(requireNotNull(load(id)) { "Sınav bulunamadı." })
        save(updated)
        return updated
    }
}

/** App-private exam storage; account visibility is enforced before records reach the UI. */
class FileExamRepository(context: Context) : ExamRepository {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, DIRECTORY_NAME).apply { mkdirs() }

    init {
        AtomicFiles.cleanStaleTemporaries(directory)
    }

    override fun save(exam: Exam) = synchronized(AtomicFiles.lockFor(directory)) { saveLocked(exam) }

    override fun update(id: String, transform: (Exam) -> Exam): Exam =
        synchronized(AtomicFiles.lockFor(directory)) { super.update(id, transform) }

    private fun saveLocked(exam: Exam) {
        // Old app versions could link multiple raw scans to the same student. Persist only the
        // newest result per stable student identity from now on.
        val deduplicatedExam = ExamPaperDeduplication.collapse(exam)
        val profile = activeProfile()
        val ownedExam = if (deduplicatedExam.ownerUid.isBlank() && profile != null) {
            deduplicatedExam.copy(ownerUid = profile.uid, ownerDisplayName = profile.displayName)
        } else deduplicatedExam
        if (profile != null && ownedExam.ownerUid.isNotBlank()) {
            require(SchoolContentAccess.canModifyExam(ownedExam, profile)) {
                "Bu sınavı düzenleme yetkiniz yok."
            }
        }

        val destination = fileFor(ownedExam.id)
        if (destination.isFile) {
            val stored = runCatching { ExamCodec.decode(destination.readBytes()) }
                .getOrElse { error -> throw IllegalStateException("Mevcut sınav kaydı okunamadı.", error) }
            if (profile != null && stored.ownerUid.isNotBlank()) {
                require(SchoolContentAccess.canModifyExam(stored, profile)) {
                    "Bu sınavı düzenleme yetkiniz yok."
                }
            }
            ExamTemplateBindingPolicy.validateUpdate(stored, ownedExam)
        }

        AtomicFiles.writeBytes(destination, ExamCodec.encode(ownedExam))
        LocalDataRevision.bump()
    }

    override fun load(id: String): Exam? {
        val file = fileFor(id)
        if (!file.isFile) return null
        return AtomicFiles.readOrNull(file, "Sınav kaydı") { ExamCodec.decode(it) }
            ?.takeIf { it.id == id }
            ?.let(ExamPaperDeduplication::collapse)
    }

    override fun list(): List<Exam> {
        val all = listAllAccounts()
            .sortedWith(
                compareByDescending<Exam> { it.examDateEpochDay }
                    .thenByDescending { it.createdAtEpochMs }
                    .thenBy(TurkishText.ORDER) { it.name }
            )
        val profile = activeProfile() ?: return all
        return all.filter { SchoolContentAccess.canViewExam(it, profile) }
    }

    /**
     * Every exam on the device regardless of the signed-in account. Only for integrity checks (is a
     * form or a scan still used by anyone?), never for showing content.
     */
    internal fun listAllAccounts(): List<Exam> = directory
        .listFiles { file -> file.isFile && file.name.endsWith(FILE_SUFFIX) }
        .orEmpty()
        .mapNotNull { file -> AtomicFiles.readOrNull(file, "Sınav kaydı") { ExamCodec.decode(it) } }
        .map(ExamPaperDeduplication::collapse)

    override fun delete(id: String): Boolean {
        val stored = load(id)
        val profile = activeProfile()
        if (stored != null && profile != null && stored.ownerUid.isNotBlank()) {
            require(SchoolContentAccess.canModifyExam(stored, profile)) {
                "Bu sınavı silme yetkiniz yok."
            }
        }
        val file = fileFor(id)
        return (!file.exists() || file.delete()).also { LocalDataRevision.bump() }
    }

    internal fun storedFile(id: String): File = fileFor(id)

    /**
     * Adds an exam from a backup without the ownership rule of [save]: a backup may contain exams of
     * another account, which stay invisible to this one. Returns the number of papers added to an
     * existing exam, or null when the exam itself was new.
     */
    internal fun mergeFromBackup(incoming: Exam): Int? = synchronized(AtomicFiles.lockFor(directory)) {
        val local = load(incoming.id)
        val merged = if (local == null) incoming else ExamBackupMerge.merge(local, incoming)
        if (merged != local) AtomicFiles.writeBytes(fileFor(incoming.id), ExamCodec.encode(merged))
        if (local == null) null else merged.papers.size - local.papers.size
    }

    private fun activeProfile() =
        runCatching { SchoolPortalManager.get(appContext).cachedSession()?.profile }.getOrNull()

    private fun fileFor(id: String): File = File(directory, keyFor(id) + FILE_SUFFIX)

    private fun keyFor(id: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xFF) }
    }

    private companion object {
        const val DIRECTORY_NAME = "omr-exams"
        const val FILE_SUFFIX = ".omrexam"
    }
}
