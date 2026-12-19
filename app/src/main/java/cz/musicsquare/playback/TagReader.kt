package cz.musicsquare.playback

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.nio.charset.Charset

/** Hodnoty ReplayGain z tagů souboru (v dB). */
data class ReplayGainTags(val trackGainDb: Float?, val albumGainDb: Float?)

/** Údaje z tagů skladby, které přehrávač využívá (text písně, ReplayGain). */
data class TagInfo(val lyrics: String?, val replayGain: ReplayGainTags)

/**
 * Čte z metadat, která ExoPlayer vytáhne ze souboru (ID3 v MP3, Vorbis komentáře ve FLAC/OGG/Opus,
 * iTunes atomy v M4A), text písně a hodnoty ReplayGain.
 */
@OptIn(UnstableApi::class)
object TagReader {

    fun read(tracks: Tracks): TagInfo {
        var lyrics: String? = null
        var trackGain: Float? = null
        var albumGain: Float? = null
        for (group in tracks.groups) {
            for (i in 0 until group.length) {
                val md: Metadata = group.getTrackFormat(i).metadata ?: continue
                for (e in 0 until md.length()) {
                    when (val entry = md.get(e)) {
                        is TextInformationFrame -> {
                            val value = entry.values.firstOrNull()
                            when {
                                entry.id == "USLT" -> lyrics = lyrics ?: value
                                entry.id == "TXXX" -> when (entry.description?.uppercase()) {
                                    "REPLAYGAIN_TRACK_GAIN" -> trackGain = trackGain ?: parseDb(value)
                                    "REPLAYGAIN_ALBUM_GAIN" -> albumGain = albumGain ?: parseDb(value)
                                    "LYRICS", "UNSYNCEDLYRICS" -> lyrics = lyrics ?: value
                                }
                            }
                        }
                        is VorbisComment -> when (entry.key.uppercase()) {
                            "REPLAYGAIN_TRACK_GAIN" -> trackGain = trackGain ?: parseDb(entry.value)
                            "REPLAYGAIN_ALBUM_GAIN" -> albumGain = albumGain ?: parseDb(entry.value)
                            "LYRICS", "UNSYNCEDLYRICS" -> lyrics = lyrics ?: entry.value
                        }
                        is InternalFrame -> when (entry.description.uppercase()) {
                            "REPLAYGAIN_TRACK_GAIN" -> trackGain = trackGain ?: parseDb(entry.text)
                            "REPLAYGAIN_ALBUM_GAIN" -> albumGain = albumGain ?: parseDb(entry.text)
                        }
                        is BinaryFrame -> if (entry.id == "USLT") lyrics = lyrics ?: parseUslt(entry.data)
                        else -> Unit
                    }
                }
            }
        }
        return TagInfo(lyrics?.takeIf { it.isNotBlank() }, ReplayGainTags(trackGain, albumGain))
    }

    /** "-6.48 dB" → -6.48 */
    private fun parseDb(s: String?): Float? =
        s?.let { Regex("""[-+]?\d+(?:[.,]\d+)?""").find(it)?.value?.replace(',', '.')?.toFloatOrNull() }

    /** Rámec ID3 USLT: kódování (1 B), jazyk (3 B), popis zakončený nulou, text. */
    private fun parseUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val enc = data[0].toInt()
        val charset: Charset = when (enc) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        val wide = enc == 1 || enc == 2
        var i = 4
        // přeskočit popis
        if (wide) {
            while (i + 1 < data.size && !(data[i].toInt() == 0 && data[i + 1].toInt() == 0)) i += 2
            i += 2
        } else {
            while (i < data.size && data[i].toInt() != 0) i++
            i += 1
        }
        if (i >= data.size) return null
        var text = String(data, i, data.size - i, charset).trimEnd('\u0000')
        // UTF-16 s BOM jen v popisu: text pak může být bez BOM
        if (enc == 1 && text.isNotEmpty() && text[0] == '\uFEFF') text = text.substring(1)
        return text
    }
}
