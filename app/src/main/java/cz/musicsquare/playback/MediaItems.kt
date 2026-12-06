package cz.musicsquare.playback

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
