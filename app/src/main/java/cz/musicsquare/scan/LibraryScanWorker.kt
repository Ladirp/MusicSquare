package cz.musicsquare.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.data.db.FEATURES_VERSION
import cz.musicsquare.data.db.contentUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Úloha na pozadí (WorkManager):
 *  1) synchronizace s MediaStore,
 *  2) dekódování 15s ukázky každé neanalyzované skladby a výpočet rysů,
 *  3) přepočet souřadnic nálady pro celou knihovnu.
 *
 * Analýza je inkrementální – když systém úlohu přeruší, příště pokračuje tam, kde skončila.
 */
class LibraryScanWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MusicSquareApp).container
        val repo = container.trackRepository
        val decoder = PcmSampleDecoder(applicationContext)
        val genreClassifier = GenreClassifier(applicationContext)

        setProgress(workDataOf(KEY_PHASE to PHASE_SCANNING, KEY_DONE to 0, KEY_TOTAL to 0))
        try {
            repo.syncWithMediaStore()
        } catch (se: SecurityException) {
            return Result.failure()
        }

        val pending = repo.getUnanalyzed()
        val total = pending.size
        setProgress(workDataOf(KEY_PHASE to PHASE_ANALYZING, KEY_DONE to 0, KEY_TOTAL to total))

        pending.forEachIndexed { index, track ->
            if (isStopped) return Result.retry()
            val updated = withContext(Dispatchers.Default) {
                // Ukázka ve vyšší frekvenci (~22 kHz) pro model žánrů; rysy počítáme z poloviční (~11 kHz) jako dřív
                var wide = decoder.decode(track.contentUri, track.durationMs, targetRate = 22_050)
                // WMA neumí systémový dekodér – analyzujeme převedený WAV (LibVLC)
                if (wide == null && container.wmaTranscoder.isWma(track.contentUri, track.mimeType)) {
                    wide = container.wmaTranscoder.convertBlocking(track.contentUri)
                        ?.let { decoder.decode(it, track.durationMs, targetRate = 22_050) }
                }
                val clip = wide?.let { halveIfHighRate(it) }
                val features = clip?.let { FeatureExtractor.extract(it.samples, it.sampleRate) }

                // Žánr: přednostně z tagu, jinak odhad ze zvuku (jen jasné případy)
                val tagGenre = GenreTags.map(GenreTags.read(applicationContext, track.contentUri))
                val audioGenre = if (tagGenre == null && wide != null) {
                    genreClassifier.classify(wide.samples, wide.sampleRate)?.takeIf { it.fromAudio }
                } else null
                val genre = tagGenre ?: audioGenre
                val genreSource = when {
                    tagGenre != null -> GenreSource.TAG
                    audioGenre != null -> GenreSource.AUDIO
                    else -> GenreSource.NONE
                }

                if (features == null) {
                    track.copy(
                        analyzed = true, analysisFailed = true, featuresVersion = FEATURES_VERSION,
                        genre = genre?.name, genreSource = genreSource,
                    )
                } else {
                    track.copy(
                        analyzed = true,
                        analysisFailed = false,
                        bpm = features.bpm,
                        rmsDb = features.rmsDb,
                        dynamics = features.dynamics,
                        spectralCentroidHz = features.spectralCentroidHz,
                        zeroCrossingRate = features.zeroCrossingRate,
                        bassRatio = features.bassRatio,
                        onsetRate = features.onsetRate,
                        arousalRaw = MoodMapper.arousal(features),
                        brightnessRaw = MoodMapper.brightness(features),
                        hardnessRaw = MoodMapper.hardness(features),
                        complexityRaw = MoodMapper.complexity(features),
                        featuresVersion = FEATURES_VERSION,
                        genre = genre?.name,
                        genreSource = genreSource,
                    )
                }
            }
            repo.save(updated)
            setProgress(workDataOf(KEY_PHASE to PHASE_ANALYZING, KEY_DONE to index + 1, KEY_TOTAL to total))
            // Průběžně překreslujeme čtverec, aby se body objevovaly už během analýzy
            if ((index + 1) % 20 == 0) repo.recomputeMoodCoordinates()
        }

        genreClassifier.close()
        setProgress(workDataOf(KEY_PHASE to PHASE_FINISHING, KEY_DONE to total, KEY_TOTAL to total))
        repo.recomputeMoodCoordinates()
        return Result.success()
    }

    /** Poloviční vzorkovací frekvence (průměr dvojic) – rysy pro čtverce se počítají při ~11 kHz. */
    private fun halveIfHighRate(c: PcmSampleDecoder.PcmClip): PcmSampleDecoder.PcmClip {
        if (c.sampleRate < 20_000) return c
        val n = c.samples.size / 2
        val out = FloatArray(n) { i -> (c.samples[2 * i] + c.samples[2 * i + 1]) * 0.5f }
        return PcmSampleDecoder.PcmClip(out, c.sampleRate / 2)
    }

    companion object {
        const val UNIQUE_NAME = "library_scan"
        const val KEY_PHASE = "phase"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val PHASE_SCANNING = 0
        const val PHASE_ANALYZING = 1
        const val PHASE_FINISHING = 2
    }
}
