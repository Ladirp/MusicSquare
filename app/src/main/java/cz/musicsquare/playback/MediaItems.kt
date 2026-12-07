package cz.musicsquare.playback

import cz.musicsquare.R
import cz.musicsquare.str

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.db.artworkUri
import cz.musicsquare.data.db.contentUri

const val EXTRA_BPM = "cz.musicsquare.BPM"

/** Převod skladby z databáze na MediaItem pro ExoPlayer / MediaSession. */
fun TrackEntity.toMediaItem(mediaId: String = id.toString()): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(contentUri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artworkUri)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { putFloat(EXTRA_BPM, bpm) })
                .build()
        )
        .build()

fun browsableFolder(id: String, title: String, subtitle: String? = null): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

const val RADIO_PREFIX = "radio:"
private const val EXTRA_HLS = "cz.musicsquare.HLS"

fun isRadioId(mediaId: String?): Boolean = mediaId?.startsWith(RADIO_PREFIX) == true

/**
 * Stanice internetového rádia jako MediaItem. Název skladby (title) záměrně zůstává prázdný:
 * vyplní ho ExoPlayer z metadat proudu (ICY StreamTitle), název stanice je v poli interpreta.
 * Adresa proudu se nese i v requestMetadata, protože MediaController URI do služby nepředává.
 */
fun cz.musicsquare.radio.RadioStation.toMediaItem(): MediaItem {
    val uri = android.net.Uri.parse(url)
    val extras = Bundle().apply { putBoolean(EXTRA_HLS, hls) }
    return MediaItem.Builder()
        .setMediaId(RADIO_PREFIX + uuid)
        .setUri(uri)
        .apply { if (hls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) }
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(uri).setExtras(extras).build()
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setArtist(name)
                .setAlbumTitle(str(R.string.internet_radio))
                .setArtworkUri(favicon.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .build()
        )
        .build()
}

/** Ve službě: doplní stanici adresu proudu z requestMetadata (null, pokud nejde o rádio). */
fun MediaItem.resolveRadio(): MediaItem? {
    if (!isRadioId(mediaId)) return null
    val uri = requestMetadata.mediaUri ?: localConfiguration?.uri ?: return null
    val hls = requestMetadata.extras?.getBoolean(EXTRA_HLS) == true
    return buildUpon()
        .setUri(uri)
        .apply { if (hls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) }
        .build()
}

const val NAS_PREFIX = "nas:"

fun isNasId(mediaId: String?): Boolean = mediaId?.startsWith(NAS_PREFIX) == true

/**
 * Skladba ze sdílené složky na NAS. ID nese celou adresu (nas:smb://host/share/cesta),
 * takže ji služba umí přehrát i bez dalších údajů (Android Auto, obnovení fronty).
 * Název je zatím jméno souboru; ExoPlayer doplní interpreta a další údaje ze štítků souboru.
 */
fun nasMediaItem(uri: android.net.Uri, title: String? = null, album: String? = null): MediaItem {
    val name = title ?: uri.lastPathSegment.orEmpty().substringBeforeLast('.')
    val folder = album ?: uri.pathSegments.dropLast(1).lastOrNull().orEmpty()
    return MediaItem.Builder()
        .setMediaId(NAS_PREFIX + uri)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setDisplayTitle(name)
                .setAlbumTitle(folder)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()
}

/** Ve službě: doplní skladbě z NAS adresu souboru (null, pokud nejde o NAS). */
fun MediaItem.resolveNas(): MediaItem? {
    if (!isNasId(mediaId)) return null
    val uri = requestMetadata.mediaUri ?: localConfiguration?.uri
        ?: android.net.Uri.parse(mediaId.removePrefix(NAS_PREFIX))
    return if (localConfiguration?.uri == uri) this
    else buildUpon().setUri(uri).build().let {
        // Položka z ovladače nemá metadata – doplníme alespoň název souboru
        if (it.mediaMetadata.displayTitle == null && it.mediaMetadata.title == null) nasMediaItem(uri) else it
    }
}
