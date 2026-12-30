package com.okulyonetim.optikokuyucu.school

import android.content.Context
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamCodec
import com.okulyonetim.optikokuyucu.exam.ExamLessonNames
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.OfficialTests
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.scoring.AnswerKeyCodec
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.storage.LocalDataRevision
import java.security.MessageDigest
import org.json.JSONObject

/**
 * Pure fingerprint of everything that determines one exam's cloud copy.
 *
 * It hashes the stored form of the exam, so a new setting (scoring type, booklet count, ...) can no
 * longer be forgotten here and leave outdated scores in Okul Yönetim. Raw scans are immutable; only
 * their ids (part of the exam) and the teacher's corrections can change a result.
 */
object SchoolCloudFingerprint {
    /** Raise when LGS/İOKBS scores change for unchanged data; 3 = tests with another question count are scaled. */
    private const val OFFICIAL_TESTS_RULE = 3

    fun ofExam(
        exam: Exam,
        keys: List<StoredAnswerKey>,
        manualAnswers: Map<String, Map<String, String>>,
        lessonNames: ExamLessonNames = ExamLessonNames.Default
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ExamCodec.encode(exam))
        keys.filter { it.examId == exam.id }
            .sortedWith(compareBy({ it.templateId }, { it.templateVersion }, { it.variantValue.orEmpty() }))
            .forEach { digest.update(AnswerKeyCodec.encode(it)) }
        manualAnswers.toSortedMap().forEach { (recordId, answers) ->
            digest.update("$recordId|${answers.toSortedMap()}".toByteArray(Charsets.UTF_8))
        }
        digest.update(lessonNames.toString().toByteArray(Charsets.UTF_8))
        // Exams with official weights only: their uploaded scores must follow a change of the rule.
        if (lessonNames.hasLgsLayout || lessonNames.hasLgsTests || OfficialTests.of(exam.scoringConfiguration.type) != null) {
            digest.update("official-tests-$OFFICIAL_TESTS_RULE".toByteArray(Charsets.UTF_8))
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
    }
}

/**
 * Decides when a background check may touch the disk and the network.
 *
 * While sheets are being scanned the data changes every few seconds. Uploading after each sheet
 * competes with the camera, so the gate waits until the data has been quiet for one check, but never
 * longer than [maxWaitMs], and pauses after a failure instead of hammering an unreachable server.
 */
class CloudSyncGate(
    private val maxWaitMs: Long = 90_000L,
    private val retryDelayMs: Long = 60_000L
) {
    private var completedRevision: Long? = null
    private var seenRevision: Long? = null
    private var changedAtMs = 0L
    private var retryNotBeforeMs = 0L

    fun shouldRun(revision: Long, nowMs: Long): Boolean {
        if (revision == completedRevision || nowMs < retryNotBeforeMs) return false
        if (seenRevision == null) {
            seenRevision = revision
            return true
        }
        if (revision != seenRevision) {
            val firstChange = seenRevision == completedRevision
            seenRevision = revision
            if (firstChange) changedAtMs = nowMs
            return nowMs - changedAtMs >= maxWaitMs
        }
        return true
    }

    fun onSuccess(revision: Long) {
        completedRevision = revision
        seenRevision = revision
        retryNotBeforeMs = 0L
    }

    fun onFailure(nowMs: Long) {
        retryNotBeforeMs = nowMs + retryDelayMs
    }
}

/** Uploads only the exams whose own data changed since their last successful upload. */
class SchoolCloudSyncCoordinator(
    context: Context,
    private val client: SchoolPortalClient
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gate = CloudSyncGate()

    /** Periodic call; returns null when there was nothing to do. */
    @Synchronized
    fun syncIfDue(): SchoolExamCloudSyncResult? {
        val revision = LocalDataRevision.current()
        if (!gate.shouldRun(revision, System.currentTimeMillis())) return null
        return sync(force = false)
    }

    /** Immediate check after a user action; [force] re-uploads exams even when nothing changed. */
    @Synchronized
    fun sync(force: Boolean): SchoolExamCloudSyncResult? {
        // Read before the work starts: a change made during the upload must trigger another round.
        val revision = LocalDataRevision.current()
        return try {
            val result = uploadChangedExams(force)
            if (result == null || result.failures.isEmpty()) {
                gate.onSuccess(revision)
            } else {
                gate.onFailure(System.currentTimeMillis())
            }
            result
        } catch (error: Throwable) {
            gate.onFailure(System.currentTimeMillis())
            throw error
        }
    }

    private fun uploadChangedExams(force: Boolean): SchoolExamCloudSyncResult? {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        val stored = readFingerprints(profile.uid)
        val keys = FileAnswerKeyRepository(appContext).list()
        val scans = FileScanRecordRepository(appContext)
        val exams = FileExamRepository(appContext).list()
        val current = exams
            .filter { it.ownerUid.isBlank() || SchoolContentAccess.canModifyExam(it, profile) }
            .associateWith { exam ->
                SchoolCloudFingerprint.ofExam(
                    exam = exam,
                    keys = keys,
                    manualAnswers = exam.papers
                        .associate { it.scanRecordId to scans.manualAnswers(it.scanRecordId) }
                        .filterValues { it.isNotEmpty() },
                    lessonNames = ExamLessonNames.load(appContext, exam)
                )
            }
        val changed = current.filter { (exam, fingerprint) -> force || stored[exam.id] != fingerprint }
        if (changed.isEmpty()) return null

        val result = SchoolExamCloudSyncService(appContext, client).sync(changed.keys.toList())
        val uploaded = changed
            .filterKeys { it.id !in result.failedExamIds }
            .entries.associate { (exam, fingerprint) -> exam.id to fingerprint }
        writeFingerprints(profile.uid, (stored + uploaded).filterKeys { id -> exams.any { it.id == id } })
        return result
    }

    @Synchronized
    fun invalidate() {
        prefs.edit().clear().apply()
    }

    /** Fingerprints belong to one account; another account on the same phone uploads its own copy. */
    private fun readFingerprints(uid: String): Map<String, String> = runCatching {
        val json = JSONObject(prefs.getString(KEY_PREFIX + uid, null) ?: return emptyMap())
        json.keys().asSequence().associateWith(json::getString)
    }.getOrDefault(emptyMap())

    private fun writeFingerprints(uid: String, values: Map<String, String>) {
        prefs.edit().putString(KEY_PREFIX + uid, JSONObject(values).toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "school-cloud-sync"
        const val KEY_PREFIX = "exam-fingerprints:"
    }
}
