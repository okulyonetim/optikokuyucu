package com.okulyonetim.optikokuyucu.school

import android.content.Context

/**
 * Cloud lists the app reads as a whole. Firestore charges one read per document, and the free daily
 * quota is shared with Okul Yönetim, so automatic reads are spaced out. Buttons always read.
 */
enum class CloudList(private val intervalMs: Long) {
    STUDENTS(12 * HOUR_MS),
    FORMS(HOUR_MS),
    EXAMS(HOUR_MS / 2);

    /** A last read "in the future" means the clock was changed; reading again is the safe answer. */
    fun isDue(lastReadMs: Long, nowMs: Long): Boolean =
        lastReadMs <= 0L || nowMs < lastReadMs || nowMs - lastReadMs >= intervalMs
}

private const val HOUR_MS = 60 * 60_000L

/** Remembers per account when each list was read last. */
internal class CloudRefreshLog(context: Context) {
    private val prefs = context.getSharedPreferences("school-cloud-refresh", Context.MODE_PRIVATE)

    fun lastReadMs(uid: String, list: CloudList): Long = prefs.getLong(key(uid, list), 0L)

    fun isDue(uid: String, list: CloudList): Boolean = list.isDue(lastReadMs(uid, list), System.currentTimeMillis())

    fun markRead(uid: String, list: CloudList) {
        prefs.edit().putLong(key(uid, list), System.currentTimeMillis()).apply()
    }

    fun expire(uid: String, vararg lists: CloudList) {
        prefs.edit().apply { lists.forEach { remove(key(uid, it)) } }.apply()
    }

    private fun key(uid: String, list: CloudList) = "$uid:${list.name}"
}
