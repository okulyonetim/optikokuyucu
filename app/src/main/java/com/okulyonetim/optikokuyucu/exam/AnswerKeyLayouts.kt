package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.text.TurkishText
import java.util.Locale
import kotlin.math.abs

/** The answers of one lesson in one booklet; a cancelled or unreadable question has no letter. */
internal class KeyList(val booklet: String?, val title: String, val answers: Map<Int, String?>)

/** One way in which publishers print their keys. Returns nothing when the file looks different. */
internal fun interface KeyLayout {
    fun lists(lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList>
}

/** One line of a page, with "12.A" and "12) A" taken apart into a number and a letter. */
internal class KeyLine(val page: Int, val baseline: Float, val words: List<PdfWord>) {
    val key: String = TurkishText.searchKey(words.joinToString(" ") { it.text })

    /** The booklet named on this line; of several the one closest to [x]. */
    fun bookletNear(x: Float): String? {
        val named = words.indices.mapNotNull { index ->
            val pair = TurkishText.searchKey(words.drop(index).take(3).joinToString(" ") { it.text })
            BOOKLET_STARTS.firstNotNullOfOrNull { it.find(pair) }?.let { it.groupValues[1] to words[index].center }
        }
        val letter = named.minByOrNull { abs(it.second - x) }?.first ?: BOOKLET_PATTERNS.firstNotNullOfOrNull { it.find(key)?.groupValues?.get(1) }
            ?: BOOKLET_IN_HEADING.takeIf { HEADING.containsMatchIn(key) }?.find(key)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
            ?: words.firstOrNull { it.isLarge }?.text
        return letter?.uppercase(Locale.ROOT)
    }

    companion object {
        fun of(words: List<PdfWord>, tolerance: Float): List<KeyLine> = words.groupBy { it.page }.toSortedMap().flatMap { (page, onPage) ->
            val lines = mutableListOf<MutableList<PdfWord>>()
            val usual = onPage.map { it.height }.sorted()[onPage.size / 2]
            onPage.sortedBy { it.baseline }.map { word ->
                word.copy(isLarge = usual > 0f && word.height > usual * LARGE && word.text.length == 1 && word.text[0] in 'A'..'H')
            }.forEach { word ->
                val current = lines.lastOrNull()
                if (current != null && word.baseline - current.first().baseline <= tolerance) current += word
                else lines += mutableListOf(word)
            }
            lines.map { line -> KeyLine(page, line.first().baseline, line.sortedBy(PdfWord::left).flatMap(::parts)) }
        }

        private fun parts(word: PdfWord): List<PdfWord> {
            val text = word.text.trim(',', ';', '|')
            if (SEVERAL.matches(text)) {
                // "1.A,2.C,3.B" without a space between them.
                val width = (word.right - word.left) / text.length
                return NUMBER_AND_ANSWER.findAll(text).toList().flatMap { found ->
                    parts(word.copy(text = found.value, left = word.left + found.range.first * width, right = word.left + (found.range.last + 1) * width))
                }
            }
            val joined = NUMBER_AND_ANSWER.matchEntire(text) ?: return listOf(if (text.isEmpty()) word else word.copy(text = text))
            // The letter takes about as much room as one digit.
            val split = word.right - (word.right - word.left) / text.length
            return listOf(
                word.copy(text = joined.groupValues[1], right = split),
                word.copy(text = joined.groupValues[2], left = split)
            )
        }

        private val NUMBER_AND_ANSWER = Regex("(\\d{1,3})\\s*[.):\\-–=]*\\s*\\(?([A-Ea-e])\\)?")
        private val SEVERAL = Regex("(?:\\d{1,3}[.):\\-–=]*[A-E][,;/|]+)+\\d{1,3}[.):\\-–=]*[A-E]")
        private const val LARGE = 2f
        /** "DENEME SINAVI 8 (B) CEVAP ANAHTARI" */
        private val HEADING = Regex("cevap|anahtar|deneme|sinav")
        private val BOOKLET_IN_HEADING = Regex("\\(\\s*([a-h])\\s*\\)|\\b([a-h])\\s+cevap\\s+anahtar")
        private val BOOKLET_STARTS = listOf(
            Regex("^([a-h])\\s*(?:kitapci|grubu\\b)"),
            Regex("^kitapcik\\s*(?:turu)?\\s*[:-]?\\s*([a-h])\\b")
        )
        private val BOOKLET_PATTERNS = listOf(
            Regex("\\b([a-h])\\s*(?:kitapci|grubu\\b)"),
            Regex("\\bkitapcik\\s*(?:turu)?\\s*[:-]?\\s*([a-h])\\b")
        )
    }
}

private const val MAX_QUESTIONS = 200
private const val MAX_TITLE_LINES = 6
private const val MIN_ROWS = 3
/** On a scanned page the first rows may have been missed. */
private const val MAX_MISSED_START = 4
private const val SENTENCE_GAP = 4f
private val CANCELLED_SIGNS = setOf("-", "–", "*", "X", "x", "#")

private fun PdfWord.number(): Int? = text.trimEnd('.', ')', '-', ':', '–').toIntOrNull()?.takeIf { it in 1..MAX_QUESTIONS }
private fun PdfWord.answer(): String? = text.trim('(', ')').takeIf { it.length == 1 && it[0].uppercaseChar() in 'A'..'E' }?.uppercase(Locale.ROOT)
private fun PdfWord.isCell(): Boolean = answer() != null || text in CANCELLED_SIGNS || TurkishText.searchKey(text) == "iptal"

/**
 * Whether a lesson may begin with question [start]: its numbers go on from the lesson before, as in
 * "Türkçe 1-40, Sosyal 41-60". Anything else means that rows are missing.
 */
private fun continuesNumbers(start: Int, ends: List<Int>): Boolean = start - 1 in ends

/** "7  D  A  C": a question number and the answers right after it. A line can hold several. */
private class Group(val line: KeyLine, val number: Int, val numberWord: PdfWord, val cells: List<PdfWord>)

private fun groupsOf(line: KeyLine): List<Group> {
    val groups = mutableListOf<Group>()
    var index = 0
    while (index < line.words.size) {
        val number = line.words[index].number()
        if (number == null) {
            index += 1
            continue
        }
        var cells = line.words.drop(index + 1).takeWhile { it.isCell() }
        // "3 soru" and "A bölgesi" are parts of a sentence, such as the description next to an answer.
        val next = line.words.getOrNull(index + 1 + cells.size)
        val last = cells.lastOrNull() ?: line.words[index]
        val inSentence = next != null && next.number() == null && next.left - last.right < SENTENCE_GAP
        if (inSentence) cells = cells.dropLast(1)
        if (!inSentence || last !== line.words[index]) groups += Group(line, number, line.words[index], cells)
        index += 1 + cells.size
    }
    return groups
}

/** The booklet that was named last before [line], looking upwards. */
private fun bookletAbove(lines: List<KeyLine>, line: KeyLine, x: Float): String? {
    val at = lines.indexOf(line)
    return lines.subList(0, at).asReversed().firstNotNullOfOrNull { it.bookletNear(x) }
}

/**
 * One row per question. The rows hold one column per lesson, or per booklet; several such tables may
 * stand next to each other, each with its own numbers, and a long lesson may go on in the next one.
 */
internal class ColumnKeyLayout(private val scanned: Boolean) : KeyLayout {
    private class Table(first: Group) {
        val rows = mutableListOf(first)
        val page = first.line.page
        val start get() = rows.first().number
        val last get() = rows.last().number
        val top get() = rows.first().line.baseline
        val bottom get() = rows.filter { it.line.page == page }.maxOf { it.line.baseline }
        val numberLeft = first.numberWord.left
        val columns get() = rows.maxOf { it.cells.size }
        var left = 0f
        var right = Float.MAX_VALUE

        fun isBelow(group: Group, alone: Boolean): Boolean {
            val previous = rows.last().numberWord
            val word = group.numberWord
            val aligned = abs(previous.center - word.center) < NUMBER_SHIFT || abs(previous.left - word.left) < 3f || abs(previous.right - word.right) < 3f
            return aligned || alone && group.line.page != rows.last().line.page
        }

        val middle: Float get() = (numberLeft + rows.flatMap { it.cells }.maxOf { it.right }) / 2
    }

    override fun lists(lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList> {
        val tables = tablesOf(lines)
        if (tables.isEmpty()) return emptyList()
        tables.forEach { setBounds(it, tables) }
        val chains = chainsOf(tables, lines, lessons)
        return chains.flatMap { chain -> listsOf(chain, lines, tables, lessons) }.filter { it.answers.isNotEmpty() }
    }

    private fun tablesOf(lines: List<KeyLine>): List<Table> {
        val tables = mutableListOf<Table>()
        val steps = if (scanned) 1..3 else 1..1
        lines.forEach { line ->
            val groups = groupsOf(line)
            groups.forEach { group ->
                val table = tables.lastOrNull { group.number - it.last in steps && it.isBelow(group, groups.size == 1) }
                // A number without an answer belongs to a table, but never begins one.
                if (table != null) table.rows += group else if (group.cells.isNotEmpty()) tables += Table(group)
            }
        }
        return tables.onEach { table -> while (table.rows.last().cells.isEmpty()) table.rows.removeAt(table.rows.lastIndex) }
            .filter { it.rows.size >= MIN_ROWS }
    }

    /** The strip of the page that belongs to a table, for its headings. */
    private fun setBounds(table: Table, tables: List<Table>) {
        val beside = tables.filter { it !== table && it.page == table.page && it.top <= table.bottom && it.bottom >= table.top }
        table.right = beside.filter { it.numberLeft > table.numberLeft }.minOfOrNull { it.numberLeft - NUMBER_MARGIN } ?: Float.MAX_VALUE
        table.left = if (beside.any { it.numberLeft < table.numberLeft }) table.numberLeft - NUMBER_MARGIN else 0f
    }

    /** Tables whose numbers go on from an earlier table without a lesson of their own above them. */
    private fun chainsOf(tables: List<Table>, lines: List<KeyLine>, lessons: LessonMatcher): List<List<Table>> {
        val chains = mutableListOf<MutableList<Table>>()
        tables.sortedWith(compareBy({ it.page }, { it.top }, { it.numberLeft })).forEach { table ->
            if (table.start == 1 || scanned && table.start <= MAX_MISSED_START && chains.none { it.last().last == table.start - 1 }) {
                chains += mutableListOf(table)
                return@forEach
            }
            val open = chains.filter { it.last().last == table.start - 1 && it.last().columns == table.columns }
            val beside = open.lastOrNull { chain ->
                val left = chain.last()
                left.page == table.page && abs(left.top - table.top) < SAME_TOP && left.numberLeft < table.numberLeft &&
                    tables.none { it.page == table.page && abs(it.top - table.top) < SAME_TOP && it.numberLeft > left.numberLeft && it.numberLeft < table.numberLeft } &&
                    bookletOf(left, lines, tables, left.middle) == bookletOf(table, lines, tables, table.middle)
            }
            // On a picture the part before may be the one that was not read; only the neighbour is certain.
            val before = beside ?: open.lastOrNull().takeUnless { scanned }
            val own = titleAbove(listOf(table), lines, tables, lessons)
            val earlier = before?.let { titleAbove(it, lines, tables, lessons) }
            // A heading in the middle above both parts may stand in the strip of the second one.
            val sameLesson = own == null || before != null && (earlier == null || lessons.lessonOf(earlier) == lessons.lessonOf(own))
            when {
                table.columns == 1 && !sameLesson && continuesNumbers(table.start, chains.map { it.last().last }) -> chains += mutableListOf(table)
                before != null -> before += table
                scanned -> Unit
                else -> throw IllegalArgumentException(
                    "Dosyadaki tablo sırası çözülemedi: ${table.start}. sorudan önceki satırlar bulunamadı."
                )
            }
        }
        return chains
    }

    private fun listsOf(chain: List<Table>, lines: List<KeyLine>, tables: List<Table>, lessons: LessonMatcher): List<KeyList> {
        val offset = chain.first().start.let { if (it <= MAX_MISSED_START) 0 else it - 1 }
        val parts = chain.map(::columnsOf)
        val columns = List(parts.first().size) { index ->
            sortedMapOf<Int, String?>().apply { parts.forEach { part -> part[index].second.forEach { (number, choice) -> put(number - offset, choice) } } }
        }
        val centers = parts.first().map { it.first }
        val first = chain.first()
        fun booklet(x: Float): String? = bookletOf(first, lines, tables, x)
        if (columns.size == 1) return listOf(KeyList(booklet(first.middle), titleAbove(chain, lines, tables, lessons).orEmpty(), columns.single()))

        columnBooklets(first, centers, heading(first, lines, tables))?.let { booklets ->
            val lesson = titleAbove(chain, lines, tables, lessons).orEmpty()
            return columns.mapIndexed { index, answers -> KeyList(booklets[index], lesson, answers) }
        }
        val titles = columnTitles(first, centers, heading(first, lines, tables), lessons)
        return columns.mapIndexedNotNull { index, answers ->
            if (answers.isEmpty()) return@mapIndexedNotNull null
            require(titles[index].isNotBlank()) { "${index + 1}. sütunun ders adı dosyada bulunamadı." }
            KeyList(booklet(first.middle), titles[index], answers)
        }
    }

    private fun bookletOf(table: Table, lines: List<KeyLine>, tables: List<Table>, x: Float): String? =
        heading(table, lines, tables).firstNotNullOfOrNull { it.bookletNear(x) } ?: bookletAbove(lines, table.rows.first().line, x)

    /** Center and answers of every column. */
    private fun columnsOf(table: Table): List<Pair<Float, Map<Int, String?>>> {
        val fullRows = table.rows.filter { it.cells.size == table.columns }
        val centers = List(table.columns) { index -> fullRows.map { it.cells[index].center }.average().toFloat() }
        val columns = List(table.columns) { sortedMapOf<Int, String?>() }
        val halfGap = centers.zipWithNext { left, right -> right - left }.minOrNull()?.div(2) ?: Float.MAX_VALUE
        table.rows.forEach { row ->
            row.cells.forEach { cell ->
                val index = centers.indices.minBy { abs(centers[it] - cell.center) }
                require(abs(centers[index] - cell.center) < halfGap) {
                    "${row.number}. satırdaki cevapların hangi derse ait olduğu anlaşılamadı."
                }
                columns[index][row.number] = cell.answer()
            }
        }
        // Signs below the last answer are only the frame of a shorter lesson.
        columns.forEach { column -> while (column.isNotEmpty() && column.getValue(column.lastKey()) == null) column.remove(column.lastKey()) }
        return centers.zip(columns)
    }

    /** What stands above the table in its own strip, from the closest line upwards. */
    private fun heading(table: Table, lines: List<KeyLine>, tables: List<Table>, left: Float = table.left, right: Float = table.right): List<KeyLine> {
        val rows = tables.flatMap { it.rows }.map { it.line }.toSet()
        val result = mutableListOf<KeyLine>()
        for (line in lines.filter { it.page == table.page && it.baseline < table.top }.asReversed()) {
            val words = line.words.filter { it.center > left && it.center <= right }
            // The rows of the table above end the search; so does the number column of a table beside it.
            if (line in rows && words.any { it.number() != null || it.isCell() }) break
            if (words.isNotEmpty()) result += KeyLine(line.page, line.baseline, words)
        }
        return result
    }

    private fun titleAbove(chain: List<Table>, lines: List<KeyLine>, tables: List<Table>, lessons: LessonMatcher): String? {
        fun within(left: Float, right: Float): String? {
            val above = heading(chain.first(), lines, tables, left, right).take(MAX_TITLE_LINES)
            for (count in 1..above.size) for (from in 0..above.size - count) {
                val title = above.subList(from, from + count).asReversed().joinToString(" ") { line -> line.words.joinToString(" ") { it.text } }
                if (lessons.isKnown(title)) return title
            }
            return null
        }
        val first = chain.first()
        return within(first.left, first.right)
            // One heading in the middle above several number columns of the same lesson.
            ?: chain.filter { it.page == first.page && abs(it.top - first.top) < SAME_TOP }.takeIf { it.size > 1 }?.let { parts -> within(parts.minOf { it.left }, parts.maxOf { it.right }) }
    }

    /**
     * The name above each column. A name takes one to three lines and the heading of the page stands
     * right above it, so lines are added from the table upwards only until the names are known.
     */
    private fun columnTitles(table: Table, centers: List<Float>, heading: List<KeyLine>, lessons: LessonMatcher): List<String> {
        var best = List(centers.size) { "" }
        var bestCount = 0
        for (count in 1..minOf(heading.size, MAX_TITLE_LINES)) {
            val titles = List(centers.size) { mutableListOf<String>() }
            heading.take(count).asReversed().forEach { line -> line.words.forEach { word -> columnOf(word, table, centers)?.let { titles[it] += word.text } } }
            val names = titles.map { it.joinToString(" ") }
            val known = names.mapNotNull(lessons::lessonOf).distinct().size
            if (known > bestCount || count == 1) {
                best = names
                bestCount = known
            }
            if (known == centers.size) break
        }
        return best
    }

    private fun columnOf(word: PdfWord, table: Table, centers: List<Float>): Int? {
        val edges = listOf(table.rows.map { it.numberWord.center }.average().toFloat()) + centers
        val lastGap = centers.last() - edges[edges.size - 2]
        return centers.indices.firstOrNull { index ->
            val right = if (index == centers.lastIndex) centers[index] + lastGap / 2 else (centers[index] + centers[index + 1]) / 2
            word.center > (edges[index] + centers[index]) / 2 && word.center <= right
        }
    }

    /** The booklet letters when the columns are the booklets of one lesson: "SORU  A  B". */
    private fun columnBooklets(table: Table, centers: List<Float>, heading: List<KeyLine>): List<String>? =
        heading.take(MAX_BOOKLET_LINES).firstNotNullOfOrNull { line ->
            val titles = line.words.groupBy { columnOf(it, table, centers) }
            centers.indices.map { index -> BOOKLET_TITLE.matchEntire(TurkishText.searchKey(titles[index].orEmpty().joinToString(" ") { it.text }))?.groupValues?.get(1) }
                .takeIf { found -> found.none { it.isNullOrEmpty() } && found.distinct().size == found.size }
                ?.map { requireNotNull(it).uppercase(Locale.ROOT) }
        }

    private companion object {
        const val MAX_BOOKLET_LINES = 3
        const val NUMBER_SHIFT = 9f
        const val NUMBER_MARGIN = 6f
        const val SAME_TOP = 20f
        val BOOKLET_TITLE = Regex("(?:kitapcik\\s*)?([a-h])(?:\\s*(?:kitapc|grubu).*)?")
    }
}

/** "TÜRKÇE: 1.A 2.C 3.B …": the numbers go on along the line and then on the next line. */
internal class RunningKeyLayout(private val scanned: Boolean) : KeyLayout {
    override fun lists(lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList> {
        val result = mutableListOf<KeyList>()
        var answers = sortedMapOf<Int, String?>()
        var title = ""
        var booklet: String? = null
        var offset = 0
        val pending = mutableListOf<KeyLine>()
        val ends = mutableListOf<Int>()

        fun finish() {
            if (answers.size >= MIN_ROWS) result += KeyList(booklet, title, answers)
            if (answers.isNotEmpty()) ends += answers.lastKey() + offset
            answers = sortedMapOf()
        }

        lines.forEach { line ->
            val groups = groupsOf(line).filter { it.cells.isNotEmpty() }
            val runs = groups.isNotEmpty() && groups.all { it.cells.size == 1 } && groups.zipWithNext().all { (a, b) -> b.number - a.number in if (scanned) 1..3 else 1..1 }
            val steps = if (scanned) 1..3 else 1..1
            val goesOn = answers.isNotEmpty() && runs && groups.first().number - answers.lastKey() - offset in steps
            if (!runs || groups.size < 2 && !goesOn) {
                pending += line
                return@forEach
            }
            val before = line.words.takeWhile { it !== groups.first().numberWord }
            val own = (listOf(KeyLine(line.page, line.baseline, before)) + pending.asReversed().take(MAX_TITLE_LINES))
                .firstNotNullOfOrNull { above -> titleIn(above, lessons) }
            if (goesOn && title.isBlank() && own != null) title = own
            val sameLesson = own == null || lessons.lessonOf(own) == lessons.lessonOf(title)
            if (!goesOn || !sameLesson) {
                finish()
                val start = groups.first().number
                if (scanned && start > MAX_MISSED_START && !(own != null && continuesNumbers(start, ends))) {
                    pending += line
                    return@forEach
                }
                require(start == 1 || scanned || own != null && continuesNumbers(start, ends)) {
                    "Dosyadaki liste sırası çözülemedi: $start. sorudan önceki cevaplar bulunamadı."
                }
                offset = if (start <= MAX_MISSED_START) 0 else start - 1
                title = own.orEmpty()
                booklet = line.bookletNear(line.words.first().center) ?: bookletAbove(lines, line, line.words.first().center)
            }
            groups.forEach { group -> answers[group.number - offset] = group.cells.single().answer() }
            pending.clear()
        }
        finish()
        return result
    }
}

/** The lesson named somewhere on the line, such as in "A KİTAPÇIĞI TÜRKÇE TESTİ CEVAPLARI". */
private fun titleIn(line: KeyLine, lessons: LessonMatcher): String? {
    val words = line.words.map { it.text.trim(':', '-', '–') }.filter { it.isNotEmpty() }
    for (size in 1..words.size) for (from in 0..words.size - size) {
        val title = words.subList(from, from + size).joinToString(" ")
        if (lessons.isKnown(title)) return title
    }
    return null
}

/** Question numbers across the page and below them one row of answers per lesson or booklet. */
internal class NumberedRowKeyLayout : KeyLayout {
    private class Entry(val booklet: String?, val title: String, val answers: java.util.TreeMap<Int, String?>)

    override fun lists(lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList> {
        val entries = mutableListOf<Entry>()
        var numbers: List<PdfWord> = emptyList()
        var section = ""
        lines.forEach { line ->
            val header = numbersOf(line)
            if (header != null) {
                numbers = header
                return@forEach
            }
            val cells = line.words.dropWhile { it.left < (numbers.firstOrNull()?.left ?: Float.MAX_VALUE) - CELL_SHIFT }
            if (numbers.isEmpty() || cells.size < MIN_ROWS || !cells.all { it.isCell() }) {
                titleIn(line, lessons)?.let { section = it }
                if (cells.isNotEmpty()) numbers = emptyList()
                return@forEach
            }
            val label = KeyLine(line.page, line.baseline, line.words.takeWhile { it !== cells.first() })
            val booklet = label.bookletNear(0f) ?: LETTER.matchEntire(label.key)?.value?.uppercase(Locale.ROOT) ?: bookletAbove(lines, line, 0f)
            val title = titleIn(label, lessons) ?: label.words.joinToString(" ") { it.text }.takeIf { it.isNotBlank() && label.bookletNear(0f) == null && !LETTER.matches(label.key) } ?: section
            val gap = numbers.zipWithNext { a, b -> b.center - a.center }.min()
            val answers = java.util.TreeMap<Int, String?>()
            cells.forEach { cell ->
                val number = numbers.minBy { abs(it.center - cell.center) }
                require(abs(number.center - cell.center) < gap / 2) { "\"$title\" satırındaki cevapların soru numarası anlaşılamadı." }
                answers[requireNotNull(number.number())] = cell.answer()
            }
            val known = entries.firstOrNull { it.booklet == booklet && it.title == title && it.answers.lastKey() + 1 == answers.firstKey() }
            if (known != null) known.answers += answers else entries += Entry(booklet, title, answers)
        }
        return entries.map { entry ->
            require(entry.answers.firstKey() == 1) { "\"${entry.title}\" satırının ilk cevapları dosyada bulunamadı." }
            KeyList(entry.booklet, entry.title, entry.answers)
        }
    }

    /** "SORU 1 2 3 4 5 …" */
    private fun numbersOf(line: KeyLine): List<PdfWord>? {
        val numbers = line.words.dropWhile { it.number() == null }
        if (numbers.size < MIN_NUMBERS || numbers.any { it.number() == null }) return null
        return numbers.takeIf { list -> list.zipWithNext().all { (a, b) -> b.number() == requireNotNull(a.number()) + 1 } }
    }

    private companion object {
        const val MIN_NUMBERS = 5
        const val CELL_SHIFT = 8f
        val LETTER = Regex("[a-h]")
    }
}

/** "TÜRKÇE  ABCDA BCDAB": only the letters in their order, right after the name of the lesson. */
internal class LetterRowKeyLayout(private val scanned: Boolean) : KeyLayout {
    override fun lists(lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList> {
        val result = mutableListOf<KeyList>()
        lines.forEachIndexed { index, line ->
            val letters = line.words.takeLastWhile { LETTERS.matches(it.text) }
            val label = line.words.dropLast(letters.size)
            val text = letters.joinToString("") { it.text }
            if (text.length < MIN_LETTERS) return@forEachIndexed
            // A single letter missed on a picture would move all answers after it; groups show a gap.
            if (scanned && letters.dropLast(1).any { it.text.length != letters.first().text.length || it.text.length < 2 }) return@forEachIndexed
            val title = titleIn(KeyLine(line.page, line.baseline, label), lessons)
                ?: lines.getOrNull(index - 1)?.takeIf { label.isEmpty() }?.let { titleIn(it, lessons) }
                ?: return@forEachIndexed
            val x = line.words.first().center
            result += KeyList(
                booklet = line.bookletNear(x) ?: bookletAbove(lines, line, x),
                title = title,
                answers = text.mapIndexed { place, letter -> place + 1 to letter.toString().takeIf { it[0] in 'A'..'E' } }.toMap()
            )
        }
        return result
    }

    private companion object {
        const val MIN_LETTERS = 5
        /** "X" stands for a cancelled question. */
        val LETTERS = Regex("[A-EX]+")
    }
}
