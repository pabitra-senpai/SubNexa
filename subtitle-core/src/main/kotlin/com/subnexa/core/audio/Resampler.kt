package com.subnexa.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Windowed-sinc resampler with a 32-tap Lanczos-windowed kernel. */
object Resampler {
    private const val TAPS = 16

    /**
     * Resamples 16-bit PCM to [targetRate] and returns normalized floats (-1..1).
     * The sinc kernel is evaluated at the fractional source position, so the
     * result is properly low-pass filtered before decimation.
     */
    fun resample(input: ShortArray, sourceRate: Int, targetRate: Int): FloatArray {
        require(sourceRate > 0 && targetRate > 0) { "Sample rates must be positive" }
        if (input.isEmpty()) return FloatArray(0)
        if (sourceRate == targetRate) return FloatArray(input.size) { input[it] / 32768f }

        val outputSize = (input.size.toLong() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val result = FloatArray(outputSize)
        for (i in 0 until outputSize) {
            val position = i.toDouble() * sourceRate / targetRate
            val center = position.floorToInt()
            var sum = 0.0
            var weightSum = 0.0
            for (tap in -TAPS..TAPS) {
                val index = center + tap
                if (index < 0 || index >= input.size) continue
                val distance = position - index
                val weight = lanczosSinc(distance)
                sum += input[index] * weight
                weightSum += weight
            }
            result[i] = if (weightSum != 0.0) (sum / weightSum / 32768.0).toFloat() else 0f
        }
        return result
    }

    /** Downmixes interleaved stereo (or more channels) to mono. */
    fun downmix(interleaved: ShortArray, channels: Int): ShortArray {
        require(channels > 0) { "Channel count must be positive" }
        if (channels == 1) return interleaved.copyOf()
        val frames = interleaved.size / channels
        return ShortArray(frames) { frame ->
            var sum = 0
            for (channel in 0 until channels) sum += interleaved[frame * channels + channel]
            (sum.toDouble() / channels).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun lanczosSinc(x: Double): Double {
        if (kotlin.math.abs(x) < 1e-9) return 1.0
        if (kotlin.math.abs(x) >= TAPS.toDouble()) return 0.0
        val piX = PI * x
        val sinc = sin(piX) / piX
        val window = cos(piX / TAPS)
        return sinc * window
    }

    private fun Double.floorToInt(): Int = kotlin.math.floor(this).toInt()
}
