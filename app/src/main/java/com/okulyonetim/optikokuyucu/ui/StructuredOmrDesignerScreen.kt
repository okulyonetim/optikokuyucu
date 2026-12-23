package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAlignment
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaCatalog
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAreaKind
import com.okulyonetim.optikokuyucu.omr.designer.DesignerArrangement
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAutoLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerConflicts
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDistribution
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocumentEditor
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDraft
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDraftStore
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditSafety
import com.okulyonetim.optikokuyucu.omr.designer.DesignerEditorLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerExamMode
import com.okulyonetim.optikokuyucu.omr.designer.DesignerExamPreset
import com.okulyonetim.optikokuyucu.omr.designer.DesignerFormSpec
import com.okulyonetim.optikokuyucu.omr.designer.DesignerImageElement
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItemKind
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItemRef
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageGeometry
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageOrientation
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPaperSize
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTextElement
import com.okulyonetim.optikokuyucu.omr.designer.FileDesignerDocumentRepository
import com.okulyonetim.optikokuyucu.omr.designer.NumericGridComponent
import com.okulyonetim.optikokuyucu.omr.designer.QuestionGroupComponent
import com.okulyonetim.optikokuyucu.omr.designer.SingleChoiceComponent
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val DRAFT_AUTOSAVE_DELAY_MS = 1_000L

@Suppress("UNUSED_PARAMETER")
@Composable
fun StructuredOmrDesignerScreen(openCvReady: Boolean, onBack: () -> Unit, onOpenAdvanced: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val feedback = LocalAppFeedback.current
    val repository = remember(context) { FileDesignerDocumentRepository(context.applicationContext) }
    val openRequest = remember { DesignerLibraryOpenHandoff.consume() }
    val initialDocument = remember(openRequest) {
        openRequest?.document ?: DesignerPageGeometry.apply(
            DesignerDocument(
                id = "form-${System.currentTimeMillis()}",
                version = 1,
                name = "Yeni Optik Form",
                formSpec = DesignerFormSpec()
            )
        )
    }
    val editor = remember(initialDocument.id, initialDocument.version) { DesignerEditorState(initialDocument) }
    val document = editor.document
    var formName by remember(initialDocument.id, initialDocument.version) {
        mutableStateOf(if (openRequest == null) "" else initialDocument.name)
    }
    var libraryMode by remember(openRequest) {
        mutableStateOf(openRequest?.mode ?: DesignerLibraryOpenMode.EDIT)
    }
    var status by remember { mutableStateOf("") }
    var showAreaPicker by remember { mutableStateOf(false) }
    var showWizard by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<List<DesignerItemRef>>(emptyList()) }
    var multiSelect by remember { mutableStateOf(false) }
    var workspaceDirectDragActive by remember { mutableStateOf(false) }
    var editingExistingId by remember { mutableStateOf<String?>(null) }

    var numberDraft by remember { mutableStateOf<NumericGridComponent?>(null) }
    var numberPatternText by remember { mutableStateOf("") }
    var answerDraft by remember { mutableStateOf<QuestionGroupComponent?>(null) }
    var answerPatternText by remember { mutableStateOf("") }
    var bookletDraft by remember { mutableStateOf<SingleChoiceComponent?>(null) }
    var bookletPatternText by remember { mutableStateOf("") }
    var descriptionDraft by remember { mutableStateOf<DesignerTextElement?>(null) }
    var imageEditorOpen by remember { mutableStateOf(false) }
    var imageDraft by remember { mutableStateOf<DesignerImageElement?>(null) }

    // Autosave: the editor keeps the document in memory only, so edits are mirrored to a draft
    // file shortly after every change and offered back if the process was killed before saving.
    val draftStore = remember(context) { DesignerDraftStore(context.applicationContext) }
    val draftOwnerKey = remember(context) {
        runCatching { SchoolPortalManager.get(context.applicationContext).cachedSession()?.profile?.uid }
            .getOrNull()
            .orEmpty()
    }
    var baselineDocument by remember(initialDocument.id, initialDocument.version) { mutableStateOf(initialDocument) }
    var baselineName by remember(initialDocument.id, initialDocument.version) {
        mutableStateOf(if (openRequest == null) "" else initialDocument.name)
    }
    // A brand-new form has nothing on disk yet, even while it still equals its starting state.
    var storedOnce by remember(initialDocument.id, initialDocument.version) { mutableStateOf(openRequest != null) }
    var draftChecked by remember { mutableStateOf(false) }
    var restorableDraft by remember { mutableStateOf<DesignerDraft?>(null) }

    LaunchedEffect(draftStore, draftOwnerKey) {
        val found = withContext(Dispatchers.IO) { draftStore.load(draftOwnerKey) }
        // A draft is only worth offering for a brand-new form or for the same form being reopened.
        if (found != null && (openRequest == null || found.document.id == initialDocument.id)) {
            restorableDraft = found
        }
        draftChecked = true
    }

    LaunchedEffect(document, formName, draftChecked, restorableDraft) {
        if (!draftChecked || restorableDraft != null) return@LaunchedEffect
        if (document == baselineDocument && formName == baselineName) return@LaunchedEffect
        delay(DRAFT_AUTOSAVE_DELAY_MS)
        val snapshot = DesignerDraft(
            ownerKey = draftOwnerKey,
            formName = formName,
            document = document,
            savedAtEpochMs = System.currentTimeMillis()
        )
        withContext(Dispatchers.IO) { runCatching { draftStore.save(snapshot) } }
    }

    restorableDraft?.let { draft ->
        val savedAt = remember(draft.savedAtEpochMs) {
            SimpleDateFormat("d MMMM HH:mm", Locale("tr", "TR")).format(Date(draft.savedAtEpochMs))
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Kaydedilmemiş çalışma bulundu") },
            text = {
                Text(
                    "“${draft.formName.ifBlank { draft.document.name }}” formunda $savedAt tarihinde " +
                        "otomatik saklanmış, kaydedilmemiş değişiklikler var. Geri yüklensin mi?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editor.restart(draft.document)
                    formName = draft.formName
                    libraryMode = DesignerLibraryOpenMode.EDIT
                    restorableDraft = null
                    status = "Kaydedilmemiş çalışma geri yüklendi."
                    feedback.info(status)
                }) { Text("Geri yükle") }
            },
            dismissButton = {
                TextButton(onClick = {
                    restorableDraft = null
                    runCatching { draftStore.clear() }
                }) { Text("Sil") }
            }
        )
    }

    if (libraryMode == DesignerLibraryOpenMode.PREVIEW) {
        DesignerDocumentPreviewScreen(
            document = document.copy(name = formName.trim().ifBlank { document.name }),
            openCvReady = openCvReady,
            onBack = onBack,
            onEdit = {
                libraryMode = DesignerLibraryOpenMode.EDIT
                selection = emptyList()
                status = "Düzenleme modu açıldı."
                feedback.info(status)
            }
        )
        return
    }

    fun clearEditing() {
        editingExistingId = null
        numberDraft = null
        numberPatternText = ""
        answerDraft = null
        answerPatternText = ""
        bookletDraft = null
        bookletPatternText = ""
        descriptionDraft = null
        imageDraft = null
        imageEditorOpen = false
    }

    fun warn(message: String) {
        status = message
        feedback.warning(message)
    }

    /** Applies a change only when every touched item stays inside the usable page. */
    fun applyCandidate(
        candidate: DesignerDocument,
        items: List<DesignerItemRef>,
        successText: String,
        notifySuccess: Boolean = true
    ): Boolean {
        val issue = items.firstNotNullOfOrNull { item ->
            val bounds = DesignerItems.placementBounds(candidate, item)
                ?: return@firstNotNullOfOrNull "Öğe form üzerinde bulunamadı. Değişiklik uygulanmadı."
            DesignerEditSafety.placementIssue(candidate, bounds)
        } ?: "Öğe form alanına sığmıyor veya geçerli OMR geometrisi oluşturmuyor. Boyutu/konumu düzeltin.".takeIf {
            items.any { it.kind == DesignerItemKind.COMPONENT } &&
                runCatching { DesignerTemplateCompiler.compile(candidate) }.isFailure
        }
        if (issue != null) {
            warn(issue)
            return false
        }
        editor.edit(candidate)
        status = successText
        if (notifySuccess) feedback.success(successText)
        return true
    }

    fun changePage(
        paperSize: DesignerPaperSize = document.formSpec.paperSize,
        orientation: DesignerPageOrientation = document.formSpec.orientation
    ) {
        if (paperSize == document.formSpec.paperSize && orientation == document.formSpec.orientation) return
        val page = "${paperSize.displayName} ${orientation.displayName.lowercase(TurkishText.LOCALE)}"
        val changed = DesignerAutoLayout.changePage(document, paperSize, orientation)
        if (changed == null) {
            val fitting = DesignerAutoLayout.firstFittingPage(orientation) { size, turned ->
                DesignerAutoLayout.changePage(document, size, turned)
            }
            warn("Form $page sayfaya sığmıyor, sayfa değiştirilmedi." + fittingPageHint(fitting))
            return
        }
        editor.edit(changed)
        selection = emptyList()
        status = if (DesignerItems.all(changed).isEmpty()) "Sayfa $page yapıldı." else "Sayfa $page yapıldı, alanlar yeni sayfaya yerleştirildi."
        feedback.info(status)
    }

    fun rearrange() {
        val arranged = DesignerAutoLayout.arrange(document)
        if (arranged == null) {
            warn("Alanlar bu sayfaya üst üste gelmeden sığmıyor. Daha büyük kağıt seçin veya soru sayısını azaltın.")
            return
        }
        editor.edit(arranged)
        selection = emptyList()
        status = "Alanlar yeniden yerleştirildi. Beğenmezsen geri al."
        feedback.success(status)
    }

    fun saveDocument() {
        val name = formName.trim()
        if (name.isBlank()) {
            warn("Form adı zorunludur.")
            return
        }
        val candidate = document.copy(name = name)
        val compileError = runCatching { DesignerTemplateCompiler.compile(candidate) }.exceptionOrNull()
        if (compileError != null) {
            warn("Form kaydedilemedi: Bir veya daha fazla öğe form alanına sığmıyor.")
            return
        }
        DesignerConflicts.find(candidate, DesignerTemplateCompiler.compile(candidate))
            .firstOrNull { it.blocking }
            ?.let { conflict ->
                warn("Form kaydedilemedi: ${conflict.message}")
                return
            }
        runCatching {
            repository.save(candidate)
        }.onSuccess { stored ->
            editor.onStored(stored)
            formName = stored.name
            baselineDocument = stored
            baselineName = stored.name
            storedOnce = true
            runCatching { draftStore.clear() }
            status = formSavedMessage(stored, previousVersion = candidate.version)
            feedback.success(status)
        }.onFailure { error ->
            status = "Kaydetme hatası: ${error.message ?: error.javaClass.simpleName}"
            feedback.error(status)
        }
    }

    fun storeComponent(component: com.okulyonetim.optikokuyucu.omr.designer.DesignerOmrComponent) {
        val existing = editingExistingId
        val candidate = if (existing == null) {
            document.copy(components = document.components + component)
        } else {
            runCatching { DesignerDocumentEditor.replaceComponent(document, component) }
                .getOrElse { error ->
                    status = "Alan güncellenemedi: ${error.message ?: error.javaClass.simpleName}"
                    feedback.error(status)
                    return
                }
        }
        val target = listOf(DesignerItemRef.component(component.id))
        if (applyCandidate(candidate, target, if (existing == null) "Alan eklendi." else "Alan güncellendi.")) {
            selection = target
            clearEditing()
        }
    }

    fun storeVisual(element: com.okulyonetim.optikokuyucu.omr.designer.DesignerVisualElement) {
        val existing = editingExistingId
        val candidate = if (existing == null) {
            document.copy(visualElements = document.visualElements + element)
        } else {
            document.copy(visualElements = document.visualElements.map { if (it.id == element.id) element else it })
        }
        val target = listOf(DesignerItemRef.visual(element.id))
        if (applyCandidate(candidate, target, if (existing == null) "Alan eklendi." else "Alan güncellendi.")) {
            selection = target
            clearEditing()
        }
    }

    if (showWizard) {
        FormWizardScreen(
            base = document,
            onCancel = { showWizard = false },
            onComplete = { built, suggestedName ->
                showWizard = false
                editor.edit(built)
                selection = emptyList()
                if (formName.isBlank()) formName = suggestedName
                status = "Form oluşturuldu. İstediğiniz alanı seçip değiştirebilirsiniz."
                feedback.success(status)
            }
        )
        return
    }

    numberDraft?.let { draft ->
        NumberAreaEditorScreen(
            document,
            draft,
            numberPatternText,
            { numberDraft = it },
            { text ->
                numberPatternText = text
                DesignerAreaCatalog.parseNumberPattern(text)?.let { numberDraft = numberDraft?.copy(values = it) }
            },
            { clearEditing() },
            { storeComponent(it) }
        )
        return
    }

    answerDraft?.let { draft ->
        AnswerAreaEditorScreen(
            document,
            draft,
            answerPatternText,
            { answerDraft = it },
            { text ->
                answerPatternText = text
                DesignerAreaCatalog.parseAnswerPattern(text)?.let { answerDraft = answerDraft?.copy(choices = it) }
            },
            { clearEditing() },
            { storeComponent(it) }
        )
        return
    }

    bookletDraft?.let { draft ->
        BookletAreaEditorScreen(
            document,
            draft,
            bookletPatternText,
            { bookletDraft = it },
            { text ->
                bookletPatternText = text
                DesignerAreaCatalog.parseBookletPattern(text)?.let { bookletDraft = bookletDraft?.copy(choices = it) }
            },
            { clearEditing() },
            { storeComponent(it) }
        )
        return
    }

    descriptionDraft?.let { draft ->
        DescriptionAreaEditorScreen(
            document,
            draft,
            { descriptionDraft = it },
            { clearEditing() },
            { storeVisual(it) }
        )
        return
    }

    if (imageEditorOpen) {
        ImageAreaEditorScreen(
            document,
            imageDraft,
            { imageDraft = it },
            { clearEditing() },
            { storeVisual(it) }
        )
        return
    }

    fun nextDuplicateId(sourceId: String, visual: Boolean): String {
        var n = 1
        var id = "$sourceId-copy$n"
        while (if (visual) document.visualElements.any { it.id == id } else document.components.any { it.id == id }) {
            n++
            id = "$sourceId-copy$n"
        }
        return id
    }

    fun editSelected() {
        val selected = selection.singleOrNull() ?: return
        editingExistingId = selected.id
        when (selected.kind) {
            DesignerItemKind.COMPONENT -> when (val component = document.components.firstOrNull { it.id == selected.id }) {
                is NumericGridComponent -> {
                    numberDraft = component
                    numberPatternText = DesignerAreaCatalog.numberPatternText(component.values)
                }
                is QuestionGroupComponent -> {
                    answerDraft = component
                    answerPatternText = DesignerAreaCatalog.answerPatternText(component.choices)
                }
                is SingleChoiceComponent -> {
                    bookletDraft = component
                    bookletPatternText = DesignerAreaCatalog.bookletPatternText(component.choices)
                }
                null -> editingExistingId = null
            }

            DesignerItemKind.VISUAL -> when (val element = document.visualElements.firstOrNull { it.id == selected.id }) {
                is DesignerTextElement -> descriptionDraft = element
                is DesignerImageElement -> {
                    imageDraft = element
                    imageEditorOpen = true
                }
                else -> {
                    editingExistingId = null
                    status = "Bu görsel öğe gelişmiş düzenleyicide düzenlenebilir."
                    feedback.info(status)
                }
            }
        }
    }

    fun duplicateSelected() {
        val selected = selection.singleOrNull() ?: return
        val offset = DesignerEditorLayout.canonicalForMillimeters(document, 4.0)
        val snap = DesignerEditorLayout.canonicalForMillimeters(document, 1.0)
        val id = nextDuplicateId(selected.id, selected.kind == DesignerItemKind.VISUAL)
        val candidate = runCatching {
            when (selected.kind) {
                DesignerItemKind.COMPONENT ->
                    DesignerDocumentEditor.duplicateComponent(document, selected.id, id, offset, offset, snap)
                DesignerItemKind.VISUAL ->
                    DesignerDocumentEditor.duplicateVisualElement(document, selected.id, id, offset, offset, snap)
            }
        }.getOrElse { error ->
            status = "Öğe kopyalanamadı: ${error.message ?: error.javaClass.simpleName}"
            feedback.error(status)
            return
        }
        val target = listOf(selected.copy(id = id))
        if (applyCandidate(candidate, target, "Öğe kopyalandı.")) selection = target
    }

    fun deleteSelected() {
        val count = selection.size
        editor.edit(DesignerItems.delete(document, selection))
        selection = emptyList()
        status = (if (count == 1) "Öğe silindi." else "$count öğe silindi.") + " Geri alabilirsin."
        feedback.success(status)
    }

    fun afterHistoryStep(message: String) {
        selection = selection.filter { DesignerItems.bounds(editor.document, it) != null }
        status = message
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(MaterialTheme.colorScheme.background)
    ) {
        EditorTopBar(
            title = if (openRequest == null) "Yeni form" else "Formu düzenle",
            onBack = onBack,
            onSave = ::saveDocument
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = !workspaceDirectDragActive)
                .padding(start = OptikSpacing.page, end = OptikSpacing.page, bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            FormInformationCard(
                formName,
                {
                    formName = it
                    if (status == "Form adı zorunludur.") status = ""
                },
                document.formSpec,
                { editor.edit(document.copy(formSpec = document.formSpec.copy(examMode = it))) },
                { editor.edit(document.copy(formSpec = document.formSpec.copy(examPreset = it))) },
                { changePage(paperSize = it) },
                { changePage(orientation = it) }
            )
            OpticalFormAreaHeader(
                isEmpty = DesignerItems.all(document).isEmpty(),
                onAdd = {
                    status = ""
                    showAreaPicker = true
                },
                onWizard = {
                    status = ""
                    showWizard = true
                },
                onRearrange = ::rearrange
            )
            InteractivePaperWorkspace(
                document = document,
                selection = selection,
                onSelectionChange = { selection = it },
                multiSelect = multiSelect,
                onMultiSelectChange = {
                    multiSelect = it
                    if (!it) selection = emptyList()
                },
                canUndo = editor.canUndo,
                canRedo = editor.canRedo,
                onUndo = {
                    editor.undo()
                    afterHistoryStep("Son değişiklik geri alındı.")
                },
                onRedo = {
                    editor.redo()
                    afterHistoryStep("Değişiklik yinelendi.")
                },
                onDocumentChange = { candidate ->
                    applyCandidate(candidate, selection, "Öğe konumu güncellendi.", notifySuccess = false)
                },
                onDirectDragActiveChange = { active ->
                    workspaceDirectDragActive = active
                    if (active) editor.beginGesture() else editor.endGesture()
                }
            )
            if (selection.isNotEmpty()) {
                SelectionActions(
                    title = selection.singleOrNull()?.let { DesignerItems.name(document, it) } ?: "${selection.size} öğe seçili",
                    count = selection.size,
                    onEdit = ::editSelected,
                    onDuplicate = ::duplicateSelected,
                    onDelete = ::deleteSelected,
                    onAlign = {
                        applyCandidate(DesignerArrangement.align(document, selection, it), selection, "Hizalandı.", notifySuccess = false)
                    },
                    onDistribute = {
                        applyCandidate(DesignerArrangement.distribute(document, selection, it), selection, "Aralıklar eşitlendi.", notifySuccess = false)
                    }
                )
            }
            selection.singleOrNull()?.let { selected ->
                PrecisionGeometryCard(document, selected) { candidate ->
                    applyCandidate(candidate, listOf(selected), "Öğe konumu güncellendi.", notifySuccess = false)
                }
            }
            if (status.isNotBlank()) ProductNotice(status)
            DesignerSelfTestCard(document = document, openCvReady = openCvReady)
            DesignerPdfExportCard(
                document = document.copy(name = formName.trim().ifBlank { document.name }),
                saved = storedOnce && document == baselineDocument && formName.trim() == baselineName.trim()
            )
        }
    }

    if (showAreaPicker) {
        OpticalFormAreaPicker(
            onDismiss = { showAreaPicker = false },
            onSelected = { kind ->
                showAreaPicker = false
                editingExistingId = null
                when (kind) {
                    DesignerAreaKind.NUMBER -> DesignerAreaCatalog.createNumberArea(document).also {
                        numberDraft = it
                        numberPatternText = DesignerAreaCatalog.numberPatternText(it.values)
                    }
                    DesignerAreaKind.ANSWERS -> DesignerAreaCatalog.createAnswerArea(document).also {
                        answerDraft = it
                        answerPatternText = DesignerAreaCatalog.answerPatternText(it.choices)
                    }
                    DesignerAreaKind.BOOKLET -> DesignerAreaCatalog.createBookletArea(document).also {
                        bookletDraft = it
                        bookletPatternText = DesignerAreaCatalog.bookletPatternText(it.choices)
                    }
                    DesignerAreaKind.STUDENT_NAME ->
                        descriptionDraft = DesignerAreaCatalog.createStudentNameArea(document)
                    DesignerAreaKind.STUDENT_CLASS ->
                        descriptionDraft = DesignerAreaCatalog.createStudentClassArea(document)
                    DesignerAreaKind.STUDENT_NUMBER_TEXT ->
                        descriptionDraft = DesignerAreaCatalog.createStudentNumberTextArea(document)
                    DesignerAreaKind.EXAM_NAME ->
                        descriptionDraft = DesignerAreaCatalog.createExamNameArea(document)
                    DesignerAreaKind.SCHOOL_NAME ->
                        descriptionDraft = DesignerAreaCatalog.createSchoolNameArea(document)
                    DesignerAreaKind.DESCRIPTION -> descriptionDraft = DesignerAreaCatalog.createDescriptionArea(document)
                    DesignerAreaKind.IMAGE -> {
                        imageDraft = null
                        imageEditorOpen = true
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionActions(
    title: String,
    count: Int,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onAlign: (DesignerAlignment) -> Unit,
    onDistribute: (DesignerDistribution) -> Unit
) {
    ProductPanel(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(OptikSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (count == 1) {
                    ProductBarAction(Icons.Rounded.Edit, "Düzenle", onClick = onEdit)
                    ProductBarAction(Icons.Rounded.ContentCopy, "Kopyala", onClick = onDuplicate)
                }
                ProductBarAction(Icons.Rounded.DeleteOutline, "Sil", onClick = onDelete)
            }
            Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                Text(
                    if (count == 1) "Sayfaya göre hizala" else "Birbirine göre hizala",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
                ) {
                    DesignerAlignment.entries.forEach { alignment ->
                        ProductFilterPill(alignment.displayName, selected = false) { onAlign(alignment) }
                    }
                    if (count >= DesignerArrangement.MIN_ITEMS_TO_DISTRIBUTE) {
                        DesignerDistribution.entries.forEach { direction ->
                            ProductFilterPill(direction.displayName, selected = false) { onDistribute(direction) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTopBar(title: String, onBack: () -> Unit, onSave: () -> Unit) {
    ProductTopBar(
        title = title,
        onBack = onBack,
        actions = { ProductBarButton("Kaydet", onClick = onSave) }
    )
}

@Composable
private fun FormInformationCard(
    formName: String,
    onFormNameChange: (String) -> Unit,
    formSpec: DesignerFormSpec,
    onExamModeChange: (DesignerExamMode) -> Unit,
    onExamPresetChange: (DesignerExamPreset) -> Unit,
    onPaperSizeChange: (DesignerPaperSize) -> Unit,
    onOrientationChange: (DesignerPageOrientation) -> Unit
) {
    ProductSettingsSection(
        title = "Form",
        modifier = Modifier.fillMaxWidth()
    ) {
        ProductTextField(
            value = formName,
            onValueChange = onFormNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Form adı") },
            singleLine = true,
            shape = OptikShape.md
        )
        DropdownField(
            "Sınav türü",
            if (formSpec.examMode == DesignerExamMode.UNSPECIFIED) "Seç" else formSpec.examMode.displayName,
            listOf(DesignerExamMode.SINGLE_LESSON, DesignerExamMode.MULTI_LESSON),
            { it.displayName },
            onExamModeChange
        )
        if (formSpec.examMode != DesignerExamMode.UNSPECIFIED) {
            DropdownField(
                "Deneme türü",
                formSpec.examPreset.displayName,
                listOf(
                    DesignerExamPreset.CUSTOM,
                    DesignerExamPreset.LGS,
                    DesignerExamPreset.TYT,
                    DesignerExamPreset.AYT,
                    DesignerExamPreset.YDT,
                    DesignerExamPreset.ALES,
                    DesignerExamPreset.DGS,
                    DesignerExamPreset.KPSS,
                    DesignerExamPreset.TUS,
                    DesignerExamPreset.SCHOLARSHIP
                ),
                { it.displayName },
                onExamPresetChange
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DropdownField(
                "Kağıt",
                formSpec.paperSize.displayName,
                listOf(
                    DesignerPaperSize.A3,
                    DesignerPaperSize.A4,
                    DesignerPaperSize.A5,
                    DesignerPaperSize.A6,
                    DesignerPaperSize.A7
                ),
                { it.displayName },
                onPaperSizeChange,
                Modifier.weight(1f)
            )
            DropdownField(
                "Yön",
                formSpec.orientation.displayName,
                listOf(DesignerPageOrientation.PORTRAIT, DesignerPageOrientation.LANDSCAPE),
                { it.displayName },
                onOrientationChange,
                Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun <T> DropdownField(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        ProductSelectField(label, value) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpticalFormAreaHeader(
    isEmpty: Boolean,
    onAdd: () -> Unit,
    onWizard: () -> Unit,
    onRearrange: () -> Unit
) {
    if (isEmpty) {
        ProductSettingsSection("Nasıl başlamak istersin?", "Sihirbaz dersleri ve soru sayılarını sorar, formu kendisi yerleştirir.") {
            ProductPrimaryButton("Form sihirbazı", onWizard, Modifier.fillMaxWidth(), Icons.Rounded.AutoFixHigh)
            ProductSecondaryButton(modifier = Modifier.fillMaxWidth(), onClick = onAdd) {
                Text("Alanları kendim ekleyeceğim", style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)
    ) {
        EditorAction(Icons.Rounded.Add, "Alan ekle", onAdd)
        EditorAction(Icons.Rounded.AutoAwesomeMosaic, "Yeniden diz", onRearrange)
        EditorAction(Icons.Rounded.AutoFixHigh, "Sihirbaz", onWizard)
    }
}

@Composable
private fun EditorAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ProductSecondaryButton(onClick = onClick, contentPadding = PaddingValues(horizontal = OptikSpacing.md, vertical = OptikSpacing.sm)) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpticalFormAreaPicker(onDismiss: () -> Unit, onSelected: (DesignerAreaKind) -> Unit) {
    ProductActionSheet(title = "Alan ekle", onDismiss = onDismiss) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            DesignerAreaCatalog.sections.forEach { section ->
                Text(
                    section.title,
                    modifier = Modifier.padding(start = OptikSpacing.xl, end = OptikSpacing.xl, top = OptikSpacing.md, bottom = OptikSpacing.xs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                section.kinds.forEach { kind ->
                    ProductSheetAction(areaKindIcon(kind), kind.displayName, onClick = { onSelected(kind) })
                }
            }
        }
    }
}

private fun areaKindIcon(kind: DesignerAreaKind): ImageVector = when (kind) {
    DesignerAreaKind.NUMBER -> Icons.Rounded.Pin
    DesignerAreaKind.ANSWERS -> Icons.Rounded.RadioButtonChecked
    DesignerAreaKind.BOOKLET -> Icons.Rounded.AutoStories
    DesignerAreaKind.STUDENT_NAME -> Icons.Rounded.Person
    DesignerAreaKind.STUDENT_CLASS -> Icons.Rounded.Groups
    DesignerAreaKind.STUDENT_NUMBER_TEXT -> Icons.Rounded.Badge
    DesignerAreaKind.EXAM_NAME -> Icons.AutoMirrored.Rounded.Assignment
    DesignerAreaKind.SCHOOL_NAME -> Icons.Rounded.School
    DesignerAreaKind.DESCRIPTION -> Icons.Rounded.TextFields
    DesignerAreaKind.IMAGE -> Icons.Rounded.Image
}

internal fun fittingPageHint(page: Pair<DesignerPaperSize, DesignerPageOrientation>?): String =
    if (page == null) " Soru sayısını azaltın."
    else " Sığan en küçük sayfa: ${page.first.displayName} ${page.second.displayName.lowercase(TurkishText.LOCALE)}."

/** Says plainly why the version number moved; otherwise a "v2" looks like a mistake. */
internal fun formSavedMessage(stored: DesignerDocument, previousVersion: Int): String =
    if (stored.version == previousVersion) {
        "Kaydedildi (sürüm ${stored.version})"
    } else {
        "Yeni sürüm olarak kaydedildi · v${stored.version}. Önceki sürümle basılan kağıtlar ve açılan sınavlar v$previousVersion ile okunmaya devam eder."
    }
