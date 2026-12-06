package cz.musicsquare.scan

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

    /**
     * Přepočítá souřadnice pro celou knihovnu. Kombinuje absolutní skóre s pořadím (percentilem)
     * v rámci knihovny, takže body pokryjí celý čtverec i u žánrově jednotné sbírky.
     */
    fun computeLibraryCoordinates(tracks: List<TrackEntity>): Map<Long, Pair<Float, Float>> {
        val ok = tracks.filter { it.analyzed && !it.analysisFailed }
        val result = HashMap<Long, Pair<Float, Float>>(tracks.size)
        val useRank = ok.size >= 8
        val aRank = if (useRank) percentiles(ok.map { it.id to it.arousalRaw }) else emptyMap()
        val bRank = if (useRank) percentiles(ok.map { it.id to it.brightnessRaw }) else emptyMap()
        for (t in ok) {
            val a = if (useRank) 0.65f * aRank.getValue(t.id) + 0.35f * t.arousalRaw else t.arousalRaw
            val b = if (useRank) 0.65f * bRank.getValue(t.id) + 0.35f * t.brightnessRaw else t.brightnessRaw
            result[t.id] = (b * 2f - 1f).coerceIn(-1f, 1f) to (a * 2f - 1f).coerceIn(-1f, 1f)
        }
        // Neanalyzovatelné skladby (nepodporovaný kodek) – mírně rozptýlené kolem středu
        tracks.filter { it.analysisFailed }.forEach { t ->
            val h = (t.id * 2654435761L).toInt()
            val jx = ((h and 0xFF) / 255f - 0.5f) * 0.3f
            val jy = (((h shr 8) and 0xFF) / 255f - 0.5f) * 0.3f
            result[t.id] = jx to jy
        }
        return result
    }

    private fun percentiles(values: List<Pair<Long, Float>>): Map<Long, Float> {
        val sorted = values.sortedBy { it.second }
        val n = (sorted.size - 1).coerceAtLeast(1)
        return sorted.mapIndexed { i, p -> p.first to i.toFloat() / n }.toMap()
    }
}
