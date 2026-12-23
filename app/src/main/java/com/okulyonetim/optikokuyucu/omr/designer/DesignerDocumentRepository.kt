package com.okulyonetim.optikokuyucu.omr.designer

import android.content.Context
import com.okulyonetim.optikokuyucu.school.SchoolContentAccess
import com.okulyonetim.optikokuyucu.school.SchoolFormOwnershipStore
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.storage.AtomicFiles
import java.io.File
import java.util.Base64
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.FileActiveTemplateSelectionRepository
import com.okulyonetim.optikokuyucu.text.TurkishText

interface DesignerDocumentRepository {
    fun save(document: DesignerDocument): DesignerDocument
    fun load(id: String, version: Int): DesignerDocument?
    fun list(): List<DesignerDocument>
    fun delete(id: String, version: Int): Boolean
}

internal object DesignerDocumentSavePolicy {
    /**
     * A form is edited in place until somebody depends on its geometry. Once it has been printed or
     * chosen for an exam ([isInUse]), moving a bubble in the same version would make the sheets that
     * are already on paper read as wrong answers, so the change is stored as a new version instead.
     */
    fun resolveForSave(
        document: DesignerDocument,
        existing: List<DesignerDocument>,
        immutableBaselines: List<DesignerDocument> = emptyList(),
        isInUse: (DesignerDocument) -> Boolean = { false }
    ): DesignerDocument {
        val stored = existing.firstOrNull { it.id == document.id && it.version == document.version }
        return if (stored != null) {
            if (hasSameGeometry(stored, document) || !isInUse(stored)) {
                document
            } else {
                document.copy(version = existing.filter { it.id == document.id }.maxOf { it.version } + 1)
            }
        } else {
            DesignerTemplateVersioning.resolveForSave(
                document = document,
                existing = existing,
                immutableBaselines = immutableBaselines
            )
        }
    }

    /** Names, texts and pictures may change freely; only what the camera samples counts. */
    fun hasSameGeometry(first: DesignerDocument, second: DesignerDocument): Boolean =
        runCatching {
            DesignerTemplateCompiler.compile(first).copy(version = 1) ==
                DesignerTemplateCompiler.compile(second).copy(version = 1)
        }.getOrDefault(false)
}

/** Remembers which form versions have left the app as a PDF and may therefore exist on paper. */
class FormPrintRegistry(context: Context) {
    private val prefs = context.getSharedPreferences("omr-printed-forms", Context.MODE_PRIVATE)

    fun markPrinted(document: DesignerDocument) {
        prefs.edit().putBoolean(key(document), true).apply()
    }

    fun isPrinted(document: DesignerDocument): Boolean = prefs.getBoolean(key(document), false)

    private fun key(document: DesignerDocument): String = "${document.id}@${document.version}"
}

/** Fully offline repository with account ownership enforced for user-initiated mutations. */
class FileDesignerDocumentRepository(context: Context) : DesignerDocumentRepository {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, DIRECTORY_NAME).apply { mkdirs() }
    private val ownershipStore = SchoolFormOwnershipStore(appContext)
    private val printRegistry = FormPrintRegistry(appContext)

    init {
        AtomicFiles.cleanStaleTemporaries(directory)
    }

    override fun save(document: DesignerDocument): DesignerDocument = persist(document, trustedCloudSync = false)

    /** Cloud sync may materialize another user's public form locally without granting edit ownership. */
    fun saveFromCloud(document: DesignerDocument): DesignerDocument = persist(document, trustedCloudSync = true)

    private fun persist(document: DesignerDocument, trustedCloudSync: Boolean): DesignerDocument =
        synchronized(AtomicFiles.lockFor(directory)) { persistLocked(document, trustedCloudSync) }

    private fun persistLocked(document: DesignerDocument, trustedCloudSync: Boolean): DesignerDocument {
        val existing = listUnscoped()
        if (trustedCloudSync) {
            // An older app version may have moved bubbles inside the same version number. Sheets read
            // on this phone belong to the local geometry, so that one is kept.
            existing.firstOrNull { it.id == document.id && it.version == document.version }
                ?.takeIf { !DesignerDocumentSavePolicy.hasSameGeometry(it, document) && isInUse(it) }
                ?.let { return it }
        }
        val resolved = DesignerDocumentSavePolicy.resolveForSave(
            document = document,
            existing = existing,
            immutableBaselines = DesignerStarterTemplates.all(),
            isInUse = ::isInUse
        )
        val target = fileFor(resolved.id, resolved.version)
        val profile = activeProfile()
        if (!trustedCloudSync && profile != null) {
            val ownership = ownershipStore.ownership(resolved)
            if (target.isFile) {
                require(SchoolContentAccess.canModifyForm(ownership, profile)) {
                    "Bu optik formu düzenleme yetkiniz yok."
                }
            } else if (ownership == null) {
                ownershipStore.claimOwned(resolved, profile)
            } else {
                require(SchoolContentAccess.canModifyForm(ownership, profile)) {
                    "Bu optik formu düzenleme yetkiniz yok."
                }
            }
        }

        val safety = TemplateReadabilityAnalyzer.analyze(resolved)
        require(safety.canSave) {
            val firstError = safety.issues.firstOrNull { it.severity == ReadabilitySeverity.ERROR }
            buildString {
                append("OMR güvenlik kontrolü başarısız: ${safety.errorCount} hata")
                if (firstError != null) append(". ${firstError.message}")
            }
        }

        if (target.isFile) {
            val stored = readDocument(target)
            if (stored == resolved) return resolved
        }

        AtomicFiles.writeBytes(target, DesignerDocumentCodec.encode(resolved))
        if (!trustedCloudSync && resolved.version != document.version) followActiveSelection(document, resolved)
        return resolved
    }

    private fun isInUse(document: DesignerDocument): Boolean =
        printRegistry.isPrinted(document) ||
            FileExamRepository(appContext).listAllAccounts().any { it.templateSelection == selectionOf(document) }

    /** The form chosen for quick scanning follows the edit; exams keep the version they were made with. */
    private fun followActiveSelection(previous: DesignerDocument, next: DesignerDocument) {
        val repository = FileActiveTemplateSelectionRepository(appContext)
        if (repository.load() == selectionOf(previous)) repository.save(selectionOf(next))
    }

    private fun selectionOf(document: DesignerDocument) = ActiveTemplateSelection(
        source = ActiveTemplateSource.DESIGNER_DOCUMENT,
        templateId = document.id,
        templateVersion = document.version
    )

    /** Returns null (and logs) for an unreadable file instead of crashing the screen that opened it. */
    override fun load(id: String, version: Int): DesignerDocument? {
        val file = fileFor(id, version)
        if (!file.isFile) return null
        return readDocument(file)
    }

    private fun readDocument(file: File): DesignerDocument? =
        AtomicFiles.readOrNull(file, "Optik form") { DesignerDocumentCodec.decode(it) }

    override fun list(): List<DesignerDocument> {
        val all = listUnscoped()
        val profile = activeProfile() ?: return all
        return all.filter { document ->
            SchoolContentAccess.canViewForm(ownershipStore.ownership(document), profile)
        }
    }

    private fun listUnscoped(): List<DesignerDocument> = directory.listFiles()
        .orEmpty()
        .asSequence()
        .filter { it.isFile && it.extension == EXTENSION }
        .mapNotNull(::readDocument)
        .sortedWith(compareBy<DesignerDocument, String>(TurkishText.ORDER) { it.name }.thenByDescending { it.version })
        .toList()

    override fun delete(id: String, version: Int): Boolean {
        val document = load(id, version)
        val profile = activeProfile()
        if (document != null && profile != null) {
            require(SchoolContentAccess.canDeleteForm(ownershipStore.ownership(document), profile)) {
                "Bu optik formu silme yetkiniz yok."
            }
        }
        val file = fileFor(id, version)
        val deleted = !file.exists() || file.delete()
        if (deleted && document != null) ownershipStore.remove(document)
        return deleted
    }

    private fun activeProfile() =
        runCatching { SchoolPortalManager.get(appContext).cachedSession()?.profile }.getOrNull()

    internal fun storedFile(document: DesignerDocument): File = fileFor(document.id, document.version)

    private fun fileFor(id: String, version: Int): File {
        require(id.isNotBlank())
        require(version > 0)
        val encodedId = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(id.toByteArray(Charsets.UTF_8))
        return File(directory, "$encodedId-v$version.$EXTENSION")
    }

    private companion object {
        const val DIRECTORY_NAME = "omr-designer-templates"
        const val EXTENSION = "omrd"
    }
}
