package com.okulyonetim.optikokuyucu.school

import android.content.Context
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocumentCodec
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

data class SchoolTemplateSyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val skipped: Int,
    val failures: List<String>
)

internal enum class FormSyncAction { KEEP, UPLOAD, DOWNLOAD }

/** Which copy of an own form is newer; the hashes are of the form content. */
internal object FormSyncPolicy {
    fun decide(
        local: String,
        lastSynced: String?,
        inCloud: Boolean,
        remote: String?,
        deletedInCloud: Boolean
    ): FormSyncAction = when {
        !inCloud -> FormSyncAction.UPLOAD
        local == remote -> FormSyncAction.KEEP
        // Deleted on another phone and not edited here since: sending it would bring it back everywhere.
        deletedInCloud -> if (local == lastSynced) FormSyncAction.KEEP else FormSyncAction.UPLOAD
        // Unchanged here since the last sync, so the cloud copy was edited on another phone.
        remote != null && local == lastSynced -> FormSyncAction.DOWNLOAD
        else -> FormSyncAction.UPLOAD
    }
}

class SchoolTemplateCloudSyncService(
    context: Context,
    private val client: SchoolPortalClient
) {
    private val appContext = context.applicationContext
    private val repository = FileDesignerDocumentRepository(appContext)
    private val ownershipStore = SchoolFormOwnershipStore(appContext)
    private val syncedContent = appContext.getSharedPreferences("school-form-sync", Context.MODE_PRIVATE)

    /**
     * Reads the shared forms once and then writes only the forms that really changed. Every form used to
     * be sent again at each start. [deletedHere] is asked just before a form is stored: it may have been
     * deleted on this phone while the list was on its way.
     */
    fun sync(deletedHere: (cloudId: String) -> Boolean = { false }): SchoolTemplateSyncResult {
        val profile = requireNotNull(client.cachedSession()).profile
        val failures = mutableListOf<String>()
        var uploaded = 0
        var downloaded = 0
        var skipped = 0

        val remote = client.listDocuments(OPTIK_TEMPLATES)
        val remoteById = remote.associateBy { it.id }
        val remoteForms = remote.associate { cloud ->
            cloud.id to runCatching {
                DesignerDocumentCodec.decode(Base64.getDecoder().decode(cloud.text("icerikBase64")))
            }.getOrNull()
        }
        // Own forms whose copy on this phone is kept as it is.
        val settled = mutableSetOf<String>()

        repository.list().forEach { document ->
            var ownership = ownershipStore.ownership(document)
            if (ownership == null && profile.admin) {
                ownership = ownershipStore.claimOwned(document, profile)
            }
            if (ownership?.ownerUid != profile.uid) {
                skipped += 1
                return@forEach
            }
            val cloudId = ownership.cloudDocumentId.ifBlank {
                SchoolSharedDocumentId.forForm(profile.uid, document.id, document.version)
            }
            val cloud = remoteById[cloudId]
            val local = contentHash(document)
            val action = FormSyncPolicy.decide(
                local = local,
                lastSynced = syncedContent.getString(cloudId, null),
                inCloud = cloud != null,
                remote = remoteForms[cloudId]?.let(::contentHash),
                deletedInCloud = cloud?.isDeleted == true
            )
            if (action == FormSyncAction.DOWNLOAD) return@forEach
            settled += cloudId
            // The cloud knows whether another phone shared the form in the meantime.
            val current = ownership.copy(
                cloudDocumentId = cloudId,
                isPublic = cloud?.takeUnless { it.isDeleted }?.isShared ?: ownership.isPublic
            )
            runCatching {
                if (action == FormSyncAction.UPLOAD) {
                    client.upsertDocument(OPTIK_TEMPLATES, cloudId, templatePayload(document, current))
                    uploaded += 1
                }
                if (current != ownership) ownershipStore.put(document, current)
                rememberSynced(cloudId, local)
            }.onFailure { error ->
                failures += "${document.name}: ${error.message ?: "şablon gönderilemedi"}"
            }
        }

        remote.forEach { cloud ->
            if (cloud.isDeleted || cloud.id in settled || deletedHere(cloud.id)) return@forEach
            val ownerUid = cloud.text("sahipUid")
            if (!profile.admin && ownerUid != profile.uid && !cloud.isShared) return@forEach
            val document = remoteForms[cloud.id] ?: run {
                failures += "${cloud.id}: paylaşılan form içeriği okunamadı"
                return@forEach
            }
            val currentOwnership = ownershipStore.ownership(document)
            if (currentOwnership != null && currentOwnership.ownerUid.isNotBlank() && currentOwnership.ownerUid != ownerUid) {
                skipped += 1
                return@forEach
            }
            runCatching { repository.saveFromCloud(document) }
                .onSuccess { stored ->
                    ownershipStore.put(
                        stored,
                        SchoolFormOwnership(
                            ownerUid = ownerUid,
                            ownerName = cloud.text("sahipAdi"),
                            isPublic = cloud.isShared,
                            cloudDocumentId = cloud.id
                        )
                    )
                    rememberSynced(cloud.id, contentHash(document))
                    downloaded += 1
                }
                .onFailure { error -> failures += "${document.name}: ${error.message ?: "cihaza kaydedilemedi"}" }
        }

        return SchoolTemplateSyncResult(uploaded, downloaded, skipped, failures)
    }

    private val FirestoreDocument.isDeleted: Boolean get() = fields["silindi"] as? Boolean == true
    private val FirestoreDocument.isShared: Boolean get() = fields["herkeseAcik"] as? Boolean ?: false

    private fun contentHash(document: DesignerDocument): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(DesignerDocumentCodec.encode(document))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

    private fun rememberSynced(cloudId: String, hash: String) {
        if (syncedContent.getString(cloudId, null) != hash) syncedContent.edit().putString(cloudId, hash).apply()
    }

    fun setPublic(document: DesignerDocument, isPublic: Boolean) {
        val profile = requireNotNull(client.cachedSession()).profile
        require(profile.admin) { "Yalnız admin şablonu herkese açabilir." }
        val ownership = ownershipStore.ownership(document)
            ?: ownershipStore.claimOwned(document, profile)
        val cloudId = ownership.cloudDocumentId.ifBlank {
            SchoolSharedDocumentId.forForm(ownership.ownerUid.ifBlank { profile.uid }, document.id, document.version)
        }
        val next = ownership.copy(isPublic = isPublic, cloudDocumentId = cloudId)
        client.upsertDocument(
            OPTIK_TEMPLATES,
            cloudId,
            templatePayload(document, next)
        )
        ownershipStore.put(document, next)
    }

    /** Permission is checked by [FormDeletionService], while the form and its owner are still known. */
    fun deleteCloudCopy(cloudId: String) {
        client.getDocument(OPTIK_TEMPLATES, cloudId) ?: return
        // Only the flags that change are written; re-sending every decoded field would also
        // rewrite timestamps and unknown value types as plain strings/nulls.
        client.upsertDocument(
            OPTIK_TEMPLATES,
            cloudId,
            mapOf(
                "silindi" to true,
                "herkeseAcik" to false,
                "guncellenmeTarihi" to Instant.now().toString()
            )
        )
    }

    private fun templatePayload(
        document: DesignerDocument,
        ownership: SchoolFormOwnership
    ): Map<String, Any?> {
        val bytes = DesignerDocumentCodec.encode(document)
        require(bytes.size <= MAX_TEMPLATE_BYTES) {
            "Şablon bulut paylaşımı için çok büyük (${bytes.size} bayt)."
        }
        return linkedMapOf(
            "formId" to document.id,
            "formSurumu" to document.version,
            "ad" to document.name,
            "sahipUid" to ownership.ownerUid,
            "sahipAdi" to ownership.ownerName,
            "herkeseAcik" to ownership.isPublic,
            "icerikBase64" to Base64.getEncoder().encodeToString(bytes),
            "kaynak" to "optik-okuyucu",
            "silindi" to false,
            "guncellenmeTarihi" to Instant.now().toString()
        )
    }

    private companion object {
        const val OPTIK_TEMPLATES = "oy_optikSablonlar"
        const val MAX_TEMPLATE_BYTES = 700_000
    }
}

class SchoolExamCatalogSyncService(
    context: Context,
    private val client: SchoolPortalClient
) {
    private val store = SchoolExamCatalogStore(context.applicationContext)

    fun refresh(): List<SchoolExamSummary> {
        val profile = requireNotNull(client.cachedSession()).profile
        val summaries = client.listDocuments(SchoolPortalConfig.TRIAL_EXAMS)
            .asSequence()
            .filter { it.text("kaynak") == "optik-okuyucu" }
            .filter { it.fields["silindi"] as? Boolean != true }
            .mapNotNull { doc ->
                val date = runCatching { LocalDate.parse(doc.text("tarih")) }.getOrNull() ?: return@mapNotNull null
                SchoolExamSummary(
                    id = doc.text("optikSinavId").ifBlank { doc.id },
                    name = doc.text("ad").ifBlank { "Adsız sınav" },
                    schoolName = doc.text("okulAdi"),
                    examDateEpochDay = date.toEpochDay(),
                    ownerUid = doc.text("sahipUid"),
                    ownerName = doc.text("sahipAdi"),
                    isPublic = doc.fields["herkeseAcik"] as? Boolean ?: false
                )
            }
            .filter { SchoolContentAccess.canViewExam(it, profile) }
            .toList()
        store.replace(summaries)
        return summaries
    }

    fun setPublic(examId: String, isPublic: Boolean) {
        val profile = requireNotNull(client.cachedSession()).profile
        require(profile.admin) { "Yalnız admin sınavı herkese açabilir." }
        val current = client.getDocument(SchoolPortalConfig.TRIAL_EXAMS, examId)
            ?: error("Bulut sınav kaydı bulunamadı.")
        client.upsertDocument(
            SchoolPortalConfig.TRIAL_EXAMS,
            current.id,
            mapOf(
                "herkeseAcik" to isPublic,
                "silindi" to false,
                "guncellenmeTarihi" to Instant.now().toString()
            )
        )
        store.list().firstOrNull { it.id == examId }?.let { store.put(it.copy(isPublic = isPublic)) }
    }

    fun delete(examId: String) {
        val profile = requireNotNull(client.cachedSession()).profile
        val current = client.getDocument(SchoolPortalConfig.TRIAL_EXAMS, examId)
            ?: run {
                store.remove(examId)
                return
            }
        val ownerUid = current.text("sahipUid")
        require(profile.admin || (ownerUid.isNotBlank() && ownerUid == profile.uid)) {
            "Bu sınavı silme yetkiniz yok."
        }
        val tombstone = mapOf(
            "silindi" to true,
            "herkeseAcik" to false,
            "guncellenmeTarihi" to Instant.now().toString()
        )
        client.upsertDocument(
            SchoolPortalConfig.TRIAL_EXAMS,
            current.id,
            tombstone
        )
        runCatching {
            client.getDocument(SchoolPortalConfig.TRIAL_RESULTS, examId)?.let { result ->
                client.upsertDocument(
                    SchoolPortalConfig.TRIAL_RESULTS,
                    result.id,
                    tombstone
                )
            }
        }
        store.remove(examId)
    }
}

object SchoolSharedDocumentId {
    fun forForm(ownerUid: String, formId: String, version: Int): String {
        val raw = "$ownerUid|$formId|$version"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        return "${ownerUid.take(24)}-$digest"
    }
}

private fun FirestoreDocument.text(key: String): String = fields[key]?.toString().orEmpty()
