package cz.musicsquare.share

import cz.musicsquare.data.db.TrackEntity
import org.json.JSONObject

/** Rozbor zvuku skladby jako JSON, aby ho příjemce nemusel počítat znovu. */
object TrackJson {

    fun toJson(t: TrackEntity): JSONObject = JSONObject().apply {
        put("title", t.title)
        put("artist", t.artist)
        put("album", t.album)
        put("mimeType", t.mimeType)
        put("sizeBytes", t.sizeBytes)
        put("analyzed", t.analyzed && !t.analysisFailed)
        if (t.analyzed && !t.analysisFailed) {
            put("bpm", t.bpm.toDouble())
            put("rmsDb", t.rmsDb.toDouble())
            put("dynamics", t.dynamics.toDouble())
            put("spectralCentroidHz", t.spectralCentroidHz.toDouble())
            put("zeroCrossingRate", t.zeroCrossingRate.toDouble())
            put("bassRatio", t.bassRatio.toDouble())
            put("onsetRate", t.onsetRate.toDouble())
            put("arousalRaw", t.arousalRaw.toDouble())
            put("brightnessRaw", t.brightnessRaw.toDouble())
            put("moodX", t.moodX.toDouble())
            put("moodY", t.moodY.toDouble())
            put("featuresVersion", t.featuresVersion)
            put("hardnessRaw", t.hardnessRaw.toDouble())
            put("complexityRaw", t.complexityRaw.toDouble())
            put("characterX", t.characterX.toDouble())
            put("complexityX", t.complexityX.toDouble())
            t.genre?.let { put("genre", it) }
            put("genreSource", t.genreSource)
        }
    }

    /** Doplní rozbor ze [j] ke skladbě, kterou právě zapsal MediaStore příjemce. */
    fun applyAnalysis(t: TrackEntity, j: JSONObject): TrackEntity {
        if (!j.optBoolean("analyzed")) return t
        fun f(key: String) = j.optDouble(key, 0.0).toFloat()
        return t.copy(
            analyzed = true,
            analysisFailed = false,
            bpm = f("bpm"),
            rmsDb = f("rmsDb"),
            dynamics = f("dynamics"),
            spectralCentroidHz = f("spectralCentroidHz"),
            zeroCrossingRate = f("zeroCrossingRate"),
            bassRatio = f("bassRatio"),
            onsetRate = f("onsetRate"),
            arousalRaw = f("arousalRaw"),
            brightnessRaw = f("brightnessRaw"),
            moodX = f("moodX"),
            moodY = f("moodY"),
            featuresVersion = j.optInt("featuresVersion", 0),
            hardnessRaw = f("hardnessRaw"),
            complexityRaw = f("complexityRaw"),
            characterX = f("characterX"),
            complexityX = f("complexityX"),
            genre = if (j.has("genre")) j.optString("genre") else null,
            genreSource = j.optInt("genreSource", 0),
        )
    }
}
