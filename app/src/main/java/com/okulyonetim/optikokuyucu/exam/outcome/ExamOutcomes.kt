package com.okulyonetim.optikokuyucu.exam.outcome

import android.content.Context
import com.okulyonetim.optikokuyucu.storage.AtomicFiles
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Learning outcome (kazanım) of each question of one exam. Booklets order the same questions
 * differently, so every booklet has its own mapping; [SINGLE_BOOKLET] is used by one-booklet exams.
 */
data class ExamOutcomes(
    val examId: String,
    val byBooklet: Map<String, Map<String, String>> = emptyMap()
) {
    init {
        require(examId.isNotBlank())
    }

    val isEmpty: Boolean get() = byBooklet.values.all { it.isEmpty() }

    fun of(booklet: String?): Map<String, String> = byBooklet[booklet ?: SINGLE_BOOKLET].orEmpty()

    fun with(booklet: String?, outcomes: Map<String, String>): ExamOutcomes {
        val cleaned = outcomes.mapValues { it.value.trim().replace(WHITESPACE, " ") }.filterValues { it.isNotEmpty() }
        val key = booklet ?: SINGLE_BOOKLET
        return copy(byBooklet = if (cleaned.isEmpty()) byBooklet - key else byBooklet + (key to cleaned))
    }

    companion object {
        const val SINGLE_BOOKLET = ""
        private val WHITESPACE = Regex("\\s+")
    }
}

object ExamOutcomesCodec {
    fun encode(outcomes: ExamOutcomes): String = JSONObject()
        .put("schema", SCHEMA_VERSION)
        .put("examId", outcomes.examId)
        .put("booklets", JSONObject(outcomes.byBooklet.mapValues { (_, values) -> JSONObject(values) }))
        .toString()

    fun decode(text: String): ExamOutcomes {
        val root = JSONObject(text)
        require(root.getInt("schema") == SCHEMA_VERSION) { "Desteklenmeyen kazanım dosyası sürümü." }
        val booklets = root.getJSONObject("booklets")
        return ExamOutcomes(
            examId = root.getString("examId"),
            byBooklet = booklets.keys().asSequence().associateWith { booklet ->
                val values = booklets.getJSONObject(booklet)
                values.keys().asSequence().associateWith(values::getString)
            }
        )
    }

    private const val SCHEMA_VERSION = 1
}

class FileExamOutcomeRepository(context: Context) {
    private val directory = File(context.filesDir, DIRECTORY_NAME).apply { mkdirs() }

    init {
        AtomicFiles.cleanStaleTemporaries(directory)
    }

    fun load(examId: String): ExamOutcomes {
        val file = storedFile(examId)
        val stored = if (file.isFile) {
            AtomicFiles.readOrNull(file, "Kazanım kaydı") { ExamOutcomesCodec.decode(it.toString(Charsets.UTF_8)) }
        } else null
        return stored?.takeIf { it.examId == examId } ?: ExamOutcomes(examId)
    }

    fun save(outcomes: ExamOutcomes) {
        synchronized(AtomicFiles.lockFor(directory)) {
            if (outcomes.isEmpty) storedFile(outcomes.examId).delete()
            else AtomicFiles.writeText(storedFile(outcomes.examId), ExamOutcomesCodec.encode(outcomes))
        }
    }

    fun delete(examId: String): Boolean = storedFile(examId).let { !it.exists() || it.delete() }

    internal fun storedFile(examId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(examId.toByteArray(Charsets.UTF_8))
        return File(directory, digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) } + FILE_SUFFIX)
    }

    internal companion object {
        const val DIRECTORY_NAME = "omr-exam-outcomes"
        const val FILE_SUFFIX = ".omroutcome"
    }
}

/**
 * Text form of one lesson's outcomes, one question per line ("3) M.8.1.2.1 Üslü ifadeler"), so a list
 * can be pasted from a document instead of being typed question by question.
 */
object OutcomeText {
    fun format(questionIds: List<String>, outcomes: Map<String, String>, numberOf: (String) -> String): String =
        questionIds.joinToString("\n") { id -> "${numberOf(id)}) ${outcomes[id].orEmpty()}" }

    /**
     * Lines starting with a question number ("3)", "3.", "3-", "3 -") or a range ("4-6)") go to those
     * questions. A list without any numbers is assigned in order.
     */
    fun parse(text: String, questionIds: List<String>, numberOf: (String) -> String): Map<String, String> {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val idByNumber = questionIds.associateBy(numberOf)
        val result = LinkedHashMap<String, String>()
        val numbered = lines.map { line -> NUMBERED.matchEntire(line) }
        if (numbered.all { it == null }) {
            questionIds.zip(lines).forEach { (id, line) -> result[id] = line }
            return result
        }
        var previous = emptyList<String>()
        numbered.forEachIndexed { index, match ->
            if (match == null) {
                // A long outcome that was wrapped onto the next line when it was copied.
                previous.forEach { id -> result[id] = "${result[id].orEmpty()} ${lines[index]}".trim() }
                return@forEachIndexed
            }
            val first = match.groupValues[1].toInt()
            val last = match.groupValues[2].toIntOrNull() ?: first
            previous = (first..minOf(last, first + MAX_RANGE)).mapNotNull { idByNumber[it.toString()] }
            previous.forEach { id -> result[id] = match.groupValues[3].trim() }
        }
        return result.filterValues(String::isNotEmpty)
    }

    private const val MAX_RANGE = 200

    /** The separator after the number is required, otherwise "8. sınıf ..." style text loses its start. */
    private val NUMBERED = Regex("^(\\d{1,3})(?:\\s*[-–]\\s*(\\d{1,3}))?\\s*[).:\\-–](?!\\d)\\s*(.*)$")
}
