package cz.musicsquare

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cz.musicsquare.ui.theme.DisplayMode
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cz.musicsquare.ui.EqualizerViewModel
import cz.musicsquare.ui.MainViewModel
import cz.musicsquare.ui.appViewModel
import cz.musicsquare.ui.components.PermissionScreen
import cz.musicsquare.ui.components.UpdatePrompt
import cz.musicsquare.ui.equalizer.EqualizerScreen
import cz.musicsquare.ui.library.LibraryScreen
import cz.musicsquare.ui.radio.RadioScreen
import cz.musicsquare.ui.radio.RadioViewModel
import cz.musicsquare.ui.nas.NasScreen
import cz.musicsquare.ui.nas.NasViewModel
import cz.musicsquare.ui.player.FullPlayerScreen
import cz.musicsquare.ui.player.MiniPlayer
import cz.musicsquare.ui.player.rememberTrackDeleter
import cz.musicsquare.playback.trackIdOf
import cz.musicsquare.data.db.isFullyAnalyzed
import cz.musicsquare.ui.square.MusicSquareScreen
import cz.musicsquare.ui.theme.MusicSquareTheme
import cz.musicsquare.ui.theme.LocalAppColors
import cz.musicsquare.ui.theme.isLightLook
import androidx.compose.material3.HorizontalDivider

class MainActivity : ComponentActivity() {
    companion object {
        /** Ťuknutí na ikonu budíku ve stavovém řádku: otevřít nastavení budíku. */
        const val ACTION_OPEN_ALARM = "cz.musicsquare.OPEN_ALARM"
        /** Ťuknutí na widget: otevřít přehrávač. */
        const val ACTION_OPEN_PLAYER = "cz.musicsquare.OPEN_PLAYER"
        val pendingRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_ALARM) pendingRoute.value = "alarm"
        if (intent.action == ACTION_OPEN_PLAYER) pendingRoute.value = "player"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_ALARM) pendingRoute.value = "alarm"
        if (intent?.action == ACTION_OPEN_PLAYER) pendingRoute.value = "player"
        DisplayMode.init(this)
        // Dokončí dříve zaplacené příspěvky (např. čekající platbu), jinak by je Google po třech dnech vrátil
        if (!BuildConfig.SELF_UPDATE) (application as MusicSquareApp).container.billing.start()
        setContent {
            val eInk = DisplayMode.eInk
            // Světlý motiv (e-ink nebo nový světlý styl) potřebuje tmavé ikony ve stavovém řádku
            val light = isLightLook()
            LaunchedEffect(eInk, light) {
                if (eInk) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.BLACK),
                        navigationBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.BLACK),
                    )
                } else if (light) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                    )
                }
            }
            MusicSquareTheme {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    AppRoot()
                    UpdatePrompt()
                }
            }
        }
    }
}

private val audioPermission: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private enum class Tab(val route: String, val labelRes: Int, val icon: ImageVector) {
    Square("square", R.string.tab_square, Icons.Filled.GridView),
    Library("library", R.string.tab_library, Icons.Filled.LibraryMusic),
    Radio("radio", R.string.tab_radio, Icons.Filled.Radio),
    Equalizer("equalizer", R.string.tab_equalizer, Icons.Filled.Equalizer);

    val label: String get() = str(labelRes)
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasPermission = result[audioPermission] == true ||
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        askedOnce = true
    }
    val request = {
        val perms = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        launcher.launch(perms.toTypedArray())
    }

    if (!hasPermission) {
        PermissionScreen(
            permanentlyDenied = askedOnce,
            onRequest = request,
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
        )
        LaunchedEffect(Unit) { if (!askedOnce) request() }
        // Po návratu z nastavení znovu zkontrolujeme oprávnění
        LaunchedEffect(askedOnce) {
            while (!hasPermission) {
                kotlinx.coroutines.delay(1000)
                hasPermission = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
            }
        }
        return
    }

    MainScaffold()
}

@Composable
private fun MainScaffold() {
    val vm: MainViewModel = appViewModel { MainViewModel(it) }
    val eqVm: EqualizerViewModel = appViewModel { EqualizerViewModel(it) }
    val appContainer = cz.musicsquare.ui.components.rememberContainer()
    val onboardingDone by appContainer.appPrefs.onboardingDone.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.onPermissionGranted() }

    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val filtered by vm.filteredTracks.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val scan by vm.scanState.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val selected by vm.selectedPoint.collectAsStateWithLifecycle()
    val selectedPath by vm.selectedPath.collectAsStateWithLifecycle()

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val snackbar = remember { SnackbarHostState() }

    // Přímé posílání (varianta 2): tlačítko Poslat nastaví požadavek, tady otevřeme obrazovku
    val sendRequest by cz.musicsquare.share.SendRouter.request.collectAsStateWithLifecycle()
    LaunchedEffect(sendRequest) {
        if (sendRequest != null && route != "send") nav.navigate("send")
    }

    val pendingRoute by MainActivity.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { nav.navigate(it); MainActivity.pendingRoute.value = null }
    }

    LaunchedEffect(player.error) {
        player.error?.let {
            snackbar.showSnackbar(it)
            vm.clearError()
        }
    }

    val navigateTo: (Tab) -> Unit = { tab ->
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
      val wide = maxWidth >= 600.dp
      Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (route != "player") {
                Column {
                    MiniPlayer(
                        state = player,
                        onOpen = { nav.navigate("player") },
                        onToggle = vm::togglePlay,
                        onNext = vm::next,
                    )
                    if (!wide) {
                        // Nový styl: lišta oddělená jemnou linkou jako v GTW-35
                        if (LocalAppColors.current.newStyle) {
                            HorizontalDivider(thickness = 1.dp, color = LocalAppColors.current.line)
                        }
                        NavigationBar(tonalElevation = 0.dp) {
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = route == tab.route,
                                    onClick = { navigateTo(tab) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
      Row(Modifier.padding(padding).fillMaxSize()) {
        if (wide && route != "player") {
            NavigationRail {
                Spacer(Modifier.height(12.dp))
                Tab.entries.forEach { tab ->
                    NavigationRailItem(
                        selected = route == tab.route,
                        onClick = { navigateTo(tab) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        }
        NavHost(
            navController = nav,
            startDestination = Tab.Square.route,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = if (wide) 1200.dp else Dp.Unspecified),
        ) {
            composable(Tab.Square.route) {
                val kind by vm.squareKind.collectAsStateWithLifecycle()
                MusicSquareScreen(
                    tracks = tracks,
                    scanState = scan,
                    selected = selected,
                    kind = kind,
                    onKindChange = vm::selectSquare,
                    onPick = vm::playMood,
                    onAnalyze = vm::rescan,
                    onHelp = { nav.navigate("help") },
                    selectedPath = selectedPath,
                    onPickPath = vm::playMoodPath,
                )
            }
            composable(Tab.Library.route) {
                val libContext = LocalContext.current
                LibraryScreen(
                    allCount = tracks.size,
                    analyzedCount = tracks.count { it.isFullyAnalyzed },
                    tracks = filtered,
                    query = query,
                    onQueryChange = { vm.query.value = it },
                    scanState = scan,
                    currentMediaId = player.mediaId,
                    isPlaying = player.isPlaying,
                    onPlay = vm::playFromList,
                    onRescan = vm::rescan,
                    nasContent = {
                        val nasVm: NasViewModel = appViewModel { NasViewModel(it) }
                        NasScreen(
                            nasVm, currentMediaId = player.mediaId, isPlaying = player.isPlaying,
                            onHelp = { topic -> nav.navigate("help?topic=$topic") },
                        )
                    },
                    onHelp = { nav.navigate("help") },
                    onSettings = { nav.navigate("settings") },
                    onStats = { nav.navigate("stats") },
                    onHideFolder = { path ->
                        vm.hideFolder(path)
                        android.widget.Toast.makeText(libContext, cz.musicsquare.str(R.string.hidden_toast), android.widget.Toast.LENGTH_LONG).show()
                    },
                )
            }
            composable("settings") {
                cz.musicsquare.ui.settings.SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onReceive = { nav.navigate("receive") },
                    onHelp = { nav.navigate("help?topic=send") },
                    onAlarm = { nav.navigate("alarm") },
                    onStats = { nav.navigate("stats") },
                )
            }
            composable("stats") {
                cz.musicsquare.ui.stats.StatsScreen(onBack = { nav.popBackStack() })
            }
            composable("receive") {
                cz.musicsquare.ui.settings.TransferScreen(request = null, onBack = { nav.popBackStack() })
            }
            composable("send") {
                val request = remember { cz.musicsquare.share.SendRouter.request.value }
                LaunchedEffect(Unit) { cz.musicsquare.share.SendRouter.request.value = null }
                cz.musicsquare.ui.settings.TransferScreen(request = request, onBack = { nav.popBackStack() })
            }
            composable("alarm") {
                cz.musicsquare.ui.settings.AlarmScreen(tracks = tracks, onBack = { nav.popBackStack() })
            }
            composable(Tab.Radio.route) {
                val radioVm: RadioViewModel = appViewModel { RadioViewModel(it) }
                RadioScreen(radioVm)
            }
            composable(Tab.Equalizer.route) {
                EqualizerScreen(eqVm)
            }
            composable(
                "help?topic={topic}",
                arguments = listOf(androidx.navigation.navArgument("topic") { nullable = true; defaultValue = null }),
            ) { entry ->
                cz.musicsquare.ui.help.HelpScreen(
                    initialTopic = entry.arguments?.getString("topic"),
                    onBack = { nav.popBackStack() },
                )
            }
            composable("player") {
                val deleteTrack = rememberTrackDeleter(onDeleted = vm::onTrackDeleted)
                val shareContext = LocalContext.current
                FullPlayerScreen(
                    state = player,
                    onClose = { nav.popBackStack() },
                    onToggle = vm::togglePlay,
                    onNext = vm::next,
                    onPrevious = vm::previous,
                    onSeek = vm::seekTo,
                    onShuffle = vm::toggleShuffle,
                    onRepeat = vm::cycleRepeat,
                    onDelete = {
                        trackIdOf(player.mediaId)?.let { id -> deleteTrack(id, player.title) }
                    },
                    onHide = {
                        trackIdOf(player.mediaId)?.let { id ->
                            vm.hideTrack(id, player.title)
                            android.widget.Toast.makeText(shareContext, cz.musicsquare.str(R.string.hidden_toast), android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    onShare = {
                        trackIdOf(player.mediaId)?.let { id ->
                            cz.musicsquare.ui.components.shareTracks(shareContext, listOf(id), player.title)
                        }
                    },
                    onSleepTimer = vm::setSleepTimer,
                    onSleepAtEndOfTrack = vm::setSleepAtEndOfTrack,
                    onSpeedChange = vm::setPlaybackSpeed,
                    onToggleLoop = vm::toggleAbLoop,
                    onClearLoop = vm::clearAbLoop,
                )
            }
        }
      }
    }
    }
    if (!onboardingDone) {
        cz.musicsquare.ui.components.OnboardingDialog(
            onFinish = { appContainer.appPrefs.completeOnboarding() },
        )
    } else if (route != "player" && !BuildConfig.SELF_UPDATE) {
        // Výzva k hodnocení jen ve verzi z Google Play (APK z GitHubu v obchodě není)
        cz.musicsquare.ui.components.RatingPromptHost()
    }
}
