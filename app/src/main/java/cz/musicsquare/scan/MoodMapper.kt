package cz.musicsquare.scan

import cz.musicsquare.data.db.SQUARE_FEATURES_VERSION
import cz.musicsquare.data.db.SquareCoords
import cz.musicsquare.data.db.TrackEntity

/**
 * Převod akustických rysů na souřadnice nálady v Hudebním čtverci.
 *
 *  Y (energie, nahoru = +1):  tempo, hlasitost, hustota nástupů
 *  X (jas/barva, doprava = +1): spektrální centroid, ZCR, méně basů, menší dynamika
 *
 *  Rohy:  ↖ Vzrušující (rychlé, energické)       ↗ Radostná (jasné, svižné)
 *         ↙ Vášnivá (basy, střední tempo, dynamika) ↘ Klidná (jemné, akustické, pomalé)
 */
object MoodMapper {

    private fun norm(v: Float, lo: Float, hi: Float) = ((v - lo) / (hi - lo)).coerceIn(0f, 1f)

    /** Absolutní skóre energie 0..1. */
    fun arousal(f: AudioFeatures): Float {
        val tempo = if (f.bpm > 0) norm(f.bpm, 70f, 170f) else 0.4f
        return (0.35f * tempo +
            0.35f * norm(f.rmsDb, -30f, -8f) +
            0.20f * norm(f.onsetRate, 0.5f, 6f) +
            0.10f * f.pulseClarity).coerceIn(0f, 1f)
    }

    /** Absolutní skóre jasu 0..1 (0 = tmavé, basové, dynamické; 1 = jasné, jemné). */
    fun brightness(f: AudioFeatures): Float {
        val score = 0.45f * norm(f.spectralCentroidHz, 600f, 3200f) +
            0.25f * norm(f.zeroCrossingRate, 0.02f, 0.16f) +
            0.30f * (1f - norm(f.bassRatio, 0.05f, 0.55f)) -
            0.15f * norm(f.dynamics, 3f, 12f)
        return (score + 0.075f).coerceIn(0f, 1f)
    }

    /** Tvrdá (1) / jemná (0): hlasitost, ostré výšky, šumovost, zhuštěná dynamika. */
    fun hardness(f: AudioFeatures): Float =
        (0.30f * norm(f.rmsDb, -30f, -8f) +
            0.20f * norm(f.highFreqRatio, 0.01f, 0.20f) +
            0.20f * norm(f.spectralFlatness, 0.05f, 0.40f) +
            0.20f * (1f - norm(f.dynamics, 3f, 12f)) +
            0.10f * norm(f.zeroCrossingRate, 0.02f, 0.16f)).coerceIn(0f, 1f)

    /** Složitá (1) / jednoduchá (0): pestrost harmonie, proměnlivost zvuku, nepravidelný rytmus. */
    fun complexity(f: AudioFeatures): Float =
        (0.35f * norm(f.chromaEntropy, 0.75f, 0.98f) +
            0.25f * norm(f.fluxVariability, 0.5f, 1.6f) +
            0.20f * (1f - f.pulseClarity) +
            0.20f * norm(f.onsetRate, 0.5f, 6f)).coerceIn(0f, 1f)

    /**
     * Přepočítá souřadnice pro celou knihovnu. Kombinuje absolutní skóre s pořadím (percentilem)
     * v rámci knihovny, takže body pokryjí celý čtverec i u žánrově jednotné sbírky.
     */
    fun computeLibraryCoordinates(tracks: List<TrackEntity>): Map<Long, SquareCoords> {
        val ok = tracks.filter { it.analyzed && !it.analysisFailed }
        val v2 = ok.filter { it.featuresVersion >= SQUARE_FEATURES_VERSION }
        val result = HashMap<Long, SquareCoords>(tracks.size)
        fun moodRaw(t: TrackEntity) = t.brightnessRaw
        val aRank = rankOrEmpty(ok) { it.arousalRaw }
        val mRank = rankOrEmpty(ok) { moodRaw(it) }
        val hRank = rankOrEmpty(v2) { it.hardnessRaw }
        val cRank = rankOrEmpty(v2) { it.complexityRaw }
        fun blend(rank: Map<Long, Float>, id: Long, raw: Float) =
            (rank[id]?.let { 0.65f * it + 0.35f * raw } ?: raw) * 2f - 1f
        for (t in ok) {
            val current = t.featuresVersion >= SQUARE_FEATURES_VERSION
            result[t.id] = SquareCoords(
                moodX = blend(mRank, t.id, moodRaw(t)).coerceIn(-1f, 1f),
                y = blend(aRank, t.id, t.arousalRaw).coerceIn(-1f, 1f),
                characterX = if (current) blend(hRank, t.id, t.hardnessRaw).coerceIn(-1f, 1f) else 0f,
                complexityX = if (current) blend(cRank, t.id, t.complexityRaw).coerceIn(-1f, 1f) else 0f,
            )
        }
        // Neanalyzovatelné skladby (nepodporovaný kodek) – mírně rozptýlené kolem středu
        tracks.filter { it.analysisFailed }.forEach { t ->
            val h = (t.id * 2654435761L).toInt()
            val jx = ((h and 0xFF) / 255f - 0.5f) * 0.3f
            val jy = (((h shr 8) and 0xFF) / 255f - 0.5f) * 0.3f
            result[t.id] = SquareCoords(jx, jy, jx, jx)
        }
        return result
    }

    /** Percentily v rámci knihovny (při málo skladbách prázdné – použije se absolutní skóre). */
    private fun rankOrEmpty(list: List<TrackEntity>, value: (TrackEntity) -> Float): Map<Long, Float> =
        if (list.size >= 8) percentiles(list.map { it.id to value(it) }) else emptyMap()

    private fun percentiles(values: List<Pair<Long, Float>>): Map<Long, Float> {
        val sorted = values.sortedBy { it.second }
        val n = (sorted.size - 1).coerceAtLeast(1)
        return sorted.mapIndexed { i, p -> p.first to i.toFloat() / n }.toMap()
    }
}
