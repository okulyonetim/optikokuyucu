package com.okulyonetim.optikokuyucu.school

import android.content.Context
import com.okulyonetim.optikokuyucu.exam.ExamStorageCleaner
import com.okulyonetim.optikokuyucu.exam.FileExamRepository

enum class ExamCloudDeletion {
    /** No account, or the exam never had a cloud copy this account may change. */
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

    fun delete(examId: String): ExamCloudDeletion {
        val profile = manager.cachedSession()?.profile
        val local = FileExamRepository(appContext).load(examId)
        if (local != null) {
            check(ExamStorageCleaner(appContext).deleteExam(examId)) { "Sınav silinemedi." }
        }
        if (profile == null || !SchoolSyncAccessPolicy.canChangeCloudContent(profile)) {
            return ExamCloudDeletion.NOT_REQUESTED
        }
        return if (manager.deleteExamCloudCopy(examId)) ExamCloudDeletion.DONE else ExamCloudDeletion.QUEUED
    }
}

/** Exams deleted on the phone whose cloud copy could not be removed yet. */
internal class PendingExamDeletionStore(context: Context) {
    private val prefs = context.getSharedPreferences("school-pending-deletions", Context.MODE_PRIVATE)

    @Synchronized
    fun ids(uid: String): Set<String> = prefs.getStringSet(uid, emptySet()).orEmpty().toSet()

    @Synchronized
    fun add(uid: String, examId: String) {
        prefs.edit().putStringSet(uid, ids(uid) + examId).apply()
    }

    @Synchronized
    fun remove(uid: String, examId: String) {
        prefs.edit().putStringSet(uid, ids(uid) - examId).apply()
    }
}
