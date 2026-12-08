package cz.musicsquare.share

import cz.musicsquare.R
import cz.musicsquare.str

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.contentUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Posílání hudby přímo mezi dvěma SquarePlayery (Google Nearby Connections).
 * Telefony se najdou přes Bluetooth, samotný přenos jde přes Wi‑Fi Direct / hotspot,
 * takže je rychlý. S každou skladbou se pošle i její rozbor zvuku.
 *
 * Protokol (BYTES zprávy jsou JSON):
 *  odesílatel → {"type":"start","count":N,"total":B,"title":…}
 *  odesílatel → {"type":"track","payloadId":…,"fileName":…, …rozbor…} + FILE payload
 *  příjemce   → {"type":"done","count":N} po uložení všech skladeb
 */
class NearbyTransfer(
    private val context: Context,
    private val repo: TrackRepository,
    private val scope: CoroutineScope,
) {
    enum class Phase { Idle, Searching, Waiting, Incoming, Connecting, Transferring, Done, Failed }

    data class Peer(val id: String, val name: String)

    data class UiState(
        val phase: Phase = Phase.Idle,
        val isSender: Boolean = false,
        val myName: String = "",
        val title: String = "",
        val peers: List<Peer> = emptyList(),
        val peerId: String? = null,
        val peerName: String = "",
        val code: String = "",
        val count: Int = 0,
        val countDone: Int = 0,
        val totalBytes: Long = 0,
        val bytesDone: Long = 0,
        val received: List<String> = emptyList(),
        val error: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private val client: ConnectionsClient by lazy { Nearby.getConnectionsClient(context) }

    // Odesílatel
    private var outgoing: List<cz.musicsquare.data.db.TrackEntity> = emptyList()
    private val sentFileIds = HashSet<Long>()
    // Společné
    private val progress = HashMap<Long, Long>()
    // Příjemce
    private val incomingFiles = HashMap<Long, Payload>()
    private val completedFiles = HashSet<Long>()
    private val metaByPayload = HashMap<Long, JSONObject>()
    private val savedPayloads = HashSet<Long>()

    // ------------------------------------------------------------------ odesílání

    fun startSending(request: SendRequest) {
        stop()
        _state.value = UiState(phase = Phase.Searching, isSender = true, myName = deviceName(), title = request.title)
        scope.launch {
            outgoing = repo.getByIds(request.trackIds)
            if (outgoing.isEmpty()) {
                fail(str(R.string.send_not_local))
                return@launch
            }
            _state.update { it.copy(count = outgoing.size, totalBytes = outgoing.sumOf { t -> t.sizeBytes }) }
            client.startDiscovery(
                SERVICE_ID,
                discoveryCallback,
                DiscoveryOptions.Builder().setStrategy(STRATEGY).build(),
            ).addOnFailureListener { fail(it) }
        }
    }

    fun connectTo(peer: Peer) {
        _state.update { it.copy(phase = Phase.Connecting, peerId = peer.id, peerName = peer.name) }
        client.requestConnection(deviceName(), peer.id, lifecycleCallback)
            .addOnFailureListener { fail(it) }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            _state.update { s -> s.copy(peers = s.peers.filter { it.id != endpointId } + Peer(endpointId, info.endpointName)) }
        }

        override fun onEndpointLost(endpointId: String) {
            _state.update { s -> s.copy(peers = s.peers.filter { it.id != endpointId }) }
        }
    }

    private fun sendAll(endpointId: String) = scope.launch {
        val cr = context.contentResolver
        val prepared = withContext(Dispatchers.IO) {
            outgoing.mapNotNull { t ->
                val pfd = runCatching { cr.openFileDescriptor(t.contentUri, "r") }.getOrNull() ?: return@mapNotNull null
                val payload = Payload.fromFile(pfd)
                val meta = TrackJson.toJson(t)
                    .put("type", "track")
                    .put("payloadId", payload.id)
                    .put("fileName", displayName(t.contentUri) ?: "${t.artist} - ${t.title}")
                payload to meta
            }
        }
        if (prepared.isEmpty()) {
            fail(str(R.string.send_not_local))
            return@launch
        }
        sentFileIds.clear()
        sentFileIds += prepared.map { it.first.id }
        _state.update { it.copy(phase = Phase.Transferring, count = prepared.size) }
        val start = JSONObject()
            .put("type", "start")
            .put("count", prepared.size)
            .put("total", outgoing.sumOf { it.sizeBytes })
            .put("title", _state.value.title)
        client.sendPayload(endpointId, Payload.fromBytes(start.toString().toByteArray()))
        for ((payload, meta) in prepared) {
            client.sendPayload(endpointId, Payload.fromBytes(meta.toString().toByteArray()))
            client.sendPayload(endpointId, payload).addOnFailureListener { fail(it) }
        }
    }

    private fun displayName(uri: android.net.Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    // ------------------------------------------------------------------ příjem

    fun startReceiving() {
        stop()
        _state.value = UiState(phase = Phase.Waiting, isSender = false, myName = deviceName())
        client.startAdvertising(
            deviceName(),
            SERVICE_ID,
            lifecycleCallback,
            AdvertisingOptions.Builder().setStrategy(STRATEGY).build(),
        ).addOnFailureListener { fail(it) }
    }

    fun accept() {
        val id = _state.value.peerId ?: return
        _state.update { it.copy(phase = Phase.Connecting) }
        client.acceptConnection(id, payloadCallback).addOnFailureListener { fail(it) }
    }

    fun reject() {
        val id = _state.value.peerId ?: return
        client.rejectConnection(id)
        _state.update { it.copy(phase = Phase.Waiting, peerId = null, peerName = "", code = "") }
    }

    private suspend fun saveReceived(payloadId: Long) {
        val meta = metaByPayload[payloadId] ?: return
        val payload = incomingFiles[payloadId] ?: return
        if (!savedPayloads.add(payloadId)) return
        val title = meta.optString("title")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val cr = context.contentResolver
                val src = payload.asFile()?.asUri() ?: error("no file")
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, meta.optString("fileName", title))
                    put(MediaStore.Audio.Media.MIME_TYPE, meta.optString("mimeType").ifBlank { "audio/mpeg" })
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/SquarePlayer")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val dest = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                    ?: error("insert failed")
                cr.openInputStream(src)!!.use { input ->
                    cr.openOutputStream(dest)!!.use { output -> input.copyTo(output, 256 * 1024) }
                }
                cr.update(dest, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                runCatching { cr.delete(src, null, null) } // dočasný soubor Nearby
                repo.addFromMediaStore(ContentUris.parseId(dest)) { TrackJson.applyAnalysis(it, meta) }
            }.onFailure { Log.w(TAG, "Uložení přijaté skladby selhalo", it) }.isSuccess
        }
        _state.update {
            it.copy(
                countDone = it.countDone + 1,
                received = if (ok) it.received + title else it.received,
            )
        }
        val s = _state.value
        if (s.count > 0 && s.countDone >= s.count) finishReceiving()
    }

    private fun finishReceiving() {
        val s = _state.value
        scope.launch {
            // Souřadnice ve čtvercích se počítají vůči celé knihovně
            runCatching { repo.recomputeMoodCoordinates() }
            s.peerId?.let { id ->
                client.sendPayload(id, Payload.fromBytes(JSONObject().put("type", "done").put("count", s.received.size).toString().toByteArray()))
                delay(1500)
                client.disconnectFromEndpoint(id)
            }
            _state.update { it.copy(phase = Phase.Done) }
        }
    }

    // ------------------------------------------------------------------ společné

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val code = info.authenticationDigits
            if (_state.value.isSender) {
                _state.update { it.copy(phase = Phase.Connecting, peerId = endpointId, peerName = info.endpointName, code = code) }
                client.acceptConnection(endpointId, payloadCallback).addOnFailureListener { fail(it) }
            } else {
                _state.update { it.copy(phase = Phase.Incoming, peerId = endpointId, peerName = info.endpointName, code = code) }
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                if (_state.value.isSender) {
                    client.stopDiscovery()
                    sendAll(endpointId)
                } else {
                    client.stopAdvertising()
                    _state.update { it.copy(phase = Phase.Transferring) }
                }
            } else if (_state.value.isSender) {
                fail(str(R.string.send_rejected))
            } else {
                _state.update { it.copy(phase = Phase.Waiting, peerId = null) }
            }
        }

        override fun onDisconnected(endpointId: String) {
            val p = _state.value.phase
            if (p == Phase.Transferring || p == Phase.Connecting) fail(str(R.string.send_disconnected))
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> handleMessage(endpointId, payload.asBytes()?.toString(Charsets.UTF_8) ?: return)
                Payload.Type.FILE -> {
                    incomingFiles[payload.id] = payload
                    scope.launch { if (payload.id in completedFiles) saveReceived(payload.id) }
                }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val id = update.payloadId
            val isFile = if (_state.value.isSender) id in sentFileIds else (id in incomingFiles || id in metaByPayload)
            if (!isFile) return
            progress[id] = update.bytesTransferred
            _state.update { it.copy(bytesDone = progress.values.sum()) }
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    if (_state.value.isSender) {
                        doneIds += id
                        _state.update { it.copy(countDone = doneIds.size) }
                    } else {
                        completedFiles += id
                        scope.launch { saveReceived(id) }
                    }
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED ->
                    fail(str(R.string.send_disconnected))
                else -> Unit
            }
        }
    }

    private val doneIds = HashSet<Long>()

    private fun handleMessage(endpointId: String, text: String) {
        val j = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (j.optString("type")) {
            "start" -> _state.update {
                it.copy(
                    count = j.optInt("count"),
                    totalBytes = j.optLong("total"),
                    title = j.optString("title"),
                    phase = Phase.Transferring,
                )
            }
            "track" -> {
                val id = j.optLong("payloadId")
                metaByPayload[id] = j
                scope.launch { saveReceived(id) }
            }
            "done" -> {
                _state.update { it.copy(phase = Phase.Done, countDone = it.count) }
                client.disconnectFromEndpoint(endpointId)
            }
        }
    }

    /** Ukončí vše (hledání, nabízení i spojení) a vrátí stav do klidu. */
    fun stop() {
        runCatching {
            client.stopDiscovery()
            client.stopAdvertising()
            client.stopAllEndpoints()
        }
        outgoing = emptyList()
        sentFileIds.clear(); doneIds.clear(); progress.clear()
        incomingFiles.clear(); completedFiles.clear(); metaByPayload.clear(); savedPayloads.clear()
        _state.value = UiState()
    }

    private fun fail(t: Throwable) {
        Log.w(TAG, "Nearby chyba", t)
        val code = (t as? ApiException)?.statusCode
        if (code == ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING ||
            code == ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING
        ) return // už běží, není to chyba
        val text = t.message.orEmpty()
        val msg = when {
            text.contains("MISSING_PERMISSION") -> str(R.string.send_no_permission)
            code == CommonStatusCodes.API_NOT_CONNECTED || text.contains("API_UNAVAILABLE") || text.contains("SERVICE_") ->
                str(R.string.send_no_gms)
            text.isNotBlank() -> text
            else -> t.javaClass.simpleName
        }
        fail(msg)
    }

    private fun fail(message: String) {
        _state.update { it.copy(phase = Phase.Failed, error = message) }
        runCatching {
            client.stopDiscovery()
            client.stopAdvertising()
            client.stopAllEndpoints()
        }
    }

    private fun deviceName(): String =
        runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    companion object {
        private const val TAG = "NearbyTransfer"
        private const val SERVICE_ID = "cz.musicsquare.send"
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT

        /** Oprávnění, která Nearby Connections potřebuje na dané verzi Androidu. */
        fun requiredPermissions(): Array<String> = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }.toTypedArray()
    }
}
