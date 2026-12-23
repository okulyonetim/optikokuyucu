package com.okulyonetim.optikokuyucu.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.exam.BookletItemAnalysis
import com.okulyonetim.optikokuyucu.exam.Exam
import com.okulyonetim.optikokuyucu.exam.ExamItemAnalysis
import com.okulyonetim.optikokuyucu.exam.ExamLessonNames
import com.okulyonetim.optikokuyucu.exam.ExamReport
import com.okulyonetim.optikokuyucu.exam.ExamReportBuilder
import com.okulyonetim.optikokuyucu.exam.ExamReviewItem
import com.okulyonetim.optikokuyucu.exam.ExamReviewQueue
import com.okulyonetim.optikokuyucu.exam.FileExamRepository
import com.okulyonetim.optikokuyucu.exam.outcome.ExamOutcomes
import com.okulyonetim.optikokuyucu.exam.outcome.FileExamOutcomeRepository
import com.okulyonetim.optikokuyucu.omr.results.FileScanRecordRepository
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.scoring.FileAnswerKeyRepository
import com.okulyonetim.optikokuyucu.omr.scoring.StoredAnswerKey
import com.okulyonetim.optikokuyucu.ui.theme.OptikTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything the exam pages show about one exam, read and calculated together off the main thread. */
data class ExamWorkspace(
    val exam: Exam,
    val records: List<ScanRecord>,
    val keys: List<StoredAnswerKey>,
    val lessonNames: ExamLessonNames,
    val outcomes: ExamOutcomes,
    val report: ExamReport,
    val review: List<ExamReviewItem>,
    val itemAnalysis: List<BookletItemAnalysis>
) {
    val recordsById: Map<String, ScanRecord> = records.associateBy { it.id }

    companion object {
        /** Reads only this exam's scans, so opening an old exam costs the same as opening the first. */
        fun load(context: Context, examId: String): ExamWorkspace? {
            val appContext = context.applicationContext
            val exam = FileExamRepository(appContext).load(examId) ?: return null
            val records = FileScanRecordRepository(appContext).loadAll(exam.papers.map { it.scanRecordId })
            val keys = FileAnswerKeyRepository(appContext).list().filter { it.examId == exam.id }
            val names = ExamLessonNames.load(appContext, exam)
            val report = ExamReportBuilder.build(exam, records, keys, lessonNames = names)
            return ExamWorkspace(
                exam = exam,
                records = records,
                keys = keys,
                lessonNames = names,
                outcomes = FileExamOutcomeRepository(appContext).load(examId),
                report = report,
                review = ExamReviewQueue.build(exam, records, keys, report),
                itemAnalysis = ExamItemAnalysis.analyze(exam, records, keys)
            )
        }
    }
}

@Stable
class ExamWorkspaceState internal constructor() {
    var workspace by mutableStateOf<ExamWorkspace?>(null)
        internal set
    var loaded by mutableStateOf(false)
        internal set
    internal var generation by mutableIntStateOf(0)

    /** Reads again in the background; the old content stays on screen until the new one is ready. */
    fun reload() {
        generation += 1
    }
}

@Composable
fun rememberExamWorkspace(examId: String): ExamWorkspaceState {
    val context = LocalContext.current
    val state = remember(examId) { ExamWorkspaceState() }
    LaunchedEffect(state, state.generation) {
        state.workspace = withContext(Dispatchers.IO) { ExamWorkspace.load(context, examId) }
        state.loaded = true
    }
    return state
}

@Composable
fun ProductLoadingState(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Text(text, fontSize = OptikTextSize.small, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
