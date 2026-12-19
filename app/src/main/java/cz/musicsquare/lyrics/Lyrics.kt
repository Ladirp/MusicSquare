package cz.musicsquare.lyrics

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Jeden řádek textu; [timeMs] je čas z LRC (null = text bez časů). */
data class LyricLine(val timeMs: Long?, val text: String)

/** Text písně. [synced] = řádky mají časy, přehrávač zvýrazňuje aktuální řádek. */
data class Lyrics(val lines: List<LyricLine>, val synced: Boolean, val source: Source) {
    enum class Source { TAG, LRC_FILE }

    /** Index řádku, který se právě zpívá (pro synchronizovaný text). */
    fun currentIndex(positionMs: Long): Int {
        if (!synced) return -1
        var idx = -1
        for (i in lines.indices) {
            val t = lines[i].timeMs ?: continue
            if (t <= positionMs) idx = i else break
        }
        return idx
    }
}

/** Převod textu (LRC nebo prostý text) na řádky. */
object LrcParser {
    private val TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([-+]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val META = Regex("""^\[[a-zA-Z]+:.*]$""")

    fun parse(raw: String): Lyrics? {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (text.isEmpty()) return null
        val offset = OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<LyricLine>()
        for (line in text.lines()) {
            val tags = TAG.findAll(line).toList()
            if (tags.isEmpty()) {
                if (!META.matches(line.trim())) plain += LyricLine(null, line.trim())
                continue
            }
            val content = line.substring(tags.last().range.last + 1).trim()
            for (m in tags) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                timed += LyricLine((min * 60_000 + sec * 1000 + ms - offset).coerceAtLeast(0), content)
            }
        }
        return if (timed.size >= 2) {
            Lyrics(timed.sortedBy { it.timeMs }, synced = true, source = Lyrics.Source.LRC_FILE)
        } else {
            val lines = plain.dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }
            if (lines.isEmpty()) null else Lyrics(lines, synced = false, source = Lyrics.Source.LRC_FILE)
        }
    }
}

/**
 * Hledání textu písně:
 *  1) text uložený v tagu souboru (vyčte ho přehrávač při otevření skladby),
 *  2) soubor .lrc se stejným názvem vedle skladby. Android aplikacím nedovolí číst jiné než
 *     hudební soubory, proto uživatel jednou povolí přístup ke složce s hudbou (výběr složky).
 */
class LyricsRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("lyrics", Context.MODE_PRIVATE)

    /** Text z tagů aktuální skladby (mediaId → text). Plní PlaybackService. */
    private val embedded = HashMap<String, String>()

    private val _folder = MutableStateFlow(prefs.getString(KEY_TREE, null)?.let(Uri::parse))
    /** Povolená složka s hudbou (pro soubory .lrc), null = nepovoleno. */
    val folder: StateFlow<Uri?> = _folder

    /** Změna textu z tagů – UI si text načte znovu. */
    val version = MutableStateFlow(0)

    fun setEmbedded(mediaId: String, text: String?) {
        synchronized(embedded) {
            if (text == null) embedded.remove(mediaId) else embedded[mediaId] = text
        }
        version.value++
    }

    fun setFolder(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        prefs.edit().putString(KEY_TREE, uri.toString()).apply()
        _folder.value = uri
    }

    fun clearFolder() {
        _folder.value?.let { old ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        prefs.edit().remove(KEY_TREE).apply()
        _folder.value = null
    }

    /** Najde text pro skladbu. [trackId] = ID v MediaStore (null u NAS/rádia). */
    suspend fun load(mediaId: String, trackId: Long?): Lyrics? = withContext(Dispatchers.IO) {
        val tag = synchronized(embedded) { embedded[mediaId] }
        tag?.let { LrcParser.parse(it) }?.let { return@withContext it.copy(source = Lyrics.Source.TAG) }
        if (trackId != null) lrcFromFolder(trackId)?.let { return@withContext it }
        null
    }

    private fun lrcFromFolder(trackId: Long): Lyrics? {
        val tree = _folder.value ?: return null
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
        val (name, relPath, volume) = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME),
                null, null, null,
            )?.use { c ->
                if (!c.moveToFirst()) null
                else Triple(c.getString(0) ?: return@use null, c.getString(1) ?: "", c.getString(2) ?: "")
            }
        }.getOrNull() ?: return null

        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        // ID dokumentu u úložiště telefonu: "primary:Music/Album/píseň.lrc", u SD karty "1234-ABCD:…"
        val root = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY || volume.isBlank()) "primary" else volume.uppercase()
        val base = name.substringBeforeLast('.')
        for (ext in listOf(".lrc", ".LRC", ".txt")) {
            val docId = "$root:${relPath}$base$ext"
            if (!docId.startsWith(treeDocId.trimEnd('/'))) continue
            val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
            val text = runCatching {
                context.contentResolver.openInputStream(docUri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull() ?: continue
            LrcParser.parse(text.removePrefix("\uFEFF"))?.let { return it }
        }
        return null
    }

    private companion object {
        const val KEY_TREE = "music_tree"
    }
}
