package com.okulyonetim.optikokuyucu.school

import android.content.Context
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.student.FileStudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentGender
import com.okulyonetim.optikokuyucu.student.StudentImportSummary
import com.okulyonetim.optikokuyucu.student.StudentRosterEntry
import com.okulyonetim.optikokuyucu.storage.AppLog
import java.util.concurrent.ConcurrentHashMap

data class SchoolClassIdentity(
    val id: String,
    val name: String,
    val gradeLevel: Int?,
    val branch: String
)

data class SchoolDirectorySyncResult(
    val cloudStudents: Int,
    val importedStudents: Int,
    val skippedWithoutNumber: Int,
    val skippedWithoutClass: Int,
    val localSummary: StudentImportSummary
)

enum class SchoolStudentSkipReason {
    WITHOUT_NUMBER,
    WITHOUT_NAME,
    WITHOUT_CLASS
}

data class SchoolStudentMapping(
    val entry: StudentRosterEntry?,
    val skipReason: SchoolStudentSkipReason? = null
)

object SchoolClassParser {
    fun parse(className: String, explicitLevel: Any? = null): Pair<Int?, String> {
        val normalized = className.trim().replace(Regex("\\s+"), " ")
        val match = Regex("^(\\d{1,2})\\s*(?:[-/.]|\\s)?\\s*(.*)$").find(normalized)
        val parsedLevel = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        val explicit = when (explicitLevel) {
            is Number -> explicitLevel.toInt()
            else -> explicitLevel?.toString()?.filter(Char::isDigit)?.toIntOrNull()
        }
        val level = parsedLevel ?: explicit
        val branch = match?.groupValues?.getOrNull(2)
            ?.trim()
            ?.removePrefix("-")
            ?.trim()
            .orEmpty()
        return level to branch
    }
}

object SchoolDirectoryMapper {
    fun schoolClass(doc: FirestoreDocument): SchoolClassIdentity {
        val name = doc.fields["ad"]?.toString().orEmpty().trim()
        val (grade, branch) = SchoolClassParser.parse(name, doc.fields["seviye"])
        return SchoolClassIdentity(doc.id, name, grade, branch)
    }

    fun student(
        doc: FirestoreDocument,
        classes: Map<String, SchoolClassIdentity>,
        updatedAtEpochMs: Long = System.currentTimeMillis()
    ): SchoolStudentMapping {
        val number = SchoolStudentMatch.normalizeStudentNumber(doc.fields["ogrenciNo"]?.toString().orEmpty())
        if (number.isBlank()) return SchoolStudentMapping(null, SchoolStudentSkipReason.WITHOUT_NUMBER)

        val fullName = doc.fields["ogrenciAdi"]?.toString().orEmpty().trim()
        if (fullName.isBlank()) return SchoolStudentMapping(null, SchoolStudentSkipReason.WITHOUT_NAME)

        val classId = doc.fields["sinifId"]?.toString().orEmpty()
        val schoolClass = classes[classId]
        val gradeLevel = schoolClass?.gradeLevel
        if (schoolClass == null || gradeLevel !in 1..12) {
            return SchoolStudentMapping(null, SchoolStudentSkipReason.WITHOUT_CLASS)
        }

        val guardianPhone = listOf("telefon1", "telefon", "telefon2", "telefon3")
            .asSequence()
            .map { key -> doc.fields[key]?.toString().orEmpty().trim() }
            .firstOrNull(String::isNotBlank)
            .orEmpty()

        return SchoolStudentMapping(
            entry = StudentRosterEntry(
                studentNumber = number,
                fullName = fullName,
                gender = StudentGender.fromEschool(doc.fields["cinsiyet"]?.toString().orEmpty()),
                gradeLevel = requireNotNull(gradeLevel),
                branch = schoolClass.branch,
                guardianName = doc.fields["veliAdi"]?.toString().orEmpty().trim(),
                guardianPhone = guardianPhone,
                updatedAtEpochMs = updatedAtEpochMs
            )
        )
    }
}

class SchoolDirectorySyncService(
    private val context: Context,
    private val client: SchoolPortalClient
) {
    fun sync(): SchoolDirectorySyncResult {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireDirectorySync(profile)

        val classDocs = client.listDocuments(SchoolPortalConfig.CLASSES)
        val classes = classDocs.associate { doc ->
            val schoolClass = SchoolDirectoryMapper.schoolClass(doc)
            doc.id to schoolClass
        }
        val studentDocs = client.listDocuments(SchoolPortalConfig.STUDENTS)

        val mapped = studentDocs.map { doc -> doc to SchoolDirectoryMapper.student(doc, classes) }
        val documentIdentities = mapped.mapNotNull { (doc, mapping) ->
            mapping.entry?.let { entry ->
                SchoolStudentDocumentIdentity(
                    studentNumber = entry.studentNumber,
                    gradeLevel = entry.gradeLevel,
                    documentId = doc.id
                )
            }
        }
        SchoolStudentIdentityStore(context.applicationContext).replace(documentIdentities)

        val withoutNumber = mapped.count { it.second.skipReason == SchoolStudentSkipReason.WITHOUT_NUMBER }
        val withoutClass = mapped.count { it.second.skipReason == SchoolStudentSkipReason.WITHOUT_CLASS }
        val visibilityStore = SchoolStudentVisibilityStore(context.applicationContext)
        val entries = mapped.mapNotNull { it.second.entry }
            .filterNot(visibilityStore::isHidden)

        val repository = FileStudentRosterRepository(context.applicationContext)
        val summary = repository.upsertImported(entries)
        return SchoolDirectorySyncResult(
            cloudStudents = studentDocs.size,
            importedStudents = entries.distinctBy { it.identityKey }.size,
            skippedWithoutNumber = withoutNumber,
            skippedWithoutClass = withoutClass,
            localSummary = summary
        )
    }
}

class SchoolPortalManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val store = SchoolSessionStore(appContext)
    val client = SchoolPortalClient(store)
    private val cloudCoordinator = SchoolCloudSyncCoordinator(appContext, client)
    private val pendingExams = PendingCloudDeletionStore(appContext, PendingCloudDeletionStore.EXAMS)
    private val pendingForms = PendingCloudDeletionStore(appContext, PendingCloudDeletionStore.FORMS)
    private val refreshLog = CloudRefreshLog(appContext)
    private val formsDeletedHere: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var nextDeletionAttemptMs = 0L

    fun cachedSession(): SchoolPortalSession? = client.cachedSession()

    fun signIn(username: String, password: String): SchoolPortalSession =
        client.signIn(username, password)

    fun refreshProfile(): SchoolPortalSession = client.refreshProfile()

    fun migrateLegacyAdminContent(): Int {
        val profile = requireNotNull(client.cachedSession()).profile
        return SchoolAccountMigration.claimLegacyAdminExams(appContext, profile)
    }

    fun refreshInstitutionInfo(): SchoolInstitutionInfo =
        SchoolInstitutionSyncService(appContext, client).refresh()

    /** The user is waiting for an answer, so earlier refusals no longer hold anything back. */
    private fun retryNow() {
        client.retryAfterQuota()
        nextDeletionAttemptMs = 0L
    }

    /** True while the daily cloud quota is used up; everything is kept on the phone until it is back. */
    val cloudQuotaUsedUp: Boolean get() = client.quotaUsedUp

    fun syncDirectory(): SchoolDirectorySyncResult {
        retryNow()
        return readStudents()
    }

    /** Reads all students at most twice a day; null when the list on the phone is recent enough. */
    fun syncDirectoryIfDue(): SchoolDirectorySyncResult? {
        val uid = client.cachedSession()?.profile?.uid ?: return null
        val empty = FileStudentRosterRepository(appContext).list().isEmpty()
        return if (empty || refreshLog.isDue(uid, CloudList.STUDENTS)) readStudents() else null
    }

    fun lastDirectorySyncMs(): Long =
        client.cachedSession()?.profile?.uid?.let { refreshLog.lastReadMs(it, CloudList.STUDENTS) } ?: 0L

    private fun readStudents(): SchoolDirectorySyncResult =
        SchoolDirectorySyncService(appContext, client).sync().also { markRead(CloudList.STUDENTS) }

    private fun markRead(list: CloudList) {
        client.cachedSession()?.profile?.uid?.let { refreshLog.markRead(it, list) }
    }

    /** The user pulled the page down: the next look at the shared lists goes to the server. */
    fun expireLists() {
        retryNow()
        client.cachedSession()?.profile?.uid?.let { refreshLog.expire(it, CloudList.FORMS, CloudList.EXAMS) }
    }

    fun syncSubjects(): SchoolSubjectSyncResult =
        SchoolSubjectSyncService(appContext, client).sync()

    /** Sends changed exams right away; [force] sends all of them again. */
    fun syncExamsAndResults(force: Boolean = false): SchoolExamCloudSyncResult? {
        if (force) retryNow()
        flushPendingDeletions()
        return cloudCoordinator.sync(force)
    }

    /** Cheap periodic check used while the app is open. */
    fun syncExamsAndResultsIfDue(): SchoolExamCloudSyncResult? {
        flushPendingDeletions()
        return cloudCoordinator.syncIfDue()
    }

    fun syncTemplates(): SchoolTemplateSyncResult {
        retryNow()
        return readForms()
    }

    fun syncTemplatesIfDue() {
        val uid = client.cachedSession()?.profile?.uid ?: return
        if (refreshLog.isDue(uid, CloudList.FORMS)) readForms()
    }

    private fun readForms(): SchoolTemplateSyncResult {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireTemplateSync(profile)
        flushPendingDeletions()
        return SchoolTemplateCloudSyncService(appContext, client)
            .sync(deletedHere = { it in formsDeletedHere || it in pendingForms.ids(profile.uid) })
            .also { markRead(CloudList.FORMS) }
    }

    fun refreshExamCatalog(): List<SchoolExamSummary> {
        retryNow()
        return readExams()
    }

    fun refreshExamCatalogIfDue() {
        val uid = client.cachedSession()?.profile?.uid ?: return
        if (refreshLog.isDue(uid, CloudList.EXAMS)) readExams()
    }

    private fun readExams(): List<SchoolExamSummary> =
        SchoolExamCatalogSyncService(appContext, client).refresh().also { markRead(CloudList.EXAMS) }

    fun setExamPublic(examId: String, isPublic: Boolean) {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireCloudContentChange(profile)
        retryNow()
        SchoolExamCatalogSyncService(appContext, client).setPublic(examId, isPublic)
    }

    /** Returns false when the server could not be reached; the deletion then stays queued. */
    fun deleteExamCloudCopy(examId: String): Boolean {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireCloudContentChange(profile)
        return deleteInCloud(pendingExams, profile.uid, examId)
    }

    /** From now on this cloud copy is not downloaded again, even by a sync that is already running. */
    internal fun markFormDeleted(cloudId: String) {
        formsDeletedHere += cloudId
    }

    /** Same promise for a form; [cloudId] is the id of its cloud copy. */
    fun deleteFormCloudCopy(cloudId: String): Boolean {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireCloudContentChange(profile)
        return deleteInCloud(pendingForms, profile.uid, cloudId)
    }

    private fun deleteInCloud(queue: PendingCloudDeletionStore, uid: String, id: String): Boolean {
        queue.add(uid, id)
        nextDeletionAttemptMs = 0L
        flushPendingDeletions()
        return id !in queue.ids(uid)
    }

    private fun flushPendingDeletions() {
        val uid = client.cachedSession()?.profile?.uid ?: return
        if (System.currentTimeMillis() < nextDeletionAttemptMs) return
        flush(pendingExams, uid) { SchoolExamCatalogSyncService(appContext, client).delete(it) }
        flush(pendingForms, uid) { SchoolTemplateCloudSyncService(appContext, client).deleteCloudCopy(it) }
    }

    private fun flush(queue: PendingCloudDeletionStore, uid: String, delete: (String) -> Unit) {
        queue.ids(uid).forEach { id ->
            try {
                delete(id)
                queue.remove(uid, id)
            } catch (error: SchoolPortalHttpException) {
                AppLog.warn("CloudSync", "Bulut kopyası silinemedi", error)
                // 4xx will not get better by repeating it (no permission, bad id); drop those.
                if (error.statusCode in 400..499 && error.statusCode !in setOf(401, 408, 429)) {
                    queue.remove(uid, id)
                }
                nextDeletionAttemptMs = System.currentTimeMillis() + DELETION_RETRY_MS
            } catch (error: IllegalArgumentException) {
                AppLog.warn("CloudSync", "Bulut kopyasını silme yetkisi yok", error)
                queue.remove(uid, id)
            } catch (error: Exception) {
                AppLog.warn("CloudSync", "Bulut kopyasını silme işlemi ertelendi", error)
                nextDeletionAttemptMs = System.currentTimeMillis() + DELETION_RETRY_MS
            }
        }
    }

    fun setTemplatePublic(document: DesignerDocument, isPublic: Boolean) {
        val profile = requireNotNull(client.cachedSession()) { "Okul Yönetim oturumu yok." }.profile
        SchoolSyncAccessPolicy.requireCloudContentChange(profile)
        retryNow()
        SchoolTemplateCloudSyncService(appContext, client).setPublic(document, isPublic)
    }

    fun invalidateCloudSync() = cloudCoordinator.invalidate()

    fun signOut() {
        cloudCoordinator.invalidate()
        client.signOut()
    }

    companion object {
        private const val DELETION_RETRY_MS = 60_000L

        @Volatile private var instance: SchoolPortalManager? = null

        fun get(context: Context): SchoolPortalManager = instance ?: synchronized(this) {
            instance ?: SchoolPortalManager(context).also { instance = it }
        }
    }
}
