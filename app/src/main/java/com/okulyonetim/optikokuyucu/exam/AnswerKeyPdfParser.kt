package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.scoring.ManualAnswerSection
import com.okulyonetim.optikokuyucu.text.TurkishText

/** One word of a PDF page and where it stands, in points from the top left corner. */
internal data class PdfWord(
    val text: String,
    val page: Int,
    val left: Float,
    val right: Float,
    val baseline: Float,
    /** Height of the letters; 0 when it is not known. */
    val height: Float = 0f,
    /** Much larger than the rest of the page, like the "A" in the corner of a booklet. */
    val isLarge: Boolean = false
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
    val gaps: List<String>,
    /** The file is a picture and its letters were recognised, not copied. */
    val scanned: Boolean = false,
    /** The file does not say, or not readably, which list belongs to which booklet; the first one was taken for A. */
    val bookletsByOrder: Boolean = false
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

    /** What the teacher should check after the import; null when nothing stands out. [openBooklet] takes a key without a letter. */
    fun warningFor(classNames: Collection<String>, openBooklet: String? = null): String? {
        val grades = classNames.mapNotNull { name -> name.trim().takeWhile(Char::isDigit).toIntOrNull() }.toSet()
        val notes = listOfNotNull(
            openBooklet?.takeIf { booklets.singleOrNull()?.booklet == null }?.let { "Dosyada kitapçık harfi yok. Cevaplar açık olan $it kitapçığına kaydedilir." },
            "Dosya taranmış bir resim, harfler tanınarak okundu. Bütün cevapları dosyayla karşılaştır.".takeIf { scanned },
            "Kitapçık harfleri dosyada bulunamadı. Listeler sırayla ${booklets.mapNotNull { it.booklet }.joinToString(", ")} sayıldı, doğru mu diye bak.".takeIf { bookletsByOrder },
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
 * Reads the answer keys that publishers put in their PDFs.
 *
 * The position of every word is used instead of the plain text. Headings such as "FEN BİLİMLERİ" are
 * spread over several lines, so in plain text they no longer stand above their own column, and a row
 * with three answers does not say which lessons they belong to. Every known layout is tried; the one
 * that explains the most answers is used.
 */
internal object AnswerKeyPdfParser {
    /** False for a scanned file, which holds no letters or only a heading. */
    fun hasAnswers(words: List<PdfWord>): Boolean = words.count { ANSWERS.matches(it.text) } >= MIN_ANSWERS

    /** [scanned] words were recognised on a picture: single numbers or letters may be missing. */
    fun parse(words: List<PdfWord>, sections: List<ManualAnswerSection>, scanned: Boolean = false): PdfAnswerKeys {
        require(words.isNotEmpty()) { "Bu dosyada okunabilir yazı bulunamadı. Anahtarı elle girebilirsin." }
        val lines = if (scanned) KeyLine.of(ScannedKeyWords.repaired(words), SCAN_LINE_TOLERANCE) else KeyLine.of(words, LINE_TOLERANCE)
        val lessons = LessonMatcher(sections)
        val attempts = listOf(ColumnKeyLayout(scanned), RunningKeyLayout(scanned), NumberedRowKeyLayout(), LetterRowKeyLayout(scanned))
            .map { layout -> runCatching { layout.lists(lines, lessons) } }
        val lists = attempts.mapNotNull { it.getOrNull()?.takeIf(List<KeyList>::isNotEmpty) }
            .maxByOrNull { found -> found.filter { lessons.isKnown(it.title) }.sumOf { it.answers.size } }
            // A layout that recognised a table but not its order explains the problem best.
            ?: throw attempts.firstNotNullOfOrNull { it.exceptionOrNull() as? IllegalArgumentException } ?: IllegalArgumentException(
                "Dosyada cevap anahtarı bulunamadı. Soru numaraları ile cevapların yan yana durduğu bir tablo veya liste gerekiyor."
            )
        // On a picture some headings stay unreadable; those lessons are reported as missing.
        val named = lists.filter { lessons.isKnown(it.title) }.takeIf { scanned && it.isNotEmpty() } ?: lists
        val byOrder = bookletsByOrder(named, lines, lessons)
        return keysOf(byOrder ?: named, lines, sections, lessons, scanned, byOrder != null)
    }

    /**
     * When the lessons are there once more, that is the next booklet, even if its letter was not found.
     * Null when the letters are complete, or when they say something else than the order.
     */
    private fun bookletsByOrder(lists: List<KeyList>, lines: List<KeyLine>, lessons: LessonMatcher): List<KeyList>? {
        fun lesson(list: KeyList) = lessons.lessonOf(list.title) ?: list.title
        val letters = lists.map { it.booklet }.distinct()
        val twice = lists.groupBy { it.booklet to lesson(it) }.values.any { it.size > 1 }
        if (!twice && (null !in letters || letters.size == 1)) return null
        val blocks = mutableListOf<MutableList<KeyList>>()
        lists.forEach { list ->
            val block = blocks.lastOrNull()
            if (block == null || block.any { lesson(it) == lesson(list) }) blocks += mutableListOf(list) else block += list
        }
        // With a lesson missing in one of them, the next list could be counted to the wrong booklet.
        if (blocks.size !in 2..MAX_BOOKLETS || blocks.map { block -> block.map(::lesson) }.distinct().size > 1) return null
        blocks.forEachIndexed { index, block ->
            val others = block.mapNotNull { it.booklet }.filter { it != ('A' + index).toString() }.distinct()
            // A letter that is there once is also found above the lists after its own.
            if (others.any { it[0] > 'A' + index || lines.count { line -> line.bookletNear(0f) == it } > 1 }) return null
        }
        return blocks.flatMapIndexed { index, block -> block.map { KeyList(('A' + index).toString(), it.title, it.answers) } }
    }

    private fun keysOf(
        lists: List<KeyList>,
        lines: List<KeyLine>,
        sections: List<ManualAnswerSection>,
        lessons: LessonMatcher,
        scanned: Boolean,
        bookletsByOrder: Boolean
    ): PdfAnswerKeys {
        val gaps = mutableListOf<String>()
        val covered = mutableSetOf<String>()
        val byBooklet = LinkedHashMap<String?, LinkedHashMap<String, String>>()
        val onlyList = lists.groupBy { it.booklet }.values.all { it.size == 1 }
        lists.forEach { list ->
            val target = byBooklet.getOrPut(list.booklet) { LinkedHashMap() }
            val section = if (sections.size == 1 && onlyList && !lessons.isKnown(list.title)) sections.single() else {
                require(list.title.isNotBlank()) { "Cevap listelerinden birinin ders adı dosyada bulunamadı." }
                lessons.sectionFor(list.title)
            }
            val last = list.answers.keys.max()
            require(last <= section.questionIds.size) {
                "${section.label} dersinde dosyada $last, formda ${section.questionIds.size} soru var. " +
                    "Sınava en az $last soruluk bir form seç."
            }
            require(section.questionIds.none { it in target }) {
                val name = list.booklet?.let { "$it kitapçığında" } ?: "Dosyada"
                "$name ${section.label} için birden fazla cevap listesi var" +
                    if (list.booklet == null) ", ama hangisinin hangi kitapçık olduğu okunamadı. Daha net bir görsel dene." else "."
            }
            covered += section.id
            (1..last).forEach { number ->
                val choice = list.answers[number]?.takeIf { !scanned || it in section.allowedChoices }
                if (choice == null) {
                    gaps += listOfNotNull(list.booklet, section.label, number.toString()).joinToString(" ")
                } else {
                    require(choice in section.allowedChoices) {
                        "${section.label} $number. sorunun cevabı $choice, ama formda bu şık yok."
                    }
                    target[section.questionIds[number - 1]] = choice
                }
            }
        }
        return PdfAnswerKeys(
            booklets = byBooklet.map { (booklet, answers) -> PdfBookletAnswers(booklet, answers) },
            grade = lines.firstNotNullOfOrNull { line -> GRADE.find(line.key)?.groupValues?.get(1)?.toInt() },
            lessonsWithoutAnswers = sections.filter { it.id !in covered }.map { it.label },
            gaps = gaps,
            scanned = scanned,
            bookletsByOrder = bookletsByOrder
        )
    }

    private val ANSWERS = Regex("(?:\\d{1,3}[.):\\-–=]*)?[A-Ea-e]|[A-E]{5,}|(?:\\d{1,3}[.):\\-–=]*[A-E][,;/|]*)+")
    private const val MIN_ANSWERS = 5
    private const val MAX_BOOKLETS = 4
    private const val LINE_TOLERANCE = 3f
    private const val SCAN_LINE_TOLERANCE = 4f
    private val GRADE = Regex("\\b(\\d{1,2})\\s*\\.?\\s*sinif")
}

/** Pairs a heading of the file with the answer area of the form that holds the same lesson. */
internal class LessonMatcher(private val sections: List<ManualAnswerSection>) {
    private val lessonOfSection = sections.associateWith { section ->
        lessonOf(section.label)
            ?: section.questionIds.first().let(::questionLessonPrefix)?.let(OfficialTests::testNamed)
            ?: plain(section.label)
    }

    fun lessonOf(title: String): String? = OfficialTests.testNamed(title)
        ?: plain(title).takeIf { name -> name.isNotEmpty() && sections.any { plain(it.label) == name } }

    fun isKnown(title: String): Boolean = lessonOf(title) != null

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
