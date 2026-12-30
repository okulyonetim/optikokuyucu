package com.okulyonetim.optikokuyucu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamStatus
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.school.CloudDeletion
import com.okulyonetim.optikokuyucu.school.ExamDeletionService
import com.okulyonetim.optikokuyucu.school.SchoolContentAccess
import com.okulyonetim.optikokuyucu.school.SchoolExamCatalogStore
import com.okulyonetim.optikokuyucu.school.SchoolExamListItem
import com.okulyonetim.optikokuyucu.school.SchoolPortalManager
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExamListFilter { ALL, READ, WAITING }
private enum class ExamListSubScreen { LIST, EDIT, REPORT, PARENT_SHARE }

@Suppress("UNUSED_PARAMETER")
@Composable
fun ExamListScreen(
    onNewExam: () -> Unit,
    onOpenExam: (String) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val repository = remember(context) { FileExamRepository(appContext) }
    val catalogStore = remember(context) { SchoolExamCatalogStore(appContext) }
    val manager = remember(context) { SchoolPortalManager.get(appContext) }
    val account = LocalSchoolAccount.current
    val profile = account?.profile
    val feedback = LocalAppFeedback.current
    val scope = rememberCoroutineScope()

    var localExams by remember { mutableStateOf<List<Exam>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var cloudCatalog by remember { mutableStateOf(catalogStore.list()) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ExamListFilter.ALL) }
    var subScreen by remember { mutableStateOf(ExamListSubScreen.LIST) }
    var actionExamId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<SchoolExamListItem?>(null) }

    fun currentItems(): List<SchoolExamListItem> = if (profile == null) {
        localExams.map { exam -> SchoolExamListItem(SchoolContentAccess.run { exam.toSummary() }, exam) }
    } else {
        SchoolContentAccess.mergeExamItems(localExams, cloudCatalog, profile)
    }

    suspend fun loadLocal() {
        localExams = withContext(Dispatchers.IO) { repository.list() }
        cloudCatalog = catalogStore.list()
        loaded = true
    }

    fun refreshLocal() {
        scope.launch { loadLocal() }
    }

    LaunchedEffect(profile?.uid) {
        loadLocal()
        if (profile != null) {
            runCatching { withContext(Dispatchers.IO) { manager.refreshExamCatalogIfDue() } }
            cloudCatalog = catalogStore.list()
        }
    }

    fun returnToList() {
        actionExamId = null
        subScreen = ExamListSubScreen.LIST
        refreshLocal()
    }

    if (subScreen != ExamListSubScreen.LIST) {
        val id = actionExamId
        if (id == null) {
            subScreen = ExamListSubScreen.LIST
        } else {
            when (subScreen) {
                ExamListSubScreen.EDIT -> NewExamScreen(
                    examId = id,
                    onBack = ::returnToList,
                    onSaved = {
                        returnToList()
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { manager.syncExamsAndResults() } }
                        }
                    }
                )
                ExamListSubScreen.REPORT -> ReportBuilderScreen(
                    initialExamId = id,
                    onBack = ::returnToList,
                    onExamChanged = { actionExamId = it },
                    onShareParents = { examId ->
                        actionExamId = examId
                        subScreen = ExamListSubScreen.PARENT_SHARE
                    }
                )
                ExamListSubScreen.PARENT_SHARE -> ParentResultShareScreen(
                    examId = id,
                    onBack = { subScreen = ExamListSubScreen.REPORT }
                )
                ExamListSubScreen.LIST -> Unit
            }
            return
        }
    }

    fun togglePublic(item: SchoolExamListItem) {
        val signed = profile ?: return
        if (!signed.admin) {
            feedback.warning("Sınavı herkese açma / özel yapma yetkisi yalnız yöneticidedir.")
            return
        }
        val next = !item.summary.isPublic
        val local = item.localExam
        if (local != null) {
            runCatching {
                repository.update(local.id) { it.copy(isPublic = next) }
            }.onSuccess {
                refreshLocal()
                feedback.success(if (next) "Sınav herkese açıldı." else "Sınav özel yapıldı.")
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { manager.syncExamsAndResults() }
                    }.onSuccess { refreshLocal() }
                }
            }.onFailure { feedback.error(it.message ?: "Sınav paylaşımı değiştirilemedi.") }
        } else {
            scope.launch {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) { manager.setExamPublic(item.summary.id, next) }
                }
                outcome.onSuccess {
                    cloudCatalog = catalogStore.list()
                    feedback.success(if (next) "Bulut sınavı herkese açıldı." else "Bulut sınavı özel yapıldı.")
                }.onFailure { feedback.error(it.message ?: "Sınav paylaşımı değiştirilemedi.") }
            }
        }
    }

    fun deleteExam(item: SchoolExamListItem) {
        val local = item.localExam
        val canModify = when {
            profile == null -> local != null
            local != null -> SchoolContentAccess.canModifyExam(local, profile)
            else -> profile.admin || item.summary.ownerUid == profile.uid
        }
        if (!canModify) {
            feedback.warning("Bu sınavı silme yetkiniz yok.")
            return
        }
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO + NonCancellable) { ExamDeletionService(appContext).delete(item.summary.id) }
            }
            loadLocal()
            outcome.onSuccess { cloud ->
                cloudCatalog = cloudCatalog.filterNot { it.id == item.summary.id }
                if (cloud == CloudDeletion.QUEUED) {
                    feedback.warning("Sınav telefondan silindi. Buluttaki kopyası bağlantı kurulunca kendiliğinden silinecek.")
                } else {
                    feedback.success("Sınav silindi.")
                }
            }.onFailure { feedback.error(it.message ?: "Sınav silinemedi.") }
        }
    }

    pendingDelete?.let { item ->
        val paperCount = item.localExam?.papers?.size ?: 0
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Sınav silinsin mi?") },
            text = {
                Text(
                    buildString {
                        append("${item.summary.name} kalıcı olarak silinecek.")
                        if (paperCount > 0) append(" $paperCount öğrenci kağıdı, görüntüleri ve cevap anahtarları da silinecek.")
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    deleteExam(item)
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Vazgeç") }
            }
        )
    }

    val allItems = currentItems()
    val filtered = allItems.filter { item ->
        val summary = item.summary
        val exam = item.localExam
        val matchesQuery = listOfNotNull(summary.name, summary.schoolName, exam?.folderName, summary.ownerName)
            .any { TurkishText.matches(it, query) }
        val matchesFilter = when (filter) {
            ExamListFilter.ALL -> true
            ExamListFilter.READ -> exam?.status == ExamStatus.READ
            ExamListFilter.WAITING -> exam == null || exam.status == ExamStatus.WAITING
        }
        matchesQuery && matchesFilter
    }

    val listState = rememberLazyListState()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ProductTopBar(title = "Sınavlar", actions = { ProductThemeToggle() }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewExam,
                expanded = !listState.canScrollBackward,
                icon = { Icon(Icons.Rounded.Add, contentDescription = "Yeni sınav") },
                text = { Text("Yeni sınav", style = MaterialTheme.typography.titleSmall) },
                shape = OptikShape.lg,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            state = listState,
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.segment)
        ) {
            item(key = "arama") {
                Column(
                    modifier = Modifier.padding(horizontal = OptikSpacing.page).padding(bottom = OptikSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
                ) {
                    ProductSearchField(query, { query = it }, "Sınav, sahibi veya klasör ara")
                    Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                        ProductFilterPill("Tümü", allItems.size, filter == ExamListFilter.ALL) { filter = ExamListFilter.ALL }
                        ProductFilterPill(
                            "Bekliyor",
                            allItems.count { it.localExam == null || it.localExam.status == ExamStatus.WAITING },
                            filter == ExamListFilter.WAITING
                        ) { filter = ExamListFilter.WAITING }
                        ProductFilterPill(
                            "Okundu",
                            allItems.count { it.localExam?.status == ExamStatus.READ },
                            filter == ExamListFilter.READ
                        ) { filter = ExamListFilter.READ }
                    }
                }
            }

            if (!loaded) {
                item(key = "yükleniyor") { ProductLoadingState("Sınavlar yükleniyor…", Modifier.fillParentMaxHeight(0.5f)) }
            } else if (filtered.isEmpty()) {
                item(key = "boş") {
                    ProductEmptyState(
                        title = if (allItems.isEmpty()) "Henüz sınav yok" else "Uygun sınav bulunamadı",
                        body = if (allItems.isEmpty()) "Yeni sınav düğmesiyle ilk sınavını oluştur."
                        else "Aramayı veya durum seçimini değiştir."
                    )
                }
            } else {
                itemsIndexed(filtered, key = { _, item -> item.summary.id }) { index, item ->
                    val local = item.localExam
                    val canModify = when {
                        profile == null -> local != null
                        local != null -> SchoolContentAccess.canModifyExam(local, profile)
                        else -> profile.admin || item.summary.ownerUid == profile.uid
                    }
                    ExamRow(
                        item = item,
                        shape = OptikShape.segment(index, filtered.size),
                        modifier = Modifier.padding(horizontal = OptikSpacing.page),
                        onClick = {
                            if (local != null) onOpenExam(local.id)
                            else feedback.info("Bu sınav başka bir cihazdan geldi; bulut özeti salt okunur.")
                        },
                        menu = {
                            ExamRowMenu(
                                isPublic = item.summary.isPublic,
                                canEdit = canModify && local != null,
                                canDelete = canModify,
                                canReport = local != null,
                                canInformParents = canModify && local != null,
                                canPublish = profile?.admin == true,
                                onEdit = {
                                    actionExamId = item.summary.id
                                    subScreen = ExamListSubScreen.EDIT
                                },
                                onDelete = { pendingDelete = item },
                                onReport = {
                                    actionExamId = item.summary.id
                                    subScreen = ExamListSubScreen.REPORT
                                },
                                onTogglePublic = { togglePublic(item) },
                                onInformParents = {
                                    actionExamId = item.summary.id
                                    subScreen = ExamListSubScreen.PARENT_SHARE
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamRowMenu(
    isPublic: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    canReport: Boolean,
    canInformParents: Boolean,
    canPublish: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
    onTogglePublic: () -> Unit,
    onInformParents: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    fun run(action: () -> Unit): () -> Unit = {
        open = false
        action()
    }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Sınav seçenekleri", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = OptikShape.md) {
            ProductMenuItem("Düzenle", Icons.Rounded.Edit, enabled = canEdit, onClick = run(onEdit))
            ProductMenuItem("Rapor oluştur", Icons.Rounded.BarChart, enabled = canReport, onClick = run(onReport))
            ProductMenuItem("Velilere gönder", Icons.AutoMirrored.Rounded.Send, enabled = canInformParents, onClick = run(onInformParents))
            if (canPublish) {
                ProductMenuItem(
                    if (isPublic) "Özel yap" else "Herkese aç",
                    if (isPublic) Icons.Rounded.Lock else Icons.Rounded.Public,
                    onClick = run(onTogglePublic)
                )
            }
            if (canDelete) {
                ProductMenuItem("Sil", Icons.Rounded.DeleteOutline, destructive = true, onClick = run(onDelete))
            }
        }
    }
}
