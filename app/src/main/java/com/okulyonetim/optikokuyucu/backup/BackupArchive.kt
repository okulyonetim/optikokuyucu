package com.okulyonetim.optikokuyucu.backup

import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One file of the backup: [folder] is an app-private data directory, [file] the file inside it. */
data class BackupItem(val folder: String, val file: File)

/**
 * Plain ZIP container. Reading never writes into app storage: everything is first unpacked into a
 * staging directory, so a damaged or foreign file cannot leave the app half restored.
 */
object BackupArchive {
    fun write(
        items: List<BackupItem>,
        formOwnership: String,
        createdAtEpochMs: Long,
        output: OutputStream,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ) {
        items.forEach { require(it.folder in FOLDERS) { "Yedeklenemeyen klasör: ${it.folder}" } }
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(
                JSONObject()
                    .put("format", FORMAT)
                    .put("version", VERSION)
                    .put("createdAt", createdAtEpochMs)
                    .put("files", items.size)
                    .put("formOwnership", formOwnership)
                    .toString().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
            items.forEachIndexed { index, item ->
                zip.putNextEntry(ZipEntry("$DATA_PREFIX${item.folder}/${item.file.name}"))
                item.file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                onProgress(index + 1, items.size)
            }
        }
    }

    data class Unpacked(val root: File, val createdAtEpochMs: Long, val formOwnership: String)

    /** Unpacks into the empty directory [staging] and checks that the archive is complete. */
    fun unpack(input: InputStream, staging: File): Unpacked {
        var manifest: JSONObject? = null
        var files = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST) {
                    manifest = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    continue
                }
                // Only known folders and flat, plain file names; "../" and unknown content are refused.
                val match = requireNotNull(DATA_ENTRY.matchEntire(entry.name)) { NOT_A_BACKUP }
                val (folder, name) = match.destructured
                require(folder in FOLDERS) { NOT_A_BACKUP }
                val directory = File(staging, folder).apply { mkdirs() }
                File(directory, name).outputStream().use { zip.copyTo(it) }
                files += 1
            }
        }
        val info = requireNotNull(manifest) { NOT_A_BACKUP }
        require(info.optString("format") == FORMAT) { NOT_A_BACKUP }
        require(info.getInt("version") <= VERSION) {
            "Bu yedek uygulamanın daha yeni bir sürümüyle alınmış. Önce uygulamayı güncelleyin."
        }
        require(info.getInt("files") == files) { "Yedek dosyası eksik veya bozuk." }
        return Unpacked(staging, info.optLong("createdAt"), info.optString("formOwnership"))
    }

    const val EXAMS = "omr-exams"
    const val SCANS = "omr-scan-records"
    const val IMAGES = "omr-scan-images"
    const val ANSWER_KEYS = "omr-answer-keys"
    const val OUTCOMES = "omr-exam-outcomes"
    const val FORMS = "omr-designer-templates"
    const val STUDENTS = "omr-students"
    const val CLASSES = "omr-student-classes"
    val FOLDERS = setOf(EXAMS, SCANS, IMAGES, ANSWER_KEYS, OUTCOMES, FORMS, STUDENTS, CLASSES)

    private const val MANIFEST = "optik-yedek.json"
    private const val DATA_PREFIX = "data/"
    private const val FORMAT = "optik-okuyucu-yedek"
    private const val VERSION = 1
    private const val NOT_A_BACKUP = "Bu dosya bir Optik Okuyucu yedeği değil."
    private val DATA_ENTRY = Regex("^data/([a-z-]{3,40})/([A-Za-z0-9_-]{1,240}(?:\\.[A-Za-z0-9_-]{1,24}){1,3})$")
}
