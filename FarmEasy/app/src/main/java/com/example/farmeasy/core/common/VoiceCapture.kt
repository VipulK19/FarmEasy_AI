package com.example.farmeasy.core.common

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** One foreground utterance. Audio stays in memory and is never written to storage. */
class VoiceCapture {
    @Volatile private var finish = false
    fun finish() { finish = true }

    @SuppressLint("MissingPermission") // Launched only after the microphone permission callback.
    suspend fun record(): ByteArray = withContext(Dispatchers.IO) {
        val mono = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(16000, mono, format)
        check(min > 0)
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, mono, format, maxOf(min, 8192))
        var suppressor: NoiseSuppressor? = null
        try {
            suppressor = runCatching {
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId) else null
            }.getOrNull()
            runCatching { suppressor?.enabled = true }
            ensureActive()
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val pcm = ShortArray(16000 * 15)
            var count = 0
            var lastSound = 0
            var voiced = 0
            while (count < pcm.size && !finish) {
                ensureActive()
                val n = recorder.read(pcm, count, minOf(800, pcm.size-count))
                check(n > 0)
                var energy = 0L
                for (i in count until count+n) energy += abs(pcm[i].toInt())
                count += n
                if (energy / n > 170) { lastSound = count; voiced += n }
                if (voiced > 2400 && count - lastSound > 17600) break
                if (voiced <= 2400 && count > 80000) break
            }
            ensureActive()
            require(voiced > 2400 && count >= 4800) { "No clear speech" }
            java.nio.ByteBuffer.allocate(2 * count).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .apply { asShortBuffer().put(pcm, 0, count) }.array()
        } finally {
            runCatching { recorder.stop() }
            suppressor?.release()
            recorder.release()
        }
    }
}
