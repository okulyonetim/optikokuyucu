package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.okulyonetim.optikokuyucu.text.TurkishText
import kotlin.math.abs

/** One word of a PDF page and where it stands, in points from the top left corner. */
internal data class PdfWord(
    val text: String,
    val page: Int,
    val left: Float,
    val right: Float,
    val baseline: Float
) {
    val center: Float get() = (left + right) / 2
}

/** The answers one booklet has in the file; [answers] is keyed by the question ids of the form. */
data class PdfBookletAnswers(
    val booklet: String?,
    val answers: Map<String, String>
)

data class PdfAnswerKeys(
    val booklets: List<PdfBookletAnswers>,
    /** "5" when the heading says "5. SINIF"; lets the caller notice a file of another grade. */
    val grade: Int?,
    /** Lessons of the form that the file does not mention. */
    val lessonsWithoutAnswers: List<String>,
    /** Questions inside a lesson whose answer is missing or cancelled, such as "A Türkçe 7". */
    val gaps: List<String>
) {
    /** The keys to store for a form with the booklet letters [choices]; [selected] is the open booklet. */
    fun forBooklets(choices: List<String>, selected: String?): List<PdfBookletAnswers> {
        if (choices.isEmpty()) {
            require(booklets.size == 1) {
                "Dosyada ${booklets.size} kitapçık var, ama formda kitapçık türü alanı yok. Sınava kitapçıklı bir form seç."
            }
            return listOf(booklets.single().copy(booklet = null))
        }
        if (booklets.size == 1 && booklets.single().booklet == null) {
            return listOf(booklets.single().copy(booklet = requireNotNull(selected) { "Önce kitapçık türünü seç." }))
        }
        booklets.forEach { key ->
            requireNotNull(key.booklet) { "Tablolardan birinin hangi kitapçığa ait olduğu dosyada yazmıyor." }
            require(key.booklet in choices) { "Dosyadaki ${key.booklet} kitapçığı formda yok (${choices.joinToString(", ")})." }
        }
        return booklets
    }

    /** What the teacher should check after the import; null when nothing stands out. */
    fun warningFor(classNames: Collection<String>): String? {
        val grades = classNames.mapNotNull { name -> name.trim().takeWhile(Char::isDigit).toIntOrNull() }.toSet()
        val notes = listOfNotNull(
            grade?.takeIf { grades.isNotEmpty() && it !in grades }?.let {
                "Dosya $it. sınıf için, sınavdaki öğrenciler ${grades.sorted().joinToString(", ") { grade -> "$grade." }} sınıf."
            },
            lessonsWithoutAnswers.takeIf { it.isNotEmpty() }?.let { "Dosyada cevabı olmayan ders: ${it.joinToString(", ")}." },
            gaps.takeIf { it.isNotEmpty() }?.let {
                "Cevabı bulunmayan soru: ${it.take(6).joinToString(", ")}${if (it.size > 6) " ve ${it.size - 6} soru daha" else ""}."
            }
        )
        return notes.joinToString(" ").ifBlank { null }
    }
}

/**
 * Reads the answer key table that publishers put in their PDFs: one row per question, one column per
 * lesson, one table per booklet.
 *
 * The position of every word is used instead of the plain text. Headings such as "FEN BİLİMLERİ" are
 * spread over several lines, so in plain text they no longer stand above their own column, and a row
 * with three answers does not say which lessons they belong to.
 */
internal object AnswerKeyPdfParser {
    fun parse(words: List<PdfWord>, sections: List<ManualAnswerSection>): PdfAnswerKeys {
        require(words.isNotEmpty()) {
            "Bu PDF'de okunabilir yazı yok, taranmış bir resim olabilir. Anahtarı elle girebilirsin."
        }
        val lines = linesOf(words)
        val tables = tablesOf(lines)
        require(tables.isNotEmpty()) {
            "Dosyada cevap tablosu bulunamadı. Her satırında soru numarası ve derslerin cevapları olan bir tablo gerekiyor."
        }

        val matcher = LessonMatcher(sections)
        val gaps = mutableListOf<String>()
        val covered = mutableSetOf<String>()
        val byBooklet = LinkedHashMap<String?, LinkedHashMap<String, String>>()
        tables.forEach { table ->
            val booklet = bookletIn(table.heading)
            val target = byBooklet.getOrPut(booklet) { LinkedHashMap() }
            lessonsOf(table, sections, matcher).forEach { (column, section) ->
                val last = column.maxOf { it.key }
                require(last <= section.questionIds.size) {
                    "${section.label} dersinde dosyada $last, formda ${section.questionIds.size} soru var. " +
                        "Sınava en az $last soruluk bir form seç."
                }
                require(section.questionIds.none { it in target }) {
                    val name = booklet?.let { "$it kitapçığında" } ?: "Dosyada"
                    "$name ${section.label} için birden fazla cevap listesi var."
                }
                covered += section.id
                (1..last).forEach { number ->
                    val choice = column[number]
                    if (choice == null) {
                        gaps += listOfNotNull(booklet, section.label, number.toString()).joinToString(" ")
                    } else {
                        require(choice in section.allowedChoices) {
                            "${section.label} $number. sorunun cevabı $choice, ama formda bu şık yok."
                        }
                        target[section.questionIds[number - 1]] = choice
                    }
                }
            }
        }
        return PdfAnswerKeys(
            booklets = byBooklet.map { (booklet, answers) -> PdfBookletAnswers(booklet, answers) },
            grade = lines.firstNotNullOfOrNull { line -> GRADE.find(line.key)?.groupValues?.get(1)?.toInt() },
            lessonsWithoutAnswers = sections.filter { it.id !in covered }.map { it.label },
            gaps = gaps
        )
    }

    private class Line(val page: Int, val words: List<PdfWord>) {
        val key: String = TurkishText.searchKey(words.joinToString(" ") { it.text })
    }

    private class Row(val number: Int, val numberCenter: Float, val cells: List<PdfWord>)

    private class Table(val heading: List<Line>) {
        val rows = mutableListOf<Row>()
    }

    private fun linesOf(words: List<PdfWord>): List<Line> = words.groupBy { it.page }.toSortedMap()
        .flatMap { (page, onPage) ->
            val lines = mutableListOf<MutableList<PdfWord>>()
            onPage.sortedBy { it.baseline }.forEach { word ->
                val current = lines.lastOrNull()
                if (current != null && word.baseline - current.first().baseline <= LINE_TOLERANCE) current += word
                else lines += mutableListOf(word)
            }
            lines.map { Line(page, it.sortedBy(PdfWord::left)) }
        }

    private fun tablesOf(lines: List<Line>): List<Table> {
        val tables = mutableListOf<Table>()
        val pending = mutableListOf<Line>()
        lines.forEach { line ->
            val row = rowOf(line)
            val current = tables.lastOrNull()
            when {
                row == null -> pending += line
                current != null && row.number == current.rows.last().number + 1 -> {
                    current.rows += row
                    pending.clear()
                }
                row.number == 1 -> {
                    tables += Table(pending.toList()).also { it.rows += row }
                    pending.clear()
                }
                current == null -> pending += line
                else -> error(
                    "Dosyadaki tablo sırası çözülemedi: ${current.rows.last().number}. sorudan sonra ${row.number}. soru geliyor."
                )
            }
        }
        return tables
    }

    /** "7  D  A  C" is a row; a heading, a page number or a date is not. */
    private fun rowOf(line: Line): Row? {
        val number = line.words.first().text.trimEnd('.', ')', '-').toIntOrNull()?.takeIf { it in 1..MAX_QUESTIONS }
            ?: return null
        val cells = line.words.drop(1)
        if (cells.isEmpty() || cells.any { !isAnswer(it.text) && !isCancelled(it.text) }) return null
        return Row(number, line.words.first().center, cells)
    }

    private fun isAnswer(text: String): Boolean = text.length == 1 && text[0].uppercaseChar() in 'A'..'E'

    private fun isCancelled(text: String): Boolean = text in CANCELLED_SIGNS || TurkishText.searchKey(text) == "iptal"

    private fun lessonsOf(
        table: Table,
        sections: List<ManualAnswerSection>,
        matcher: LessonMatcher
    ): List<Pair<Map<Int, String>, ManualAnswerSection>> {
        val fullest = table.rows.maxOf { it.cells.size }
        val fullRows = table.rows.filter { it.cells.size == fullest }
        val centers = List(fullest) { index -> fullRows.map { it.cells[index].center }.average().toFloat() }
        val columns = List(fullest) { sortedMapOf<Int, String>() }
        val halfGap = centers.zipWithNext { left, right -> right - left }.minOrNull()?.div(2) ?: Float.MAX_VALUE
        table.rows.forEach { row ->
            row.cells.forEach { cell ->
                val index = centers.indices.minBy { abs(centers[it] - cell.center) }
                require(abs(centers[index] - cell.center) < halfGap) {
                    "${row.number}. satırdaki cevapların hangi derse ait olduğu anlaşılamadı."
                }
                if (isAnswer(cell.text)) columns[index][row.number] = cell.text.uppercase(java.util.Locale.ROOT)
            }
        }

        if (sections.size == 1 && fullest == 1) return listOf(columns.single() to sections.single())
        val titles = titlesOf(table, centers, matcher)
        return columns.mapIndexed { index, answers ->
            val title = titles[index]
            require(title.isNotBlank()) { "${index + 1}. sütunun ders adı dosyada bulunamadı." }
            answers to matcher.sectionFor(title)
        }.filter { it.first.isNotEmpty() }
    }

    /**
     * The lesson name above each column. A name takes one to three lines and the heading of the page
     * stands right above it, so lines are added from the table upwards only until the names are known.
     */
    private fun titlesOf(table: Table, centers: List<Float>, matcher: LessonMatcher): List<String> {
        val numbers = table.rows.map { it.numberCenter }.average().toFloat()
        val edges = listOf(numbers) + centers
        val lastGap = centers.last() - edges[edges.size - 2]
        fun columnOf(word: PdfWord): Int? = centers.indices.firstOrNull { index ->
            val right = if (index == centers.lastIndex) centers[index] + lastGap / 2 else (centers[index] + centers[index + 1]) / 2
            word.center > (edges[index] + centers[index]) / 2 && word.center <= right
        }

        val page = table.heading.lastOrNull()?.page
        val above = table.heading.filter { it.page == page }.takeLast(MAX_TITLE_LINES)
        var best = List(centers.size) { "" }
        var bestCount = 0
        for (count in 1..above.size) {
            val titles = List(centers.size) { mutableListOf<String>() }
            above.takeLast(count).forEach { line ->
                line.words.forEach { word -> columnOf(word)?.let { titles[it] += word.text } }
            }
            val names = titles.map { it.joinToString(" ") }
            val known = names.mapNotNull(matcher::lessonOf).distinct().size
            if (known > bestCount || count == 1) {
                best = names
                bestCount = known
            }
            if (known == centers.size) break
        }
        return best
    }

    /** The heading closest to the table wins: "… A KİTAPÇIĞI YANIT ANAHTARI" or "Kitapçık türü: A". */
    private fun bookletIn(heading: List<Line>): String? = heading.asReversed().firstNotNullOfOrNull { line ->
        BOOKLET_PATTERNS.firstNotNullOfOrNull { it.find(line.key)?.groupValues?.get(1) }
    }?.uppercase(java.util.Locale.ROOT)

    /** Pairs a heading of the file with the answer area of the form that holds the same lesson. */
    private class LessonMatcher(private val sections: List<ManualAnswerSection>) {
        private val lessonOfSection = sections.associateWith { section ->
            lessonOf(section.label)
                ?: section.questionIds.first().let(::questionLessonPrefix)?.let(OfficialTests::testNamed)
                ?: plain(section.label)
        }

        fun lessonOf(title: String): String? = OfficialTests.testNamed(title)
            ?: plain(title).takeIf { name -> name.isNotEmpty() && sections.any { plain(it.label) == name } }

        fun sectionFor(title: String): ManualAnswerSection {
            val lesson = lessonOf(title)
            val same = sections.filter { lessonOfSection[it] == lesson }
                .ifEmpty { sections.filter { lesson != null && lessonOfSection[it] == OfficialTests.substituteOf(lesson) } }
            require(same.isNotEmpty()) {
                "Dosyadaki \"$title\" dersi formda yok. Formdaki dersler: ${sections.joinToString(", ") { it.label }}."
            }
            require(same.size == 1) { "Formda birden fazla ${same.first().label} alanı var, cevaplar hangisine yazılacak belli değil." }
            return same.single()
        }

        private fun plain(name: String): String = TurkishText.searchKey(name).filter(Char::isLetterOrDigit)
    }

    private const val LINE_TOLERANCE = 3f
    private const val MAX_QUESTIONS = 200
    private const val MAX_TITLE_LINES = 6
    private val CANCELLED_SIGNS = setOf("-", "–", "*", "X", "x", "#")
    private val GRADE = Regex("\\b(\\d{1,2})\\s*\\.?\\s*sinif")
    private val BOOKLET_PATTERNS = listOf(
        Regex("\\b([a-h])\\s*(?:kitapci|grubu\\b)"),
        Regex("\\bkitapcik\\s*(?:turu)?\\s*[:-]?\\s*([a-h])\\b")
    )
}
