package com.okulyonetim.optikokuyucu.storage

import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide counter that moves whenever an exam, answer key or manual correction changes.
 *
 * Cloud sync used to re-read every exam and every scan file every ten seconds just to find out that
 * nothing had happened. Comparing this number costs nothing, so the disk is touched only after a
 * real change.
 */
object LocalDataRevision {
    private val revision = AtomicLong()

    fun current(): Long = revision.get()

    fun bump() {
        revision.incrementAndGet()
    }
}
