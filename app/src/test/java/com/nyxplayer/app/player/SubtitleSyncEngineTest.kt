package com.nyxplayer.app.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class SubtitleSyncEngineTest {

    private fun synthesizePcmWithDialogueAndRumble(
        engine: SubtitleSyncEngine,
        totalDurationMs: Long,
        dialogueWindowsMs: List<LongRange>,
        rumbleWindowsMs: List<LongRange> = emptyList(),
        sampleRateHz: Int = 16_000
    ) {
        val sink = engine.audioBufferSink
        sink.flush(sampleRateHz, 1, C.ENCODING_PCM_16BIT)

        val chunkMs = 50L
        val samplesPerChunk = ((sampleRateHz * chunkMs) / 1000L).toInt()
        val buffer = ByteBuffer.allocate(samplesPerChunk * 2).order(ByteOrder.LITTLE_ENDIAN)

        var posMs = 0L
        while (posMs < totalDurationMs) {
            engine.updatePlaybackPosition(posMs)
            buffer.clear()
            val inDialogue = dialogueWindowsMs.any { posMs in it }
            val inRumble = rumbleWindowsMs.any { posMs in it }

            for (s in 0 until samplesPerChunk) {
                val tSec = (posMs / 1000.0) + (s.toDouble() / sampleRateHz.toDouble())
                val sampleFloat = when {
                    inDialogue -> {
                        // ~1,400 Hz speech formant proxy -> ZCR ~ 0.175 (inside [0.04, 0.35])
                        0.28 * sin(2.0 * PI * 1400.0 * tSec)
                    }
                    inRumble -> {
                        // 80 Hz low-frequency bass rumble -> ZCR ~ 0.01 (filtered out by ZCR >= 0.04)
                        0.32 * sin(2.0 * PI * 80.0 * tSec)
                    }
                    else -> {
                        // Quiet ambient room floor
                        0.004 * sin(2.0 * PI * 1000.0 * tSec)
                    }
                }
                val pcm16 = (sampleFloat * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                buffer.putShort(pcm16)
            }
            buffer.flip()
            sink.handleBuffer(buffer)
            posMs += chunkMs
        }
    }

    @Test
    fun detectsPositive2400MsShiftFromSyntheticSpeechPcm() {
        val engine = SubtitleSyncEngine()
        // True dialogue spoken at these windows (e.g., audio delayed or subs 2.4s early)
        val trueDialogue = listOf(
            6_400L..8_900L,
            12_400L..15_400L,
            19_400L..22_900L,
            25_400L..28_400L
        )
        // Low-frequency explosion/rumble outside dialogue windows must be ignored by ZCR gate
        val rumble = listOf(1_500L..3_500L, 16_500L..18_000L)

        synthesizePcmWithDialogueAndRumble(
            engine = engine,
            totalDurationMs = 32_000L,
            dialogueWindowsMs = trueDialogue,
            rumbleWindowsMs = rumble
        )

        // Unshifted external cues are 2,400 ms earlier than spoken audio -> expect +2,400 ms offset
        val cues = trueDialogue.mapIndexed { idx, range ->
            SubtitleCue(
                startMs = range.first - 2_400L,
                endMs = range.last - 2_400L,
                text = "Line ${idx + 1}"
            )
        }

        val result = engine.solveOffsetFromSpeech(cues)
        assertNotNull("Expected valid sync result", result)
        assertEquals(2_400L, result!!.bestOffsetMs)
        assertTrue(
            "Expected confidence >= ${SubtitleSyncEngine.CONFIDENCE_THRESHOLD}, got ${result.confidence}",
            result.confidence >= SubtitleSyncEngine.CONFIDENCE_THRESHOLD
        )
        assertEquals(SyncSource.AUDIO_SPEECH, result.source)
    }

    @Test
    fun detectsNegative1650MsShiftFromSyntheticSpeechPcm() {
        val engine = SubtitleSyncEngine()
        val trueDialogue = listOf(
            4_000L..6_800L,
            10_000L..13_200L,
            16_500L..19_800L,
            23_000L..26_000L
        )

        synthesizePcmWithDialogueAndRumble(
            engine = engine,
            totalDurationMs = 30_000L,
            dialogueWindowsMs = trueDialogue
        )

        // Unshifted external cues are 1,650 ms later than spoken audio -> expect -1,650 ms offset
        val cues = trueDialogue.mapIndexed { idx, range ->
            SubtitleCue(
                startMs = range.first + 1_650L,
                endMs = range.last + 1_650L,
                text = "Line ${idx + 1}"
            )
        }

        val result = engine.solveOffsetFromSpeech(cues)
        assertNotNull("Expected valid sync result", result)
        assertEquals(-1_650L, result!!.bestOffsetMs)
        assertTrue(
            "Expected confidence >= ${SubtitleSyncEngine.CONFIDENCE_THRESHOLD}, got ${result.confidence}",
            result.confidence >= SubtitleSyncEngine.CONFIDENCE_THRESHOLD
        )
    }

    @Test
    fun correlatesExternalAgainstEmbeddedCuesFastPath() {
        val engine = SubtitleSyncEngine()
        val embedded = listOf(
            SubtitleCue(10_000L, 12_500L, "Hello"),
            SubtitleCue(15_000L, 18_200L, "How are you"),
            SubtitleCue(21_000L, 24_000L, "Almost ready"),
            SubtitleCue(28_000L, 31_500L, "Let's go")
        )
        // External sub runs 3,200 ms early
        val external = embedded.map {
            SubtitleCue(it.startMs - 3_200L, it.endMs - 3_200L, it.text)
        }

        val result = engine.correlateWithEmbeddedCues(
            externalCues = external,
            embeddedCues = embedded
        )
        assertNotNull(result)
        assertEquals(SyncSource.EMBEDDED_TEXT, result!!.source)
        assertEquals(3_200L, result.bestOffsetMs)
        assertTrue(result.confidence >= 0.9f)
    }

    @Test
    fun fpsDriftAndOffsetTransformQueriesLiveCueAccurately() {
        // 100,000 ms on 25 fps PAL source -> ~95,904 ms on 23.976 fps film playback
        val cue = SubtitleCue(startMs = 100_000L, endMs = 102_000L, text = "Drift check")
        val offsetMs = 1_800L
        val expectedStart = (100_000L * (23.976 / 25.0)).toLong() + offsetMs
        val expectedEnd = (102_000L * (23.976 / 25.0)).toLong() + offsetMs

        assertEquals(
            expectedStart,
            SubtitleSyncEngine.effectiveStartMs(cue, offsetMs, FpsDriftMode.FILM_TO_PAL)
        )
        assertEquals(
            expectedEnd,
            SubtitleSyncEngine.effectiveEndMs(cue, offsetMs, FpsDriftMode.FILM_TO_PAL)
        )

        val cues = listOf(cue)
        assertEquals(
            "Drift check",
            SubtitleSyncEngine.findActiveCueText(
                cues = cues,
                positionMs = (expectedStart + expectedEnd) / 2L,
                offsetMs = offsetMs,
                fpsDriftMode = FpsDriftMode.FILM_TO_PAL
            )
        )
        assertNull(
            SubtitleSyncEngine.findActiveCueText(
                cues = cues,
                positionMs = 101_000L, // Uncorrected timestamp no longer matches
                offsetMs = offsetMs,
                fpsDriftMode = FpsDriftMode.FILM_TO_PAL
            )
        )
    }

    @Test
    fun detectsShiftAt48kHzVoicedVowelBandAndAfterBackwardSeek() {
        val engine = SubtitleSyncEngine()
        val sink = engine.audioBufferSink

        // 1) Simulate playback earlier in the movie (around 600s) before seeking backward
        sink.flush(48_000, 2, C.ENCODING_PCM_16BIT)
        val chunkMs = 50L
        val samplesPerChunk = ((48_000 * chunkMs) / 1000L).toInt()
        val stereoBuf = ByteBuffer.allocate(samplesPerChunk * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 20) {
            val posMs = 600_000L + (i * chunkMs)
            engine.updatePlaybackPosition(posMs)
            stereoBuf.clear()
            for (s in 0 until samplesPerChunk) {
                stereoBuf.putShort(1200)
                stereoBuf.putShort(1200)
            }
            stereoBuf.flip()
            sink.handleBuffer(stereoBuf)
        }

        // 2) Seek backward to 0s and play 48 kHz voiced speech (350 Hz vowel fundamental: ZCR ~ 0.0146)
        engine.onSeek(0L)
        sink.flush(48_000, 2, C.ENCODING_PCM_16BIT)
        val trueDialogue = listOf(
            5_000L..8_000L,
            11_500L..14_500L,
            18_000L..21_200L,
            24_500L..27_500L
        )
        var posMs = 0L
        while (posMs < 30_000L) {
            engine.updatePlaybackPosition(posMs)
            stereoBuf.clear()
            val inDialogue = trueDialogue.any { posMs in it }
            for (s in 0 until samplesPerChunk) {
                val tSec = (posMs / 1000.0) + (s.toDouble() / 48_000.0)
                val v = if (inDialogue) 0.25 * sin(2.0 * PI * 350.0 * tSec) else 0.002 * sin(2.0 * PI * 100.0 * tSec)
                val pcm16 = (v * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                stereoBuf.putShort(pcm16)
                stereoBuf.putShort(pcm16)
            }
            stereoBuf.flip()
            sink.handleBuffer(stereoBuf)
            posMs += chunkMs
        }

        val cues = trueDialogue.mapIndexed { idx, r ->
            SubtitleCue(r.first + 1_200L, r.last + 1_200L, "Line ${idx + 1}")
        }
        val result = engine.solveOffsetFromSpeech(cues)
        assertNotNull("Expected 48 kHz sync result after backward seek", result)
        assertEquals(-1_200L, result!!.bestOffsetMs)
        assertTrue(result.confidence >= SubtitleSyncEngine.CONFIDENCE_THRESHOLD)
    }
}
