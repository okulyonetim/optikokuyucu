package com.okulyonetim.optikokuyucu.backup

import com.okulyonetim.optikokuyucu.exam.ExamFactory
import com.okulyonetim.optikokuyucu.exam.ExamPaperLink
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSelection
import com.okulyonetim.optikokuyucu.omr.template.ActiveTemplateSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private fun item(folder: String, name: String, bytes: ByteArray): BackupItem {
        val file = File(temporary.root, "source/$folder/$name")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return BackupItem(folder, file)
    }

    private fun archive(items: List<BackupItem>): ByteArray =
        ByteArrayOutputStream().also { BackupArchive.write(items, "{\"a\":1}", 42L, it) }.toByteArray()

    private fun unpack(bytes: ByteArray) =
        BackupArchive.unpack(ByteArrayInputStream(bytes), temporary.newFolder())

    @Test
    fun `everything written is read back`() {
        val image = ByteArray(50_000) { (it * 7).toByte() }
        val bytes = archive(
            listOf(
                item(BackupArchive.EXAMS, "abc.omrexam", byteArrayOf(1, 2)),
                item(BackupArchive.SCANS, "abc.manual.properties", byteArrayOf(3)),
                item(BackupArchive.FORMS, "Zm9ybQ_-v1.omrtpl", byteArrayOf(4)),
                item(BackupArchive.IMAGES, "abc.omri", image)
            )
        )

        val unpacked = unpack(bytes)

        assertEquals(42L, unpacked.createdAtEpochMs)
        assertEquals("{\"a\":1}", unpacked.formOwnership)
        assertArrayEquals(image, File(unpacked.root, "omr-scan-images/abc.omri").readBytes())
        assertTrue(File(unpacked.root, "omr-scan-records/abc.manual.properties").isFile)
        assertTrue(File(unpacked.root, "omr-designer-templates/Zm9ybQ_-v1.omrtpl").isFile)
    }

    @Test
    fun `foreign, cut and tampered files are refused`() {
        val good = archive(listOf(item(BackupArchive.IMAGES, "a.omri", ByteArray(20_000) { (it * 31).toByte() })))
        val escaping = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("data/omr-exams/../../shared_prefs/x.xml"))
                zip.write(1)
                zip.closeEntry()
            }
        }.toByteArray()

        assertTrue(runCatching { unpack("merhaba".toByteArray()) }.isFailure)
        assertTrue(runCatching { unpack(good.copyOf(good.size / 2)) }.isFailure)
        assertTrue(runCatching { unpack(escaping) }.isFailure)
        assertFalse(File(temporary.root, "shared_prefs").exists())
    }

    private val selection = ActiveTemplateSelection(ActiveTemplateSource.DESIGNER_DOCUMENT, "form", 1)

    private fun exam(vararg papers: ExamPaperLink) = ExamFactory.create(
        name = "Deneme", schoolName = "Okul", templateSelection = selection,
        examDateEpochDay = 1L, id = "exam", createdAtEpochMs = 1L
    ).copy(papers = papers.toList())

    @Test
    fun `merging adds only students the phone does not have`() {
        val local = exam(ExamPaperLink("new-ali", "ALİ", "5-A", "1", linkedAtEpochMs = 9L)).copy(name = "Yeni ad")
        val backup = exam(
            ExamPaperLink("old-ali", "ALİ", "5-A", "1", linkedAtEpochMs = 1L),
            ExamPaperLink("ayse", "AYŞE", "5-A", "2", linkedAtEpochMs = 1L)
        )

        val merged = ExamBackupMerge.merge(local, backup)

        assertEquals("Yeni ad", merged.name)
        assertEquals(listOf("new-ali", "ayse"), merged.papers.map { it.scanRecordId })
        assertSame(merged, ExamBackupMerge.merge(merged, backup))
    }

    @Test
    fun `papers read with another form are not mixed into the exam`() {
        val local = exam()
        val backup = exam(ExamPaperLink("ali", linkedAtEpochMs = 1L))
            .copy(templateSelection = selection.copy(templateVersion = 2))

        assertSame(local, ExamBackupMerge.merge(local, backup))
    }
}
