package cz.musicsquare.compat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Podpora WMA přes LibVLC.
 *
 * ExoPlayer neumí otevřít kontejner ASF (.wma). Proto WMA soubor jednorázově převedeme
 * pomocí LibVLC na nekomprimovaný WAV v mezipaměti aplikace a ten pak přehraje ExoPlayer
 * – včetně ekvalizéru, ovládání na zamčené obrazovce, Bluetooth i Android Auto.
 * Převod běží rychleji než v reálném čase a výsledek se ukládá (LRU, max. [MAX_CACHE_BYTES]).
 */
class WmaTranscoder(context: Context) {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "wma").apply { mkdirs() }
    private val lock = Any()

    private val libVlc: LibVLC by lazy {
        LibVLC(appContext, arrayListOf("--no-video", "--no-sub-autodetect-file", "--no-stats"))
    }

    /** Je soubor na této URI ve formátu WMA? */
    fun isWma(uri: Uri, mimeHint: String? = null): Boolean {
        if (uri.scheme == "file") return uri.path?.endsWith(".wma", ignoreCase = true) == true
        if (uri.scheme != "content") return false
        val mime = (mimeHint ?: runCatching { appContext.contentResolver.getType(uri) }.getOrNull())
            ?.lowercase().orEmpty()
        if (mime.contains("wma") || mime.contains("x-ms-asf") || mime.contains("x-ms-wma")) return true
        val name = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        return name?.endsWith(".wma", ignoreCase = true) == true
    }

    /**
     * Vrátí URI převedeného WAV souboru; když ještě neexistuje, převod provede (blokuje).
     * Volat pouze mimo hlavní vlákno. Při chybě vrací null.
     */
    fun convertBlocking(uri: Uri): Uri? = synchronized(lock) {
        val key = cacheKey(uri)
        val out = File(cacheDir, "$key.wav")
        if (out.exists() && out.length() > MIN_VALID_BYTES) {
            out.setLastModified(System.currentTimeMillis())
            return@synchronized Uri.fromFile(out)
        }
        val tmp = File(cacheDir, "$key.part.wav")
        tmp.delete()

        val pfd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            ?: return@synchronized null
        var media: Media? = null
        var player: MediaPlayer? = null
        try {
            val done = CountDownLatch(1)
            var failed = false
            val vlcMedia = Media(libVlc, pfd.fileDescriptor).apply {
                addOption(":no-video")
                addOption(
                    ":sout=#transcode{vcodec=none,acodec=s16l,channels=2,samplerate=44100}" +
                        ":std{access=file,mux=wav,dst='${tmp.absolutePath}'}"
                )
                addOption(":sout-keep")
            }
            media = vlcMedia
            val vlcPlayer = MediaPlayer(libVlc)
            player = vlcPlayer
            vlcPlayer.apply {
                setEventListener(MediaPlayer.EventListener { event ->
                    when (event.type) {
                        MediaPlayer.Event.EndReached, MediaPlayer.Event.Stopped -> done.countDown()
                        MediaPlayer.Event.EncounteredError -> { failed = true; done.countDown() }
                    }
                })
                setMedia(vlcMedia)
                play()
            }
            val finished = done.await(CONVERT_TIMEOUT_MIN, TimeUnit.MINUTES)
            runCatching { vlcPlayer.stop() }
            if (!finished || failed || !tmp.exists() || tmp.length() <= MIN_VALID_BYTES) {
                Log.w(TAG, "Převod WMA selhal: $uri (finished=$finished, failed=$failed)")
                tmp.delete()
                return@synchronized null
            }
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            trimCache()
            Uri.fromFile(out)
        } catch (t: Throwable) {
            Log.w(TAG, "Převod WMA selhal: $uri", t)
            tmp.delete()
            null
        } finally {
            runCatching { player?.setEventListener(null) }
            runCatching { player?.release() }
            runCatching { media?.release() }
            runCatching { pfd.close() }
        }
    }

    private fun cacheKey(uri: Uri): String {
        // Klíč zahrnuje i velikost souboru – když se soubor změní, převede se znovu.
        val size = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        }.getOrNull() ?: 0L
        return Integer.toHexString(uri.toString().hashCode()) + "_" + size
    }

    private fun trimCache() {
        val files = cacheDir.listFiles { f -> f.name.endsWith(".wav") && !f.name.endsWith(".part.wav") }
            ?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    companion object {
        private const val TAG = "WmaTranscoder"
        private const val MIN_VALID_BYTES = 4_096L
        private const val CONVERT_TIMEOUT_MIN = 5L
        const val MAX_CACHE_BYTES = 1_500L * 1024 * 1024 // 1,5 GB
    }
}
