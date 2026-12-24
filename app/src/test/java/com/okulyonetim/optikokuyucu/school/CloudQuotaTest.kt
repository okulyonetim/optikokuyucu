package com.okulyonetim.optikokuyucu.school

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudQuotaTest {
    private val hour = 60 * 60_000L
    private val now = 1_800_000_000_000L

    @Test
    fun `a list read shortly before is not read again`() {
        assertFalse(CloudList.STUDENTS.isDue(now - 11 * hour, now))
        assertTrue(CloudList.STUDENTS.isDue(now - 12 * hour, now))
        assertFalse(CloudList.EXAMS.isDue(now - 60_000L, now))
        assertTrue(CloudList.EXAMS.isDue(now - hour, now))
    }

    @Test
    fun `a list that was never read or was read in the future is due`() {
        assertTrue(CloudList.FORMS.isDue(0L, now))
        assertTrue(CloudList.FORMS.isDue(now + hour, now))
    }

    @Test
    fun `after a used up quota the server is left alone for a while`() {
        val pause = CloudQuotaPause(durationMs = 1_000L)
        assertFalse(pause.isActive(now))
        pause.start(now)
        assertTrue(pause.isActive(now + 999))
        assertFalse(pause.isActive(now + 1_000))
        pause.start(now)
        pause.clear()
        assertFalse(pause.isActive(now + 1))
    }

    @Test
    fun `only forms that differ from the cloud are sent`() {
        fun decide(local: String, last: String?, remote: String?, deleted: Boolean = false) =
            FormSyncPolicy.decide(local, last, inCloud = remote != null, remote = remote, deletedInCloud = deleted)

        assertEquals("yeni form", FormSyncAction.UPLOAD, decide("a", null, null))
        assertEquals("aynı içerik", FormSyncAction.KEEP, decide("a", null, "a"))
        assertEquals("burada düzenlendi", FormSyncAction.UPLOAD, decide("b", "a", "a"))
        assertEquals("başka telefonda düzenlendi", FormSyncAction.DOWNLOAD, decide("a", "a", "b"))
        assertEquals("iki yerde de düzenlendi", FormSyncAction.UPLOAD, decide("b", "a", "c"))
        assertEquals("eski sürümden gelen form", FormSyncAction.UPLOAD, decide("b", null, "a"))
    }

    @Test
    fun `a form deleted on another phone does not come back`() {
        fun decide(local: String, last: String?, remote: String?) =
            FormSyncPolicy.decide(local, last, inCloud = true, remote = remote, deletedInCloud = true)

        assertEquals(FormSyncAction.KEEP, decide("a", "a", "a"))
        assertEquals(FormSyncAction.KEEP, decide("a", "a", null))
        assertEquals("silindikten sonra burada düzenlendi", FormSyncAction.UPLOAD, decide("b", "a", "a"))
    }

    @Test
    fun `an unreadable cloud copy is replaced by the form on the phone`() {
        assertEquals(
            FormSyncAction.UPLOAD,
            FormSyncPolicy.decide("a", "a", inCloud = true, remote = null, deletedInCloud = false)
        )
    }
}
