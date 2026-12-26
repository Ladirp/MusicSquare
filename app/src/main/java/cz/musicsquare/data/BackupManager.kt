package cz.musicsquare.data

import android.content.Context
import android.net.Uri
import cz.musicsquare.AppContainer
import cz.musicsquare.alarm.AlarmScheduler
import cz.musicsquare.alarm.AlarmSettings
import cz.musicsquare.alarm.AlarmSource
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.settings.AudioEffectsState
import cz.musicsquare.data.settings.BuiltInPresets
import cz.musicsquare.data.settings.EQ_BAND_FREQUENCIES
import cz.musicsquare.data.settings.EQ_MAX_DB
import cz.musicsquare.data.settings.EqPreset
import cz.musicsquare.data.settings.HiddenStore
import cz.musicsquare.data.settings.PlacementStore
import cz.musicsquare.data.settings.Playlist
import cz.musicsquare.data.settings.Playlists
import cz.musicsquare.nas.NasConfig
import cz.musicsquare.playback.VolumeLeveling
import cz.musicsquare.radio.RadioStation
import cz.musicsquare.scan.Genre
import cz.musicsquare.ui.theme.AppLook
import cz.musicsquare.ui.theme.DisplayMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Result of a backup export or import operation. */
sealed interface BackupResult {
    /** [missingTracks] = skladby ze zálohy, které v tomto telefonu nejsou. */
    data class Success(val missingTracks: Int = 0) : BackupResult
    data object InvalidFile : BackupResult
    data object IoError : BackupResult
}

/**
 * Exports and imports a versioned JSON backup of user settings, playlists, favorites,
 * manual square placements, hidden items, equalizer presets, favorite radio stations,
 * the alarm and the NAS connection (without its password).
 *
 * MediaStore track IDs differ on every phone, so since version 2 the file also describes each
 * referenced track ("tracks") and the import looks up the same songs on this phone.
 * Uses Android's zero-permission Storage Access Framework URIs.
 */
object BackupManager {
    private const val FORMAT = "squareplayer-backup"
    private const val VERSION = 2
    private const val MAX_IMPORT_BYTES = 16 * 1024 * 1024 // 16 MB safety cap

    suspend fun exportToUri(
        context: Context,
        container: AppContainer,
        uri: Uri,
    ): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject().apply {
                put("format", FORMAT)
                put("version", VERSION)
                put("exportedAt", System.currentTimeMillis())

                put("look", DisplayMode.look.name)
                put("lyricsAutoFetch", container.lyricsRepository.autoFetch.value)

                val playback = container.playbackPrefs.state.value
                put(
                    "playback",
                    JSONObject()
                        .put("crossfadeSec", playback.crossfadeSec)
                        .put("leveling", playback.leveling.name),
                )

                val pl = container.playlistStore.state.value
                put(
                    "playlists",
                    JSONObject()
                        .put("favorites", JSONArray(pl.favorites))
                        .put(
                            "lists",
                            JSONArray().apply {
                                pl.lists.forEach { list ->
                                    put(
                                        JSONObject()
                                            .put("id", list.id)
                                            .put("name", list.name)
                                            .put("tracks", JSONArray(list.trackIds)),
                                    )
                                }
                            },
                        ),
                )

                val alarm = container.alarmStore.state.value
                put(
                    "alarm",
                    JSONObject()
                        .put("enabled", alarm.enabled)
                        .put("hour", alarm.hour)
                        .put("minute", alarm.minute)
                        .put("days", JSONArray(alarm.days.sorted()))
                        .put("source", alarm.source.name)
                        .put("radioUuid", alarm.radioUuid)
                        .put("radioName", alarm.radioName)
                        .put("trackId", alarm.trackId)
                        .put("trackTitle", alarm.trackTitle)
                        .put("fadeIn", alarm.fadeIn),
                )

                // Heslo se do čitelného souboru neukládá, po obnovení ho uživatel zadá znovu
                container.nasSettings.config.value?.let { nas ->
                    put(
                        "nas",
                        JSONObject()
                            .put("host", nas.host)
                            .put("share", nas.share)
                            .put("user", nas.user)
                            .put("domain", nas.domain),
                    )
                }

                val hidden = container.hiddenStore.state.value
                put(
                    "hidden",
                    JSONObject()
                        .put(
                            "tracks",
                            JSONObject().apply {
                                hidden.tracks.forEach { (id, title) -> put(id.toString(), title) }
                            },
                        )
                        .put("folders", JSONArray(hidden.folders.toList())),
                )

                val placements = container.placementStore.state.value
                put(
                    "placements",
                    JSONObject().apply {
                        placements.forEach { (id, p) ->
                            put(
                                id.toString(),
                                JSONObject()
                                    .put("genre", p.genre?.name ?: "")
                                    .put("mood", p.mood?.name ?: "")
                                    .put("character", p.character?.name ?: ""),
                            )
                        }
                    },
                )

                val used = buildSet {
                    addAll(pl.favorites)
                    pl.lists.forEach { addAll(it.trackIds) }
                    addAll(hidden.tracks.keys)
                    addAll(placements.keys)
                    if (alarm.trackId != 0L) add(alarm.trackId)
                }
                put(
                    "tracks",
                    JSONObject().apply {
                        container.trackRepository.allKnownTracks().filter { it.id in used }.forEach { t ->
                            put(t.id.toString(), t.toRef().toJson())
                        }
                    },
                )

                val eq = container.audioSettings.state.first()
                put(
                    "audio",
                    JSONObject()
                        .put("enabled", eq.enabled)
                        .put("presetId", eq.presetId)
                        .put("bassBoost", eq.bassBoost)
                        .put("virtualizer", eq.virtualizer)
                        .put("treble", eq.treble)
                        .put("gains", JSONArray(eq.gains.map { it.toDouble() }))
                        .put(
                            "customPresets",
                            JSONArray().apply {
                                eq.customPresets.forEach { cp ->
                                    put(
                                        JSONObject()
                                            .put("id", cp.id)
                                            .put("name", cp.name)
                                            .put("gains", JSONArray(cp.gains.map { it.toDouble() })),
                                    )
                                }
                            },
                        ),
                )

                val radios = container.radioRepository.favorites.value
                put(
                    "radioFavorites",
                    JSONArray().apply { radios.forEach { put(it.toJson()) } },
                )
            }

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext BackupResult.IoError

            BackupResult.Success()
        }.getOrElse { BackupResult.IoError }
    }

    suspend fun importFromUri(
        context: Context,
        container: AppContainer,
        uri: Uri,
    ): BackupResult = withContext(Dispatchers.IO) {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_IMPORT_BYTES) return@withContext BackupResult.InvalidFile
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull() ?: return@withContext BackupResult.IoError

        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext BackupResult.InvalidFile
        if (root.optString("format") != FORMAT || root.optInt("version", 0) !in 1..VERSION) {
            return@withContext BackupResult.InvalidFile
        }

        // Nejdřív najít skladby v tomto telefonu, teprve pak něco měnit
        val refs = root.optJSONObject("tracks")?.let(::parseRefs)
        val idMap = if (refs.isNullOrEmpty()) emptyMap() else {
            val device = runCatching { container.trackRepository.deviceTracks() }.getOrNull()
                ?: return@withContext BackupResult.IoError
            TrackMatcher.match(refs, device.associate { it.id to it.toRef() })
        }
        val missing = HashSet<Long>()
        /** Číslo skladby v tomto telefonu; null = není tu. Zálohy verze 1 popis skladeb nemají, platí čísla z nich. */
        fun localId(id: Long): Long? =
            if (refs == null) id else idMap[id].also { if (it == null) missing += id }

        return@withContext runCatching {
            root.optString("look").takeIf { it.isNotBlank() }?.let { name ->
                AppLook.entries.firstOrNull { it.name == name }?.let { DisplayMode.changeLook(it) }
            }
            if (root.has("lyricsAutoFetch")) {
                container.lyricsRepository.setAutoFetch(root.optBoolean("lyricsAutoFetch", false))
            }

            root.optJSONObject("playback")?.let { pb ->
                val sec = pb.optInt("crossfadeSec", 0).coerceIn(0, 12)
                container.playbackPrefs.setCrossfade(sec)
                pb.optString("leveling").takeIf { it.isNotBlank() }?.let { name ->
                    VolumeLeveling.entries.firstOrNull { it.name == name }?.let {
                        container.playbackPrefs.setLeveling(it)
                    }
                }
            }

            root.optJSONObject("playlists")?.let { plObj ->
                val favArr = plObj.optJSONArray("favorites") ?: JSONArray()
                val favs = (0 until favArr.length()).mapNotNull { favArr.optLong(it, -1L).takeIf { id -> id >= 0 }?.let(::localId) }
                val listsArr = plObj.optJSONArray("lists") ?: JSONArray()
                val lists = (0 until listsArr.length()).mapNotNull { i ->
                    val o = listsArr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name = o.optString("name").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val tArr = o.optJSONArray("tracks") ?: JSONArray()
                    val tIds = (0 until tArr.length()).mapNotNull { j -> tArr.optLong(j, -1L).takeIf { it >= 0 }?.let(::localId) }
                    Playlist(id, name, tIds.distinct())
                }
                container.playlistStore.replaceAll(Playlists(favs.distinct(), lists))
            }

            root.optJSONObject("hidden")?.let { hObj ->
                val tracksObj = hObj.optJSONObject("tracks") ?: JSONObject()
                val tracks = buildMap {
                    tracksObj.keys().forEach { k ->
                        k.toLongOrNull()?.let(::localId)?.let { id -> put(id, tracksObj.optString(k)) }
                    }
                }
                val fArr = hObj.optJSONArray("folders") ?: JSONArray()
                val folders = (0 until fArr.length()).mapNotNull { i ->
                    fArr.optString(i).takeIf { it.isNotBlank() }
                }.toSet()
                container.hiddenStore.replaceAll(HiddenStore.Hidden(tracks, folders))
            }

            root.optJSONObject("placements")?.let { pObj ->
                val map = buildMap {
                    pObj.keys().forEach { k ->
                        val id = k.toLongOrNull()?.let(::localId) ?: return@forEach
                        val o = pObj.optJSONObject(k) ?: return@forEach
                        val placement = PlacementStore.Placement(
                            genre = Genre.of(o.optString("genre").takeIf { it.isNotBlank() }),
                            mood = o.optString("mood").let { n -> PlacementStore.Mood.entries.firstOrNull { it.name == n } },
                            character = o.optString("character").let { n -> PlacementStore.Character.entries.firstOrNull { it.name == n } },
                        )
                        if (!placement.isEmpty) put(id, placement)
                    }
                }
                container.placementStore.replaceAll(map)
            }

            root.optJSONObject("audio")?.let { aObj ->
                val gArr = aObj.optJSONArray("gains") ?: JSONArray()
                val gains = if (gArr.length() == EQ_BAND_FREQUENCIES.size) {
                    (0 until gArr.length()).map { gArr.optDouble(it, 0.0).toFloat().coerceIn(-EQ_MAX_DB, EQ_MAX_DB) }
                } else List(EQ_BAND_FREQUENCIES.size) { 0f }

                val cpArr = aObj.optJSONArray("customPresets") ?: JSONArray()
                val custom = (0 until cpArr.length()).mapNotNull { i ->
                    val o = cpArr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name = o.optString("name").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val arr = o.optJSONArray("gains") ?: return@mapNotNull null
                    if (arr.length() != EQ_BAND_FREQUENCIES.size) return@mapNotNull null
                    EqPreset(
                        id = id,
                        name = name,
                        gains = (0 until arr.length()).map { arr.optDouble(it, 0.0).toFloat().coerceIn(-EQ_MAX_DB, EQ_MAX_DB) },
                        builtIn = false,
                    )
                }

                container.audioSettings.restoreState(
                    AudioEffectsState(
                        enabled = aObj.optBoolean("enabled", true),
                        gains = gains,
                        presetId = aObj.optString("presetId", BuiltInPresets.FLAT_ID),
                        bassBoost = aObj.optInt("bassBoost", 0).coerceIn(0, 1000),
                        virtualizer = aObj.optInt("virtualizer", 0).coerceIn(0, 1000),
                        treble = aObj.optInt("treble", 0).coerceIn(0, 1000),
                        customPresets = custom,
                    ),
                )
            }

            root.optJSONArray("radioFavorites")?.let { rArr ->
                val stations = (0 until rArr.length()).mapNotNull { i ->
                    val s = rArr.optJSONObject(i)?.let(RadioStation::fromJson) ?: return@mapNotNull null
                    val scheme = runCatching { Uri.parse(s.url).scheme?.lowercase() }.getOrNull()
                    if (scheme == "https" || scheme == "http") s else null
                }
                container.radioRepository.replaceFavorites(stations)
            }

            root.optJSONObject("alarm")?.let { aObj ->
                val trackId = aObj.optLong("trackId", 0L).takeIf { it != 0L }?.let(::localId) ?: 0L
                val source = AlarmSource.entries.firstOrNull { it.name == aObj.optString("source") } ?: AlarmSource.RESUME
                val dArr = aObj.optJSONArray("days") ?: JSONArray()
                val restored = container.alarmStore.update {
                    AlarmSettings(
                        enabled = aObj.optBoolean("enabled", false),
                        hour = aObj.optInt("hour", 7).coerceIn(0, 23),
                        minute = aObj.optInt("minute", 0).coerceIn(0, 59),
                        days = (0 until dArr.length()).map { dArr.optInt(it) }.filter { it in 1..7 }.toSet(),
                        // Skladba pro budík v telefonu chybí: budit rozposlouchanou hudbou
                        source = if (source == AlarmSource.TRACK && trackId == 0L) AlarmSource.RESUME else source,
                        radioUuid = aObj.optString("radioUuid"),
                        radioName = aObj.optString("radioName"),
                        trackId = trackId,
                        trackTitle = if (trackId == 0L) "" else aObj.optString("trackTitle"),
                        fadeIn = aObj.optBoolean("fadeIn", true),
                    )
                }
                AlarmScheduler.reschedule(context, restored)
            }

            root.optJSONObject("nas")?.let { nObj ->
                val host = nObj.optString("host").trim()
                val share = nObj.optString("share").trim()
                val user = nObj.optString("user").trim()
                val current = container.nasSettings.config.value
                val same = current != null && current.host == host && current.share == share && current.user == user
                // Stejné připojení už tu je i s heslem, neměnit ho
                if (host.isNotEmpty() && share.isNotEmpty() && !same) {
                    container.nasSettings.save(
                        NasConfig(host, share, user, domain = nObj.optString("domain"), needsPassword = user.isNotEmpty()),
                    )
                }
            }

            BackupResult.Success(missing.size)
        }.getOrElse { BackupResult.InvalidFile }
    }

    private fun TrackEntity.toRef() = TrackRef(title, artist, album, durationMs, sizeBytes, relativePath)

    private fun TrackRef.toJson(): JSONObject = JSONObject()
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("sizeBytes", sizeBytes)
        .put("path", path)

    private fun parseRefs(obj: JSONObject): Map<Long, TrackRef> = buildMap {
        obj.keys().forEach { k ->
            val id = k.toLongOrNull() ?: return@forEach
            val o = obj.optJSONObject(k) ?: return@forEach
            put(
                id,
                TrackRef(
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("durationMs"),
                    sizeBytes = o.optLong("sizeBytes"),
                    path = o.optString("path"),
                ),
            )
        }
    }
}
