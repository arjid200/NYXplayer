package com.nyxplayer.app.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Arrays
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class FpsDriftMode(
    val multiplier: Double,
    val label: String
) {
    NONE(1.0, "Normal (1.0x)"),
    FILM_TO_PAL(23.976 / 25.0, "23.976 → 25 fps"),
    PAL_TO_FILM(25.0 / 23.976, "25 → 23.976 fps");

    fun next(step: Int = 1): FpsDriftMode {
        val all = entries
        val idx = ((ordinal + step) % all.size + all.size) % all.size
        return all[idx]
    }
}

enum class SyncSource {
    AUDIO_SPEECH,
    EMBEDDED_TEXT
}

data class SyncResult(
    val bestOffsetMs: Long,
    val confidence: Float,
    val matchedFrames: Int,
    val source: SyncSource
)

/**
 * Pure-code, zero-AI, low-memory offline subtitle synchronization engine designed for
 * Fire TV Stick (AFTT / API 22 / 874 MB RAM).
 *
 * Captures 50 ms speech-activity frames over a rolling 75-second PCM window using pre-allocated
 * primitive arrays (zero per-frame heap allocations) and performs a sliding cross-correlation
 * across [-15,000 ms, +15,000 ms] in 50 ms increments. Also supports an instant (< 5 ms)
 * embedded-text cue-to-cue cross-correlation fast-path and rational FPS drift compensation.
 */
@UnstableApi
class SubtitleSyncEngine {

    private val ringLock = Any()

    // Pre-allocated rolling 75-second PCM feature buffers (1,500 frames * 50 ms).
    private val frameAbsIndices = LongArray(WINDOW_FRAME_COUNT) { -1L }
    private val frameRms = FloatArray(WINDOW_FRAME_COUNT)
    private val frameZcr = FloatArray(WINDOW_FRAME_COUNT)

    // Pre-allocated solver scratch arrays so correlation never allocates per frame/pass.
    private val noiseSortScratch = FloatArray(WINDOW_FRAME_COUNT)
    private val speechFrames = BooleanArray(WINDOW_FRAME_COUNT)
    private val speechObserved = BooleanArray(WINDOW_FRAME_COUNT)
    private val paddedSubFrames = BooleanArray(PADDED_SUB_FRAME_COUNT)
    private val embeddedRefFrames = BooleanArray(MAX_EMBEDDED_WINDOW_FRAMES)
    private val embeddedSubFrames = BooleanArray(MAX_EMBEDDED_WINDOW_FRAMES + (2 * MAX_SEARCH_FRAMES))

    // Embedded cues captured dynamically from C.TRACK_TYPE_TEXT when active in container.
    private val embeddedCueLock = Any()
    private val recordedEmbeddedCues = ArrayList<SubtitleCue>(256)
    private var openEmbeddedCueStartMs: Long = -1L

    @Volatile
    private var latestPlaybackPositionMs: Long = 0L

    @Volatile
    private var lastSampleRateHz: Int = 48_000

    @Volatile
    private var lastRecordedAbsFrame: Long = -1L

    @Volatile
    private var pendingSeekResync: Boolean = false

    @Volatile
    private var totalObservedFrames: Int = 0

    val audioBufferSink: TeeAudioProcessor.AudioBufferSink = SubtitleSpeechTapProcessor()

    val collectedSpeechDurationMs: Long
        get() = totalObservedFrames.toLong() * FRAME_DURATION_MS

    val recordedEmbeddedCueCount: Int
        get() = synchronized(embeddedCueLock) { recordedEmbeddedCues.size }

    fun updatePlaybackPosition(positionMs: Long) {
        if (positionMs >= 0L) {
            latestPlaybackPositionMs = positionMs
        }
    }

    fun onSeek(positionMs: Long) {
        if (positionMs < 0L) return
        latestPlaybackPositionMs = positionMs
        pendingSeekResync = true
        val newFrame = positionMs / FRAME_DURATION_MS
        synchronized(ringLock) {
            val prevFrame = lastRecordedAbsFrame
            if (prevFrame >= 0L &&
                (newFrame < prevFrame - 4L || (newFrame - prevFrame) > WINDOW_FRAME_COUNT)
            ) {
                Arrays.fill(frameAbsIndices, -1L)
                Arrays.fill(frameRms, 0f)
                Arrays.fill(frameZcr, 0f)
                totalObservedFrames = 0
                lastRecordedAbsFrame = -1L
            }
        }
        synchronized(embeddedCueLock) {
            openEmbeddedCueStartMs = -1L
        }
    }

    /**
     * Records live embedded subtitle transitions from ExoPlayer's Player.Listener.onCues so
     * an external subtitle can correlate directly against embedded timestamps without extra I/O.
     */
    fun onEmbeddedCueSnapshot(positionMs: Long, hasCues: Boolean) {
        if (positionMs < 0L) return
        synchronized(embeddedCueLock) {
            if (hasCues) {
                if (openEmbeddedCueStartMs < 0L) {
                    openEmbeddedCueStartMs = positionMs
                }
            } else if (openEmbeddedCueStartMs >= 0L) {
                val startMs = openEmbeddedCueStartMs
                val endMs = max(positionMs, startMs + FRAME_DURATION_MS)
                if (endMs - startMs <= MAX_SINGLE_CUE_DURATION_MS) {
                    appendEmbeddedCueLocked(SubtitleCue(startMs, endMs, ""))
                }
                openEmbeddedCueStartMs = -1L
            }
        }
    }

    fun recordEmbeddedCueInterval(startMs: Long, endMs: Long) {
        if (endMs <= startMs) return
        synchronized(embeddedCueLock) {
            appendEmbeddedCueLocked(SubtitleCue(startMs, endMs, ""))
        }
    }

    private fun appendEmbeddedCueLocked(cue: SubtitleCue) {
        val last = recordedEmbeddedCues.lastOrNull()
        if (last != null && abs(last.startMs - cue.startMs) < 100L && abs(last.endMs - cue.endMs) < 100L) {
            return
        }
        if (recordedEmbeddedCues.size >= MAX_RECORDED_EMBEDDED_CUES) {
            recordedEmbeddedCues.removeAt(0)
        }
        recordedEmbeddedCues.add(cue)
    }

    fun clear() {
        synchronized(ringLock) {
            Arrays.fill(frameAbsIndices, -1L)
            Arrays.fill(frameRms, 0f)
            Arrays.fill(frameZcr, 0f)
            totalObservedFrames = 0
            lastRecordedAbsFrame = -1L
        }
        synchronized(embeddedCueLock) {
            recordedEmbeddedCues.clear()
            openEmbeddedCueStartMs = -1L
        }
        latestPlaybackPositionMs = 0L
        pendingSeekResync = false
    }

    fun getEmbeddedCueSnapshot(): List<SubtitleCue> = synchronized(embeddedCueLock) {
        val list = ArrayList<SubtitleCue>(recordedEmbeddedCues.size + 1)
        list.addAll(recordedEmbeddedCues)
        if (openEmbeddedCueStartMs >= 0L && latestPlaybackPositionMs > openEmbeddedCueStartMs) {
            list.add(SubtitleCue(openEmbeddedCueStartMs, latestPlaybackPositionMs, ""))
        }
        list
    }

    suspend fun solveAutoSync(
        externalCues: List<SubtitleCue>,
        fpsDriftMode: FpsDriftMode = FpsDriftMode.NONE,
        minSpeechMs: Long = MIN_SPEECH_COLLECTION_MS
    ): SyncResult? = withContext(Dispatchers.Default) {
        if (externalCues.isEmpty()) return@withContext null

        val embeddedSnapshot = getEmbeddedCueSnapshot()
        if (embeddedSnapshot.size >= MIN_EMBEDDED_CUES_FOR_FASTPATH) {
            val fastResult = correlateWithEmbeddedCues(
                externalCues = externalCues,
                embeddedCues = embeddedSnapshot,
                fpsDriftMode = fpsDriftMode
            )
            if (fastResult != null && fastResult.confidence >= CONFIDENCE_THRESHOLD) {
                return@withContext fastResult
            }
        }

        solveOffsetFromSpeech(
            externalCues = externalCues,
            fpsDriftMode = fpsDriftMode,
            minSpeechMs = minSpeechMs
        )
    }

    fun solveOffsetFromSpeech(
        externalCues: List<SubtitleCue>,
        fpsDriftMode: FpsDriftMode = FpsDriftMode.NONE,
        minSpeechMs: Long = MIN_SPEECH_COLLECTION_MS
    ): SyncResult? {
        if (externalCues.isEmpty()) return null

        val minObservedFrames = (minSpeechMs / FRAME_DURATION_MS).toInt().coerceAtLeast(20)
        var maxAbsFrame = -1L
        var observedCount = 0

        synchronized(ringLock) {
            for (slot in 0 until WINDOW_FRAME_COUNT) {
                val idx = frameAbsIndices[slot]
                if (idx > maxAbsFrame) {
                    maxAbsFrame = idx
                }
            }
            if (maxAbsFrame < 0L) return null

            val windowStartFrame = (maxAbsFrame - WINDOW_FRAME_COUNT + 1L).coerceAtLeast(0L)
            val windowSpan = (maxAbsFrame - windowStartFrame + 1L).toInt().coerceIn(1, WINDOW_FRAME_COUNT)

            Arrays.fill(speechFrames, 0, windowSpan, false)
            Arrays.fill(speechObserved, 0, windowSpan, false)

            for (slot in 0 until WINDOW_FRAME_COUNT) {
                val absIdx = frameAbsIndices[slot]
                if (absIdx in windowStartFrame..maxAbsFrame) {
                    val localIdx = (absIdx - windowStartFrame).toInt()
                    speechObserved[localIdx] = true
                    noiseSortScratch[observedCount] = frameRms[slot]
                    observedCount++
                }
            }
            if (observedCount < minObservedFrames) return null

            // Adaptive 25th-percentile ambient noise floor without object allocations.
            Arrays.sort(noiseSortScratch, 0, observedCount)
            val p25AmbientRms = noiseSortScratch[(observedCount / 4).coerceIn(0, observedCount - 1)]
            val rmsThreshold = max(p25AmbientRms * NOISE_FLOOR_MULTIPLIER, MIN_SPEECH_RMS)

            // Scale ZCR speech band by active PCM sample rate (at 48 kHz voiced vowels are 0.006..0.04 ZCR).
            val sr = lastSampleRateHz.coerceAtLeast(8_000).toFloat()
            val dynamicZcrMin = (2f * SPEECH_MIN_HZ / sr).coerceIn(0.004f, ZCR_MIN)
            val dynamicZcrMax = (2f * SPEECH_MAX_HZ / sr).coerceIn(0.18f, 0.45f)

            for (slot in 0 until WINDOW_FRAME_COUNT) {
                val absIdx = frameAbsIndices[slot]
                if (absIdx in windowStartFrame..maxAbsFrame) {
                    val localIdx = (absIdx - windowStartFrame).toInt()
                    val zcr = frameZcr[slot]
                    speechFrames[localIdx] =
                        frameRms[slot] > rmsThreshold && zcr in dynamicZcrMin..dynamicZcrMax
                }
            }

            // Bridge isolated 50-100 ms inter-syllable dips inside continuous dialogue bursts.
            bridgeShortSpeechGaps(speechFrames, windowSpan)

            val paddedStartFrame = windowStartFrame - MAX_SEARCH_FRAMES
            val paddedSpan = windowSpan + (2 * MAX_SEARCH_FRAMES)
            rasterizeCues(
                cues = externalCues,
                startFrame = paddedStartFrame,
                frameCount = paddedSpan,
                fpsMultiplier = fpsDriftMode.multiplier,
                target = paddedSubFrames
            )

            return correlateBooleanEnvelopes(
                refSpeech = speechFrames,
                refObserved = speechObserved,
                windowSpan = windowSpan,
                paddedSub = paddedSubFrames,
                source = SyncSource.AUDIO_SPEECH
            )
        }
    }

    /**
     * Instant (< 5 ms) embedded-text cross-correlation fast-path on pure interval lists.
     */
    fun correlateWithEmbeddedCues(
        externalCues: List<SubtitleCue>,
        embeddedCues: List<SubtitleCue>,
        fpsDriftMode: FpsDriftMode = FpsDriftMode.NONE,
        windowStartMsOverride: Long? = null,
        windowEndMsOverride: Long? = null
    ): SyncResult? {
        if (externalCues.isEmpty() || embeddedCues.isEmpty()) return null

        val minEmbedStart = windowStartMsOverride ?: embeddedCues.minOf { it.startMs }
        val maxEmbedEnd = windowEndMsOverride ?: embeddedCues.maxOf { it.endMs }
        if (maxEmbedEnd <= minEmbedStart) return null

        val clampedStartMs = max(minEmbedStart, maxEmbedEnd - EMBEDDED_MAX_SPAN_MS)
        val windowStartFrame = (clampedStartMs / FRAME_DURATION_MS).coerceAtLeast(0L)
        val windowEndFrame = (maxEmbedEnd / FRAME_DURATION_MS).coerceAtLeast(windowStartFrame + 1L)
        val windowSpan = (windowEndFrame - windowStartFrame + 1L)
            .toInt()
            .coerceIn(1, MAX_EMBEDDED_WINDOW_FRAMES)

        rasterizeCues(
            cues = embeddedCues,
            startFrame = windowStartFrame,
            frameCount = windowSpan,
            fpsMultiplier = 1.0,
            target = embeddedRefFrames
        )

        val paddedStartFrame = windowStartFrame - MAX_SEARCH_FRAMES
        val paddedSpan = windowSpan + (2 * MAX_SEARCH_FRAMES)
        rasterizeCues(
            cues = externalCues,
            startFrame = paddedStartFrame,
            frameCount = paddedSpan,
            fpsMultiplier = fpsDriftMode.multiplier,
            target = embeddedSubFrames
        )

        return correlateBooleanEnvelopes(
            refSpeech = embeddedRefFrames,
            refObserved = null,
            windowSpan = windowSpan,
            paddedSub = embeddedSubFrames,
            source = SyncSource.EMBEDDED_TEXT
        )
    }

    private fun recordAudioFrame(absFrameIndex: Long, rms: Float, zcr: Float) {
        if (absFrameIndex < 0L) return
        val slot = (absFrameIndex % WINDOW_FRAME_COUNT).toInt()
        synchronized(ringLock) {
            if (frameAbsIndices[slot] != absFrameIndex) {
                frameAbsIndices[slot] = absFrameIndex
                totalObservedFrames = (totalObservedFrames + 1).coerceAtMost(WINDOW_FRAME_COUNT)
            }
            if (absFrameIndex > lastRecordedAbsFrame) {
                lastRecordedAbsFrame = absFrameIndex
            }
            frameRms[slot] = rms
            frameZcr[slot] = zcr
        }
    }

    /**
     * Zero-allocation TeeAudioProcessor sink computing mono 50 ms RMS and ZCR directly from
     * decoded PCM ByteBuffers on ExoPlayer's audio rendering thread.
     */
    private inner class SubtitleSpeechTapProcessor : TeeAudioProcessor.AudioBufferSink {
        private var sampleRateHz: Int = 0
        private var channelCount: Int = 0
        private var encoding: Int = C.ENCODING_INVALID
        private var bytesPerSample: Int = 0
        private var samplesPerFrame: Int = 0

        private var anchorPosMs: Long = 0L
        private var samplesSinceAnchor: Long = 0L
        private var anchorNeedsResync: Boolean = true

        private var accumSumSq: Double = 0.0
        private var accumZeroCrossings: Int = 0
        private var accumSamples: Int = 0
        private var prevMonoSample: Float = 0f
        private var hasPrevSample: Boolean = false

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            runCatching {
                this.sampleRateHz = sampleRateHz
                if (sampleRateHz > 0) {
                    lastSampleRateHz = sampleRateHz
                }
                this.channelCount = channelCount
                this.encoding = encoding
                this.bytesPerSample = when (encoding) {
                    C.ENCODING_PCM_8BIT -> 1
                    C.ENCODING_PCM_16BIT -> 2
                    C.ENCODING_PCM_24BIT -> 3
                    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
                    else -> 0
                }
                this.samplesPerFrame = if (sampleRateHz > 0) (sampleRateHz / 20).coerceAtLeast(1) else 0
                this.anchorPosMs = latestPlaybackPositionMs
                this.samplesSinceAnchor = 0L
                this.anchorNeedsResync = true
                this.accumSumSq = 0.0
                this.accumZeroCrossings = 0
                this.accumSamples = 0
                this.prevMonoSample = 0f
                this.hasPrevSample = false
            }
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            runCatching {
                val sr = sampleRateHz
                val ch = channelCount
                val bps = bytesPerSample
                val spf = samplesPerFrame
                if (sr <= 0 || ch <= 0 || bps <= 0 || spf <= 0) return

                val bytesPerFrame = ch * bps
                if (bytesPerFrame <= 0) return
                val startOffset = buffer.position()
                val limit = buffer.limit()
                val remainingBytes = (limit - startOffset).coerceAtLeast(0)
                val pcmFrameCount = remainingBytes / bytesPerFrame
                if (pcmFrameCount <= 0) return

                val estimatedPosMs = anchorPosMs + (samplesSinceAnchor * 1000L) / sr
                val mainPosMs = latestPlaybackPositionMs
                if (anchorNeedsResync || pendingSeekResync || abs(estimatedPosMs - mainPosMs) > ANCHOR_DRIFT_RESYNC_MS) {
                    anchorPosMs = mainPosMs
                    samplesSinceAnchor = 0L
                    anchorNeedsResync = false
                    pendingSeekResync = false
                }

                val invChannels = 1f / ch.toFloat()
                var offset = startOffset
                for (frame in 0 until pcmFrameCount) {
                    if (offset + bytesPerFrame > limit) break
                    var monoSum = 0f
                    for (c in 0 until ch) {
                        if (offset + bps <= limit) {
                            monoSum += readNormalizedSample(buffer, offset, encoding)
                        }
                        offset += bps
                    }
                    val mono = monoSum * invChannels
                    if (hasPrevSample &&
                        ((prevMonoSample >= 0f && mono < 0f) || (prevMonoSample < 0f && mono >= 0f))
                    ) {
                        accumZeroCrossings++
                    }
                    prevMonoSample = mono
                    hasPrevSample = true

                    accumSumSq += (mono * mono).toDouble()
                    accumSamples++
                    samplesSinceAnchor++

                    if (accumSamples >= spf) {
                        val frameEndPosMs = anchorPosMs + (samplesSinceAnchor * 1000L) / sr
                        val frameStartPosMs = (frameEndPosMs - FRAME_DURATION_MS).coerceAtLeast(0L)
                        val rms = sqrt(accumSumSq / accumSamples.toDouble()).toFloat()
                        val zcr = accumZeroCrossings.toFloat() / max(1, accumSamples - 1).toFloat()
                        recordAudioFrame(frameStartPosMs / FRAME_DURATION_MS, rms, zcr)
                        accumSumSq = 0.0
                        accumZeroCrossings = 0
                        accumSamples = 0
                    }
                }
            }
        }
    }

    companion object {
        const val FRAME_DURATION_MS = 50L
        const val ROLLING_WINDOW_MS = 75_000L
        const val WINDOW_FRAME_COUNT = 1_500 // 75_000 / 50
        const val MIN_SEARCH_OFFSET_MS = -15_000L
        const val MAX_SEARCH_OFFSET_MS = 15_000L
        const val MAX_SEARCH_FRAMES = 300 // 15_000 / 50
        const val PADDED_SUB_FRAME_COUNT = WINDOW_FRAME_COUNT + (2 * MAX_SEARCH_FRAMES)
        const val MAX_EMBEDDED_WINDOW_FRAMES = 3_600 // Up to 3 minutes at 50 ms step
        const val MIN_SPEECH_COLLECTION_MS = 20_000L
        const val MANUAL_MIN_SPEECH_COLLECTION_MS = 8_000L
        const val CONFIDENCE_THRESHOLD = 0.22f
        const val ZCR_MIN = 0.04f
        const val ZCR_MAX = 0.35f

        private const val NOISE_FLOOR_MULTIPLIER = 1.55f
        private const val MIN_SPEECH_RMS = 0.0025f
        private const val SPEECH_MIN_HZ = 140f
        private const val SPEECH_MAX_HZ = 4200f
        private const val MIN_MATCHED_FRAMES = 6
        private const val MIN_ACTIVE_FRAMES_IN_WINDOW = 8
        private const val MIN_EMBEDDED_CUES_FOR_FASTPATH = 6
        private const val MAX_RECORDED_EMBEDDED_CUES = 1_024
        private const val MAX_SINGLE_CUE_DURATION_MS = 15_000L
        private const val EMBEDDED_MAX_SPAN_MS = 180_000L
        private const val ANCHOR_DRIFT_RESYNC_MS = 650L

        fun effectiveStartMs(cue: SubtitleCue, offsetMs: Long, fpsDriftMode: FpsDriftMode): Long =
            (cue.startMs * fpsDriftMode.multiplier).toLong() + offsetMs

        fun effectiveEndMs(cue: SubtitleCue, offsetMs: Long, fpsDriftMode: FpsDriftMode): Long =
            (cue.endMs * fpsDriftMode.multiplier).toLong() + offsetMs

        fun isCueActiveAt(
            cue: SubtitleCue,
            positionMs: Long,
            offsetMs: Long,
            fpsDriftMode: FpsDriftMode
        ): Boolean {
            val adjustedPosMs = (positionMs - offsetMs) / fpsDriftMode.multiplier
            return adjustedPosMs >= cue.startMs.toDouble() && adjustedPosMs <= cue.endMs.toDouble()
        }

        fun findActiveCueText(
            cues: List<SubtitleCue>,
            positionMs: Long,
            offsetMs: Long,
            fpsDriftMode: FpsDriftMode
        ): String? {
            if (cues.isEmpty()) return null
            val sb = StringBuilder()
            for (i in cues.indices) {
                val cue = cues[i]
                if (isCueActiveAt(cue, positionMs, offsetMs, fpsDriftMode)) {
                    val trimmed = cue.text.trim()
                    if (trimmed.isNotEmpty()) {
                        if (sb.isNotEmpty()) sb.append('\n')
                        sb.append(trimmed)
                    }
                }
            }
            return if (sb.isEmpty()) null else sb.toString()
        }

        fun formatOffsetSeconds(offsetMs: Long): String {
            return if (offsetMs == 0L) {
                "0.0s"
            } else {
                String.format(Locale.US, "%+.1fs", offsetMs / 1000.0)
            }
        }

        internal fun bridgeShortSpeechGaps(frames: BooleanArray, length: Int) {
            var i = 0
            while (i < length) {
                if (frames[i]) {
                    if (i + 2 < length && !frames[i + 1] && frames[i + 2]) {
                        frames[i + 1] = true
                    } else if (i + 3 < length && !frames[i + 1] && !frames[i + 2] && frames[i + 3]) {
                        frames[i + 1] = true
                        frames[i + 2] = true
                    }
                }
                i++
            }
        }

        internal fun rasterizeCues(
            cues: List<SubtitleCue>,
            startFrame: Long,
            frameCount: Int,
            fpsMultiplier: Double,
            target: BooleanArray
        ) {
            val safeCount = frameCount.coerceIn(0, target.size)
            Arrays.fill(target, 0, safeCount, false)
            if (cues.isEmpty() || safeCount == 0) return

            val windowEndFrame = startFrame + safeCount - 1L
            for (i in cues.indices) {
                val cue = cues[i]
                val scaledStartMs = (cue.startMs * fpsMultiplier).toLong()
                val scaledEndMs = (cue.endMs * fpsMultiplier).toLong()
                if (scaledEndMs < scaledStartMs) continue

                val cueStartFrame = scaledStartMs / FRAME_DURATION_MS
                val cueEndFrame = scaledEndMs / FRAME_DURATION_MS
                if (cueEndFrame < startFrame || cueStartFrame > windowEndFrame) continue

                val fromLocal = (cueStartFrame - startFrame).toInt().coerceAtLeast(0)
                val toLocal = (cueEndFrame - startFrame).toInt().coerceAtMost(safeCount - 1)
                for (slot in fromLocal..toLocal) {
                    target[slot] = true
                }
            }
        }

        /**
         * Core sliding cross-correlation solver over boolean activity arrays:
         * +2 when both speech/reference and subtitle are true, -1 when subtitle appears during silence.
         */
        internal fun correlateBooleanEnvelopes(
            refSpeech: BooleanArray,
            refObserved: BooleanArray?,
            windowSpan: Int,
            paddedSub: BooleanArray,
            source: SyncSource
        ): SyncResult? {
            var speechTrueTotal = 0
            for (i in 0 until windowSpan) {
                if ((refObserved == null || refObserved[i]) && refSpeech[i]) {
                    speechTrueTotal++
                }
            }
            if (speechTrueTotal < MIN_ACTIVE_FRAMES_IN_WINDOW) return null

            var bestShiftFrames = 0
            var bestScore = Int.MIN_VALUE
            var bestBothTrue = 0
            var bestSubTrue = 0

            for (shift in -MAX_SEARCH_FRAMES..MAX_SEARCH_FRAMES) {
                var score = 0
                var bothTrue = 0
                var subTrue = 0
                val subBaseOffset = MAX_SEARCH_FRAMES - shift

                for (i in 0 until windowSpan) {
                    if (refObserved != null && !refObserved[i]) continue
                    val isSub = paddedSub[i + subBaseOffset]
                    if (!isSub) continue
                    subTrue++
                    if (refSpeech[i]) {
                        score += 2
                        bothTrue++
                    } else {
                        score -= 1
                    }
                }

                // Tie-break slightly toward smaller shift magnitude so 0 ms stays preferred on ties.
                if (subTrue >= MIN_ACTIVE_FRAMES_IN_WINDOW &&
                    (score > bestScore || (score == bestScore && abs(shift) < abs(bestShiftFrames)))
                ) {
                    bestScore = score
                    bestShiftFrames = shift
                    bestBothTrue = bothTrue
                    bestSubTrue = subTrue
                }
            }

            if (bestScore <= 0 || bestBothTrue < MIN_MATCHED_FRAMES || bestSubTrue < MIN_ACTIVE_FRAMES_IN_WINDOW) {
                return null
            }

            val maxPossible = 2.0 * sqrt(speechTrueTotal.toDouble() * bestSubTrue.toDouble())
            val confidence = if (maxPossible > 0.0) {
                (bestScore.toDouble() / maxPossible).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }

            return SyncResult(
                bestOffsetMs = bestShiftFrames.toLong() * FRAME_DURATION_MS,
                confidence = confidence,
                matchedFrames = bestBothTrue,
                source = source
            )
        }

        private fun readNormalizedSample(buffer: ByteBuffer, offset: Int, encoding: Int): Float {
            return when (encoding) {
                C.ENCODING_PCM_16BIT -> {
                    val low = buffer.get(offset).toInt() and 0xFF
                    val high = buffer.get(offset + 1).toInt()
                    val sample16 = (high shl 8) or low
                    sample16 / 32768f
                }
                C.ENCODING_PCM_FLOAT -> {
                    val bits = (buffer.get(offset).toInt() and 0xFF) or
                        ((buffer.get(offset + 1).toInt() and 0xFF) shl 8) or
                        ((buffer.get(offset + 2).toInt() and 0xFF) shl 16) or
                        ((buffer.get(offset + 3).toInt() and 0xFF) shl 24)
                    java.lang.Float.intBitsToFloat(bits).coerceIn(-1f, 1f)
                }
                C.ENCODING_PCM_24BIT -> {
                    val b0 = buffer.get(offset).toInt() and 0xFF
                    val b1 = buffer.get(offset + 1).toInt() and 0xFF
                    val b2 = buffer.get(offset + 2).toInt()
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    sample24 / 8388608f
                }
                C.ENCODING_PCM_32BIT -> {
                    val b0 = buffer.get(offset).toInt() and 0xFF
                    val b1 = buffer.get(offset + 1).toInt() and 0xFF
                    val b2 = buffer.get(offset + 2).toInt() and 0xFF
                    val b3 = buffer.get(offset + 3).toInt()
                    val sample32 = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    sample32 / 2147483648f
                }
                C.ENCODING_PCM_8BIT -> {
                    val unsigned = buffer.get(offset).toInt() and 0xFF
                    (unsigned - 128) / 128f
                }
                else -> 0f
            }
        }
    }
}
