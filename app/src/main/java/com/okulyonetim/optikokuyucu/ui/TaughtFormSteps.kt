package com.okulyonetim.optikokuyucu.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.okulyonetim.optikokuyucu.omr.designer.TaughtArea
import com.okulyonetim.optikokuyucu.omr.designer.TaughtAreaKind
import com.okulyonetim.optikokuyucu.omr.designer.TaughtFormSuggestions
import com.okulyonetim.optikokuyucu.omr.designer.inSheetOrder
import com.okulyonetim.optikokuyucu.omr.fiducial.BubbleGrid
import com.okulyonetim.optikokuyucu.omr.fiducial.BubbleLattice
import com.okulyonetim.optikokuyucu.omr.fiducial.TaughtForm
import com.okulyonetim.optikokuyucu.omr.geometry.ImagePoint
import com.okulyonetim.optikokuyucu.settings.AppSettingsRepository
import com.okulyonetim.optikokuyucu.ui.theme.OptikOverlay
import com.okulyonetim.optikokuyucu.ui.theme.OptikShape
import com.okulyonetim.optikokuyucu.ui.theme.OptikSpacing
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun TeachPhotoStep(busy: String?, problem: String?, onBack: () -> Unit, onTakePhoto: () -> Unit, onPickPhoto: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = "Form tanıt", subtitle = "Yayınevi formunu uygulamaya ekle", onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.page).padding(bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            ProductSettingsSection("Boş bir kağıdın fotoğrafını çek", "Bir kez tanıtman yeter. Sonra o formun bütün kağıtlarını kendi formların gibi okutursun.") {
                listOf(
                    "Üzerine hiç işaret konmamış, katlanmamış bir kağıt seç.",
                    "Kağıdı koyu renkli düz bir yere koy, gölge düşmesin.",
                    "Telefonu tam üstten tut. Dört köşe de görünsün, kağıt ekranı doldursun."
                ).forEachIndexed { index, text ->
                    Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
                        Text("${index + 1}", style = numeralStyle(16.sp), color = MaterialTheme.colorScheme.primary)
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            problem?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
            ProductPrimaryButton("Fotoğraf çek", onTakePhoto, Modifier.fillMaxWidth(), Icons.Rounded.PhotoCamera, enabled = busy == null)
            ProductSecondaryButton(onPickPhoto, Modifier.fillMaxWidth(), enabled = busy == null) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.padding(end = OptikSpacing.sm).size(20.dp))
                Text("Galeriden seç", style = MaterialTheme.typography.labelLarge)
            }
            busy?.let { BusyLine(it) }
        }
    }
}

@Composable
internal fun TeachCornersStep(
    photo: Bitmap,
    corners: List<ImagePoint>,
    busy: String?,
    problem: String?,
    onBack: () -> Unit,
    onCorners: (List<ImagePoint>) -> Unit,
    onTurn: () -> Unit,
    onContinue: () -> Unit
) {
    val picture = remember(photo) { photo.asImageBitmap() }
    val size = Size(photo.width.toFloat(), photo.height.toFloat())
    val current by rememberUpdatedState(corners)
    val change by rememberUpdatedState(onCorners)
    var held by remember(photo) { mutableStateOf<Int?>(null) }
    val handle = remember(photo) {
        object : SheetHandle {
            var offset = Offset.Zero
            override fun grab(point: Offset, reach: Float): Boolean {
                val nearest = current.indices.minByOrNull { hypot(current[it].x - point.x, current[it].y - point.y) } ?: return false
                val corner = Offset(current[nearest].x.toFloat(), current[nearest].y.toFloat())
                if ((corner - point).getDistance() > reach * 1.4f) return false
                offset = corner - point
                held = nearest
                return true
            }

            override fun drag(point: Offset) {
                val index = held ?: return
                val target = point + offset
                val moved = ImagePoint(target.x.coerceIn(0f, size.width).toDouble(), target.y.coerceIn(0f, size.height).toDouble())
                change(current.mapIndexed { i, old -> if (i == index) moved else old })
            }

            override fun drop(cancelled: Boolean) {
                held = null
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(
            title = "Kağıdın köşeleri",
            onBack = onBack,
            actions = { ProductBarAction(Icons.AutoMirrored.Rounded.RotateRight, "Fotoğrafı döndür", enabled = busy == null, onClick = onTurn) }
        )
        SheetBoard(
            picture = picture,
            size = size,
            description = "Kağıdın fotoğrafı ve dört köşesi",
            handle = handle,
            modifier = Modifier.weight(1f).fillMaxWidth().background(BOARD)
        ) { view ->
            val points = corners.map { view.at(it.x, it.y) }
            val outline = Path().apply {
                points.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
                close()
            }
            drawPath(outline, OptikOverlay.locked, style = Stroke(2.dp.toPx()))
            points.forEachIndexed { index, point ->
                drawCircle(Color.White, 11.dp.toPx(), point, style = Stroke(5.dp.toPx()))
                drawCircle(if (index == held) OptikOverlay.trackingAccent else OptikOverlay.key, 11.dp.toPx(), point, style = Stroke(3.dp.toPx()))
            }
            // The finger hides the corner, so it is shown enlarged in the free upper corner of the screen.
            held?.let { index ->
                val radius = 56.dp.toPx()
                val left = points[index].x > this.size.width / 2
                val center = Offset(if (left) radius + 12.dp.toPx() else this.size.width - radius - 12.dp.toPx(), radius + 12.dp.toPx())
                clipPath(Path().apply { addOval(Rect(center, radius)) }) {
                    drawRect(BOARD, center - Offset(radius, radius), Size(radius * 2, radius * 2))
                    drawImage(
                        picture,
                        dstOffset = IntOffset(
                            (center.x - corners[index].x * view.scale * LOUPE).roundToInt(),
                            (center.y - corners[index].y * view.scale * LOUPE).roundToInt()
                        ),
                        dstSize = IntSize((size.width * view.scale * LOUPE).roundToInt(), (size.height * view.scale * LOUPE).roundToInt())
                    )
                }
                drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
                drawLine(OptikOverlay.wrong, center - Offset(10.dp.toPx(), 0f), center + Offset(10.dp.toPx(), 0f), 1.5.dp.toPx())
                drawLine(OptikOverlay.wrong, center - Offset(0f, 10.dp.toPx()), center + Offset(0f, 10.dp.toPx()), 1.5.dp.toPx())
            }
        }
        BottomArea {
            if (problem != null) ProductNotice(problem, tone = ProductBadgeTone.RED)
            else Text(
                "Halkaları kağıdın dört köşesine getir. Yazılar yan veya ters duruyorsa önce fotoğrafı döndür.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (busy != null) BusyLine(busy) else ProductPrimaryButton("Devam", onContinue, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun TeachAreasStep(
    sheet: TaughtSheet,
    areas: List<TaughtArea>,
    onBack: () -> Unit,
    onAreas: (List<TaughtArea>) -> Unit,
    onContinue: () -> Unit
) {
    val feedback = LocalAppFeedback.current
    val current by rememberUpdatedState(areas)
    var framing by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<Rect?>(null) }
    /** Düzenlenen alan ve listedeki yeri; yeni alanda yer yoktur. */
    var editing by remember { mutableStateOf<Pair<Int?, TaughtArea>?>(null) }
    /** Çerçeveye oturtulan, öğretmenin sütun ve satır sayısını denetlediği balonlar. */
    var placing by remember { mutableStateOf<PlacedGrid?>(null) }
    val measurer = rememberTextMeasurer()

    fun begin(grid: BubbleGrid) {
        editing = null to newArea(grid, current)
    }

    BackHandler(enabled = placing != null || framing) {
        placing = null
        framing = false
    }

    val handle = remember(sheet) {
        object : SheetHandle {
            var start = Offset.Zero
            override fun grab(point: Offset, reach: Float): Boolean {
                start = point
                return framing
            }

            override fun drag(point: Offset) {
                frame = Rect(min(start.x, point.x), min(start.y, point.y), max(start.x, point.x), max(start.y, point.y))
            }

            override fun drop(cancelled: Boolean) {
                val drawn = frame
                frame = null
                if (cancelled || drawn == null) return
                if (min(drawn.width, drawn.height) < TaughtForm.BUBBLE_RADIUS * 1.5) {
                    feedback.warning("Çerçeve çok küçük. Alanın ilk balonundan son balonuna kadar sürükle.")
                    return
                }
                framing = false
                val grid = TaughtFormSuggestions.gridIn(sheet.form, drawn.left.toDouble(), drawn.top.toDouble(), drawn.right.toDouble(), drawn.bottom.toDouble())
                if (grid != null && grid.fills(drawn)) begin(grid)
                else BubbleLattice(sheet.print, drawn.left.toDouble(), drawn.top.toDouble(), drawn.right.toDouble(), drawn.bottom.toDouble()).let { lattice ->
                    placing = PlacedGrid(lattice, lattice.best(sheet.form))
                }
            }

            override fun tap(point: Offset, reach: Float) {
                if (placing != null) return
                val margin = TaughtForm.BUBBLE_RADIUS * 1.4
                val index = current.indexOfFirst {
                    point.x in it.grid.left - margin..it.grid.right + margin && point.y in it.grid.top - margin..it.grid.bottom + margin
                }
                if (index >= 0) editing = index to current[index]
                else TaughtFormSuggestions.gridAt(sheet.form, point.x.toDouble(), point.y.toDouble())?.let(::begin)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = "Kağıttaki alanlar", onBack = onBack)
        SheetBoard(
            picture = sheet.picture,
            size = Size(sheet.form.space.width.toFloat(), sheet.form.space.height.toFloat()),
            description = "Kağıt ve üzerindeki alanlar",
            handle = handle,
            modifier = Modifier.weight(1f).fillMaxWidth().background(BOARD)
        ) { view ->
            val placed = placing
            if (placed == null) areas.forEach { drawArea(it, view, measurer) } else drawBubbles(placed.grid, view)
            frame?.let { drawn ->
                val from = view.at(drawn.left.toDouble(), drawn.top.toDouble())
                val size = Size(drawn.width * view.scale, drawn.height * view.scale)
                drawRect(OptikOverlay.selection.copy(alpha = 0.14f), from, size)
                drawRect(OptikOverlay.selection, from, size, style = Stroke(2.dp.toPx()))
            }
        }
        val placed = placing
        if (placed != null) BottomArea {
            Text(
                "Mavi halkalar balonların tam üstüne gelmeli. Gelmiyorsa sayıları düzelt. İki parmakla yakınlaştırıp bakabilirsin.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AreaStepper("Sütun", placed.grid.columns.size, 1, placed.lattice.mostColumns) { placing = placed.with(it, placed.grid.rows.size) }
            AreaStepper("Satır", placed.grid.rows.size, 1, placed.lattice.mostRows) { placing = placed.with(placed.grid.columns.size, it) }
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                ProductSecondaryButton(onClick = { placing = null }, modifier = Modifier.weight(1f), shape = OptikShape.md) {
                    Text("Vazgeç", style = MaterialTheme.typography.labelLarge)
                }
                ProductPrimaryButton("Bu balonlar", {
                    placing = null
                    begin(placed.grid)
                }, Modifier.weight(1f))
            }
        } else BottomArea {
            Text(
                when {
                    framing -> "Parmağını alanın ilk balonundan son balonuna sürükle. Balonların hepsi çerçevenin içinde kalsın."
                    areas.isEmpty() -> "Kağıtta bir dersin balonlarına dokun."
                    else -> "Yanlış alana dokunup düzelt. Eksik veya kısa kalan alanın çevresine çerçeve çiz, eskisinin yerine geçer."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                areas.forEachIndexed { index, area ->
                    ProductSecondaryButton(onClick = { editing = index to area }, shape = OptikShape.pill) {
                        Box(Modifier.padding(end = OptikSpacing.sm).size(10.dp).clip(OptikShape.pill).background(area.kind.ink))
                        Text(
                            if (area.kind == TaughtAreaKind.LESSON) "${area.name}, ${area.questionCount}" else area.name,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                ProductSecondaryButton(onClick = { framing = !framing }, modifier = Modifier.weight(1f), shape = OptikShape.md) {
                    Icon(Icons.Rounded.CropFree, contentDescription = null, modifier = Modifier.padding(end = OptikSpacing.sm).size(20.dp))
                    Text(if (framing) "Vazgeç" else "Çerçeve çiz", style = MaterialTheme.typography.labelLarge)
                }
                ProductPrimaryButton("Devam", onContinue, Modifier.weight(1f), enabled = areas.lessonCounts().isNotEmpty())
            }
        }
    }

    editing?.let { (index, area) ->
        AreaSheet(
            area = area,
            isNew = index == null,
            onDismiss = { editing = null },
            onRemove = {
                onAreas(areas.filterIndexed { i, _ -> i != index })
                editing = null
            },
            onDone = { changed ->
                val others = areas.filterIndexed { i, other ->
                    // A frame drawn over an old area replaces it, and a sheet has one number and one booklet.
                    i == index || !other.overlaps(changed) && (changed.kind == TaughtAreaKind.LESSON || other.kind != changed.kind)
                }
                onAreas((if (index == null) others + changed else others.map { if (it === areas[index]) changed else it }).inSheetOrder())
                editing = null
            }
        )
    }
}

/** Bir çerçevenin içine yerleştirilen balonlar. */
private class PlacedGrid(val lattice: BubbleLattice, val grid: BubbleGrid) {
    fun with(columns: Int, rows: Int) = PlacedGrid(lattice, lattice.with(columns, rows))
}

/** Çerçevenin içinde kalan kenarda bulunamamış bir sıra balon daha olabilir. */
private fun BubbleGrid.fills(frame: Rect): Boolean {
    fun step(places: List<Double>) = places.zipWithNext { a, b -> b - a }.minOrNull() ?: (TaughtForm.BUBBLE_RADIUS * 2.6)
    return left - frame.left < step(columns) && frame.right - right < step(columns) && top - frame.top < step(rows) && frame.bottom - bottom < step(rows)
}

/** Yeni alanın ne olduğu tahmin edilir; öğretmen açılan pencerede değiştirebilir. */
private fun newArea(grid: BubbleGrid, others: List<TaughtArea>): TaughtArea {
    // Kısa kalan bir alanın yeniden çizilen hâli: adı ve türü belli.
    val same = others.filter { it.overlaps(TaughtArea(it.kind, it.name, grid)) }.singleOrNull()?.copy(grid = grid, questionCount = grid.rows.size)
    if (same != null && same.problem() == null) return same
    val kind = when {
        grid.rows.size == 1 || grid.columns.size == 1 -> TaughtAreaKind.BOOKLET
        grid.rows.size == 10 && grid.columns.size > 5 || grid.columns.size == 10 -> TaughtAreaKind.NUMBER
        else -> TaughtAreaKind.LESSON
    }
    val name = if (kind == TaughtAreaKind.LESSON) "Ders ${others.count { it.kind == TaughtAreaKind.LESSON } + 1}" else kind.label
    return TaughtArea(kind, name, grid)
}

@Composable
private fun AreaSheet(area: TaughtArea, isNew: Boolean, onDismiss: () -> Unit, onRemove: () -> Unit, onDone: (TaughtArea) -> Unit) {
    ProductActionSheet(title = if (isNew) "Yeni alan" else area.name, onDismiss = onDismiss) {
        AreaSheetContent(area, isNew, onRemove, onDone)
    }
}

@Composable
internal fun AreaSheetContent(area: TaughtArea, isNew: Boolean, onRemove: () -> Unit, onDone: (TaughtArea) -> Unit) {
    val context = LocalContext.current
    val names = remember {
        // "Din Kültürü ve Ahlak Bilgisi" is already there under its short name.
        val own = AppSettingsRepository(context.applicationContext).load().subjects.filter { TaughtFormSuggestions.lessonIn(it) !in TaughtFormSuggestions.lessonNames }
        TaughtFormSuggestions.lessonNames + own
    }
    var draft by remember(area) { mutableStateOf(area) }
    val problem = draft.problem() ?: "Dersin adını yaz.".takeIf { draft.kind == TaughtAreaKind.LESSON && draft.name.isBlank() }
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
    ) {
        Text(
            "${draft.grid.columns.size} sütun, ${draft.grid.rows.size} satır balon",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ProductSegmentedChoice(
            options = TaughtAreaKind.entries.map { it to it.label },
            selected = draft.kind,
            onSelect = { kind ->
                draft = draft.copy(kind = kind, name = if (kind == TaughtAreaKind.LESSON) area.name.takeIf { area.kind == kind }.orEmpty() else kind.label)
            }
        )
        when (draft.kind) {
            TaughtAreaKind.LESSON -> {
                ProductTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it.take(MAX_NAME)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Ders adı") },
                    singleLine = true,
                    supportingText = { Text("İki sütuna basılmış bir derste iki alana da aynı adı ver.") }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm), verticalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                    names.forEach { name ->
                        ProductFilterPill(name, selected = draft.name == name) { draft = draft.copy(name = name) }
                    }
                }
                AreaStepper("Kullanılan soru", draft.questionCount, 1, draft.grid.rows.size) { draft = draft.copy(questionCount = it) }
            }
            TaughtAreaKind.NUMBER -> ProductSegmentedChoice(
                options = listOf(false to "0 en başta", true to "0 en sonda"),
                selected = draft.zeroLast,
                onSelect = { draft = draft.copy(zeroLast = it) }
            )
            TaughtAreaKind.BOOKLET -> Text(
                "Balonlar sırayla A, B, C… sayılır.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        problem?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
        ProductPrimaryButton(if (isNew) "Ekle" else "Tamam", { onDone(draft.copy(name = draft.name.trim())) }, Modifier.fillMaxWidth(), enabled = problem == null)
        if (!isNew) ProductSecondaryButton(onRemove, Modifier.fillMaxWidth()) {
            Text("Bu alanı okuma", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun TeachSaveStep(
    sheet: TaughtSheet,
    saved: Boolean,
    canSave: Boolean,
    changed: Boolean,
    areas: List<TaughtArea>,
    name: String,
    busy: String?,
    problem: String?,
    trial: TaughtFormTrial?,
    onName: (String) -> Unit,
    onBack: () -> Unit,
    onEditAreas: () -> Unit,
    onTryPhoto: () -> Unit,
    onTryPicture: () -> Unit,
    onSave: () -> Unit
) {
    val lessons = areas.lessonCounts()
    Column(modifier = Modifier.fillMaxSize()) {
        ProductTopBar(title = if (saved) name.ifBlank { "Form" } else "Formu kaydet", subtitle = if (saved) "Tanıtılan form" else null, onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = OptikSpacing.page).padding(bottom = OptikSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(OptikSpacing.md)
        ) {
            if (canSave) ProductTextField(
                value = name,
                onValueChange = { onName(it.take(MAX_NAME)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Form adı") },
                placeholder = { Text("Örneğin yayınevinin adı") },
                singleLine = true
            )
            ProductSettingsSection("Okunacak alanlar") {
                lessons.forEach { (lesson, count) -> AreaLine(lesson, "$count soru") }
                areas.filter { it.kind != TaughtAreaKind.LESSON }.forEach { area ->
                    AreaLine(area.name, if (area.kind == TaughtAreaKind.NUMBER) "${area.digitCount} hane" else "${max(area.grid.columns.size, area.grid.rows.size)} seçenek")
                }
                AreaLine("Toplam", "${lessons.sumOf { it.second }} soru", strong = true)
                if (areas.none { it.kind == TaughtAreaKind.NUMBER }) {
                    Text(
                        "Öğrenci numarası alanı yok. Kağıtları okuttuktan sonra öğrencileri elle seçersin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (canSave) ProductSecondaryButton(onEditAreas, Modifier.fillMaxWidth(), enabled = busy == null) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.padding(end = OptikSpacing.sm).size(20.dp))
                    Text("Alanları düzenle", style = MaterialTheme.typography.labelLarge)
                }
            }
            ProductSettingsSection("Dolu bir kağıtla dene", "Sınavda kullanmadan önce işaretlenmiş bir kağıt okut, sonucu kağıtla karşılaştır.") {
                Row(horizontalArrangement = Arrangement.spacedBy(OptikSpacing.sm)) {
                    ProductSecondaryButton(onTryPhoto, Modifier.weight(1f), enabled = busy == null) { Text("Fotoğraf çek", style = MaterialTheme.typography.labelLarge) }
                    ProductSecondaryButton(onTryPicture, Modifier.weight(1f), enabled = busy == null) { Text("Galeriden seç", style = MaterialTheme.typography.labelLarge) }
                }
                busy?.let { BusyLine(it) }
                trial?.let { result ->
                    result.fields.forEach { (field, value) -> AreaLine(field, value) }
                    result.lessons.forEach { (lesson, answers) ->
                        Column(verticalArrangement = Arrangement.spacedBy(OptikSpacing.xxs)) {
                            Text(lesson, style = MaterialTheme.typography.titleSmall)
                            Text(answers, style = numeralStyle(15.sp, FontWeight.Medium))
                        }
                    }
                    Text("– işareti boş veya okunamayan satırdır.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            problem?.let { ProductNotice(it, tone = ProductBadgeTone.RED) }
            if (canSave && changed) ProductPrimaryButton(
                "Kaydet", onSave, Modifier.fillMaxWidth(), enabled = busy == null && name.isNotBlank() && lessons.isNotEmpty()
            )
            AreaPreview(sheet.form.space.aspectRatio.toFloat()) {
                val view = SheetView(size.width / sheet.form.space.width.toFloat(), Offset.Zero)
                drawImage(sheet.picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                areas.forEach { drawArea(it, view, null) }
            }
        }
    }
}

@Composable
private fun AreaLine(label: String, value: String, strong: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md)) {
        val style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge
        Text(label, modifier = Modifier.weight(1f), style = style)
        Text(value, style = style, color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BottomArea(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = OptikSpacing.page, vertical = OptikSpacing.md),
        verticalArrangement = Arrangement.spacedBy(OptikSpacing.md),
        content = content
    )
}

@Composable
private fun BusyLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = OptikSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OptikSpacing.md, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** Kağıt her iki temada da beyazdır; alan renkleri bu yüzden temadan bağımsızdır. */
private val TaughtAreaKind.ink: Color
    get() = when (this) {
        TaughtAreaKind.LESSON -> OptikOverlay.key
        TaughtAreaKind.NUMBER -> OptikOverlay.selection
        TaughtAreaKind.BOOKLET -> OptikOverlay.formInkDark
    }

private fun DrawScope.drawArea(area: TaughtArea, view: SheetView, measurer: TextMeasurer?) {
    val margin = TaughtForm.BUBBLE_RADIUS * 1.45
    val used = if (area.kind == TaughtAreaKind.LESSON) area.grid.rows[area.questionCount - 1] else area.grid.bottom
    val from = view.at(area.grid.left - margin, area.grid.top - margin)
    val to = view.at(area.grid.right + margin, used + margin)
    val size = Size(to.x - from.x, to.y - from.y)
    val corner = CornerRadius(4.dp.toPx())
    val ink = area.kind.ink
    drawRoundRect(ink.copy(alpha = 0.16f), from, size, corner)
    drawRoundRect(ink, from, size, corner, style = Stroke(2.dp.toPx()))
    if (measurer == null) return
    fun measured(share: Float) =
        measurer.measure(area.name, TextStyle(color = Color.White, fontSize = 11.sp * share, fontWeight = FontWeight.SemiBold), maxLines = 1)
    // The name stands inside its area; in a narrow column it is turned so that it cannot cover a neighbour.
    val turned = measured(1f).size.width + 10.dp.toPx() > size.width && size.height > size.width
    val room = if (turned) size.height else max(size.width, 60.dp.toPx())
    val text = measured((room / (measured(1f).size.width + 12.dp.toPx())).coerceIn(0.6f, 1f))
    val label = Size(text.size.width + 10.dp.toPx(), text.size.height + 4.dp.toPx())
    // One or two rows would vanish behind their name, so it stands above them.
    val low = !turned && size.height < label.height * 2
    val middle = Offset(from.x + size.width / 2, if (low) from.y - label.height / 2 - 1.dp.toPx() else from.y + size.height / 2)
    rotate(if (turned) -90f else 0f, middle) {
        val place = middle - Offset(label.width / 2, label.height / 2)
        drawRoundRect(ink, place, label, CornerRadius(6.dp.toPx()))
        drawText(text, topLeft = place + Offset(5.dp.toPx(), 2.dp.toPx()))
    }
}

private fun DrawScope.drawBubbles(grid: BubbleGrid, view: SheetView) {
    val radius = TaughtForm.BUBBLE_RADIUS.toFloat() * view.scale
    grid.columns.forEach { x ->
        grid.rows.forEach { y -> drawCircle(OptikOverlay.selection, radius, view.at(x, y), style = Stroke(1.6.dp.toPx())) }
    }
}

private val BOARD = Color(0xFF1B2420)
private const val LOUPE = 3f
private const val MAX_NAME = 60
