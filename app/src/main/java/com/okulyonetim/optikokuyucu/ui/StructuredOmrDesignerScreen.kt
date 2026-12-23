package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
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
        status = "Alanlar yeniden yerleştirildi. Beğenmezseniz Geri Al'a dokunun."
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
        status = (if (count == 1) "Öğe silindi." else "$count öğe silindi.") + " Geri Al ile döndürebilirsiniz."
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
            title = if (openRequest == null) "Yeni Optik Form" else "Optik Formu Düzenle",
            onBack = onBack,
            onSave = ::saveDocument
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = !workspaceDirectDragActive)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
            if (status.isNotBlank()) {
                ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        status,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            DesignerSelfTestCard(document = document, openCvReady = openCvReady)
            DesignerPdfExportCard(
                document = document.copy(name = formName.trim().ifBlank { document.name }),
                saved = storedOnce && document == baselineDocument && formName.trim() == baselineName.trim()
            )
            Spacer(Modifier.size(4.dp))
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
    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Sil") }
            }
            if (count == 1) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ProductFilterPill(label = "Düzenle", selected = true, onClick = onEdit)
                    ProductFilterPill(label = "Kopyala", selected = false, onClick = onDuplicate)
                }
            }
            Text(
                if (count == 1) "Sayfaya göre hizala" else "Seçilenleri birbirine göre hizala",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DesignerAlignment.entries.forEach { alignment ->
                    ProductFilterPill(label = alignment.displayName, selected = false, onClick = { onAlign(alignment) })
                }
                if (count >= DesignerArrangement.MIN_ITEMS_TO_DISTRIBUTE) {
                    DesignerDistribution.entries.forEach { direction ->
                        ProductFilterPill(label = direction.displayName, selected = false, onClick = { onDistribute(direction) })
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
        leadingText = "‹",
        onLeadingClick = onBack,
        actionText = "Kaydet",
        onActionClick = onSave,
        showAutomaticBack = false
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
        title = "Form Ayarları",
        description = "Form adı, sınav türü ve sayfa düzenini belirleyin.",
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = formName,
            onValueChange = onFormNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Form adı *") },
            singleLine = true,
            shape = OptikShape.md
        )
        DropdownField(
            "Sınav Türü",
            if (formSpec.examMode == DesignerExamMode.UNSPECIFIED) "Seçiniz" else formSpec.examMode.displayName,
            listOf(DesignerExamMode.SINGLE_LESSON, DesignerExamMode.MULTI_LESSON),
            { it.displayName },
            onExamModeChange
        )
        if (formSpec.examMode != DesignerExamMode.UNSPECIFIED) {
            DropdownField(
                "Deneme Türü",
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
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                label,
                modifier = Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ProductCompactCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { expanded = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(value, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("⌄", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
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
    ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Tasarım Alanı", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                if (isEmpty) "Dersleri ve soru sayılarını yazın, form kendiliğinden hazırlansın. İsterseniz alanları tek tek de ekleyebilirsiniz."
                else "Alan ekleyin, seçin ve taşıyın.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                ProductFilterPill(label = "Form Sihirbazı", selected = isEmpty, onClick = onWizard)
                ProductFilterPill(label = "Alan Ekle", selected = !isEmpty, onClick = onAdd)
                if (!isEmpty) ProductFilterPill(label = "Yeniden Yerleştir", selected = false, onClick = onRearrange)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpticalFormAreaPicker(onDismiss: () -> Unit, onSelected: (DesignerAreaKind) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Alan Ekle", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Forma eklemek istediğiniz alan türünü seçin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DesignerAreaCatalog.sections.forEach { section ->
                Text(
                    section.title,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                section.kinds.forEach { kind ->
                    ProductCompactCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelected(kind) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(36.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(areaKindSymbol(kind), fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(kind.displayName, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text("›", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Spacer(Modifier.size(14.dp))
        }
    }
}

private fun areaKindSymbol(kind: DesignerAreaKind): String = when (kind) {
    DesignerAreaKind.NUMBER -> "123"
    DesignerAreaKind.ANSWERS -> "AB"
    DesignerAreaKind.BOOKLET -> "A/B"
    DesignerAreaKind.STUDENT_NAME -> "AD"
    DesignerAreaKind.STUDENT_CLASS -> "SNF"
    DesignerAreaKind.STUDENT_NUMBER_TEXT -> "NO"
    DesignerAreaKind.EXAM_NAME -> "S"
    DesignerAreaKind.SCHOOL_NAME -> "O"
    DesignerAreaKind.DESCRIPTION -> "T"
    DesignerAreaKind.IMAGE -> "▧"
}

internal fun fittingPageHint(page: Pair<DesignerPaperSize, DesignerPageOrientation>?): String =
    if (page == null) " Soru sayısını azaltın."
    else " Sığan en küçük sayfa: ${page.first.displayName} ${page.second.displayName.lowercase(TurkishText.LOCALE)}."

/** Says plainly why the version number moved; otherwise a "v2" looks like a mistake. */
internal fun formSavedMessage(stored: DesignerDocument, previousVersion: Int): String =
    if (stored.version == previousVersion) {
        "Kaydedildi · v${stored.version}"
    } else {
        "Yeni sürüm olarak kaydedildi · v${stored.version}. Önceki sürümle basılan kağıtlar ve açılan sınavlar v$previousVersion ile okunmaya devam eder."
    }
