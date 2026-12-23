package com.okulyonetim.optikokuyucu.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.okulyonetim.optikokuyucu.storage.AppLog

/** What happened to the sheet, so the teacher can keep feeding paper without looking at the screen. */
enum class ScanFeedback {
    /** Read and stored, nothing to do. */
    SUCCESS,
    /** Stored, but a person has to look at it (unknown student, unclear marks). */
    NEEDS_REVIEW,
    /** Not stored: already in the exam, or an error. */
    NOT_SAVED
}

/** Different tone and vibration per outcome. Sound hardware errors must never stop scanning. */
class ScanFeedbackPlayer(context: Context) {
    // ToneGenerator throws on some phones when the audio service is busy; scanning works without it.
    private var tones: ToneGenerator? = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME) }
        .onFailure { AppLog.warn("ScanFeedback", "Ses üreteci açılamadı", it) }
        .getOrNull()

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun play(feedback: ScanFeedback) {
        when (feedback) {
            ScanFeedback.SUCCESS -> signal(ToneGenerator.TONE_PROP_BEEP, 120, longArrayOf(0, 40))
            ScanFeedback.NEEDS_REVIEW -> signal(ToneGenerator.TONE_PROP_BEEP2, 350, longArrayOf(0, 120, 90, 120))
            ScanFeedback.NOT_SAVED -> signal(ToneGenerator.TONE_SUP_ERROR, 600, longArrayOf(0, 450))
        }
    }

    private fun signal(tone: Int, durationMs: Int, pattern: LongArray) {
        runCatching { tones?.startTone(tone, durationMs) }
        runCatching {
            vibrator?.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createWaveform(pattern, NO_REPEAT))
        }
    }

    /** A read that finishes while the screen closes still calls [play]; it must find no generator. */
    fun release() {
        val generator = tones
        tones = null
        runCatching { generator?.release() }
    }

    private companion object {
        const val VOLUME = 78
        const val NO_REPEAT = -1
    }
}
