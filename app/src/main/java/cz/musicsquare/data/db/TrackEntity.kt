package cz.musicsquare.data.db

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Jedna skladba z MediaStore + výsledky DSP analýzy.
 * Souřadnice [moodX] a [moodY] jsou v rozsahu -1.0 .. 1.0:
 *  - X: -1 = tmavý / basový zvuk, +1 = jasný / světlý zvuk
 *  - Y: -1 = klidné / pomalé, +1 = energické / rychlé
 */
@Entity(tableName = "tracks", indices = [Index("analyzed")])
data class TrackEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val mimeType: String,
    val dateModified: Long,
    val sizeBytes: Long,
    val relativePath: String,

    // --- Analýza ---
    val analyzed: Boolean = false,
    val analysisFailed: Boolean = false,
    val bpm: Float = 0f,
    val rmsDb: Float = 0f,
    val dynamics: Float = 0f,
    val spectralCentroidHz: Float = 0f,
    val zeroCrossingRate: Float = 0f,
    val bassRatio: Float = 0f,
    val onsetRate: Float = 0f,
    val arousalRaw: Float = 0f,
    val brightnessRaw: Float = 0f,
    val moodX: Float = 0f,
    val moodY: Float = 0f,

    // --- Verze 2 analýzy: další čtverce (Charakter, Složitost) ---
    /** Verze analýzy; skladby se starší verzí čekají na doplnění (tlačítko Analyzovat). */
    @ColumnInfo(defaultValue = "1") val featuresVersion: Int = 0,
    @ColumnInfo(defaultValue = "0") val hardnessRaw: Float = 0f,
    @ColumnInfo(defaultValue = "0") val complexityRaw: Float = 0f,
    /** X v čtverci Charakter: -1 = jemná, +1 = tvrdá. */
    @ColumnInfo(defaultValue = "0") val characterX: Float = 0f,
    /** X v čtverci Složitost: -1 = jednoduchá, +1 = složitá. */
    @ColumnInfo(defaultValue = "0") val complexityX: Float = 0f,
)

/** Aktuální verze analýzy zvuku. */
const val FEATURES_VERSION = 2

/** Skladba má výsledky aktuální verze analýzy (pro čtverce Charakter a Složitost). */
val TrackEntity.hasCurrentFeatures: Boolean
    get() = analyzed && featuresVersion >= FEATURES_VERSION

/** URI skladby v MediaStore (pro přehrávání a dekódování). */
val TrackEntity.contentUri: Uri
    get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

/** URI obalu alba z MediaStore (miniatura se ukládá do mezipaměti systému i Coil). */
val TrackEntity.artworkUri: Uri
    get() = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId)

private val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")
