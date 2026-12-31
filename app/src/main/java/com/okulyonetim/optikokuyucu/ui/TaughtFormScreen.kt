package com.okulyonetim.optikokuyucu.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.okulyonetim.optikokuyucu.ocr.PictureText
import com.okulyonetim.optikokuyucu.omr.bubble.GrayImage
import com.okulyonetim.optikokuyucu.omr.designer.DesignerDocument
import com.okulyonetim.optikokuyucu.omr.designer.DesignerTemplateCompiler
import com.okulyonetim.optikokuyucu.omr.designer.TaughtArea
import com.okulyonetim.optikokuyucu.omr.designer.TaughtAreaKind
import com.okulyonetim.optikokuyucu.omr.designer.TaughtFormDocuments
import com.okulyonetim.optikokuyucu.omr.designer.TaughtFormSuggestions
import com.okulyonetim.optikokuyucu.omr.fiducial.FormTeacher
import com.okulyonetim.optikokuyucu.omr.fiducial.PaperEdges
import com.okulyonetim.optikokuyucu.omr.fiducial.TaughtForm
import com.okulyonetim.optikokuyucu.omr.gallery.GalleryOmrReader
import com.okulyonetim.optikokuyucu.omr.gallery.SheetPhoto
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.omr.geometry.ImageQuadrilateral
import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerKeyBuilder
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TeachStep { PHOTO, CORNERS, AREAS, SAVE }

/** Tanıtılan kağıt ve ekranda gösterilen resmi. [print] aynı resmin formun ölçüsündeki hâlidir. */
internal class TaughtSheet(val form: TaughtForm, val picture: ImageBitmap, print: () -> GrayImage) {
    val print: GrayImage by lazy(print)
}

/**
 * Bir yayınevi formunu uygulamaya tanıtır: boş kağıdın fotoğrafı, dört köşesi, üzerindeki alanlar, adı.
 * Kayıtlı bir form ([document]) son adımda açılır; alanları ve adı sonradan değiştirilebilir.
 */
@Composable
internal fun TaughtFormScreen(
    document: DesignerDocument?,
    canSave: Boolean,
    onBack: () -> Unit,
    onSave: (DesignerDocument) -> Unit
) {
    val context = LocalContext.current
    val feedback = LocalAppFeedback.current
    val scope = rememberCoroutineScope()
    var step by remember(document) { mutableStateOf(if (document == null) TeachStep.PHOTO else TeachStep.SAVE) }
    var photo by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var corners by remember { mutableStateOf<List<ImagePoint>>(emptyList()) }
    var sheet by remember(document) {
        mutableStateOf(document?.taughtForm?.let { TaughtSheet(it, SheetPhoto.picture(it.picture).asImageBitmap()) { it.enlargedPicture() } })
    }
    var areas by remember(document) { mutableStateOf(document?.let(TaughtFormDocuments::areasOf).orEmpty()) }
    var name by rememberSaveable(document?.id) { mutableStateOf(document?.name.orEmpty()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var trial by remember { mutableStateOf<TaughtFormTrial?>(null) }
    // The camera may push the app out of memory; the picture must still arrive at the right step.
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var trying by rememberSaveable { mutableStateOf(false) }

    fun goBack() {
        when {
            busy != null -> Unit
            step == TeachStep.PHOTO || step == TeachStep.SAVE && document != null -> onBack()
            step == TeachStep.AREAS && document != null -> step = TeachStep.SAVE
            step == TeachStep.AREAS && photo == null -> onBack()
            else -> step = TeachStep.entries[step.ordinal - 1]
        }
        problem = null
    }

    fun <T> work(text: String, action: () -> T, done: (T) -> Unit) {
        busy = text
        problem = null
        scope.launch {
            val outcome = withContext(Dispatchers.Default) { runCatching(action) }
            busy = null
            outcome.onSuccess(done).onFailure { problem = it.message ?: it.javaClass.simpleName }
        }
    }

    fun proposeCorners(bitmap: android.graphics.Bitmap): List<ImagePoint> =
        PaperEdges.find(SheetPhoto.gray(bitmap))?.points ?: run {
            val x = bitmap.width * 0.08
            val y = bitmap.height * 0.08
            listOf(ImagePoint(x, y), ImagePoint(bitmap.width - x, y), ImagePoint(bitmap.width - x, bitmap.height - y), ImagePoint(x, bitmap.height - y))
        }

    fun documentOf(form: TaughtForm): DesignerDocument = TaughtFormDocuments.document(
        form = form.including(areas.map { it.grid }),
        areas = areas,
        id = document?.id ?: "taught-${System.currentTimeMillis()}",
        name = name.trim().ifBlank { "Tanıtılan form" },
        version = document?.version ?: 1
    )

    fun receive(uri: Uri) {
        if (!trying) {
            work("Fotoğraf açılıyor…", { SheetPhoto.load(context, uri).let { it to proposeCorners(it) } }) { (loaded, found) ->
                photo = loaded
                corners = found
                step = TeachStep.CORNERS
            }
            return
        }
        val form = sheet?.form ?: return
        trial = null
        work("Kağıt okunuyor…", { tryOut(context, uri, documentOf(form)) }) { trial = it }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(::receive) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = pendingPhoto?.let(Uri::parse)
        pendingPhoto = null
        if (taken && uri != null) receive(uri)
    }
    fun openCamera() {
        runCatching {
            val folder = File(context.cacheDir, "sheet-photos").apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(folder, "kagit-${System.currentTimeMillis()}.jpg"))
        }.onSuccess { uri ->
            pendingPhoto = uri.toString()
            runCatching { camera.launch(uri) }.onFailure { feedback.error("Kamera açılamadı: ${it.message}") }
        }.onFailure { feedback.error("Kamera açılamadı: ${it.message}") }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else feedback.warning("Kamera izni verilmedi.")
    }
    fun takePhoto(forTrial: Boolean) {
        trying = forTrial
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera()
        else permission.launch(Manifest.permission.CAMERA)
    }
    fun pickPhoto(forTrial: Boolean) {
        trying = forTrial
        gallery.launch("image/*")
    }

    BackHandler(onBack = ::goBack)
    when (step) {
        TeachStep.PHOTO -> TeachPhotoStep(
            busy = busy,
            problem = problem,
            onBack = ::goBack,
            onTakePhoto = { takePhoto(forTrial = false) },
            onPickPhoto = { pickPhoto(forTrial = false) }
        )
        TeachStep.CORNERS -> photo?.let { bitmap ->
            TeachCornersStep(
                photo = bitmap,
                corners = corners,
                busy = busy,
                problem = problem,
                onBack = ::goBack,
                onCorners = { corners = it },
                onTurn = {
                    work("Fotoğraf döndürülüyor…", { SheetPhoto.turned(bitmap).let { it to proposeCorners(it) } }) { (turned, found) ->
                        photo = turned
                        corners = found
                    }
                },
                onContinue = {
                    work("Balonlar ve dersler aranıyor…", {
                        val learned = FormTeacher.learn(SheetPhoto.gray(bitmap), ImageQuadrilateral(corners[0], corners[1], corners[2], corners[3]))
                        val picture = SheetPhoto.picture(learned.sheet)
                        // Without readable headings the lessons are only called "Ders 1", "Ders 2"…
                        val words = runCatching { PictureText.read(picture) }.getOrDefault(emptyList())
                        TaughtSheet(learned.form, picture.asImageBitmap()) { learned.sheet } to TaughtFormSuggestions.of(learned.form, words)
                    }) { (learned, found) ->
                        sheet = learned
                        areas = found
                        trial = null
                        step = TeachStep.AREAS
                    }
                }
            )
        }
        TeachStep.AREAS -> sheet?.let { shown ->
            TeachAreasStep(
                sheet = shown,
                areas = areas,
                onBack = ::goBack,
                onAreas = {
                    areas = it
                    trial = null
                },
                onContinue = { step = TeachStep.SAVE }
            )
        }
        TeachStep.SAVE -> sheet?.let { shown ->
            TeachSaveStep(
                sheet = shown,
                saved = document != null,
                canSave = canSave,
                changed = document == null || name.trim() != document.name || areas != TaughtFormDocuments.areasOf(document),
                areas = areas,
                name = name,
                busy = busy,
                problem = problem,
                trial = trial,
                onName = { name = it },
                onBack = ::goBack,
                onEditAreas = { step = TeachStep.AREAS },
                onTryPhoto = { takePhoto(forTrial = true) },
                onTryPicture = { pickPhoto(forTrial = true) },
                onSave = {
                    runCatching { documentOf(shown.form) }.onSuccess(onSave).onFailure { problem = it.message }
                }
            )
        }
    }
}

/** Bir dolu kağıttan okunanlar; öğretmen kağıtla karşılaştırır. */
internal class TaughtFormTrial(val fields: List<Pair<String, String>>, val lessons: List<Pair<String, String>>)

private fun tryOut(context: android.content.Context, uri: Uri, document: DesignerDocument): TaughtFormTrial {
    val template = DesignerTemplateCompiler.compile(document)
    val read = GalleryOmrReader.read(context, uri, template)
    read.requireReadable()
    val questions = read.bubbleResult.questions.associateBy { it.questionId }
    val fields = document.let(TaughtFormDocuments::areasOf).filter { it.kind != TaughtAreaKind.LESSON }.map { area ->
        val grid = read.markGridResult.grid(if (area.kind == TaughtAreaKind.NUMBER) "number-1" else "booklet-1")
        area.name to grid?.columns.orEmpty().joinToString("") { it.selectedValue ?: "–" }
    }
    val lessons = ManualAnswerKeyBuilder.sections(document, template).map { section ->
        section.label to section.questionIds.chunked(5).joinToString(" ") { group ->
            group.joinToString("") { id -> questions[id]?.selectedChoice ?: "–" }
        }
    }
    return TaughtFormTrial(fields, lessons)
}

/** Derslerin sınavda görüneceği hâli: aynı adı taşıyan alanlar tek derstir. */
internal fun List<TaughtArea>.lessonCounts(): List<Pair<String, Int>> = filter { it.kind == TaughtAreaKind.LESSON && it.questionCount > 0 }
    .groupBy { com.okulyonetim.optikokuyucu.text.TurkishText.searchKey(it.name) }
    .values.map { parts -> parts.first().name to parts.sumOf { it.questionCount } }
