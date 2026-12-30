package com.okulyonetim.optikokuyucu.omr.template

import com.okulyonetim.optikokuyucu.omr.markgrid.MarkColumnState
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridRead
import com.okulyonetim.optikokuyucu.omr.markgrid.MarkGridReadResult
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkGrid
import com.okulyonetim.optikokuyucu.omr.results.RecordedMarkState
import com.okulyonetim.optikokuyucu.omr.results.ScanRecord

/**
 * Semantic bindings for generic mark-grid ids used by the production OMR flow.
 *
 * This is transient metadata only: recognition geometry still lives exclusively in [OmrTemplate].
 * Designer-generated forms keep their compiled component ids (number-1, booklet-1, ...), while
 * legacy production templates keep the original studentNumber/class/booklet ids.
 */
data class OmrRecognitionBindings(
    val studentNumberGridId: String? = null,
    val classGridId: String? = null,
    val bookletGridId: String? = null,
    /** Bought forms ask for grade and section in two columns; [classGridId] is the grade then. */
    val sectionGridId: String? = null
) {
    init {
        require(studentNumberGridId?.isNotBlank() != false)
        require(classGridId?.isNotBlank() != false)
        require(bookletGridId?.isNotBlank() != false)
        require(sectionGridId?.isNotBlank() != false)
    }

    /**
     * Student numbers may use fewer digits than the number area has columns. A blank run is allowed
     * only at the left or right edge; blanks inside the marked span, double marks and suspicious
     * columns still make the number unresolved. This keeps 16 readable in a 3-digit area while
     * refusing genuinely ambiguous values.
     */
    fun studentNumber(result: MarkGridReadResult): String? =
        studentNumberGridId?.let(result::grid)?.let(::studentNumberValue)

    fun classCode(result: MarkGridReadResult): String? =
        withSection(value(result, classGridId), value(result, sectionGridId))

    fun booklet(result: MarkGridReadResult): String? = value(result, bookletGridId)

    fun studentNumber(record: ScanRecord): String? =
        studentNumberGridId?.let(record::grid)?.let(::studentNumberValue)

    fun classCode(record: ScanRecord): String? =
        withSection(value(record, classGridId), value(record, sectionGridId))

    fun booklet(record: ScanRecord): String? = value(record, bookletGridId)

    /** "7-A"; the grade alone still tells ilkokul and ortaokul apart, a section alone tells nothing. */
    private fun withSection(grade: String?, section: String?): String? =
        if (grade == null || section == null) grade else "$grade-$section"

    private fun value(result: MarkGridReadResult, gridId: String?): String? =
        gridId?.let { result.grid(it)?.value }

    private fun value(record: ScanRecord, gridId: String?): String? =
        gridId?.let { record.grid(it)?.value }

    private fun studentNumberValue(grid: MarkGridRead): String? {
        if (grid.columns.isEmpty()) return null
        if (grid.columns.any {
                it.state == MarkColumnState.DOUBLE_MARK || it.state == MarkColumnState.SUSPICIOUS
            }
        ) return null
        val marked = grid.columns.indices.filter { grid.columns[it].state == MarkColumnState.MARKED }
        if (marked.isEmpty()) return null
        val first = marked.first()
        val last = marked.last()
        if ((first..last).any { grid.columns[it].state != MarkColumnState.MARKED }) return null
        val value = StringBuilder()
        for (index in first..last) {
            val selected = grid.columns[index].selectedValue ?: return null
            value.append(selected)
        }
        return value.toString()
    }

    private fun studentNumberValue(grid: RecordedMarkGrid): String? {
        if (grid.columns.isEmpty()) return null
        if (grid.columns.any {
                it.state == RecordedMarkState.DOUBLE_MARK || it.state == RecordedMarkState.SUSPICIOUS
            }
        ) return null
        val marked = grid.columns.indices.filter { grid.columns[it].state == RecordedMarkState.MARKED }
        if (marked.isEmpty()) return null
        val first = marked.first()
        val last = marked.last()
        if ((first..last).any { grid.columns[it].state != RecordedMarkState.MARKED }) return null
        val value = StringBuilder()
        for (index in first..last) {
            val selected = grid.columns[index].selectedValue ?: return null
            value.append(selected)
        }
        return value.toString()
    }
}

/** Resolves semantics from the exact compiled template/record without defining a second template. */
object OmrRecognitionBindingsResolver {
    fun fromTemplate(template: OmrTemplate): OmrRecognitionBindings =
        fromGridIds(template.markGrids.map { it.id })

    fun fromRecord(record: ScanRecord): OmrRecognitionBindings =
        fromGridIds(record.markGrids.map { it.gridId })

    fun fromGridIds(gridIds: List<String>): OmrRecognitionBindings {
        val ids = gridIds.distinct()
        return OmrRecognitionBindings(
            studentNumberGridId = ids.firstOrNull { it == LEGACY_STUDENT_NUMBER }
                ?: ids.firstOrNull { it.startsWith(DESIGNER_NUMBER_PREFIX) },
            classGridId = ids.firstOrNull { it == LEGACY_CLASS }
                ?: ids.firstOrNull { it.startsWith(GRADE_PREFIX) },
            bookletGridId = ids.firstOrNull { it == LEGACY_BOOKLET }
                ?: ids.firstOrNull { it.startsWith(DESIGNER_BOOKLET_PREFIX) },
            sectionGridId = ids.firstOrNull { it.startsWith(SECTION_PREFIX) }
        )
    }

    private const val LEGACY_STUDENT_NUMBER = "studentNumber"
    private const val LEGACY_CLASS = "class"
    private const val LEGACY_BOOKLET = "booklet"
    private const val DESIGNER_NUMBER_PREFIX = "number-"
    private const val DESIGNER_BOOKLET_PREFIX = "booklet-"
    private const val GRADE_PREFIX = "grade-"
    private const val SECTION_PREFIX = "section-"
}
