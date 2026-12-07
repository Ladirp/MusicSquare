package cz.musicsquare.scan

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.sqrt

/** Výsledky DSP analýzy jednoho úseku skladby. */
data class AudioFeatures(
    val bpm: Float,
    val rmsDb: Float,
    val dynamics: Float,
    val spectralCentroidHz: Float,
    val zeroCrossingRate: Float,
    val bassRatio: Float,
    val onsetRate: Float,
    val pulseClarity: Float,
    /** Podíl energie nad 4 kHz (ostrost, činely, zkreslení). */
    val highFreqRatio: Float = 0f,
    /** Spektrální plochost 0..1 (0 = tónové, 1 = šumové / zkreslené). */
    val spectralFlatness: Float = 0f,
    /** Proměnlivost spektrálního toku (kolik se ve zvuku děje). */
    val fluxVariability: Float = 0f,
    /** Entropie chromagramu 0..1 (pestrost tónů / harmonie). */
    val chromaEntropy: Float = 0f,
)

/**
 * Extrakce rysů z mono PCM:
 *  - RMS energie a dynamika (směrodatná odchylka hlasitosti rámců v dB)
 *  - Zero-crossing rate (hrubá míra "jasu"/šumovosti)
 *  - FFT spektrální centroid a podíl basů (< 150 Hz)
 *  - Detekce nástupů (spectral flux) a odhad tempa autokorelací obálky nástupů
 */
object FeatureExtractor {

    private const val FRAME = 1024
    private const val HOP = 256

    fun extract(samples: FloatArray, sampleRate: Int): AudioFeatures? {
        if (samples.size < FRAME * 8) return null
        val fft = Fft(FRAME)
        val re = FloatArray(FRAME)
        val im = FloatArray(FRAME)
        val mag = FloatArray(FRAME / 2 + 1)
        val prevLogMag = FloatArray(FRAME / 2 + 1)
        val binHz = sampleRate.toFloat() / FRAME
        val bassBin = (150f / binHz).toInt().coerceAtLeast(1)

        val frameCount = (samples.size - FRAME) / HOP + 1
        val flux = FloatArray(frameCount)
        val frameDb = FloatArray(frameCount)
        var centroidSum = 0.0
        var centroidWeight = 0.0
        var bassSum = 0.0
        var totalEnergySum = 0.0
        var zcrSum = 0.0
        var rmsSum = 0.0
        var hfSum = 0.0
        var flatSum = 0.0
        var flatWeight = 0.0
        val chroma = DoubleArray(12)
        val hfBin = (4000f / binHz).toInt()
        val chromaLo = (200f / binHz).toInt().coerceAtLeast(1)
        val chromaHi = (5000f / binHz).toInt().coerceAtMost(FRAME / 2)
        val pitchClassOf = IntArray(FRAME / 2 + 1) { k ->
            if (k < chromaLo || k > chromaHi) -1 else {
                val midi = Math.round(12.0 * log2(k * binHz / 440.0)).toInt() + 69
                ((midi % 12) + 12) % 12
            }
        }

        for (f in 0 until frameCount) {
            val off = f * HOP
            // RMS + ZCR
            var e = 0.0
            var zc = 0
            for (i in off until off + FRAME) {
                val s = samples[i]
                e += s * s
                if (i > off && (s >= 0f) != (samples[i - 1] >= 0f)) zc++
            }
            val rms = sqrt(e / FRAME)
            rmsSum += rms
            frameDb[f] = (20 * log10(rms + 1e-9)).toFloat()
            zcrSum += zc.toDouble() / FRAME

            // Spektrum
            fft.magnitudes(samples, off, re, im, mag)
            var num = 0.0
            var den = 0.0
            var bass = 0.0
            var total = 0.0
            var fl = 0f
            var logSum = 0.0
            var hf = 0.0
            for (k in 1 until mag.size) {
                val m = mag[k]
                num += k * binHz * m
                den += m
                val p = m * m
                total += p
                if (k <= bassBin) bass += p
                if (k >= hfBin) hf += p
                logSum += ln(m + 1e-9)
                val pc = pitchClassOf[k]
                if (pc >= 0) chroma[pc] += m * rms
                val lm = ln(1f + 100f * m)
                val d = lm - prevLogMag[k]
                if (d > 0) fl += d
                prevLogMag[k] = lm
            }
            flux[f] = if (f == 0) 0f else fl
            if (den > 1e-6) {
                // Vážíme hlasitostí, aby tiché pasáže nezkreslovaly výsledek
                centroidSum += (num / den) * rms
                centroidWeight += rms
            }
            bassSum += bass
            totalEnergySum += total
            hfSum += hf
            val bins = mag.size - 1
            if (den > 1e-6) {
                val geo = exp(logSum / bins)
                val arith = den / bins
                flatSum += (geo / arith).coerceIn(0.0, 1.0) * rms
                flatWeight += rms
            }
        }

        val meanRms = rmsSum / frameCount
        val rmsDb = (20 * log10(meanRms + 1e-9)).toFloat()
        val loudFrames = frameDb.filter { it > rmsDb - 30f }
        val dynamics = if (loudFrames.size > 2) {
            val m = loudFrames.average()
            sqrt(loudFrames.sumOf { (it - m) * (it - m) } / loudFrames.size).toFloat()
        } else 0f

        val centroid = if (centroidWeight > 0) (centroidSum / centroidWeight).toFloat() else 0f
        val bassRatio = if (totalEnergySum > 0) (bassSum / totalEnergySum).toFloat() else 0f
        val zcr = (zcrSum / frameCount).toFloat()

        val frameRate = sampleRate.toFloat() / HOP
        val onsetEnv = normalizeOnsets(flux)
        val (bpm, clarity) = estimateTempo(onsetEnv, frameRate)
        val onsetRate = countOnsets(onsetEnv) / (frameCount / frameRate)

        val highFreqRatio = if (totalEnergySum > 0) (hfSum / totalEnergySum).toFloat() else 0f
        val flatness = if (flatWeight > 0) (flatSum / flatWeight).toFloat() else 0f
        val fluxMean = flux.average()
        val fluxVar = if (fluxMean > 1e-9) {
            (sqrt(flux.sumOf { (it - fluxMean) * (it - fluxMean) } / flux.size) / fluxMean).toFloat()
        } else 0f
        val chromaSum = chroma.sum()
        val chromaEntropy = if (chromaSum > 1e-9) {
            var h = 0.0
            for (c in chroma) { val p = c / chromaSum; if (p > 1e-12) h -= p * ln(p) }
            (h / ln(12.0)).toFloat()
        } else 0f

        return AudioFeatures(
            highFreqRatio = highFreqRatio,
            spectralFlatness = flatness,
            fluxVariability = fluxVar,
            chromaEntropy = chromaEntropy,
            bpm = bpm,
            rmsDb = rmsDb,
            dynamics = dynamics,
            spectralCentroidHz = centroid,
            zeroCrossingRate = zcr,
            bassRatio = bassRatio,
            onsetRate = onsetRate,
            pulseClarity = clarity,
        )
    }

    /** Odečte klouzavý průměr a usměrní – zůstanou jen výrazné nástupy. */
    private fun normalizeOnsets(flux: FloatArray): FloatArray {
        val w = 8
        val out = FloatArray(flux.size)
        var maxV = 1e-6f
        for (i in flux.indices) {
            var s = 0f
            var c = 0
            for (j in max(0, i - w)..minOf(flux.size - 1, i + w)) { s += flux[j]; c++ }
            val v = flux[i] - s / c
            out[i] = if (v > 0) v else 0f
            if (out[i] > maxV) maxV = out[i]
        }
        for (i in out.indices) out[i] /= maxV
        return out
    }

    private fun countOnsets(env: FloatArray): Int {
        var count = 0
        var lastPeak = -100
        for (i in 1 until env.size - 1) {
            if (env[i] > 0.3f && env[i] >= env[i - 1] && env[i] > env[i + 1] && i - lastPeak > 4) {
                count++
                lastPeak = i
            }
        }
        return count
    }

    /**
     * Autokorelace obálky nástupů v rozsahu 60–200 BPM.
     * Váhování log-Gaussem kolem 120 BPM potlačuje oktávové chyby (poloviční/dvojnásobné tempo).
     */
    private fun estimateTempo(env: FloatArray, frameRate: Float): Pair<Float, Float> {
        val minLag = (60f * frameRate / 200f).toInt().coerceAtLeast(1)
        val maxLag = (60f * frameRate / 60f).toInt().coerceAtMost(env.size - 1)
        if (maxLag <= minLag + 2) return 0f to 0f
        var zero = 0.0
        for (v in env) zero += v * v
        if (zero <= 1e-9) return 0f to 0f

        val ac = DoubleArray(maxLag + 2)
        for (lag in minLag - 1..maxLag + 1) {
            if (lag <= 0 || lag >= env.size) continue
            var s = 0.0
            for (i in 0 until env.size - lag) s += env[i] * env[i + lag]
            ac[lag] = s / (env.size - lag)
        }
        var bestLag = -1
        var bestScore = -1.0
        for (lag in minLag..maxLag) {
            val bpm = 60.0 * frameRate / lag
            val oct = log2(bpm / 120.0)
            val weight = exp(-0.5 * (oct / 0.9) * (oct / 0.9))
            val score = ac[lag] * weight
            if (score > bestScore) { bestScore = score; bestLag = lag }
        }
        if (bestLag <= 0) return 0f to 0f
        // Parabolická interpolace pro jemnější odhad
        val y0 = ac[bestLag - 1]
        val y1 = ac[bestLag]
        val y2 = ac[bestLag + 1]
        val denom = y0 - 2 * y1 + y2
        val shift = if (abs(denom) > 1e-12) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
        val lag = bestLag + shift
        val bpm = (60.0 * frameRate / lag).toFloat()
        val clarity = (y1 / (zero / env.size)).toFloat().coerceIn(0f, 1f)
        return bpm to clarity
    }
}
