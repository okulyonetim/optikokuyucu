package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerFormTransfer
import com.okulyonetim.optikokuyucu.omr.designer.DesignerStarterTemplates
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.designer.PrintedFormDocuments
import com.okulyonetim.optikokuyucu.omr.designer.isBought
import com.okulyonetim.optikokuyucu.omr.designer.printedForm
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateDefaults
import com.okulyonetim.optikokuyucu.omr.template.ActiveOmrTemplateResolver
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import com.okulyonetim.optikokuyucu.omr.template.FileActiveTemplateSelectionRepository
import com.okulyonetim.optikokuyucu.school.CloudDeletion
import com.okulyonetim.optikokuyucu.school.FormDeletionService
import com.okulyonetim.optikokuyucu.school.SchoolContentAccess
import com.okulyonetim.optikokuyucu.school.SchoolFormOwnershipStore
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.settings.ReadyTemplateVisibilityRepository
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FormLibraryFilter { ALL, READY, SAVED }
private data class PendingReadyDelete(val name: String, val key: String)

@Composable
fun ActiveTemplateScreen(
    onBack: () -> Unit,
    onCreateForm: () -> Unit = {},
    rootTab: Boolean = false
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val appContext = context.applicationContext
    val selectionRepository = remember(context) { FileActiveTemplateSelectionRepository(appContext) }
    val documentRepository = remember(context) { FileDesignerDocumentRepository(appContext) }
    val examRepository = remember(context) { FileExamRepository(appContext) }
    val visibilityRepository = remember(context) { ReadyTemplateVisibilityRepository(appContext) }
    val ownershipStore = remember(context) { SchoolFormOwnershipStore(appContext) }
    val manager = remember(context) { SchoolPortalManager.get(appContext) }
    val profile = LocalSchoolAccount.current?.profile
    val scope = rememberCoroutineScope()
    val starters = remember { DesignerStarterTemplates.all() }

    var savedDocuments by remember { mutableStateOf(documentRepository.list()) }
    var selected by remember { mutableStateOf(selectionRepository.load()) }
    var hiddenReadyKeys by remember { mutableStateOf(visibilityRepository.hiddenKeys()) }
    var status by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(FormLibraryFilter.ALL) }
    var pendingExport by remember { mutableStateOf<DesignerDocument?>(null) }
    var pendingDelete by remember { mutableStateOf<DesignerDocument?>(null) }
    var pendingReadyDelete by remember { mutableStateOf<PendingReadyDelete?>(null) }
    var openPrinted by remember { mutableStateOf<DesignerDocument?>(null) }
    // Outlives the camera app, which can push this one out of memory.
    var teaching by rememberSaveable { mutableStateOf(false) }

    fun refreshForms(message: String = "Form listesi yenilendi.") {
        savedDocuments = documentRepository.list()
        hiddenReadyKeys = visibilityRepository.hiddenKeys()
        status = message
    }

    fun openDocument(document: DesignerDocument, mode: DesignerLibraryOpenMode) {
        // The layout of a bought sheet cannot be edited; it has a page of its own.
        if (document.isBought) {
            openPrinted = document
            return
        }
        DesignerLibraryOpenHandoff.offer(document, mode)
        onCreateForm()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(DesignerFormTransfer.MIME_TYPE)
    ) { uri ->
        val document = pendingExport
        pendingExport = null
        if (uri == null || document == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri, "w").use { output ->
                requireNotNull(output) { "Form çıktı akışı açılamadı." }
                output.write(DesignerFormTransfer.export(document))
                output.flush()
            }
        }.onSuccess {
            status = "${document.name} düzenlenebilir .omrd formu olarak dışa aktarıldı."
            feedback.success("Form dışa aktarıldı.")
        }.onFailure { error ->
            status = "Form dışa aktarılamadı: ${error.message ?: error.javaClass.simpleName}"
            feedback.error(status)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val imported = context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Form dosyası açılamadı." }
                DesignerFormTransfer.import(input.readBytes())
            }
            documentRepository.save(imported)
        }.onSuccess { stored ->
            savedDocuments = documentRepository.list()
            status = "${stored.name} içe aktarıldı · v${stored.version}. Düzenleme ekranı açılıyor."
            feedback.success("Form içe aktarıldı.")
            openDocument(stored, DesignerLibraryOpenMode.EDIT)
        }.onFailure { error ->
            status = "Form içe aktarılamadı: ${error.message ?: error.javaClass.simpleName}"
            feedback.error(status)
        }
    }

    val resolved = ActiveOmrTemplateResolver.resolveOrDefault(
        selection = selected,
        savedDocuments = savedDocuments,
        starterDocuments = starters
    )

    fun choose(selection: ActiveTemplateSelection, name: String) {
        runCatching { selectionRepository.save(selection) }
            .onSuccess {
                selected = selection
                status = "$name aktif form olarak seçildi."
                feedback.success("Aktif form güncellendi.")
            }
            .onFailure { error ->
                status = "Form seçilemedi: ${error.message ?: error.javaClass.simpleName}"
                feedback.error(status)
            }
    }

    fun exportDocument(document: DesignerDocument) {
        pendingExport = document
        exportLauncher.launch(DesignerFormTransfer.fileName(document))
    }

    fun requestDelete(document: DesignerDocument) {
        val currentProfile = profile
        if (currentProfile != null && !SchoolContentAccess.canDeleteForm(ownershipStore.ownership(document), currentProfile)) {
            status = "Bu form başka bir kullanıcıya ait. Silme yetkiniz yok."
            feedback.warning(status)
            return
        }
        val selection = documentSelection(document)
        val linkedExamCount = examRepository.list().count { it.templateSelection == selection }
        if (linkedExamCount > 0) {
            status = "${document.name} $linkedExamCount sınavda kullanılıyor. Önce sınavın optik formunu değiştirin veya sınavı silin."
            feedback.warning(status)
        } else {
            pendingDelete = document
        }
    }

    fun requestReadyDelete(name: String, key: String, selection: ActiveTemplateSelection) {
        if (resolved.selection == selection) {
            status = "$name aktif form. Silmeden önce başka bir formu aktif seçin."
            feedback.warning(status)
            return
        }
        val linkedExamCount = examRepository.list().count { it.templateSelection == selection }
        if (linkedExamCount > 0) {
            status = "$name $linkedExamCount sınavda kullanılıyor. Bu sınavların formunu değiştirdikten sonra silinebilir."
            feedback.warning(status)
            return
        }
        pendingReadyDelete = PendingReadyDelete(name, key)
    }

    fun togglePublic(document: DesignerDocument) {
        val currentProfile = profile
        if (currentProfile?.admin != true) return
        val ownership = ownershipStore.ownership(document)
        val next = !(ownership?.isPublic ?: false)
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) { manager.setTemplatePublic(document, next) }
            }
            outcome.onSuccess {
                refreshForms(if (next) "${document.name} herkese açıldı." else "${document.name} özel yapıldı.")
                feedback.success(status)
            }.onFailure { error ->
                status = "Form paylaşımı değiştirilemedi: ${error.message ?: error.javaClass.simpleName}"
                feedback.error(status)
            }
        }
    }

    val defaultKey = ReadyTemplateVisibilityRepository.defaultKey(
        ActiveOmrTemplateDefaults.selection.templateId,
        ActiveOmrTemplateDefaults.selection.templateVersion
    )
    val readyStarters = starters.filterNot {
        ReadyTemplateVisibilityRepository.starterKey(it.id, it.version) in hiddenReadyKeys
    }
    val readyDefaultVisible = defaultKey !in hiddenReadyKeys
    val locale = Locale("tr", "TR")
    val normalizedQuery = query.trim().lowercase(locale)
    val visibleStarters = readyStarters.filter { document ->
        filter != FormLibraryFilter.SAVED && (
            normalizedQuery.isBlank() ||
                document.name.lowercase(locale).contains(normalizedQuery) ||
                document.id.lowercase(locale).contains(normalizedQuery)
            )
    }
    val defaultVisible = readyDefaultVisible && filter != FormLibraryFilter.SAVED && (
        normalizedQuery.isBlank() || ActiveOmrTemplateDefaults.displayName.lowercase(locale).contains(normalizedQuery)
        )
    val visibleSaved = savedDocuments.filter { document ->
        filter != FormLibraryFilter.READY && (
            normalizedQuery.isBlank() ||
                document.name.lowercase(locale).contains(normalizedQuery) ||
                document.id.lowercase(locale).contains(normalizedQuery) ||
                ownershipStore.ownership(document)?.ownerName?.lowercase(locale)?.contains(normalizedQuery) == true
            )
    }
    val readyCount = (if (readyDefaultVisible) 1 else 0) + readyStarters.size
    val totalCount = readyCount + savedDocuments.size

    fun saveTaught(document: DesignerDocument) {
        runCatching { documentRepository.save(document) }
            .onSuccess { stored ->
                refreshForms("${stored.name} kaydedildi. Sınav oluştururken seçebilirsin.")
                openPrinted = null
                teaching = false
                feedback.success("Form kaydedildi.")
            }
            .onFailure { error -> feedback.error("Form kaydedilemedi: ${error.message ?: error.javaClass.simpleName}") }
    }

    if (teaching) {
        TaughtFormScreen(document = null, canSave = true, onBack = { teaching = false }, onSave = ::saveTaught)
        return
    }
    openPrinted?.takeIf { it.taughtForm != null }?.let { document ->
        TaughtFormScreen(
            document = document,
            canSave = profile?.let { SchoolContentAccess.canModifyForm(ownershipStore.ownership(document), it) } ?: true,
            onBack = { openPrinted = null },
            onSave = ::saveTaught
        )
        return
    }
    openPrinted?.let { document ->
        val saved = savedDocuments.any { it.id == document.id }
        PrintedFormScreen(
            document = document,
            savedName = document.name.takeIf { saved },
            canSave = !saved || profile?.let { SchoolContentAccess.canModifyForm(ownershipStore.ownership(document), it) } ?: true,
            onBack = { openPrinted = null },
            onSave = { name, lessons ->
                runCatching {
                    documentRepository.save(
                        PrintedFormDocuments.zafer(
                            lessons = lessons,
                            id = if (saved) document.id else "printed-${System.currentTimeMillis()}",
                            name = name
                        ).copy(version = document.version.takeIf { saved } ?: 1)
                    )
                }.onSuccess { stored ->
                    refreshForms("${stored.name} kaydedildi. Sınav oluştururken seçebilirsin.")
                    openPrinted = null
                    feedback.success("Form kaydedildi.")
                }.onFailure { error -> feedback.error("Form kaydedilemedi: ${error.message ?: error.javaClass.simpleName}") }
            }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Formlar",
            onBack = onBack.takeUnless { rootTab },
            actions = {
                ProductBarAction(Icons.Rounded.UploadFile, "Form dosyası al") {
                    importLauncher.launch(arrayOf(DesignerFormTransfer.MIME_TYPE, "application/*"))
                }
                ProductBarAction(Icons.Rounded.Refresh, "Yenile") {
                    scope.launch {
                        val outcome = runCatching { withContext(Dispatchers.IO) { manager.syncTemplates() } }
                        refreshForms(
                            outcome.fold(
                                onSuccess = { "Form listesi yenilendi." },
                                onFailure = { "Telefondaki formlar gösteriliyor. ${it.message ?: "Buluta ulaşılamadı."}" }
                            )
                        )
                        feedback.info(status)
                    }
                }
                if (rootTab) ProductThemeToggle()
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
        ) {
            item {
                Column(
                    modifier = Modifier.padding(bottom = OptikSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                ) {
                    ProductPrimaryButton("Yeni form", onCreateForm, Modifier.fillMaxWidth(), Icons.Rounded.Add)
                    ProductListRow(
                        title = "Yayınevi formu tanıt",
                        supporting = "Boş kağıdın fotoğrafından. Zafer LGS formu zaten hazır formlarda.",
                        onClick = { teaching = true },
                        titleMaxLines = 2,
                        leading = { ProductIconBadge(Icons.Rounded.DocumentScanner) }
                    )
                    ProductSearchField(value = query, onValueChange = { query = it }, placeholder = "Form veya sahibi ara")
                    Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                        ProductFilterPill("Tümü", totalCount, filter == FormLibraryFilter.ALL) { filter = FormLibraryFilter.ALL }
                        ProductFilterPill("Hazır", readyCount, filter == FormLibraryFilter.READY) { filter = FormLibraryFilter.READY }
                        ProductFilterPill("Kurum", savedDocuments.size, filter == FormLibraryFilter.SAVED) { filter = FormLibraryFilter.SAVED }
                    }
                }
            }

            if (hiddenReadyKeys.isNotEmpty() && filter != FormLibraryFilter.SAVED) {
                item {
                    TextButton(
                        onClick = {
                            visibilityRepository.restoreAll()
                            hiddenReadyKeys = emptySet()
                            status = "Silinen hazır formlar geri getirildi."
                        }
                    ) {
                        Text("Silinen hazır formları geri getir")
                    }
                }
            }

            if (defaultVisible || visibleStarters.isNotEmpty()) {
                item { ProductSectionTitle("Hazır formlar", Modifier.padding(bottom = OptikSpacing.sm)) }
            }

            val readyRows = visibleStarters.size + if (defaultVisible) 1 else 0
            if (defaultVisible) {
                item {
                    FormRow(
                        name = ActiveOmrTemplateDefaults.displayName,
                        detail = "Her sınavda kullanılabilen varsayılan form",
                        shape = OptikShape.segment(0, readyRows),
                        onDelete = {
                            requestReadyDelete(
                                ActiveOmrTemplateDefaults.displayName,
                                defaultKey,
                                ActiveOmrTemplateDefaults.selection
                            )
                        }
                    )
                }
            }

            itemsIndexed(visibleStarters, key = { _, it -> "starter-${it.id}-${it.version}" }) { index, document ->
                val key = ReadyTemplateVisibilityRepository.starterKey(document.id, document.version)
                FormRow(
                    name = document.name,
                    detail = if (document.printedForm != null) "Hazır basılı, yazdırman gerekmez" else "Düzenlersen kopyası oluşur",
                    printed = document.printedForm != null,
                    shape = OptikShape.segment(index + if (defaultVisible) 1 else 0, readyRows),
                    onPreview = { openDocument(document, DesignerLibraryOpenMode.PREVIEW) },
                    onEdit = { openDocument(document, DesignerLibraryOpenMode.EDIT) },
                    onDelete = { requestReadyDelete(document.name, key, documentSelection(document)) }
                )
            }

            if (visibleSaved.isNotEmpty() || (filter != FormLibraryFilter.READY && savedDocuments.isEmpty())) {
                item {
                    ProductSectionTitle(
                        "Kurum formları",
                        Modifier.padding(top = OptikSpacing.lg, bottom = OptikSpacing.sm),
                        supporting = when {
                            profile == null -> null
                            profile.admin -> "Kurumdaki bütün formlar"
                            else -> "Senin formların ve paylaşılanlar"
                        }
                    )
                }
            }

            if (filter != FormLibraryFilter.READY && savedDocuments.isEmpty() && normalizedQuery.isBlank()) {
                item { ProductEmptyState("Henüz kendi formun yok", "Yeni form düğmesiyle okuluna uygun bir form hazırla.") }
            }

            itemsIndexed(visibleSaved, key = { _, it -> "saved-${it.id}-${it.version}" }) { index, document ->
                val ownership = ownershipStore.ownership(document)
                val canModify = profile?.let { SchoolContentAccess.canModifyForm(ownership, it) } ?: true
                val isPublic = ownership?.isPublic == true
                val owner = when {
                    ownership?.ownerName?.isNotBlank() == true -> ownership.ownerName
                    ownership?.ownerUid?.isNotBlank() == true -> "Başka kullanıcı"
                    else -> "Bu telefonda hazırlandı"
                }
                FormRow(
                    name = document.name,
                    detail = if (isPublic) "$owner, herkese açık" else owner,
                    shape = OptikShape.segment(index, visibleSaved.size),
                    locked = !canModify,
                    printed = document.isBought,
                    onPreview = { openDocument(document, DesignerLibraryOpenMode.PREVIEW) },
                    onEdit = if (canModify) ({ openDocument(document, DesignerLibraryOpenMode.EDIT) }) else null,
                    onExport = if (canModify) ({ exportDocument(document) }) else null,
                    onDelete = if (canModify) ({ requestDelete(document) }) else null,
                    onTogglePublic = if (profile?.admin == true) ({ togglePublic(document) }) else null,
                    public = isPublic
                )
            }

            if (!defaultVisible && visibleStarters.isEmpty() && visibleSaved.isEmpty()) {
                item {
                    ProductEmptyState(
                        title = "Form bulunamadı",
                        body = "Aramayı veya seçimi değiştir."
                    )
                }
            }

            if (status.isNotBlank()) item { ProductNotice(status, Modifier.padding(top = OptikSpacing.md)) }
        }
    }

    pendingReadyDelete?.let { pending ->
        AppConfirmationDialog(
            title = "Hazır form silinsin mi?",
            message = "${pending.name} hazır form listesinden kaldırılacak. Sonradan “Silinen hazır formları geri getir” ile geri alabilirsin.",
            confirmText = "Sil",
            destructive = true,
            onConfirm = {
                visibilityRepository.hide(pending.key)
                hiddenReadyKeys = visibilityRepository.hiddenKeys()
                status = "${pending.name} hazır form listesinden silindi."
                pendingReadyDelete = null
                feedback.success("Hazır form silindi.")
            },
            onDismiss = { pendingReadyDelete = null }
        )
    }

    pendingDelete?.let { document ->
        AppConfirmationDialog(
            title = "Form silinsin mi?",
            message = "${document.name} formların arasından silinecek. Buluttaki kopyası da kaldırılacak.",
            confirmText = "Sil",
            destructive = true,
            onConfirm = {
                val selection = documentSelection(document)
                val wasSelected = selected == selection
                pendingDelete = null
                scope.launch {
                    val outcome = runCatching {
                        withContext(Dispatchers.IO + NonCancellable) { FormDeletionService(appContext).delete(document) }
                    }
                    outcome.onSuccess { cloud ->
                        savedDocuments = documentRepository.list()
                        if (wasSelected) {
                            runCatching { selectionRepository.save(ActiveOmrTemplateDefaults.selection) }
                            selected = ActiveOmrTemplateDefaults.selection
                        }
                        status = if (cloud == CloudDeletion.QUEUED) {
                            "${document.name} telefondan silindi. Buluttaki kopyası bağlantı kurulunca kendiliğinden silinecek."
                        } else {
                            "${document.name} silindi."
                        }
                        feedback.success("Form silindi.")
                    }.onFailure { error ->
                        status = "Form silinemedi: ${error.message ?: error.javaClass.simpleName}"
                        feedback.error(status)
                    }
                }
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

/** Form satırı: dokununca önizleme açılır, diğer işlemler menüdedir. */
@Composable
private fun FormRow(
    name: String,
    detail: String,
    shape: Shape,
    locked: Boolean = false,
    printed: Boolean = false,
    onPreview: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onTogglePublic: (() -> Unit)? = null,
    public: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    fun run(action: () -> Unit): () -> Unit = {
        open = false
        action()
    }
    ProductListRow(
        title = name,
        supporting = detail,
        shape = shape,
        titleMaxLines = 2,
        onClick = onPreview,
        leading = { ProductIconBadge(if (locked) Icons.Rounded.Lock else Icons.Rounded.RadioButtonChecked) },
        trailing = {
            if (onEdit != null || onExport != null || onDelete != null || onTogglePublic != null) {
                Box {
                    ProductBarAction(Icons.Rounded.MoreVert, "Form seçenekleri") { open = true }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = OptikShape.md) {
                        if (printed) {
                            onPreview?.let { ProductMenuItem("Dersler ve soru sayıları", Icons.Rounded.Edit, onClick = run(it)) }
                        } else {
                            onPreview?.let { ProductMenuItem("Önizle", Icons.Rounded.Visibility, onClick = run(it)) }
                            onEdit?.let { ProductMenuItem("Düzenle", Icons.Rounded.Edit, onClick = run(it)) }
                        }
                        onExport?.let { ProductMenuItem("Dosya olarak kaydet", Icons.Rounded.Download, onClick = run(it)) }
                        onTogglePublic?.let {
                            ProductMenuItem(
                                if (public) "Özel yap" else "Herkese aç",
                                if (public) Icons.Rounded.Lock else Icons.Rounded.Public,
                                onClick = run(it)
                            )
                        }
                        onDelete?.let { ProductMenuItem("Sil", Icons.Rounded.DeleteOutline, destructive = true, onClick = run(it)) }
                    }
                }
            }
        }
    )
}

private fun documentSelection(document: DesignerDocument): ActiveTemplateSelection = ActiveTemplateSelection(
    source = ActiveTemplateSource.DESIGNER_DOCUMENT,
    templateId = document.id,
    templateVersion = document.version
)
