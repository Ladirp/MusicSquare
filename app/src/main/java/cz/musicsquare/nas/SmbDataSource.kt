package cz.musicsquare.nas

import android.net.Uri
import androidx.media3.common.C
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.common.PlaybackException
import com.hierynomus.smbj.share.File
import java.io.IOException

/** Čtení skladby přímo ze sdílené složky na NAS (adresy smb://…). */
@OptIn(UnstableApi::class)
class SmbDataSource(private val nas: NasClient) : BaseDataSource(/* isNetwork = */ true) {
    private var file: File? = null
    private var uri: Uri? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val f = try {
            nas.openFile(NasClient.pathOf(dataSpec.uri))
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        file = f
        val size = runCatching { f.fileInformation.standardInformation.endOfFile }.getOrDefault(C.LENGTH_UNSET.toLong())
        position = dataSpec.position
        if (size >= 0 && position > size) {
            runCatching { f.close() }
            file = null
            uri = null
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size >= 0 -> size - position
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length
        else minOf(length.toLong(), bytesRemaining).toInt()
        val f = file ?: throw IOException("Not opened")
        val read = try {
            f.read(buffer, position, offset, toRead)
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        if (read <= 0) return C.RESULT_END_OF_INPUT
        position += read
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        runCatching { file?.close() }
        file = null
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * Zdroj dat, který adresy smb:// čte z NAS a vše ostatní předá výchozímu zdroji
 * (soubory v telefonu, internetová rádia…).
 */
@OptIn(UnstableApi::class)
class NasAwareDataSource(
    private val nas: NasClient,
    private val fallback: DataSource,
) : DataSource {
    private val smb = SmbDataSource(nas)
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        smb.addTransferListener(transferListener)
        fallback.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val src = if (dataSpec.uri.scheme == NasClient.SCHEME) smb else fallback
        active = src
        return src.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: throw IOException("Not opened")

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        try { active?.close() } finally { active = null }
    }

    class Factory(private val nas: NasClient, private val fallback: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = NasAwareDataSource(nas, fallback.createDataSource())
    }
}
