package cz.musicsquare.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.util.Log
import cz.musicsquare.data.settings.AudioEffectsState
import cz.musicsquare.data.settings.AudioSettingsStore
import cz.musicsquare.data.settings.EQ_BAND_FREQUENCIES
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Jaký zvukový engine je aktivní – zobrazuje se v UI ekvalizéru. */
enum class EqEngine { NONE, DYNAMICS_PROCESSING, SYSTEM_EQUALIZER }

data class EffectsStatus(
    val engine: EqEngine = EqEngine.NONE,
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
)

/**
 * Připojí systémové zvukové efekty k audio session ExoPlayeru:
 *  - 10pásmový EQ přes [DynamicsProcessing] (Android 9+), s limiterem proti přebuzení,
 *  - záložně klasický [Equalizer] (interpolace 10 pásem na pásma zařízení),
 *  - [BassBoost] a [Virtualizer].
 * Nastavení se čte z DataStore a aplikuje okamžitě při každé změně.
 */
class AudioEffectsManager(
    private val settings: AudioSettingsStore,
    private val scope: CoroutineScope,
) {
    /** Vlastní rozšíření sterea v řetězci přehrávače (náhrada nespolehlivého systémového Virtualizeru). */
    val stereoWidener = StereoWidener()

    private var dynamics: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var collectJob: Job? = null

    private val _status = MutableStateFlow(EffectsStatus())
    val status: StateFlow<EffectsStatus> = _status.asStateFlow()

    @Synchronized
    fun attach(audioSessionId: Int) {
        release()
        dynamics = runCatching { createDynamics(audioSessionId) }
            .onFailure { Log.w(TAG, "DynamicsProcessing nedostupný", it) }.getOrNull()
        if (dynamics == null) {
            equalizer = runCatching { Equalizer(0, audioSessionId) }
                .onFailure { Log.w(TAG, "Equalizer nedostupný", it) }.getOrNull()
        }
        // Systémové BassBoost/Virtualizer na mnoha telefonech nic nedělají. Basy proto zesilujeme
        // vlastním EQ a prostor vlastním procesorem; systémový BassBoost jen když EQ není k dispozici.
        if (dynamics == null && equalizer == null) {
            bassBoost = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        }

        _status.value = EffectsStatus(
            engine = when {
                dynamics != null -> EqEngine.DYNAMICS_PROCESSING
                equalizer != null -> EqEngine.SYSTEM_EQUALIZER
                else -> EqEngine.NONE
            },
            bassBoostSupported = dynamics != null || equalizer != null || bassBoost?.strengthSupported == true,
            virtualizerSupported = true,
        )

        collectJob = scope.launch {
            settings.state.collect { apply(it) }
        }
    }

    @Synchronized
    fun release() {
        collectJob?.cancel()
        collectJob = null
        runCatching { dynamics?.release() }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        dynamics = null; equalizer = null; bassBoost = null; virtualizer = null
    }

    private fun createDynamics(sessionId: Int): DynamicsProcessing {
        val bands = EQ_BAND_FREQUENCIES.size
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,      // kanály
            true, bands,   // pre-EQ = náš grafický ekvalizér
            false, 0,      // multiband komprese
            false, 0,      // post-EQ
            true,          // limiter
        ).setPreferredFrameDuration(10f).build()
        val dp = DynamicsProcessing(0, sessionId, config)
        for (i in 0 until bands) {
            dp.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, bandCutoff(i), 0f))
        }
        dp.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f)
        )
        dp.enabled = true
        return dp
    }

    /** Horní hrana pásma = geometrický střed mezi sousedními středy pásem. */
    private fun bandCutoff(i: Int): Float =
        if (i == EQ_BAND_FREQUENCIES.lastIndex) 20_000f
        else sqrt(EQ_BAND_FREQUENCIES[i] * EQ_BAND_FREQUENCIES[i + 1])

    @Synchronized
    private fun apply(state: AudioEffectsState) {
        stereoWidener.strength = if (state.enabled) state.virtualizer else 0
        // Zvýraznění basů = zesílení nejnižších pásem EQ (až +10 dB na 31 Hz, plynule dolů ke 250 Hz)
        // Výšky = zesílení nejvyšších pásem EQ (2k až 16 kHz)
        val s = state.copy(
            gains = withTreble(
                withBass(state.gains, if (state.enabled) state.bassBoost else 0),
                if (state.enabled) state.treble else 0,
            ),
        )
        dynamics?.let { dp ->
            runCatching {
                s.gains.forEachIndexed { i, g ->
                    dp.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, bandCutoff(i), if (s.enabled) g else 0f))
                }
                // Rezerva proti ořezu: při zesílení pásem mírně snížíme vstupní zisk
                val headroom = if (s.enabled) -max(0f, s.gains.maxOrNull() ?: 0f) * 0.5f else 0f
                dp.setInputGainAllChannelsTo(headroom)
                dp.enabled = true
            }.onFailure { Log.w(TAG, "Chyba DynamicsProcessing", it) }
        }

        equalizer?.let { eq ->
            runCatching {
                val range = eq.bandLevelRange // milibely
                for (b in 0 until eq.numberOfBands) {
                    val centerHz = eq.getCenterFreq(b.toShort()) / 1000f
                    val db = interpolateGain(s.gains, centerHz)
                    val mb = (db * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(b.toShort(), mb.toShort())
                }
                eq.enabled = s.enabled
            }.onFailure { Log.w(TAG, "Chyba Equalizer", it) }
        }

        bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported) bb.setStrength(s.bassBoost.toShort())
                bb.enabled = s.enabled && s.bassBoost > 0
            }
        }
    }

    companion object {
        private const val TAG = "AudioEffects"

        /** Přídavek basů v dB pro pásma 31, 62, 125 a 250 Hz při plné síle. */
        private val BASS_CURVE = floatArrayOf(10f, 8f, 5f, 2f)

        fun withBass(gains: List<Float>, strength: Int): List<Float> {
            if (strength <= 0) return gains
            val f = strength.coerceIn(0, 1000) / 1000f
            return gains.mapIndexed { i, g -> g + (BASS_CURVE.getOrNull(i) ?: 0f) * f }
        }

        /** Přídavek výšek v dB pro pásma 2k, 4k, 8k a 16 kHz při plné síle. */
        private val TREBLE_CURVE = floatArrayOf(2f, 4f, 7f, 9f)

        fun withTreble(gains: List<Float>, strength: Int): List<Float> {
            if (strength <= 0) return gains
            val f = strength.coerceIn(0, 1000) / 1000f
            val offset = gains.size - TREBLE_CURVE.size
            return gains.mapIndexed { i, g -> g + (TREBLE_CURVE.getOrNull(i - offset) ?: 0f) * f }
        }

        /** Lineární interpolace zisku v logaritmické frekvenční ose. */
        fun interpolateGain(gains: List<Float>, hz: Float): Float {
            val f = EQ_BAND_FREQUENCIES
            if (hz <= f.first()) return gains.first()
            if (hz >= f.last()) return gains.last()
            for (i in 0 until f.lastIndex) {
                if (hz >= f[i] && hz <= f[i + 1]) {
                    val t = (ln(hz) - ln(f[i])) / (ln(f[i + 1]) - ln(f[i]))
                    return gains[i] + (gains[i + 1] - gains[i]) * t
                }
            }
            return 0f
        }
    }
}
