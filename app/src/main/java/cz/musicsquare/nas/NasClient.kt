package cz.musicsquare.nas

import android.net.Uri
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/** Položka ve složce na NAS. [path] je relativní ke sdílené složce, odděluje se „/“. */
data class NasEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
)

/**
 * Přístup ke sdílené složce na NAS (SMB 2/3, knihovna smbj).
 * Spojení se drží otevřené a sdílí ho procházení i přehrávání; po výpadku se samo obnoví.
 */
class NasClient(private val settings: NasSettings) {
    private val client by lazy {
        SMBClient(
            SmbConfig.builder()
                // Vlastní kryptografie (Bouncy Castle) – systémová v Androidu nemá vše, co SMB potřebuje
                .withSecurityProvider(BCSecurityProvider())
                .withTimeout(20, TimeUnit.SECONDS)
                .withSoTimeout(30, TimeUnit.SECONDS)
                .build()
        )
    }

    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null
    private var connectedTo: NasConfig? = null

    /** Otevřená sdílená složka pro dané nastavení (blokující, volat mimo hlavní vlákno). */
    @Synchronized
    fun share(config: NasConfig): DiskShare {
        val current = share
        if (current != null && connectedTo == config && current.isConnected) return current
        closeQuietly()
        val conn = client.connect(config.host)
        val auth = if (config.user.isBlank()) AuthenticationContext.guest()
        else AuthenticationContext(config.user, config.password.toCharArray(), config.domain.ifBlank { null })
        val sess = conn.authenticate(auth)
        val disk = sess.connectShare(config.share) as? DiskShare
            ?: throw java.io.IOException("Not a disk share: ${config.share}")
        connection = conn; session = sess; share = disk; connectedTo = config
        return disk
    }

    /** Sdílená složka podle uloženého nastavení. */
    fun share(): DiskShare = share(settings.config.value ?: throw java.io.IOException("NAS not configured"))

    @Synchronized
    fun closeQuietly() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        share = null; session = null; connection = null; connectedTo = null
    }

    /** Ověří, že se lze připojit a číst kořen sdílené složky. */
    suspend fun test(config: NasConfig) = withContext(Dispatchers.IO) {
        share(config).list("")
        Unit
    }

    /**
     * Obsah složky: nejdřív podsložky, pak hudební soubory, obojí podle názvu.
     * Skryté a systémové položky (tečka na začátku, #recycle, @eaDir…) se vynechají.
     */
    suspend fun list(path: String): List<NasEntry> = withContext(Dispatchers.IO) {
        val disk = runCatching { share() }.getOrElse { closeQuietly(); share() }
        val raw = runCatching { disk.list(toSmbPath(path)) }.getOrElse {
            // Spojení mohlo mezitím spadnout – jeden nový pokus
            closeQuietly()
            share().list(toSmbPath(path))
        }
        val collator = java.text.Collator.getInstance()
        raw.asSequence()
            .filter { it.fileName != "." && it.fileName != ".." }
            .filterNot { it.fileName.startsWith(".") || it.fileName.startsWith("@") || it.fileName.startsWith("#") || it.fileName.startsWith("$") }
            .mapNotNull { info ->
                val dir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                val hidden = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_HIDDEN.value) != 0L
                if (hidden) return@mapNotNull null
                if (!dir && !isAudio(info.fileName)) return@mapNotNull null
                NasEntry(
                    name = info.fileName,
                    path = if (path.isEmpty()) info.fileName else "$path/${info.fileName}",
                    isDir = dir,
                    size = info.endOfFile,
                )
            }
            .sortedWith(compareBy<NasEntry> { !it.isDir }.thenComparator { a, b -> collator.compare(a.name, b.name) })
            .toList()
    }

    /** Otevře soubor ke čtení (blokující). */
    fun openFile(path: String): File {
        fun open(disk: DiskShare) = disk.openFile(
            toSmbPath(path),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        return runCatching { open(share()) }.getOrElse {
            closeQuietly()
            open(share())
        }
    }

    companion object {
        const val SCHEME = "smb"

        /** Formáty, které přehrávač umí (WMA se před přehráním stáhne a převede, viz WmaTranscoder). */
        private val AUDIO_EXT = setOf(
            "mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "aif", "aiff", "ape", "wv", "mka", "alac", "wma",
        )

        fun isAudio(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in AUDIO_EXT

        private fun toSmbPath(path: String) = path.trim('/').replace('/', '\\')

        /** Adresa skladby na NAS pro přehrávač: smb://host/share/cesta/k/souboru.mp3 */
        fun uriOf(config: NasConfig, path: String): Uri = Uri.Builder()
            .scheme(SCHEME)
            .encodedAuthority(Uri.encode(config.host, ":[]"))
            .appendPath(config.share)
            .apply { path.split('/').filter { it.isNotEmpty() }.forEach { appendPath(it) } }
            .build()

        /** Cesta souboru ve sdílené složce z adresy smb://host/share/… */
        fun pathOf(uri: Uri): String = uri.pathSegments.drop(1).joinToString("/")
    }
}
