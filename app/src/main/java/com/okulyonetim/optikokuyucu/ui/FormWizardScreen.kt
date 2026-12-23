package com.okulyonetim.optikokuyucu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.okulyonetim.optikokuyucu.omr.designer.DesignerAutoLayout
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerFormWizard
import com.okulyonetim.optikokuyucu.omr.designer.DesignerItems
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPageOrientation
import com.okulyonetim.optikokuyucu.omr.designer.DesignerPaperSize
import com.okulyonetim.optikokuyucu.omr.designer.FormWizardLesson
import com.okulyonetim.optikokuyucu.omr.designer.FormWizardSpec
import com.okulyonetim.optikokuyucu.settings.AppSettings
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.text.TurkishText
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikTheme

/** Asks for lessons and question counts and lays out the whole form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormWizardScreen(
    base: DesignerDocument,
    onCancel: () -> Unit,
    onComplete: (document: DesignerDocument, suggestedName: String) -> Unit
) {
    val context = LocalContext.current
    val subjects = remember(context) {
        AppSettingsRepository(context.applicationContext).load().subjects.ifEmpty { AppSettings.DEFAULT_SUBJECTS }
    }
    var preset by remember { mutableStateOf(FormWizardSpec.PRESETS.first().first) }
    var spec by remember {
        mutableStateOf(
            FormWizardSpec.PRESETS.first().second.copy(
                lessons = listOf(FormWizardLesson(subjects.first(), 20)),
                paperSize = base.formSpec.paperSize,
                orientation = base.formSpec.orientation
            )
        )
    }
    val issue = spec.issue()
    // Takes a few milliseconds, so the answer "sığıyor / sığmıyor" follows every keystroke.
    val built = remember(spec, base) { if (spec.issue() == null) DesignerFormWizard.build(spec, base) else null }
    val page = "${spec.paperSize.displayName} ${spec.orientation.displayName.lowercase(TurkishText.LOCALE)}"

    fun updateLesson(index: Int, change: (FormWizardLesson) -> FormWizardLesson) {
        spec = spec.copy(lessons = spec.lessons.mapIndexed { i, lesson -> if (i == index) change(lesson) else lesson })
    }

    BackHandler(onBack = onCancel)
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().background(MaterialTheme.colorScheme.background)
    ) {
        ProductTopBar(
            title = "Form Sihirbazı",
            leadingText = "‹",
            onLeadingClick = onCancel,
            actionText = "Oluştur",
            onActionClick = built?.let { document -> { onComplete(document, suggestedName(spec, preset)) } },
            showAutomaticBack = false
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProductCompactCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("${spec.lessons.size} ders · ${spec.questionCount} soru · $page", fontWeight = FontWeight.SemiBold)
                    when {
                        issue != null -> Text(issue, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        built != null -> Text(
                            "✓ Sayfaya sığıyor",
                            color = OptikTheme.status.success.content,
                            style = MaterialTheme.typography.bodySmall
                        )
                        else -> {
                            val fitting = remember(spec, base) {
                                DesignerAutoLayout.firstFittingPage(spec.orientation) { size, orientation ->
                                    DesignerFormWizard.build(spec.copy(paperSize = size, orientation = orientation), base)
                                }
                            }
                            Text(
                                "Bu sayfaya sığmıyor." + fittingPageHint(fitting),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (DesignerItems.all(base).isNotEmpty()) {
                        Text(
                            "Formdaki mevcut alanların yerine geçer. Geri Al ile dönebilirsiniz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            ProductSettingsSection(
                title = "Sınav",
                description = "Hazır dağılımla başlayın, sonra değiştirin.",
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    FormWizardSpec.PRESETS.forEach { (name, chosen) ->
                        ProductFilterPill(label = name, selected = preset == name, onClick = {
                            preset = name
                            spec = chosen.copy(paperSize = spec.paperSize, orientation = spec.orientation, information = spec.information)
                        })
                    }
                }
                OutlinedTextField(
                    value = spec.title,
                    onValueChange = { spec = spec.copy(title = it.take(60)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Form başlığı (isteğe bağlı)") },
                    singleLine = true,
                    shape = OptikShape.md
                )
            }

            ProductSettingsSection(
                title = "Dersler",
                description = "Ders adını ve soru sayısını yazın.",
                modifier = Modifier.fillMaxWidth()
            ) {
                spec.lessons.forEachIndexed { index, lesson ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(
                            value = lesson.name,
                            onValueChange = { name -> updateLesson(index) { it.copy(name = name.take(30)) } },
                            modifier = Modifier.weight(1f),
                            label = { Text("${index + 1}. ders") },
                            singleLine = true,
                            shape = OptikShape.md
                        )
                        OutlinedTextField(
                            value = lesson.questionCount.takeIf { it > 0 }?.toString().orEmpty(),
                            onValueChange = { text ->
                                if (text.length <= 3 && text.all(Char::isDigit)) {
                                    updateLesson(index) { it.copy(questionCount = text.toIntOrNull() ?: 0) }
                                }
                            },
                            modifier = Modifier.width(84.dp),
                            label = { Text("Soru") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = OptikShape.md
                        )
                        TextButton(
                            enabled = spec.lessons.size > 1,
                            onClick = { spec = spec.copy(lessons = spec.lessons.filterIndexed { i, _ -> i != index }) }
                        ) { Text("Sil") }
                    }
                }
                ProductFilterPill(label = "+ Ders Ekle", selected = false, onClick = {
                    val used = spec.lessons.mapTo(hashSetOf()) { TurkishText.searchKey(it.name) }
                    val name = subjects.firstOrNull { TurkishText.searchKey(it) !in used } ?: "Ders ${spec.lessons.size + 1}"
                    spec = spec.copy(lessons = spec.lessons + FormWizardLesson(name, spec.lessons.last().questionCount))
                })
                if (spec.lessons.size > 1) {
                    Text("Soru numaraları", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        ProductFilterPill(label = "Her ders 1'den", selected = !spec.continuousNumbering, onClick = {
                            spec = spec.copy(continuousNumbering = false)
                        })
                        ProductFilterPill(label = "Devam ederek", selected = spec.continuousNumbering, onClick = {
                            spec = spec.copy(continuousNumbering = true)
                        })
                    }
                }
            }

            ProductSettingsSection(title = "İşaretleme", modifier = Modifier.fillMaxWidth()) {
                WizardOptions("Şıklar", listOf(3, 4, 5), spec.choices.size, { FormWizardSpec.CHOICES.take(it).joinToString("") }) {
                    spec = spec.copy(choices = FormWizardSpec.CHOICES.take(it))
                }
                WizardOptions(
                    "Öğrenci numarası",
                    listOf(0, 3, 4, 5, 6, FormWizardSpec.MAX_NUMBER_DIGITS),
                    spec.studentNumberDigits,
                    { if (it == 0) "Yok" else "$it hane" }
                ) { spec = spec.copy(studentNumberDigits = it) }
                WizardOptions("Kitapçık", (1..FormWizardSpec.MAX_BOOKLETS).toList(), spec.bookletCount, {
                    if (it == 1) "Tek" else FormWizardSpec.CHOICES.take(it).joinToString("/")
                }) { spec = spec.copy(bookletCount = it) }
            }

            ProductSettingsSection(
                title = "Yazı Alanları",
                description = "Öğrencinin elle dolduracağı bilgiler. Öğrenciye özel formda kendiliğinden yazılır.",
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    FormWizardSpec.INFORMATION_FIELDS.forEach { field ->
                        ProductFilterPill(label = field.displayName, selected = field in spec.information, onClick = {
                            spec = spec.copy(
                                information = if (field in spec.information) spec.information - field else spec.information + field
                            )
                        })
                    }
                }
            }

            ProductSettingsSection(title = "Sayfa", modifier = Modifier.fillMaxWidth()) {
                WizardOptions(
                    "Kağıt",
                    listOf(DesignerPaperSize.A3, DesignerPaperSize.A4, DesignerPaperSize.A5, DesignerPaperSize.A6),
                    spec.paperSize,
                    { it.displayName }
                ) { spec = spec.copy(paperSize = it) }
                WizardOptions("Yön", DesignerPageOrientation.entries, spec.orientation, { it.displayName }) {
                    spec = spec.copy(orientation = it)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> WizardOptions(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        options.forEach { option ->
            ProductFilterPill(label = label(option), selected = option == selected, onClick = { onSelect(option) })
        }
    }
}

private fun suggestedName(spec: FormWizardSpec, preset: String): String =
    spec.title.trim().ifBlank {
        val name = spec.lessons.singleOrNull()?.name?.trim() ?: preset
        "$name ${spec.questionCount} Soru"
    }
