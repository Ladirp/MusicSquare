package cz.musicsquare.ui.library

import cz.musicsquare.R
import cz.musicsquare.str
import cz.musicsquare.plural

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NewReleases
import cz.musicsquare.data.SmartPlaylist
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.db.artworkUri
import cz.musicsquare.scan.Genre
import cz.musicsquare.scan.GenreSource
import cz.musicsquare.scan.ScanState
import cz.musicsquare.ui.components.Artwork
import cz.musicsquare.ui.components.ScanProgressCard
import cz.musicsquare.ui.components.formatTime
import cz.musicsquare.ui.components.shareInvite
import cz.musicsquare.ui.components.shareTracks
import cz.musicsquare.ui.square.moodColor
import cz.musicsquare.ui.theme.DisplayMode
import cz.musicsquare.ui.theme.MoodColors
import java.text.Collator
import java.util.Locale

// ---------------------------------------------------------------------------
// Model pro seskupení knihovny
// ---------------------------------------------------------------------------

private enum class LibraryTab(private val labelRes: Int) {
    Tracks(R.string.lt_tracks), Playlists(R.string.lt_playlists), Albums(R.string.lt_albums), Artists(R.string.lt_artists),
    Folders(R.string.lt_folders), Genres(R.string.lt_genres), Moods(R.string.lt_moods), Nas(R.string.lt_nas);

    val label: String get() = str(labelRes)
}

/** Kritéria řazení skladeb. Lze jich kombinovat několik za sebou. */
private enum class SortKey(private val labelRes: Int) {
    Title(R.string.sk_title), Artist(R.string.sk_artist), Album(R.string.sk_album), Added(R.string.sk_added),
    Tempo(R.string.sk_tempo), Duration(R.string.sk_duration), Mood(R.string.sk_mood);

    val label: String get() = str(labelRes)
}

private data class SortRule(val key: SortKey, val descending: Boolean)

/** Uložení pravidel do textu kvůli rememberSaveable, např. "Artist:A,Tempo:D". */
private fun encodeRules(rules: List<SortRule>): String =
    rules.joinToString(",") { "${it.key.name}:${if (it.descending) "D" else "A"}" }

private fun decodeRules(s: String): List<SortRule> =
    s.split(',').mapNotNull { part ->
        val key = SortKey.entries.firstOrNull { it.name == part.substringBefore(':') } ?: return@mapNotNull null
        SortRule(key, part.substringAfter(':') == "D")
    }.distinctBy { it.key }.ifEmpty { listOf(SortRule(SortKey.Title, false)) }

/** Klepnutí na kritérium: přidat (vzestupně) → otočit (sestupně) → odebrat. */
private fun toggleRule(rules: List<SortRule>, key: SortKey): List<SortRule> {
    val existing = rules.firstOrNull { it.key == key }
    return when {
        existing == null -> rules + SortRule(key, false)
        !existing.descending -> rules.map { if (it.key == key) it.copy(descending = true) else it }
        else -> rules.filterNot { it.key == key }
    }.ifEmpty { listOf(SortRule(SortKey.Title, false)) }
}

private fun moodIndex(t: TrackEntity): Int = moodOf(t)?.ordinal ?: Int.MAX_VALUE

private fun ruleComparator(rule: SortRule): Comparator<TrackEntity> {
    fun dir(c: Comparator<TrackEntity>): Comparator<TrackEntity> = if (rule.descending) c.reversed() else c
    return when (rule.key) {
        SortKey.Title -> dir(compareBy<TrackEntity, String>(czechCollator) { it.title })
        SortKey.Artist -> dir(compareBy<TrackEntity, String>(czechCollator) { it.artist })
        SortKey.Album -> dir(compareBy<TrackEntity, String>(czechCollator) { it.album })
        SortKey.Added -> dir(compareBy<TrackEntity> { it.dateModified })
        SortKey.Duration -> dir(compareBy<TrackEntity> { it.durationMs })
        // Neznámé tempo / nálada vždy na konec, bez ohledu na směr
        SortKey.Tempo -> compareBy<TrackEntity> { it.bpm <= 0f }.then(dir(compareBy<TrackEntity> { it.bpm }))
        SortKey.Mood -> compareBy<TrackEntity> { moodOf(it) == null }.then(dir(compareBy<TrackEntity> { moodIndex(it) }))
    }
}

private fun buildComparator(rules: List<SortRule>): Comparator<TrackEntity> =
    rules.map(::ruleComparator).reduce { acc, c -> acc.then(c) }
        .then(compareBy<TrackEntity> { it.id })

/** Záhlaví sekce podle prvního kritéria (null = bez záhlaví). */
private fun sectionOf(rule: SortRule, t: TrackEntity): String? = when (rule.key) {
    SortKey.Title -> indexLetter(t.title)
    SortKey.Artist -> t.artist
    SortKey.Album -> t.album
    SortKey.Added -> null
    SortKey.Duration -> {
        val m = t.durationMs / 60_000
        when {
            m < 3 -> str(R.string.dur_lt3)
            m < 5 -> "3–5 min"
            m < 8 -> "5–8 min"
            else -> str(R.string.dur_lt8)
        }
    }
    SortKey.Tempo -> {
        val b = t.bpm
        when {
            b <= 0f -> str(R.string.tempo_unknown)
            b < 90f -> str(R.string.tempo_slow)
            b < 120f -> str(R.string.tempo_mid)
            b < 140f -> str(R.string.tempo_lively)
            else -> str(R.string.tempo_fast)
        }
    }
    SortKey.Mood -> moodOf(t)?.label ?: str(R.string.awaiting_analysis)
}

/** Skupina skladeb (album, interpret, složka, nálada). */
private data class TrackGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val tracks: List<TrackEntity>,
    val color: Color? = null,
)

private enum class Mood(private val labelRes: Int, private val descriptionRes: Int, val color: Color) {
    Exciting(R.string.mood_exciting, R.string.mood_exciting_d, MoodColors.Exciting),
    Joyful(R.string.mood_joyful, R.string.mood_joyful_d, MoodColors.Joyful),
    Balanced(R.string.mood_balanced, R.string.mood_balanced_d, Color(0xFFB197FC)),
    Passionate(R.string.mood_passionate, R.string.mood_passionate_d, MoodColors.Passionate),
    Calm(R.string.mood_calm, R.string.mood_calm_d, MoodColors.Calm);

    val label: String get() = str(labelRes)
    val description: String get() = str(descriptionRes)
}

private fun moodOf(t: TrackEntity): Mood? {
    if (!t.analyzed || t.analysisFailed) return null
    val x = t.moodX
    val y = t.moodY
    return when {
        x * x + y * y < 0.3f * 0.3f -> Mood.Balanced
        y >= 0 && x < 0 -> Mood.Exciting
        y >= 0 -> Mood.Joyful
        x < 0 -> Mood.Passionate
        else -> Mood.Calm
    }
}

private val czechCollator: Collator = Collator.getInstance(Locale.getDefault()).apply {
    strength = Collator.PRIMARY
}

private fun skladeb(n: Int): String = plural(R.plurals.tracks, n)

private fun alb(n: Int): String = plural(R.plurals.albums, n)

private fun totalDuration(tracks: List<TrackEntity>): String {
    val min = tracks.sumOf { it.durationMs } / 60_000
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

/** První písmeno pro abecední záhlaví (čísla a symboly pod "#"). */
private fun indexLetter(s: String): String {
    val c = s.trim().firstOrNull()?.uppercaseChar() ?: return "#"
    return if (c.isLetter()) c.toString() else "#"
}

private fun folderName(path: String): String =
    path.trimEnd('/').substringAfterLast('/').ifBlank { str(R.string.root_folder) }

// ---------------------------------------------------------------------------
// Obrazovka knihovny
// ---------------------------------------------------------------------------

@Composable
fun LibraryScreen(
    allCount: Int,
    analyzedCount: Int,
    tracks: List<TrackEntity>,
    query: String,
    onQueryChange: (String) -> Unit,
    scanState: ScanState,
    currentMediaId: String?,
    isPlaying: Boolean,
    onPlay: (List<TrackEntity>, Int) -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
    /** Obsah záložky NAS (procházení sdílené složky v síti). */
    nasContent: @Composable () -> Unit = {},
    onHelp: () -> Unit = {},
    onSettings: () -> Unit = {},
    onStats: () -> Unit = {},
    onHideFolder: (String) -> Unit = {},
) {
    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var sortRules by rememberSaveable { mutableStateOf("Title:A") }
    // Otevřená skupina: "<záložka>|<klíč>"
    var openGroupId by rememberSaveable { mutableStateOf<String?>(null) }

    val tab = LibraryTab.entries[tabIndex]
    val rules = decodeRules(sortRules)

    val albums = remember(tracks) { groupAlbums(tracks) }
    val artists = remember(tracks) { groupArtists(tracks) }
    val folders = remember(tracks) { groupFolders(tracks) }
    val moods = remember(tracks) { groupMoods(tracks) }
    val genres = remember(tracks) { groupGenres(tracks) }
    val container = cz.musicsquare.ui.components.rememberContainer()
    val playlistState by container.playlistStore.state.collectAsState()
    val stats by container.statsStore.state.collectAsState()
    val addedOrder by androidx.compose.runtime.produceState(emptyList<Long>(), allCount) {
        value = runCatching { container.trackRepository.recentlyAddedIds() }.getOrDefault(emptyList())
    }
    val playlists = remember(tracks, playlistState, stats.trackPlays, addedOrder) {
        groupPlaylists(tracks, playlistState, stats.trackPlays, addedOrder)
    }

    val openGroup: TrackGroup? = openGroupId?.let { id ->
        val kind = id.substringBefore('|')
        val key = id.substringAfter('|')
        when (kind) {
            LibraryTab.Albums.name -> albums.firstOrNull { it.key == key }
            LibraryTab.Artists.name -> artists.firstOrNull { it.key == key }
            LibraryTab.Folders.name -> folders.firstOrNull { it.key == key }
            LibraryTab.Moods.name -> moods.firstOrNull { it.key == key }
            LibraryTab.Genres.name -> genres.firstOrNull { it.key == key }
            LibraryTab.Playlists.name -> playlists.firstOrNull { it.key == key }
            else -> null
        }
    }

    if (openGroup != null && openGroupId?.startsWith(LibraryTab.Playlists.name) == true) {
        BackHandler { openGroupId = null }
        PlaylistDetail(
            group = openGroup,
            currentMediaId = currentMediaId,
            isPlaying = isPlaying,
            onBack = { openGroupId = null },
            onPlay = onPlay,
            modifier = modifier,
        )
        return
    }

    if (openGroup != null) {
        BackHandler { openGroupId = null }
        GroupDetail(
            group = openGroup,
            isAlbum = openGroupId?.startsWith(LibraryTab.Albums.name) == true,
            onHideFolder = if (openGroupId?.startsWith(LibraryTab.Folders.name) == true) {
                { onHideFolder(openGroup.key) }
            } else null,
            currentMediaId = currentMediaId,
            isPlaying = isPlaying,
            onBack = { openGroupId = null },
            onPlay = onPlay,
            modifier = modifier,
        )
        return
    }

    Column(modifier.fillMaxSize()) {
        LibraryHeader(
            allCount = allCount,
            analyzedCount = analyzedCount,
            albumCount = albums.size,
            artistCount = artists.size,
            query = query,
            onQueryChange = onQueryChange,
            onRescan = onRescan,
            onHelp = onHelp,
            onSettings = onSettings,
            onStats = onStats,
        )

        ScrollableTabRow(
            selectedTabIndex = tabIndex,
            edgePadding = 12.dp,
            containerColor = Color.Transparent,
        ) {
            LibraryTab.entries.forEachIndexed { i, t ->
                Tab(
                    selected = tabIndex == i,
                    onClick = { tabIndex = i },
                    text = { Text(t.label) },
                )
            }
        }

        if (tab == LibraryTab.Nas) {
            nasContent()
            return@Column
        }

        if (scanState != ScanState.Idle) {
            ScanProgressCard(
                scanState, analyzedCount, allCount,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (scanState == ScanState.Idle && analyzedCount < allCount) {
            PendingAnalysisCard(allCount - analyzedCount, onRescan)
        }

        if (tab == LibraryTab.Playlists) {
            PlaylistsTab(playlists) { openGroupId = "${LibraryTab.Playlists.name}|${it.key}" }
            return@Column
        }

        if (tracks.isEmpty()) {
            EmptyState(query = query, scanning = scanState != ScanState.Idle)
            return@Column
        }

        when (tab) {
            LibraryTab.Tracks -> TracksTab(
                tracks = tracks,
                rules = rules,
                onRulesChange = { sortRules = encodeRules(it) },
                currentMediaId = currentMediaId,
                isPlaying = isPlaying,
                onPlay = onPlay,
            )
            LibraryTab.Albums -> GroupList(
                remember(albums) { albums.map { it.copy(subtitle = "${it.subtitle} · ${skladeb(it.tracks.size)}") } },
            ) { openGroupId = "${LibraryTab.Albums.name}|${it.key}" }
            LibraryTab.Artists -> GroupList(artists, showAvatar = true) {
                openGroupId = "${LibraryTab.Artists.name}|${it.key}"
            }
            LibraryTab.Folders -> GroupList(folders, icon = true) {
                openGroupId = "${LibraryTab.Folders.name}|${it.key}"
            }
            LibraryTab.Genres -> GroupList(genres, showAvatar = true) {
                openGroupId = "${LibraryTab.Genres.name}|${it.key}"
            }
            LibraryTab.Moods -> MoodList(moods, analyzedCount, allCount) {
                openGroupId = "${LibraryTab.Moods.name}|${it.key}"
            }
            LibraryTab.Nas, LibraryTab.Playlists -> Unit
        }
    }
}

// ---------------------------------------------------------------------------
// Seskupování
// ---------------------------------------------------------------------------

private fun sortedByTitle(list: List<TrackEntity>) =
    list.sortedWith { a, b -> czechCollator.compare(a.title, b.title) }

private fun groupAlbums(tracks: List<TrackEntity>): List<TrackGroup> =
    tracks.groupBy { it.albumId }
        .map { (albumId, list) ->
            val album = list.first().album
            // Interpret alba = nejčastější interpret mezi skladbami
            val artist = list.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key ?: ""
            val variousArtists = list.map { it.artist }.distinct().size > 2
            TrackGroup(
                key = albumId.toString(),
                title = album,
                subtitle = if (variousArtists) str(R.string.various_artists) else artist,
                tracks = sortedByTitle(list),
            )
        }
        .sortedWith { a, b -> czechCollator.compare(a.title, b.title) }

private fun groupArtists(tracks: List<TrackEntity>): List<TrackGroup> =
    tracks.groupBy { it.artist }
        .map { (artist, list) ->
            val albumCount = list.map { it.albumId }.distinct().size
            TrackGroup(
                key = artist,
                title = artist,
                subtitle = "${alb(albumCount)} · ${skladeb(list.size)}",
                tracks = list.sortedWith(
                    compareBy<TrackEntity, String>(czechCollator) { it.album }
                        .thenComparing({ it.title }, czechCollator)
                ),
            )
        }
        .sortedWith { a, b -> czechCollator.compare(a.title, b.title) }

private fun groupFolders(tracks: List<TrackEntity>): List<TrackGroup> =
    tracks.groupBy { it.relativePath }
        .map { (path, list) ->
            TrackGroup(
                key = path,
                title = folderName(path),
                subtitle = "${path.trimEnd('/').ifBlank { "/" }} · ${skladeb(list.size)}",
                tracks = sortedByTitle(list),
            )
        }
        .sortedWith { a, b -> czechCollator.compare(a.title, b.title) }

private fun groupGenres(tracks: List<TrackEntity>): List<TrackGroup> {
    val byGenre = tracks.groupBy { Genre.of(it.genre) }
    val known = Genre.entries.mapNotNull { g ->
        val list = byGenre[g] ?: return@mapNotNull null
        val fromAudio = list.count { it.genreSource == GenreSource.AUDIO }
        TrackGroup(
            key = g.name,
            title = g.label,
            subtitle = skladeb(list.size) + if (fromAudio > 0) str(R.string.from_audio, fromAudio) else "",
            tracks = sortedByTitle(list),
        )
    }.sortedByDescending { it.tracks.size }
    val unknown = byGenre[null]?.let { list ->
        TrackGroup(
            key = "unknown",
            title = str(R.string.undetermined),
            subtitle = str(R.string.genre_unknown_sub, skladeb(list.size)),
            tracks = sortedByTitle(list),
        )
    }
    return known + listOfNotNull(unknown)
}

/** Klíč skupiny „Oblíbené“ mezi playlisty. */
private const val FAVORITES_KEY = "favorites"

/** Oblíbené + chytré + vlastní playlisty jako skupiny (ve skladbách jen ty, které jsou v knihovně). */
private fun groupPlaylists(
    tracks: List<TrackEntity>,
    p: cz.musicsquare.data.settings.Playlists,
    plays: Map<Long, cz.musicsquare.data.stats.TrackPlayCount>,
    addedOrder: List<Long>,
): List<TrackGroup> {
    val byId = tracks.associateBy { it.id }
    val fav = p.favorites.mapNotNull { byId[it] }
    return listOf(
        TrackGroup(FAVORITES_KEY, str(R.string.favorites), skladeb(fav.size), fav),
    ) + SmartPlaylist.entries.map { smart ->
        val list = smart.select(tracks, plays, addedOrder)
        TrackGroup(smart.key, str(smart.titleRes), skladeb(list.size), list)
    } + p.lists.map { pl ->
        val list = pl.trackIds.mapNotNull { byId[it] }
        TrackGroup(pl.id, pl.name, skladeb(list.size), list)
    }
}

private fun playlistIcon(key: String): androidx.compose.ui.graphics.vector.ImageVector = when (SmartPlaylist.of(key)) {
    SmartPlaylist.MostPlayed -> Icons.AutoMirrored.Filled.TrendingUp
    SmartPlaylist.LongUnplayed -> Icons.Filled.History
    SmartPlaylist.RecentlyAdded -> Icons.Filled.NewReleases
    null -> if (key == FAVORITES_KEY) Icons.Filled.Favorite else Icons.AutoMirrored.Filled.QueueMusic
}

private fun groupMoods(tracks: List<TrackEntity>): List<TrackGroup> {
    val byMood = tracks.groupBy { moodOf(it) }
    return Mood.entries.mapNotNull { mood ->
        val list = byMood[mood] ?: return@mapNotNull null
        // Uvnitř nálady řadíme od nejtypičtějších (nejblíže rohu / středu)
        val (cx, cy) = when (mood) {
            Mood.Exciting -> -0.8f to 0.8f
            Mood.Joyful -> 0.8f to 0.8f
            Mood.Balanced -> 0f to 0f
            Mood.Passionate -> -0.8f to -0.8f
            Mood.Calm -> 0.8f to -0.8f
        }
        TrackGroup(
            key = mood.name,
            title = mood.label,
            subtitle = "${mood.description} · ${skladeb(list.size)}",
            tracks = list.sortedBy { (it.moodX - cx) * (it.moodX - cx) + (it.moodY - cy) * (it.moodY - cy) },
            color = mood.color,
        )
    }
}

// ---------------------------------------------------------------------------
// Části obrazovky
// ---------------------------------------------------------------------------

@Composable
private fun LibraryHeader(
    allCount: Int,
    analyzedCount: Int,
    albumCount: Int,
    artistCount: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    onRescan: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onStats: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str(R.string.library), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${skladeb(allCount)} · ${alb(albumCount)} · ${plural(R.plurals.artists, artistCount)}" +
                        if (analyzedCount < allCount) str(R.string.analyzed_n, analyzedCount) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { shareInvite(context) }) {
                Icon(Icons.Filled.Share, contentDescription = str(R.string.invite_friend))
            }
            IconButton(onClick = onRescan) {
                Icon(Icons.Filled.Refresh, contentDescription = str(R.string.rescan))
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = str(R.string.settings))
            }
            var menuOpen by remember { mutableStateOf(false) }
            var showSupport by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = str(R.string.more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.eink_mode)) },
                        leadingIcon = {
                            Checkbox(checked = DisplayMode.eInk, onCheckedChange = null)
                        },
                        onClick = {
                            DisplayMode.changeEInk(!DisplayMode.eInk)
                            menuOpen = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.stats_title)) },
                        leadingIcon = { Icon(Icons.Filled.Equalizer, contentDescription = null) },
                        onClick = { menuOpen = false; onStats() },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.support_title)) },
                        leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                        onClick = { menuOpen = false; showSupport = true },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.help)) },
                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        onClick = { menuOpen = false; onHelp() },
                    )
                }
            }
            if (showSupport) {
                cz.musicsquare.ui.components.SupportDialog(onDismiss = { showSupport = false })
            }
        }
        cz.musicsquare.ui.components.SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = str(R.string.search_library),
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp, top = 8.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun PendingAnalysisCard(pending: Int, onAnalyze: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                str(R.string.pending_analysis, skladeb(pending)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = onAnalyze) { Text(str(R.string.analyze)) }
        }
    }
}

@Composable
private fun EmptyState(query: String, scanning: Boolean) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            when {
                query.isNotBlank() -> str(R.string.nothing_found_q, query)
                scanning -> str(R.string.scanning_music)
                else -> str(R.string.no_music)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlayButtons(tracks: List<TrackEntity>, onPlay: (List<TrackEntity>, Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onPlay(tracks, 0) }) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(str(R.string.play))
        }
        FilledTonalButton(onClick = { onPlay(tracks.shuffled(), 0) }) {
            Icon(Icons.Filled.Shuffle, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(str(R.string.shuffle_play))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TracksTab(
    tracks: List<TrackEntity>,
    rules: List<SortRule>,
    onRulesChange: (List<SortRule>) -> Unit,
    currentMediaId: String?,
    isPlaying: Boolean,
    onPlay: (List<TrackEntity>, Int) -> Unit,
) {
    val sorted = remember(tracks, rules) { tracks.sortedWith(buildComparator(rules)) }
    // Záhlaví podle prvního kritéria; souvislé úseky se stejným záhlavím
    val sections: List<Pair<String, List<IndexedValue<TrackEntity>>>> = remember(sorted, rules) {
        val primary = rules.first()
        val out = mutableListOf<Pair<String, MutableList<IndexedValue<TrackEntity>>>>()
        sorted.withIndex().forEach { iv ->
            val h = sectionOf(primary, iv.value) ?: ""
            if (out.isEmpty() || out.last().first != h) out += h to mutableListOf()
            out.last().second += iv
        }
        out
    }
    var showSort by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        item(key = "controls") {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PlayButtons(sorted, onPlay) }
                    IconButton(onClick = { showSort = !showSort }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = str(R.string.sorting))
                    }
                }
                // Souhrn aktuálního řazení
                Text(
                    str(R.string.sorted_by) + rules.joinToString(str(R.string.then)) {
                        it.key.label.lowercase() + if (it.descending) " ↓" else " ↑"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickableNoRipple { showSort = !showSort },
                )
                if (showSort) {
                    Text(
                        str(R.string.sort_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SortKey.entries.forEach { key ->
                            val pos = rules.indexOfFirst { it.key == key }
                            val rule = rules.getOrNull(pos)
                            FilterChip(
                                selected = rule != null,
                                onClick = { onRulesChange(toggleRule(rules, key)) },
                                label = {
                                    Text(
                                        if (rule == null) key.label
                                        else "${pos + 1}. ${key.label} ${if (rule.descending) "↓" else "↑"}"
                                    )
                                },
                            )
                        }
                        if (rules.size > 1 || rules.first() != SortRule(SortKey.Title, false)) {
                            AssistChip(
                                onClick = { onRulesChange(listOf(SortRule(SortKey.Title, false))) },
                                label = { Text(str(R.string.sort_default)) },
                            )
                        }
                    }
                }
            }
        }
        sections.forEachIndexed { si, (header, rows) ->
            if (header.isNotEmpty()) {
                stickyHeader(key = "h_${si}_$header") { SectionHeader(header) }
            }
            items(rows, key = { it.value.id }) { (index, t) ->
                TrackRow(
                    track = t,
                    isCurrent = currentMediaId == t.id.toString(),
                    isPlaying = isPlaying,
                    showAlbum = rules.first().key != SortKey.Album,
                    onClick = { onPlay(sorted, index) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupList(
    groups: List<TrackGroup>,
    showAvatar: Boolean = false,
    icon: Boolean = false,
    onOpen: (TrackGroup) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(groups, key = { it.key }) { g ->
            GroupRow(g, showAvatar = showAvatar, icon = icon, onClick = { onOpen(g) })
        }
    }
}

@Composable
private fun GroupRow(g: TrackGroup, showAvatar: Boolean, icon: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                g.color != null -> Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(g.color),
                )
                showAvatar -> Box(
                    Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        indexLetter(g.title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                icon -> Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Folder, contentDescription = null) }
                else -> Artwork(g.tracks.first().artworkUri, 48.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    g.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MoodList(moods: List<TrackGroup>, analyzedCount: Int, allCount: Int, onOpen: (TrackGroup) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Text(
                str(R.string.moods_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        items(moods, key = { it.key }) { g -> GroupRow(g, showAvatar = false, icon = false, onClick = { onOpen(g) }) }
        if (analyzedCount < allCount) {
            item {
                Text(
                    str(R.string.moods_pending, skladeb(allCount - analyzedCount)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupDetail(
    group: TrackGroup,
    isAlbum: Boolean,
    currentMediaId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlay: (List<TrackEntity>, Int) -> Unit,
    modifier: Modifier = Modifier,
    onHideFolder: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        item {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back_to_library))
                }
                Text(str(R.string.library), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                GroupActionsButton(group)
                if (onHideFolder != null) {
                    IconButton(onClick = onHideFolder) {
                        Icon(Icons.Filled.VisibilityOff, contentDescription = str(R.string.hide_folder))
                    }
                }
                if (isAlbum) {
                    var placeOpen by remember { mutableStateOf(false) }
                    IconButton(onClick = { placeOpen = true }) {
                        Icon(Icons.Filled.Category, contentDescription = str(R.string.place_title))
                    }
                    if (placeOpen) {
                        cz.musicsquare.ui.components.PlacementDialog(group.title, group.tracks.map { it.id }) { placeOpen = false }
                    }
                }
                if (isAlbum) {
                    val context = LocalContext.current
                    IconButton(onClick = { shareTracks(context, group.tracks.map { it.id }, group.title) }) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = str(R.string.send_album))
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (group.color != null) {
                    Box(Modifier.size(110.dp).clip(RoundedCornerShape(16.dp)).background(group.color))
                } else {
                    Artwork(group.tracks.first().artworkUri, 110.dp, corner = 16.dp)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        group.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${skladeb(group.tracks.size)} · ${totalDuration(group.tracks)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { Box(Modifier.padding(bottom = 8.dp)) { PlayButtons(group.tracks, onPlay) } }
        trackItems(group.tracks, currentMediaId, isPlaying, showAlbum = !isAlbum, onPlay = onPlay)
    }
}

private fun LazyListScope.trackItems(
    tracks: List<TrackEntity>,
    currentMediaId: String?,
    isPlaying: Boolean,
    showAlbum: Boolean,
    onPlay: (List<TrackEntity>, Int) -> Unit,
) {
    items(tracks.size, key = { tracks[it].id }) { i ->
        val t = tracks[i]
        TrackRow(
            track = t,
            isCurrent = currentMediaId == t.id.toString(),
            isPlaying = isPlaying,
            showAlbum = showAlbum,
            onClick = { onPlay(tracks, i) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: TrackEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showAlbum: Boolean,
    onClick: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
) {
    val container = cz.musicsquare.ui.components.rememberContainer()
    val playlistState by container.playlistStore.state.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artworkUri, 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (showAlbum) "${track.artist} · ${track.album}" else track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isCurrent && isPlaying) {
                Icon(Icons.Filled.Equalizer, contentDescription = str(R.string.playing), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatTime(track.durationMs),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = cz.musicsquare.ui.theme.MonoFontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (track.analyzed && !track.analysisFailed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (playlistState.isFavorite(track.id)) {
                            Icon(
                                Icons.Filled.Favorite,
                                contentDescription = str(R.string.favorite),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        if (track.bpm > 0) {
                            Text(
                                "${track.bpm.toInt()} BPM ",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = cz.musicsquare.ui.theme.MonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            Modifier.size(10.dp).clip(CircleShape).background(moodColor(track.moodX, track.moodY)),
                        )
                    }
                }
            }
            if (onMoveUp != null) {
                IconButton(onClick = onMoveUp) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = str(R.string.move_up), modifier = Modifier.size(20.dp))
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = str(R.string.more_options), modifier = Modifier.size(20.dp))
                }
                cz.musicsquare.ui.components.TrackActionsMenu(
                    expanded = menuOpen,
                    onDismiss = { menuOpen = false },
                    trackIds = listOf(track.id),
                    title = track.title,
                    onRemoveFromPlaylist = onRemoveFromPlaylist,
                )
            }
        }
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)

/** ⋮ u skupiny: Hrát další, Přidat do fronty, Přidat do playlistu (celé album, složka…). */
@Composable
private fun GroupActionsButton(group: TrackGroup) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = str(R.string.add_to_playlist))
        }
        cz.musicsquare.ui.components.TrackActionsMenu(
            expanded = open,
            onDismiss = { open = false },
            trackIds = group.tracks.map { it.id },
            title = group.title,
        )
    }
}

/** Záložka Playlisty: Oblíbené, vlastní playlisty a tlačítko pro nový. */
@Composable
private fun PlaylistsTab(groups: List<TrackGroup>, onOpen: (TrackGroup) -> Unit) {
    val container = cz.musicsquare.ui.components.rememberContainer()
    var createOpen by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(groups, key = { it.key }) { g ->
            Surface(onClick = { onOpen(g) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            playlistIcon(g.key),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            g.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            FilledTonalButton(onClick = { createOpen = true }, modifier = Modifier.padding(top = 12.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(str(R.string.playlist_new))
            }
        }
        item {
            Text(
                str(R.string.playlists_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
    if (createOpen) {
        cz.musicsquare.ui.components.NameDialog(
            title = str(R.string.playlist_new),
            initial = "",
            confirm = str(R.string.playlist_create),
            onDismiss = { createOpen = false },
        ) { container.playlistStore.create(it) }
    }
}

/** Detail playlistu (nebo Oblíbených): přehrát, přejmenovat, smazat, pořadí skladeb. */
@Composable
private fun PlaylistDetail(
    group: TrackGroup,
    currentMediaId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlay: (List<TrackEntity>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = cz.musicsquare.ui.components.rememberContainer()
    val store = container.playlistStore
    val isFavorites = group.key == FAVORITES_KEY
    // Chytré playlisty se skládají samy, nejde je přejmenovat, smazat ani přerovnat
    val isSmart = SmartPlaylist.of(group.key) != null
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        item {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back_to_library))
                }
                Text(str(R.string.lt_playlists), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (group.tracks.isNotEmpty()) GroupActionsButton(group)
                if (!isFavorites && !isSmart) {
                    IconButton(onClick = { renameOpen = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = str(R.string.rename))
                    }
                    IconButton(onClick = { deleteOpen = true }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = str(R.string.delete))
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(110.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        playlistIcon(group.key),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${skladeb(group.tracks.size)} · ${totalDuration(group.tracks)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (group.tracks.isEmpty()) {
            item {
                Text(
                    str(if (isSmart) R.string.smart_empty else if (isFavorites) R.string.favorites_empty else R.string.playlist_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        } else {
            item { Box(Modifier.padding(bottom = 8.dp)) { PlayButtons(group.tracks, onPlay) } }
            items(group.tracks.size, key = { group.tracks[it].id }) { i ->
                val t = group.tracks[i]
                TrackRow(
                    track = t,
                    isCurrent = currentMediaId == t.id.toString(),
                    isPlaying = isPlaying,
                    showAlbum = true,
                    onClick = { onPlay(group.tracks, i) },
                    onRemoveFromPlaylist = if (isSmart) null else ({
                        if (isFavorites) store.toggleFavorite(t.id) else store.remove(group.key, t.id)
                    }),
                    onMoveUp = if (!isFavorites && !isSmart && i > 0) ({ store.move(group.key, t.id, -1) }) else null,
                )
            }
        }
    }
    if (renameOpen) {
        cz.musicsquare.ui.components.NameDialog(
            title = str(R.string.rename),
            initial = group.title,
            confirm = str(R.string.rename),
            onDismiss = { renameOpen = false },
        ) { store.rename(group.key, it) }
    }
    if (deleteOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(str(R.string.playlist_delete_q, group.title)) },
            text = { Text(str(R.string.playlist_delete_desc)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { deleteOpen = false; store.delete(group.key); onBack() }) {
                    Text(str(R.string.delete))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deleteOpen = false }) { Text(str(R.string.cancel)) }
            },
        )
    }
}
