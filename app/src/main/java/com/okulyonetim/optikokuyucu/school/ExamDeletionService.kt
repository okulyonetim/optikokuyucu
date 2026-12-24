package com.okulyonetim.optikokuyucu.school

import android.content.Context
import com.okulyonetim.optikokuyucu.exam.ExamStorageCleaner
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository

enum class CloudDeletion {
    /** No account, or the item never had a cloud copy this account may change. */
    NOT_REQUESTED,
    DONE,
    /** Offline or server error; retried automatically by the background sync. */
    QUEUED
}

/**
 * The one way to delete an exam. The exam list and the exam page used to delete different things: one
 * removed the cloud copy, the other did not, and neither removed the scans.
 */
class ExamDeletionService(context: Context) {
    private val appContext = context.applicationContext
    private val manager = SchoolPortalManager.get(appContext)

    fun delete(examId: String): CloudDeletion {
        val profile = manager.cachedSession()?.profile
        val local = FileExamRepository(appContext).load(examId)
        if (local != null) {
            check(ExamStorageCleaner(appContext).deleteExam(examId)) { "Sınav silinemedi." }
        }
        if (profile == null || !SchoolSyncAccessPolicy.canChangeCloudContent(profile)) {
            return CloudDeletion.NOT_REQUESTED
        }
        return if (manager.deleteExamCloudCopy(examId)) CloudDeletion.DONE else CloudDeletion.QUEUED
    }
}

/**
 * The phone comes first: a form disappears at once, even offline or when the cloud refuses. Its cloud
 * copy is removed when the server answers; until then the form is not downloaded again.
 */
class FormDeletionService(context: Context) {
    private val appContext = context.applicationContext
    private val manager = SchoolPortalManager.get(appContext)

    fun delete(document: DesignerDocument): CloudDeletion {
        val profile = manager.cachedSession()?.profile
        val ownership = SchoolFormOwnershipStore(appContext).ownership(document)
        if (profile != null) {
            require(SchoolContentAccess.canDeleteForm(ownership, profile)) { "Bu formu silme yetkin yok." }
        }
        val cloudId = ownership?.cloudDocumentId.orEmpty()
        if (cloudId.isNotBlank()) manager.markFormDeleted(cloudId)
        check(FileDesignerDocumentRepository(appContext).delete(document.id, document.version)) { "Form dosyası silinemedi." }
        if (profile == null || cloudId.isBlank() || !SchoolSyncAccessPolicy.canChangeCloudContent(profile)) {
            return CloudDeletion.NOT_REQUESTED
        }
        return if (manager.deleteFormCloudCopy(cloudId)) CloudDeletion.DONE else CloudDeletion.QUEUED
    }
}

/** Items deleted on the phone whose cloud copy could not be removed yet. */
internal class PendingCloudDeletionStore(context: Context, prefsName: String) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    @Synchronized
    fun ids(uid: String): Set<String> = prefs.getStringSet(uid, emptySet()).orEmpty().toSet()

    @Synchronized
    fun add(uid: String, id: String) {
        prefs.edit().putStringSet(uid, ids(uid) + id).apply()
    }

    @Synchronized
    fun remove(uid: String, id: String) {
        prefs.edit().putStringSet(uid, ids(uid) - id).apply()
    }

    companion object {
        const val EXAMS = "school-pending-deletions"
        const val FORMS = "school-pending-form-deletions"
    }
}
