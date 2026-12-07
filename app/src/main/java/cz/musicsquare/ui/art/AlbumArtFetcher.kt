package cz.musicsquare.ui.art

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Načítání obalů alb pro adresy content://media/external/audio/albumart/<id>.
 *
 * Starší adresa „albumart“ na novějších Androidech (a některých čtečkách, např. Onyx Boox)
 * často nic nevrátí, i když obal existuje. Proto se zkouší postupně:
 * 1. systémová miniatura alba (ContentResolver.loadThumbnail),
 * 2. miniatura první skladby alba,
 * 3. obrázek vložený přímo v souboru (MediaMetadataRetriever),
 * 4. obrázek ve složce alba (cover.jpg, folder.jpg…), pokud k němu má aplikace přístup,
 * 5. obal dohledaný na internetu (lze vypnout v Knihovně), uložený pak v telefonu.
 */
class AlbumArtFetcher(
    private val albumId: Long,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val ctx = options.context
        val px = requestedPx()
        val key = "$albumId:$px"
        val bitmap = cache[key]?.takeUnless { it.isRecycled }
            ?: load(ctx, px)?.also { cache.put(key, it) }
            ?: throw IOException("No album art for $albumId")
        DrawableResult(
            drawable = BitmapDrawable(ctx.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    private fun requestedPx(): Int {
        val w = (options.size.width as? Dimension.Pixels)?.px ?: 0
        val h = (options.size.height as? Dimension.Pixels)?.px ?: 0
        return maxOf(w, h).takeIf { it > 0 }?.coerceAtMost(1024) ?: 512
    }

    private suspend fun load(ctx: Context, px: Int): Bitmap? {
        val cr = ctx.contentResolver
        val size = Size(px, px)
        // 1) miniatura alba
        runCatching {
            cr.loadThumbnail(ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId), size, null)
        }.getOrNull()?.let { return it }

        val track = firstTrack(ctx) ?: return null
        val trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track.first)
        // 2) miniatura skladby
        runCatching { cr.loadThumbnail(trackUri, size, null) }.getOrNull()?.let { return it }
        // 3) obrázek vložený v souboru
        runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(ctx, trackUri)
                mmr.embeddedPicture?.let { decodeSampled(it, px) }
            } finally {
                mmr.release()
            }
        }.getOrNull()?.let { return it }
        // 4) obrázek ve složce alba (cover.jpg…), pokud má aplikace přístup k obrázkům
        track.second?.let { folderImage(ctx, it, px) }?.let { return it }
        // 5) dohledání na internetu (MusicBrainz + Cover Art Archive), výsledek se uloží do telefonu
        val (album, artist) = albumInfo(ctx) ?: return null
        return OnlineCovers.get(ctx, albumId, artist, album, px)
    }

    /** Název alba a interpret z MediaStore. */
    private fun albumInfo(ctx: Context): Pair<String, String>? = runCatching {
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.ARTIST),
            "${MediaStore.Audio.Media.ALBUM_ID} = ?",
            arrayOf(albumId.toString()),
            null,
        )?.use { c ->
            if (!c.moveToFirst()) null
            else (c.getString(0).orEmpty()) to (c.getString(1)?.takeIf { it.isNotBlank() } ?: c.getString(2).orEmpty())
        }
    }.getOrNull()

    /** ID a relativní cesta (složka) první skladby alba. */
    private fun firstTrack(ctx: Context): Pair<Long, String?>? = runCatching {
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.RELATIVE_PATH),
            "${MediaStore.Audio.Media.ALBUM_ID} = ?",
            arrayOf(albumId.toString()),
            null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1) else null }
    }.getOrNull()

    private fun folderImage(ctx: Context, relativePath: String, px: Int): Bitmap? = runCatching {
        val names = listOf("cover", "folder", "front", "albumart", "album")
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME),
            "${MediaStore.Images.Media.RELATIVE_PATH} = ?",
            arrayOf(relativePath),
            null,
        )?.use { c ->
            var best: Long? = null
            while (c.moveToNext()) {
                val base = c.getString(1).orEmpty().substringBeforeLast('.').lowercase()
                if (base in names || base.startsWith("albumart")) { best = c.getLong(0); break }
            }
            best
        }?.let { id ->
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            ctx.contentResolver.loadThumbnail(uri, Size(px, px), null)
        }
    }.getOrNull()

    private fun decodeSampled(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != "content" || data.authority != "media") return null
            val seg = data.pathSegments
            // external/audio/albumart/<id>
            if (seg.size != 4 || seg[1] != "audio" || seg[2] != "albumart") return null
            val id = seg[3].toLongOrNull() ?: return null
            return AlbumArtFetcher(id, options)
        }
    }

    private companion object {
        /** Malá mezipaměť, aby se při posouvání seznamu nehledalo znovu. */
        val cache = object : android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }
    }
}
