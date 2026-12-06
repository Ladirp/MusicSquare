package cz.musicsquare.scan

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Radix-2 FFT (in-place) pro reálný signál. Velikost musí být mocnina dvou. */
class Fft(val size: Int) {
    private val cosTable = FloatArray(size / 2)
    private val sinTable = FloatArray(size / 2)
    private val rev = IntArray(size)
    val window = FloatArray(size)

    init {
        require(size > 0 && size and (size - 1) == 0) { "Velikost FFT musí být mocnina 2" }
        for (i in 0 until size / 2) {
            cosTable[i] = cos(2.0 * PI * i / size).toFloat()
            sinTable[i] = sin(2.0 * PI * i / size).toFloat()
        }
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) rev[i] = Integer.reverse(i) ushr (32 - bits)
        for (i in 0 until size) window[i] = (0.5 - 0.5 * cos(2.0 * PI * i / (size - 1))).toFloat() // Hann
    }

    /** Spočítá amplitudové spektrum (size/2 + 1 hodnot) z okna signálu. */
    fun magnitudes(input: FloatArray, offset: Int, re: FloatArray, im: FloatArray, out: FloatArray) {
        for (i in 0 until size) {
            val r = rev[i]
            re[r] = input[offset + i] * window[i]
            im[r] = 0f
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var i = 0
            while (i < size) {
                var k = 0
                for (j in i until i + half) {
                    val wr = cosTable[k]
                    val wi = -sinTable[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr
                    im[j + half] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                i += len
            }
            len = len shl 1
        }
        for (i in 0..size / 2) out[i] = kotlin.math.sqrt(re[i] * re[i] + im[i] * im[i])
    }
}
