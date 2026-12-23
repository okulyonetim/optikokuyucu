package com.okulyonetim.optikokuyucu.omr.designer

import com.okulyonetim.optikokuyucu.omr.template.TemplatePoint
import com.okulyonetim.optikokuyucu.omr.template.TemplateRect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Finds a place for every area of a form on its page. Used by the form wizard, when the paper size
 * changes and by "Yeniden Yerleştir".
 *
 * Bubbles keep their printed size on every paper. What may change is the position of an area, the
 * number of columns its questions are split into, the row spacing and the width of text boxes.
 */
object DesignerAutoLayout {
    /** Clear distance between two areas, about 3 mm; also satisfies the ink clearance around marks. */
    private const val GAP = 14.0
    private const val MAX_SPREAD_GAP = 70.0
    private const val LINE_ATTACH_DISTANCE = 12.0
    private const val MIN_TEXT_WIDTH = 170.0
    private const val MIN_ROWS = 5
    private const val MAX_QUESTION_COLUMNS = 8
    private const val EPSILON = 1e-6
    private val ROW_GAPS = listOf(DesignerEditorLayout.ANSWER_ROW_GAP, 26.0, 24.0)
    private val TEXT_WIDTH_FACTORS = listOf(1.0, 0.8, 0.65, 0.5, 0.4)
    private val SIDE_BAND_FACTORS = listOf(0.24, 0.3, 0.36, 0.42)

    /** The safe area without the strips above and below that touch the corner markers. */
    fun contentArea(document: DesignerDocument): TemplateRect {
        val safe = DesignerPageGeometry.safeArea(document.space)
        val middle = document.space.height / 2.0
        val markers = DesignerEditSafety.fiducialExclusionAreas(document)
        val top = max(safe.top, (markers.filter { it.bottom < middle }.maxOfOrNull { it.bottom } ?: safe.top) + 1.0)
        val bottom = min(safe.bottom, (markers.filter { it.top > middle }.minOfOrNull { it.top } ?: safe.bottom) - 1.0)
        return TemplateRect(safe.left, top, safe.width, bottom - top)
    }

    /**
     * Moves the form to another page. The arrangement made by the teacher is kept whenever it still
     * fits; otherwise the areas are placed anew. Null when the form does not fit on that page at all.
     */
    fun changePage(
        document: DesignerDocument,
        paperSize: DesignerPaperSize = document.formSpec.paperSize,
        orientation: DesignerPageOrientation = document.formSpec.orientation
    ): DesignerDocument? {
        val page = DesignerPageGeometry.apply(document, paperSize, orientation)
        if (DesignerItems.all(page).isEmpty()) return page
        val dx = (page.space.width - document.space.width) / 2.0
        val dy = contentArea(page).top - contentArea(document).top
        val shifted = page.copy(
            components = page.components.map { DesignerComponentPlacement.translate(it, dx, dy) },
            visualElements = page.visualElements.map { moved(it, dx, dy) }
        )
        return if (isValid(shifted)) shifted else arrange(page, null, DesignerPageGeometry.safeArea(document.space).width)
    }

    /** The first page, from small to large, for which [build] succeeds. */
    fun firstFittingPage(
        preferred: DesignerPageOrientation,
        build: (DesignerPaperSize, DesignerPageOrientation) -> DesignerDocument?
    ): Pair<DesignerPaperSize, DesignerPageOrientation>? {
        val sizes = listOf(
            DesignerPaperSize.A7, DesignerPaperSize.A6, DesignerPaperSize.A5, DesignerPaperSize.A4, DesignerPaperSize.A3
        )
        val orientations = listOf(preferred) + (DesignerPageOrientation.entries - preferred)
        return sizes.firstNotNullOfOrNull { size ->
            orientations.firstOrNull { build(size, it) != null }?.let { size to it }
        }
    }

    /**
     * Places all areas on the current page: student information first, answer areas after it.
     * [order] is the reading order of a new form; without it the present positions decide.
     */
    fun arrange(document: DesignerDocument, order: List<DesignerItemRef>? = null): DesignerDocument? =
        arrange(document, order, DesignerPageGeometry.safeArea(document.space).width)

    /** [designedWidth]: usable width of the page the texts were made for; tells a title from a field. */
    private fun arrange(
        document: DesignerDocument,
        order: List<DesignerItemRef>?,
        designedWidth: Double
    ): DesignerDocument? {
        val sideTexts = document.visualElements.filterIsInstance<DesignerTextElement>()
            .filter { it.rotationDegrees == 90 || it.rotationDegrees == 270 }
        val area = contentArea(document)
        val placedSideTexts = placeSideTexts(document, sideTexts, area)
        val page = withoutSideStrips(area, document, sideTexts)

        val blocks = blocks(document, exclude = sideTexts.mapTo(hashSetOf()) { it.id })
        val sorted = if (order == null) {
            blocks.sortedWith(compareBy({ floor(it.bounds.top / 60.0) }, { it.bounds.left }))
        } else {
            blocks.sortedBy { block -> block.refs().minOf { ref -> order.indexOf(ref).let { if (it < 0) Int.MAX_VALUE else it } } }
        }
        val (answers, information) = sorted.partition { it.hasQuestions }
        val (banners, header) = information.partition { it.text != null && it.bounds.width >= designedWidth * 0.85 }

        val frames = frames(banners, header, page, document.formSpec.orientation)
        if (answers.isEmpty()) {
            return frames.firstNotNullOfOrNull { frame ->
                rebuilt(document, frame.placed + placedSideTexts).takeIf(::isValid)
            }
        }
        answerVariants(answers, page.height).forEach { variant ->
            frames.forEach { frame ->
                val placed = pack(variant, frame.answerArea, frame.obstacles) ?: return@forEach
                val result = rebuilt(document, frame.placed + spread(placed, frame) + placedSideTexts)
                if (isValid(result)) return result
            }
        }
        return null
    }

    /** One movable unit: a single area, or a box together with everything drawn inside it. */
    private class Block(val components: List<DesignerOmrComponent>, val visuals: List<DesignerVisualElement>) {
        val bounds: TemplateRect =
            union(components.map(DesignerComponentGeometry::printedBounds) + visuals.map(DesignerVisualGeometry::bounds))
        val hasQuestions = components.any { it is QuestionGroupComponent }
        val questions = (components.singleOrNull() as? QuestionGroupComponent)?.takeIf { visuals.isEmpty() }
        val text = (visuals.singleOrNull() as? DesignerTextElement)?.takeIf { components.isEmpty() }

        fun refs() = components.map { DesignerItemRef.component(it.id) } + visuals.map { DesignerItemRef.visual(it.id) }

        fun movedTo(x: Double, y: Double): Block {
            val dx = x - bounds.left
            val dy = y - bounds.top
            return Block(components.map { DesignerComponentPlacement.translate(it, dx, dy) }, visuals.map { moved(it, dx, dy) })
        }

        /** A number area with its digits below each other is wide but only a few rows high. */
        fun laidDown(): Block {
            val number = (components.singleOrNull() as? NumericGridComponent)?.takeIf { visuals.isEmpty() } ?: return this
            if (number.orientation == NumericGridOrientation.DIGITS_VERTICAL || number.digits >= number.values.size) return this
            return Block(listOf(number.copy(orientation = NumericGridOrientation.DIGITS_VERTICAL)), emptyList())
        }

        /** Text boxes and lines may become narrower; everything else keeps its size. */
        fun atMost(width: Double): Block {
            if (bounds.width <= width) return this
            val line = visuals.singleOrNull() as? DesignerLineElement
            return when {
                text != null -> Block(emptyList(), listOf(narrowed(text, width)))
                line != null && components.isEmpty() && line.start.y == line.end.y ->
                    Block(emptyList(), listOf(line.copy(end = TemplatePoint(line.start.x + width - line.strokeWidth, line.end.y))))
                else -> this
            }
        }
    }

    /** A placed header and the space it leaves for the answers. */
    private class Frame(val placed: List<Block>, val answerArea: TemplateRect, val obstacles: List<Block> = emptyList())

    private fun frames(
        banners: List<Block>,
        header: List<Block>,
        page: TemplateRect,
        orientation: DesignerPageOrientation
    ): List<Frame> {
        var top = page.top
        val placedBanners = banners.map { banner ->
            val fitted = banner.text?.let { Block(emptyList(), listOf(resized(it, page.width))) } ?: banner
            fitted.movedTo(page.left, top).also { top = it.bounds.bottom + GAP }
        }
        val body = TemplateRect(page.left, top, page.width, page.bottom - top)
        if (header.isEmpty()) return listOf(Frame(placedBanners, body))
        val lowHeader = header.map { it.laidDown() }
        val designs = if (lowHeader.indices.all { lowHeader[it] === header[it] }) listOf(header) else listOf(header, lowHeader)
        val perDesign = designs.map { headerFrames(it, body, orientation) }
        // Answers around the header look less tidy, so that is tried only after both header designs.
        return (perDesign.flatMap { it.first } + perDesign.mapNotNull { it.second })
            .map { Frame(placedBanners + it.placed, it.answerArea, it.obstacles) }
    }

    private fun headerFrames(
        header: List<Block>,
        body: TemplateRect,
        orientation: DesignerPageOrientation
    ): Pair<List<Frame>, Frame?> {
        val above = TEXT_WIDTH_FACTORS.mapNotNull { factor ->
            pack(header.map { it.atMost(max(MIN_TEXT_WIDTH, it.bounds.width * factor)).atMost(body.width) }, body)
        }.minByOrNull { placed -> placed.maxOf { it.bounds.bottom } }
        val onTop = above?.let { placed ->
            val bottom = placed.maxOf { it.bounds.bottom } + GAP * 1.5
            Frame(placed, TemplateRect(body.left, bottom, body.width, body.bottom - bottom))
        }
        val beside = SIDE_BAND_FACTORS.mapNotNull { factor ->
            val band = TemplateRect(body.left, body.top, body.width * factor, body.height)
            val placed = pack(header.map { it.atMost(band.width) }, band) ?: return@mapNotNull null
            val left = placed.maxOf { it.bounds.right } + GAP * 1.5
            Frame(placed, TemplateRect(left, body.top, body.right - left, body.height))
        }
        val around = above?.let { Frame(it, body, obstacles = it) }
        val preferred = if (orientation == DesignerPageOrientation.LANDSCAPE) beside + listOfNotNull(onTop) else listOfNotNull(onTop) + beside
        return preferred to around
    }

    /** From "as designed" to ever more, shorter question columns; the first one that fits is used. */
    private fun answerVariants(answers: List<Block>, height: Double): List<List<Block>> {
        val variants = mutableListOf(answers)
        val designedGap = answers.mapNotNull { it.questions?.rowGap }.maxOrNull() ?: return variants
        val tried = hashSetOf<Pair<Double, List<Int?>>>()
        (listOf(designedGap) + ROW_GAPS.filter { it < designedGap }).forEach { rowGap ->
            for (rows in ceil(height / rowGap).toInt() downTo MIN_ROWS) {
                val columns = answers.map { block -> block.questions?.let { ceil(it.questionCount.toDouble() / rows).toInt() } }
                if (columns.any { it != null && it > MAX_QUESTION_COLUMNS } || !tried.add(rowGap to columns)) continue
                variants += answers.mapIndexed { index, block ->
                    val group = block.questions ?: return@mapIndexed block
                    Block(listOf(withColumns(group, columns[index]!!, rowGap)), emptyList())
                }
            }
        }
        return variants
    }

    private fun withColumns(group: QuestionGroupComponent, columns: Int, rowGap: Double): QuestionGroupComponent {
        val pitch = DesignerComponentGeometry.questionNumberReach(group) +
            (group.choices.size - 1) * group.choiceGap + group.bubbleRadius + GAP * 0.6
        return group.copy(
            columns = columns,
            rowGap = rowGap,
            columnGap = if (columns == 1) group.columnGap else pitch,
            orientation = QuestionGroupOrientation.VERTICAL
        )
    }

    /** Puts each block at the highest, then leftmost free spot, which reads like lines of text. */
    private fun pack(blocks: List<Block>, area: TemplateRect, obstacles: List<Block> = emptyList()): List<Block>? {
        if (area.width <= 0.0 || area.height <= 0.0) return null
        if (blocks.sumOf { it.bounds.width * it.bounds.height } > area.width * area.height) return null
        val occupied = obstacles.mapTo(mutableListOf()) { it.bounds }
        return blocks.map { block ->
            val width = block.bounds.width
            val height = block.bounds.height
            val columns = (occupied.map { it.right + GAP } + area.left).filter { it + width <= area.right + EPSILON }.sorted()
            val rows = (occupied.map { it.bottom + GAP } + area.top).filter { it + height <= area.bottom + EPSILON }.sorted()
            val spot = rows.firstNotNullOfOrNull { y ->
                columns.firstOrNull { x ->
                    occupied.none { other ->
                        x < other.right + GAP - EPSILON && other.left < x + width + GAP - EPSILON &&
                            y < other.bottom + GAP - EPSILON && other.top < y + height + GAP - EPSILON
                    }
                }?.let { x -> x to y }
            } ?: return null
            block.movedTo(spot.first, spot.second).also { occupied += it.bounds }
        }
    }

    /** Uses left-over width: a single row of lessons is spread, several rows are centered together. */
    private fun spread(answers: List<Block>, frame: Frame): List<Block> {
        if (frame.obstacles.isNotEmpty()) return answers
        val area = frame.answerArea
        val top = answers.first().bounds.top
        if (answers.any { it.bounds.top - top > EPSILON }) {
            val dx = (area.right - answers.maxOf { it.bounds.right }) / 2.0
            return answers.map { it.movedTo(it.bounds.left + dx, it.bounds.top) }
        }
        evenColumns(answers, area)?.let { return it }
        val widths = answers.sumOf { it.bounds.width }
        val gap = if (answers.size == 1) 0.0 else min(MAX_SPREAD_GAP, (area.width - widths) / (answers.size - 1))
        var x = area.left + (area.width - widths - gap * (answers.size - 1)) / 2.0
        return answers.map { block -> block.movedTo(x, block.bounds.top).also { x += block.bounds.width + gap } }
    }

    /**
     * Lessons of the same shape get columns of equal width, measured at the bubbles. Long titles would
     * otherwise push some columns further apart than others.
     */
    private fun evenColumns(answers: List<Block>, area: TemplateRect): List<Block>? {
        val groups = answers.map { it.questions ?: return null }
        if (groups.map { it.columns to it.choices.size }.distinct().size > 1) return null
        val centers = groups.map { DesignerComponentGeometry.bounds(it).center.x }
        val before = answers.indices.maxOf { centers[it] - answers[it].bounds.left }
        val after = answers.indices.maxOf { answers[it].bounds.right - centers[it] }
        // Titles already carry touch padding on both sides, so blocks may stand directly next to each other.
        val pitch = min((area.width - before - after) / max(1, answers.size - 1), before + after + MAX_SPREAD_GAP)
        if (answers.size > 1 && pitch < before + after) return null
        val used = before + after + pitch * (answers.size - 1)
        val first = area.left + (area.width - used) / 2.0 + before
        return answers.mapIndexed { index, block ->
            block.movedTo(first + pitch * index - (centers[index] - block.bounds.left), block.bounds.top)
        }
    }

    private fun blocks(document: DesignerDocument, exclude: Set<String>): List<Block> {
        val items = document.components.map { Block(listOf(it), emptyList()) } +
            document.visualElements.filterNot { it.id in exclude }.map { Block(emptyList(), listOf(it)) }
        val groups = mutableListOf<List<Block>>()
        items.forEach { item ->
            val (joined, others) = groups.partition { group -> group.any { belongTogether(it, item) } }
            groups.clear()
            groups += others
            groups += listOf(joined.flatten() + item)
        }
        return groups.map { group -> Block(group.flatMap { it.components }, group.flatMap { it.visuals }) }
    }

    /** Frames and pictures stay with their content, underlines with their text. */
    private fun belongTogether(first: Block, second: Block): Boolean {
        val visuals = listOfNotNull(first.visuals.singleOrNull(), second.visuals.singleOrNull())
        val distance = when {
            visuals.any { it is DesignerBoxElement || it is DesignerImageElement } -> 0.0
            visuals.any { it is DesignerLineElement } -> LINE_ATTACH_DISTANCE
            else -> return false
        }
        return first.bounds.left < second.bounds.right + distance && second.bounds.left < first.bounds.right + distance &&
            first.bounds.top < second.bounds.bottom + distance && second.bounds.top < first.bounds.bottom + distance
    }

    private fun placeSideTexts(
        document: DesignerDocument,
        texts: List<DesignerTextElement>,
        area: TemplateRect
    ): List<Block> = texts.map { text ->
        val left = if (isOnLeft(document, text)) area.left else area.right - text.bounds.width
        Block(emptyList(), listOf(text.copy(bounds = TemplateRect(left, area.top, text.bounds.width, area.height))))
    }

    private fun withoutSideStrips(
        area: TemplateRect,
        document: DesignerDocument,
        texts: List<DesignerTextElement>
    ): TemplateRect {
        val (onLeft, onRight) = texts.partition { isOnLeft(document, it) }
        val left = onLeft.maxOfOrNull { it.bounds.width + GAP } ?: 0.0
        val right = onRight.maxOfOrNull { it.bounds.width + GAP } ?: 0.0
        return TemplateRect(area.left + left, area.top, area.width - left - right, area.height)
    }

    /** Text turned by 270° reads upwards on the left edge, 90° downwards on the right edge. */
    private fun isOnLeft(document: DesignerDocument, text: DesignerTextElement): Boolean =
        if (text.rotationDegrees == 270) true
        else text.bounds.left + text.bounds.width / 2.0 < document.space.width / 4.0

    private fun rebuilt(document: DesignerDocument, placed: List<Block>): DesignerDocument {
        val components = placed.flatMap { it.components }.associateBy { it.id }
        val visuals = placed.flatMap { it.visuals }.associateBy { it.id }
        return document.copy(
            components = document.components.map { components.getValue(it.id) },
            visualElements = document.visualElements.map { visuals.getValue(it.id) }
        )
    }

    private fun isValid(document: DesignerDocument): Boolean =
        DesignerItems.all(document).all { item ->
            DesignerEditSafety.isPlacementSafe(document, requireNotNull(DesignerItems.placementBounds(document, item)))
        } && TemplateReadabilityAnalyzer.analyze(document).canSave

    private fun resized(text: DesignerTextElement, width: Double) = text.copy(bounds = text.bounds.copy(width = width))

    /** Printed text is cut at the edge of its box, so a narrower box may need smaller letters. */
    private fun narrowed(text: DesignerTextElement, width: Double): DesignerTextElement {
        val letters = text.text.split('\n').maxOf { it.length }.coerceAtLeast(1)
        val fitting = width / (letters * 0.6)
        return resized(text, width).copy(fontSize = min(text.fontSize, max(11.0, fitting)))
    }

    /** Ignores the lock: it protects against accidental dragging, not against a new page. */
    private fun moved(element: DesignerVisualElement, dx: Double, dy: Double): DesignerVisualElement {
        fun TemplateRect.shifted() = copy(left = left + dx, top = top + dy)
        fun TemplatePoint.shifted() = TemplatePoint(x + dx, y + dy)
        return when (element) {
            is DesignerTextElement -> element.copy(bounds = element.bounds.shifted())
            is DesignerImageElement -> element.copy(bounds = element.bounds.shifted())
            is DesignerBoxElement -> element.copy(bounds = element.bounds.shifted())
            is DesignerLineElement -> element.copy(start = element.start.shifted(), end = element.end.shifted())
        }
    }

    private fun union(rects: List<TemplateRect>): TemplateRect {
        val left = rects.minOf { it.left }
        val top = rects.minOf { it.top }
        return TemplateRect(left, top, rects.maxOf { it.right } - left, rects.maxOf { it.bottom } - top)
    }
}
