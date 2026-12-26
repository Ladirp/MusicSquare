package cz.musicsquare.scan

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Context
import android.provider.MediaStore
import cz.musicsquare.data.db.TrackEntity

/** Načte seznam hudebních souborů ze systémového indexu MediaStore. */
class MediaStoreScanner(private val context: Context) {

    /** Jedna skladba podle id (např. právě přijatá od jiného telefonu). */
    fun queryById(id: Long): TrackEntity? = queryAudio(
        "${MediaStore.Audio.Media._ID} = ?", arrayOf(id.toString()),
    ).firstOrNull()

    fun queryAudio(): List<TrackEntity> =
        // Pouze hudba delší než 20 s (vyřadí vyzvánění, notifikace a hlasové poznámky).
        queryAudio(
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?",
            arrayOf(MIN_DURATION_MS.toString()),
        )

    /** Čísla skladeb seřazená od naposledy přidané do telefonu. */
    fun recentlyAddedIds(): List<Long> = buildList {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC, ${MediaStore.Audio.Media._ID} DESC",
        )?.use { c -> while (c.moveToNext()) add(c.getLong(0)) }
    }

    private fun queryAudio(selection: String, args: Array<String>): List<TrackEntity> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val result = ArrayList<TrackEntity>()

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection, selection, args,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val modCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)

            while (c.moveToNext()) {
                val rawArtist = c.getString(artistCol)
                val rawTitle = c.getString(titleCol)
                result += TrackEntity(
                    id = c.getLong(idCol),
                    title = rawTitle?.takeIf { it.isNotBlank() }
                        ?: c.getString(nameCol)?.substringBeforeLast('.') ?: str(R.string.unknown_title),
                    artist = rawArtist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: str(R.string.unknown_artist),
                    album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: str(R.string.unknown_album),
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durCol),
                    mimeType = c.getString(mimeCol) ?: "",
                    dateModified = c.getLong(modCol),
                    sizeBytes = c.getLong(sizeCol),
                    relativePath = c.getString(pathCol) ?: "",
                )
            }
        }
        return result
    }

    companion object {
        const val MIN_DURATION_MS = 20_000L
    }
}
