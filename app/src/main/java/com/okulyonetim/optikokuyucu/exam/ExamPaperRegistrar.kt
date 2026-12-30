package com.okulyonetim.optikokuyucu.exam

import com.okulyonetim.optikokuyucu.omr.results.ScanRecord
import com.okulyonetim.optikokuyucu.omr.template.OmrRecognitionBindingsResolver
import com.okulyonetim.optikokuyucu.student.StudentNumber
import com.okulyonetim.optikokuyucu.student.StudentRosterRepository
import com.okulyonetim.optikokuyucu.student.StudentSchoolIdentity

/** Student identity a scan was matched to: roster first, then the exam's own participant list. */
data class ResolvedPaperIdentity(
    val studentNumber: String,
    val studentName: String,
    val className: String,
    val bookletCode: String
)

/** Associates an immutable raw ScanRecord with one offline exam. */
class ExamPaperRegistrar(
    private val examRepository: ExamRepository,
    private val studentRepository: StudentRosterRepository? = null
) {
    /**
     * Papers of the same student that are already in the exam. The camera, gallery import and the
     * final registration all ask this one question, so a number shared by an İlkokul and an Ortaokul
     * student is never treated as the same person in one place and as two people in another.
     */
    fun existingPapers(exam: Exam, record: ScanRecord): List<ExamPaperLink> =
        existingPapers(exam, record.id, resolveIdentity(exam, record))

    fun register(
        examId: String,
        record: ScanRecord,
        linkedAtEpochMs: Long = System.currentTimeMillis(),
        replaceScanRecordIds: Collection<String> = emptyList()
    ): Exam = examRepository.update(examId) { exam ->
        require(record.templateId == exam.templateSelection.templateId) {
            "Tarama sınavın optik formuyla eşleşmiyor."
        }
        require(record.templateVersion == exam.templateSelection.templateVersion) {
            "Tarama sınavın optik form sürümüyle eşleşmiyor."
        }
        require(record.id !in replaceScanRecordIds) { "Yeni tarama eski kayıtla aynı kimliği kullanamaz." }
        replaceScanRecordIds.forEach { oldId ->
            requireNotNull(exam.paperForScan(oldId)) {
                "Güncellenecek eski öğrenci kağıdı sınavda bulunamadı."
            }
        }

        val identity = resolveIdentity(exam, record)

        // UI duplicate kontrolü atlanmış, eski bir sürümden gelmiş veya numara biçimi 088/88 gibi
        // değişmiş olsa bile kayıt katmanında aynı öğrenci için ikinci sonuç oluşturulamaz.
        val duplicates = existingPapers(exam, record.id, identity)
            .filterNot { it.scanRecordId in replaceScanRecordIds }
        require(duplicates.isEmpty()) {
            val label = identity.studentName.ifBlank {
                StudentNumber.normalize(identity.studentNumber).takeIf { it.isNotBlank() }
                    ?.let { "Öğrenci no $it" }
                    ?: "Bu öğrenci"
            }
            "$label için bu sınavda zaten bir sonuç kayıtlı. Yeni okuma için mevcut sonucu güncelleyin."
        }

        val previous = exam.paperForScan(record.id)
        val link = if (previous == null) {
            ExamPaperLink(
                scanRecordId = record.id,
                studentName = identity.studentName,
                studentNumber = identity.studentNumber,
                className = identity.className,
                bookletCode = identity.bookletCode,
                linkedAtEpochMs = linkedAtEpochMs
            )
        } else {
            previous.copy(
                studentName = previous.studentName.ifBlank { identity.studentName },
                studentNumber = previous.studentNumber.ifBlank { identity.studentNumber },
                className = previous.className.ifBlank { identity.className },
                bookletCode = previous.bookletCode.ifBlank { identity.bookletCode }
            )
        }
        replaceScanRecordIds.fold(exam) { current, oldId -> current.withoutPaper(oldId) }.withPaper(link)
    }

    private fun existingPapers(
        exam: Exam,
        recordId: String,
        identity: ResolvedPaperIdentity
    ): List<ExamPaperLink> = ExamPaperDeduplication.matchingPapers(
        exam = exam,
        studentNumber = identity.studentNumber,
        className = identity.className,
        studentName = identity.studentName
    ).filterNot { it.scanRecordId == recordId }

    /**
     * The number as it was read, unless nobody has it and exactly one student has it without the zeros
     * at its end. With two such students, 15 and 150, the teacher has to decide.
     */
    private fun knownNumber(exam: Exam, read: String, places: Int): String {
        val number = StudentNumber.normalize(read)
        if (number.isBlank()) return number
        val participants = exam.participants.map { StudentNumber.normalize(it.studentNumber) }.toSet()
        fun exists(candidate: String) = candidate in participants ||
            studentRepository?.list().orEmpty().any { StudentNumber.normalize(it.studentNumber) == candidate }
        val shorter = StudentNumber.withoutFilledZeros(read, places)
        if (shorter.isEmpty() || exists(number)) return number
        // The class sitting the exam knows best; the whole school only counts when nobody there fits.
        return shorter.filter { it in participants }.ifEmpty { shorter.filter(::exists) }.singleOrNull() ?: number
    }

    private fun resolveIdentity(exam: Exam, record: ScanRecord): ResolvedPaperIdentity {
        val bindings = OmrRecognitionBindingsResolver.fromRecord(record)
        // Shown and stored the way the school writes it: "999", not the filled-in "000999".
        val detectedClass = bindings.classCode(record).orEmpty()
        val places = bindings.studentNumberGridId?.let(record::grid)?.columns?.size ?: 0
        val normalizedNumber = knownNumber(exam, bindings.studentNumber(record).orEmpty(), places)
        val detectedGrade = StudentSchoolIdentity.gradeLevelFromClassName(detectedClass)

        val participantCandidates = normalizedNumber
            .takeIf { it.isNotBlank() }
            ?.let { number ->
                exam.participants.filter { StudentNumber.normalize(it.studentNumber) == number }
            }
            .orEmpty()
        val participant = when {
            participantCandidates.size == 1 -> participantCandidates.single()
            detectedGrade != null -> participantCandidates.firstOrNull { candidate ->
                val participantGrade = StudentSchoolIdentity.gradeLevelFromClassName(candidate.className)
                participantGrade != null && StudentSchoolIdentity.sameInstitution(participantGrade, detectedGrade)
            }
            else -> null
        }
        val participantGrade = participant?.let {
            StudentSchoolIdentity.gradeLevelFromClassName(it.className)
        }

        // Aynı numara İlkokul ve Ortaokulda varsa kurum/sınıf bilgisini kullanmadan roster kaydı
        // seçilmez. Böylece örneğin İlkokuldaki 3 numaralı öğrenci Ortaokul öğrencisine dönüşmez.
        val rosterStudent = normalizedNumber.takeIf { it.isNotBlank() }?.let { number ->
            when {
                participantGrade != null -> studentRepository?.findByNumberAndGrade(number, participantGrade)
                detectedGrade != null -> studentRepository?.findByNumberAndGrade(number, detectedGrade)
                else -> studentRepository?.findByNumber(number)
            }
        }

        return ResolvedPaperIdentity(
            studentNumber = rosterStudent?.studentNumber ?: participant?.studentNumber ?: normalizedNumber,
            studentName = rosterStudent?.fullName ?: participant?.studentName ?: "",
            className = rosterStudent?.className?.takeIf { it.isNotBlank() }
                ?: participant?.className?.takeIf { it.isNotBlank() }
                ?: detectedClass,
            bookletCode = bindings.booklet(record).orEmpty()
        )
    }
}
