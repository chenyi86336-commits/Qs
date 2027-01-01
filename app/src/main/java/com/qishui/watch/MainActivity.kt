package com.qishui.watch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AnimatedPage
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.HorizontalPageIndicator
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.lx.LxTrackMatcher
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.CustomFontStore
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.state.SearchHistoryStore
import com.qishui.watch.ui.AudioEngineScreen
import com.qishui.watch.ui.CustomFontScreen
import com.qishui.watch.ui.DownloadsScreen
import com.qishui.watch.ui.ListeningStatsScreen
import com.qishui.watch.ui.LocalAudioScreen
import com.qishui.watch.ui.LocalFileBrowserScreen
import com.qishui.watch.ui.LxImportQrScreen
import com.qishui.watch.ui.LxNowPlayingPage
import com.qishui.watch.ui.LxSourceScreen
import com.qishui.watch.ui.LyricsSettingsScreen
import com.qishui.watch.ui.PlaybackSeekSpeedScreen
import com.qishui.watch.ui.PlayerOptionsScreen
import com.qishui.watch.ui.PlayerVolumeScreen
import com.qishui.watch.ui.QrLoginScreen
import com.qishui.watch.ui.QishuiPlaylistsScreen
import com.qishui.watch.ui.QueueScreen
import com.qishui.watch.ui.RoamingSceneScreen
import com.qishui.watch.ui.SearchScreen
import com.qishui.watch.ui.SettingsScreen
import com.qishui.watch.ui.SleepTimerScreen
import com.qishui.watch.ui.SongDetailScreen
import com.qishui.watch.ui.SourceSwitchScreen
import com.qishui.watch.ui.ThemePickerScreen
import com.qishui.watch.ui.TrackListScreen
import com.qishui.watch.ui.WearBrowseHomeScreen
import com.qishui.watch.ui.WearRippleLyricsPage
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.LocalSharedCoverBackdrop
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearArtworkBackdrop
import com.qishui.watch.ui.components.WearCurvedTimeText
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.QishuiWatchTheme
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.theme.ThemeStore
import com.qishui.watch.ui.util.CoverImageCache
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface AppRoute {
    data object Boot : AppRoute
    data class BootError(val message: String) : AppRoute
    data object TopLevel : AppRoute
    data object NowPlayingOverlay : AppRoute
    data object QrLogin : AppRoute
    data object Playlists : AppRoute
    data class PlaylistDetail(val playlist: PlaylistItem) : AppRoute
    data object Search : AppRoute
    data object LocalAudio : AppRoute
    data object Downloads : AppRoute
    data object Queue : AppRoute
    data object LxSources : AppRoute
    data object LocalFileBrowser : AppRoute
    data object LxImportQr : AppRoute
    data object PlayerVolume : AppRoute
    data object PlayerOptions : AppRoute
    data object SongDetail : AppRoute
    data object SourceSwitch : AppRoute
    data object SeekSpeed : AppRoute
    data object SleepTimer : AppRoute
    data object LyricsSettings : AppRoute
    data object AudioEngine : AppRoute
    data object ListeningStats : AppRoute
    data object CustomFont : AppRoute
    data object RoamingScenes : AppRoute
    data object ThemePicker : AppRoute
    data object Settings : AppRoute
}

private enum class NavTransitionKind { PUSH, POP, SWIPE_POP, FADE }

private val ExpressiveDecelEasing = CubicBezierEasing(0.18f, 0.0f, 0.0f, 1.0f)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }

        AudioFxController.init(this)
        LxSourceManager.init(this)
        LxTrackMatcher.init(this)
        LyricsSettingsStore.init(this)
        AppearanceSettingsStore.init(this)
        SearchHistoryStore.init(this)
        ListeningStatsStore.init(this)
        CustomFontStore.init(this)
        PlaybackManager.ensureConnected(this)

        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            val appearance by AppearanceSettingsStore.state.collectAsState()
            val fontState by CustomFontStore.state.collectAsState()

            DisposableEffect(appearance.aodDimModeEnabled) {
                if (appearance.aodDimModeEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }

            var coverSeedColor by remember { mutableStateOf<Color?>(null) }
            var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
            var coverFluidPalette by remember {
                mutableStateOf(DynamicColorExtractor.buildSixColorsFromSeed(Color(0xFF9FB8FF)))
            }

            val playingCoverFlow = remember {
                PlaybackManager.state.map { it.currentTrack?.cover.orEmpty() }.distinctUntilChanged()
            }
            val playingCover by playingCoverFlow.collectAsState(initial = "")

            LaunchedEffect(playingCover, appearance.hdCoverCacheEnabled) {
                if (playingCover.isNotBlank()) {
                    val targetPx = if (appearance.hdCoverCacheEnabled) 180 else 96
                    val bmp = CoverImageCache.loadBitmap(playingCover, targetPx)
                    if (bmp != null) {
                        val (seed, sixPalette) = withContext(Dispatchers.Default) {
                            val pal = DynamicColorExtractor.extractSixColorPalette(bmp, currentPreset.previewPrimary)
                            DynamicColorExtractor.normalizeAmoledAccent(pal.first()) to pal
                        }
                        coverBitmap = bmp
                        coverFluidPalette = sixPalette
                        coverSeedColor = seed
                    }
                } else {
                    if (coverBitmap != null) delay(400L)
                    coverBitmap = null
                    coverSeedColor = null
                    coverFluidPalette = DynamicColorExtractor.buildSixColorsFromSeed(currentPreset.previewPrimary)
                }
            }

            QishuiWatchTheme(
                preset = currentPreset,
                coverColorsEnabled = appearance.coverColorsEnabled,
                coverSeedColor = coverSeedColor,
                customFontFamily = fontState.activeFamily,
            ) {
                CompositionLocalProvider(
                    LocalSharedCoverBackdrop provides (coverBitmap.takeIf { appearance.shareBackground }),
                ) {
                    QishuiWatchApp(
                        dataDir = dataDir,
                        signShort = signShort,
                        currentPreset = currentPreset,
                        coverBitmap = coverBitmap,
                        fluidPalette = coverFluidPalette,
                        onSelectPreset = { newPreset ->
                            currentPreset = newPreset
                            ThemeStore.savePreset(this@MainActivity, newPreset)
                            if (!appearance.coverColorsEnabled || coverBitmap == null) {
                                coverFluidPalette = DynamicColorExtractor.buildSixColorsFromSeed(newPreset.previewPrimary)
                            }
                        },
                        onExitApp = { finish() },
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoHidingPageIndicator(pagerState: PagerState) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.isScrollInProgress, pagerState.currentPage) {
        show = true
        if (!pagerState.isScrollInProgress) {
            delay(1100L)
            show = false
        }
    }
    val alpha by animateFloatAsState(if (show) 0.92f else 0f, tween(if (show) 120 else 320), label = "auto_hide_page_ind")
    if (alpha > 0.01f) {
        Box(modifier = Modifier.graphicsLayer { this.alpha = alpha }) {
            HorizontalPageIndicator(pagerState = pagerState)
        }
    }
}

@Composable
private fun QishuiWatchApp(
    dataDir: String,
    signShort: String,
    currentPreset: ThemePreset,
    coverBitmap: Bitmap?,
    fluidPalette: List<Color>,
    onSelectPreset: (ThemePreset) -> Unit,
    onExitApp: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()
    val appearance by AppearanceSettingsStore.state.collectAsState()

    var backStack by remember { mutableStateOf<List<AppRoute>>(listOf(AppRoute.Boot)) }
    var transitionKind by remember { mutableStateOf(NavTransitionKind.FADE) }
    var lastPopUptimeMs by remember { mutableLongStateOf(0L) }
    val currentRoute = backStack.lastOrNull() ?: AppRoute.TopLevel

    val topPagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    val overlayPagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    var engineInfo by remember { mutableStateOf<EngineInitResult?>(null) }
    var account by remember { mutableStateOf<AccountInfo?>(null) }
    var isLoggedIn by remember { mutableStateOf(false) }
    var qualityKey by remember { mutableStateOf("high") }
    var signerModeKey by remember { mutableStateOf("dual") }
    var bootAttempt by remember { mutableIntStateOf(0) }

    fun pushRoute(route: AppRoute) {
        if (backStack.lastOrNull() == route) return
        transitionKind = NavTransitionKind.PUSH
        backStack = backStack + route
    }

    fun popRoute(expectedRoute: AppRoute? = null, fromSwipe: Boolean = false) {
        if (backStack.size <= 1) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPopUptimeMs < 380L) return
        if (expectedRoute != null && backStack.lastOrNull() != expectedRoute) return
        lastPopUptimeMs = now
        transitionKind = if (fromSwipe) NavTransitionKind.SWIPE_POP else NavTransitionKind.POP
        backStack = backStack.dropLast(1)
    }

    fun openNowPlayingPreservingStack() {
        scope.launch { overlayPagerState.scrollToPage(0) }
        if (backStack.lastOrNull() != AppRoute.NowPlayingOverlay) {
            transitionKind = NavTransitionKind.PUSH
            backStack = backStack + AppRoute.NowPlayingOverlay
        }
    }

    fun popToBrowse() {
        transitionKind = NavTransitionKind.POP
        backStack = listOf(AppRoute.TopLevel)
        scope.launch { topPagerState.animateScrollToPage(0) }
    }

    LaunchedEffect(bootAttempt) {
        transitionKind = NavTransitionKind.FADE
        backStack = listOf(AppRoute.Boot)
        val initRes = withContext(Dispatchers.IO) { NativeBridge.initEngine(dataDir) }
        engineInfo = initRes
        if (!initRes.ok) {
            backStack = listOf(AppRoute.BootError(initRes.error.ifBlank { "32 位引擎初始化失败" }))
            return@LaunchedEffect
        }
        qualityKey = initRes.quality
        signerModeKey = initRes.signerMode
        PlaybackManager.preferredQualityKey = initRes.quality
        isLoggedIn = initRes.loggedIn
        DownloadManager.refresh()

        if (initRes.loggedIn) {
            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
            if (acct.ok && acct.loggedIn) account = acct
            scope.launch(Dispatchers.IO) {
                val pls = NativeBridge.getMyPlaylists("", 30)
                if (pls.ok) { LibraryStateStore.myPlaylists = pls.playlists; LibraryStateStore.myPlaylistsLoaded = true }
            }
        }
        transitionKind = NavTransitionKind.FADE
        backStack = listOf(AppRoute.TopLevel)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val isViewingLyrics = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 2) ||
        (currentRoute == AppRoute.NowPlayingOverlay && overlayPagerState.currentPage == 1)
    val isViewingPlayer = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 1) ||
        (currentRoute == AppRoute.NowPlayingOverlay && overlayPagerState.currentPage == 0) ||
        currentRoute == AppRoute.SeekSpeed

    LaunchedEffect(lifecycleOwner, playbackState.isPlaying, playbackState.currentIndex, isViewingLyrics, isViewingPlayer) {
        if (!isViewingLyrics && !isViewingPlayer) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                PlaybackManager.syncPosition()
                val intervalMs = when {
                    isViewingLyrics && playbackState.isPlaying -> 140L
                    isViewingPlayer && playbackState.isPlaying -> 350L
                    else -> 800L
                }
                delay(intervalMs)
            }
        }
    }

    BackHandler(enabled = backStack.size > 1) {
        if (currentRoute == AppRoute.NowPlayingOverlay && overlayPagerState.currentPage == 1) {
            scope.launch { overlayPagerState.animateScrollToPage(0) }
        } else {
            popRoute(expectedRoute = currentRoute, fromSwipe = false)
        }
    }

    BackHandler(enabled = backStack.size == 1 && currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 2) {
        scope.launch { topPagerState.animateScrollToPage(1) }
    }

    val isPlayerSurface = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage != 0) ||
        currentRoute == AppRoute.NowPlayingOverlay
    val showTopTimeText = currentRoute !is AppRoute.Boot && currentRoute !is AppRoute.BootError && currentRoute != AppRoute.PlayerVolume

    val fluidEnabledNow = appearance.fluidBackgroundEnabled && !appearance.powerSaverEnabled

    AppScaffold(
        timeText = {
            if (showTopTimeText) {
                WearCurvedTimeText(
                    showBatteryPercent = appearance.showBatteryPercent,
                    transparentBackground = isPlayerSurface,
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    val use3dFlip = appearance.flip3dAnimationEnabled && !appearance.powerSaverEnabled
                    when (transitionKind) {
                        NavTransitionKind.PUSH -> {
                            if (use3dFlip) {
                                (scaleIn(
                                    animationSpec = tween(280, easing = ExpressiveDecelEasing),
                                    initialScale = 0.84f,
                                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                                ) +
                                    slideInHorizontally(tween(280, easing = ExpressiveDecelEasing)) { it / 3 } +
                                    fadeIn(tween(200))) togetherWith
                                    (scaleOut(
                                        animationSpec = tween(220, easing = ExpressiveDecelEasing),
                                        targetScale = 0.86f,
                                        transformOrigin = TransformOrigin(0.5f, 0.5f),
                                    ) +
                                        slideOutHorizontally(tween(220, easing = ExpressiveDecelEasing)) { -it / 4 } +
                                        fadeOut(tween(160)))
                            } else {
                                (scaleIn(
                                    animationSpec = tween(250, easing = ExpressiveDecelEasing),
                                    initialScale = 0.90f,
                                ) +
                                    slideInHorizontally(tween(250, easing = ExpressiveDecelEasing)) { it / 6 } +
                                    fadeIn(tween(200))) togetherWith
                                    (scaleOut(
                                        animationSpec = tween(210, easing = ExpressiveDecelEasing),
                                        targetScale = 0.92f,
                                    ) +
                                        slideOutHorizontally(tween(210, easing = ExpressiveDecelEasing)) { -it / 9 } +
                                        fadeOut(tween(160)))
                            }
                        }

                        NavTransitionKind.POP -> {
                            (scaleIn(
                                animationSpec = tween(230, easing = ExpressiveDecelEasing),
                                initialScale = 0.92f,
                            ) +
                                slideInHorizontally(tween(230, easing = ExpressiveDecelEasing)) { -it / 7 } +
                                fadeIn(tween(190))) togetherWith
                                (scaleOut(
                                    animationSpec = tween(200, easing = ExpressiveDecelEasing),
                                    targetScale = 0.92f,
                                ) +
                                    slideOutHorizontally(tween(200, easing = ExpressiveDecelEasing)) { it / 4 } +
                                    fadeOut(tween(150)))
                        }

                        NavTransitionKind.SWIPE_POP -> {
                            (scaleIn(
                                animationSpec = tween(190, easing = ExpressiveDecelEasing),
                                initialScale = 0.95f,
                            ) + fadeIn(tween(160))) togetherWith fadeOut(tween(70))
                        }

                        NavTransitionKind.FADE -> fadeIn(tween(200)) togetherWith fadeOut(tween(140))
                    }
                },
                label = "app_route_transition",
            ) { route ->
                when (route) {
                    AppRoute.Boot -> {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(text = "汽水手表", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is AppRoute.BootError -> {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("启动失败", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                Text(route.message, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                Button(onClick = { bootAttempt += 1 }) { Text("重试") }
                            }
                        }
                    }

                    AppRoute.TopLevel -> {
                        val topPrimaryColor = MaterialTheme.colorScheme.primary
                        val effectivePalette = remember(fluidPalette, topPrimaryColor) {
                            if (fluidPalette.size >= 6) fluidPalette else DynamicColorExtractor.buildSixColorsFromSeed(topPrimaryColor)
                        }
                        WatchSwipeDismissContainer(edgeOnly = false, enabled = topPagerState.currentPage == 0, onDismiss = onExitApp) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (topPagerState.currentPage == 0) {
                                    WearPageSurfaceBackdrop()
                                } else if (fluidEnabledNow) {
                                    FluidCoverBackground(
                                        palette = effectivePalette,
                                        transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                        transitionDirection = playbackState.lastSkipDirection,
                                        isPlaying = playbackState.isPlaying,
                                        brightness = if (topPagerState.currentPage == 2) 0.84f else 0.82f,
                                    )
                                } else {
                                    WearArtworkBackdrop(bitmap = coverBitmap, scrimAlpha = 0.86f)
                                }

                                HorizontalPagerScaffold(
                                    pagerState = topPagerState,
                                    pageIndicator = { AutoHidingPageIndicator(pagerState = topPagerState) },
                                ) {
                                    HorizontalPager(state = topPagerState) { page ->
                                        AnimatedPage(pageIndex = page, pagerState = topPagerState) {
                                            when (page) {
                                                0 -> WearBrowseHomeScreen(
                                                    account = account, isLoggedIn = isLoggedIn,
                                                    onOpenNowPlaying = { scope.launch { topPagerState.animateScrollToPage(1) } },
                                                    onOpenDiscoverSearch = { pushRoute(AppRoute.Search) },
                                                    onOpenPlaylists = { pushRoute(AppRoute.Playlists) },
                                                    onStartRoaming = {
                                                        PlaybackManager.startRoaming(LibraryStateStore.selectedRoamingScene)
                                                        scope.launch { topPagerState.animateScrollToPage(1) }
                                                    },
                                                    onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                                    onOpenLocalAudio = { pushRoute(AppRoute.LocalAudio) },
                                                    onOpenDownloads = { pushRoute(AppRoute.Downloads) },
                                                    onOpenQueue = { pushRoute(AppRoute.Queue) },
                                                    onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                                                    onOpenLocalFilePicker = { pushRoute(AppRoute.LocalFileBrowser) },
                                                    onOpenSettings = { pushRoute(AppRoute.Settings) },
                                                    onOpenQrLogin = { pushRoute(AppRoute.QrLogin) },
                                                )

                                                1 -> LxNowPlayingPage(
                                                    state = playbackState,
                                                    isPageActive = topPagerState.currentPage == 1,
                                                    onOpenVolume = { pushRoute(AppRoute.PlayerVolume) },
                                                    onOpenMore = { pushRoute(AppRoute.PlayerOptions) },
                                                    onOpenSongDetail = { pushRoute(AppRoute.SongDetail) },
                                                    onOpenLibrary = { scope.launch { topPagerState.animateScrollToPage(0) } },
                                                    onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                                )

                                                else -> WearRippleLyricsPage(
                                                    lyrics = playbackState.lyrics, lyricsLoading = playbackState.lyricsLoading,
                                                    isPlaying = playbackState.isPlaying, isPageActive = topPagerState.currentPage == 2,
                                                    onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                                                    onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AppRoute.NowPlayingOverlay -> {
                        val overlayPrimaryColor = MaterialTheme.colorScheme.primary
                        val effectivePalette = remember(fluidPalette, overlayPrimaryColor) {
                            if (fluidPalette.size >= 6) fluidPalette else DynamicColorExtractor.buildSixColorsFromSeed(overlayPrimaryColor)
                        }
                        WatchSwipeDismissContainer(
                            edgeOnly = false, enabled = overlayPagerState.currentPage == 0,
                            onDismiss = { popRoute(expectedRoute = AppRoute.NowPlayingOverlay, fromSwipe = true) },
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (fluidEnabledNow) {
                                    FluidCoverBackground(
                                        palette = effectivePalette,
                                        transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                        transitionDirection = playbackState.lastSkipDirection,
                                        isPlaying = playbackState.isPlaying,
                                        brightness = if (overlayPagerState.currentPage == 1) 0.84f else 0.82f,
                                    )
                                } else {
                                    WearArtworkBackdrop(bitmap = coverBitmap, scrimAlpha = 0.86f)
                                }

                                HorizontalPagerScaffold(
                                    pagerState = overlayPagerState,
                                    pageIndicator = { AutoHidingPageIndicator(pagerState = overlayPagerState) },
                                ) {
                                    HorizontalPager(state = overlayPagerState) { page ->
                                        AnimatedPage(pageIndex = page, pagerState = overlayPagerState) {
                                            when (page) {
                                                0 -> LxNowPlayingPage(
                                                    state = playbackState,
                                                    isPageActive = overlayPagerState.currentPage == 0,
                                                    onOpenVolume = { pushRoute(AppRoute.PlayerVolume) },
                                                    onOpenMore = { pushRoute(AppRoute.PlayerOptions) },
                                                    onOpenSongDetail = { pushRoute(AppRoute.SongDetail) },
                                                    onOpenLibrary = { popRoute(expectedRoute = AppRoute.NowPlayingOverlay) },
                                                    onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                                )

                                                else -> WearRippleLyricsPage(
                                                    lyrics = playbackState.lyrics, lyricsLoading = playbackState.lyricsLoading,
                                                    isPlaying = playbackState.isPlaying, isPageActive = overlayPagerState.currentPage == 1,
                                                    onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                                                    onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AppRoute.QrLogin -> QrLoginScreen(onLoginSuccess = {
                        isLoggedIn = true
                        scope.launch(Dispatchers.IO) {
                            val acct = NativeBridge.getAccountInfo()
                            if (acct.ok && acct.loggedIn) account = acct
                        }
                        popRoute(expectedRoute = AppRoute.QrLogin)
                    })

                    AppRoute.Playlists -> QishuiPlaylistsScreen(account, { pushRoute(AppRoute.PlaylistDetail(it)) }, { popRoute(AppRoute.Playlists, true) })

                    is AppRoute.PlaylistDetail -> TrackListScreen(
                        playlist = route.playlist,
                        onPlayTrack = { list, idx -> PlaybackManager.playQueue(list, idx); openNowPlayingPreservingStack() },
                        onBack = { popRoute(route, true) },
                    )

                    AppRoute.Search -> SearchScreen(
                        isEmbeddedLeftPage = false,
                        onPlayTrack = { list, idx -> PlaybackManager.playQueue(list, idx); openNowPlayingPreservingStack() },
                        onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                        onBack = { popRoute(AppRoute.Search, true) },
                    )

                    AppRoute.LocalAudio -> LocalAudioScreen(
                        onPlayTrack = { list, idx -> PlaybackManager.playQueue(list, idx); openNowPlayingPreservingStack() },
                        onBack = { popRoute(AppRoute.LocalAudio, true) },
                    )

                    AppRoute.Downloads -> DownloadsScreen(
                        onPlayTrack = { list, idx -> PlaybackManager.playQueue(list, idx); openNowPlayingPreservingStack() },
                        onBack = { popRoute(AppRoute.Downloads, true) },
                    )

                    AppRoute.Queue -> QueueScreen { popRoute(AppRoute.Queue, true) }

                    AppRoute.LxSources -> LxSourceScreen(
                        onOpenLocalFileBrowser = { pushRoute(AppRoute.LocalFileBrowser) },
                        onOpenQrImport = { pushRoute(AppRoute.LxImportQr) },
                        onBack = { popRoute(AppRoute.LxSources, true) },
                    )

                    AppRoute.LocalFileBrowser -> LocalFileBrowserScreen { popRoute(AppRoute.LocalFileBrowser, true) }
                    AppRoute.LxImportQr -> LxImportQrScreen { popRoute(AppRoute.LxImportQr, true) }
                    AppRoute.PlayerVolume -> PlayerVolumeScreen { popRoute(AppRoute.PlayerVolume, true) }

                    AppRoute.PlayerOptions -> PlayerOptionsScreen(
                        qualityKey = qualityKey, signerModeKey = signerModeKey,
                        onQualityChanged = { newQ -> qualityKey = newQ; PlaybackManager.preferredQualityKey = newQ },
                        onOpenSongDetail = { pushRoute(AppRoute.SongDetail) },
                        onOpenSeekSpeed = { pushRoute(AppRoute.SeekSpeed) },
                        onOpenSleepTimer = { pushRoute(AppRoute.SleepTimer) },
                        onOpenSourceSwitch = { pushRoute(AppRoute.SourceSwitch) },
                        onOpenQueue = { pushRoute(AppRoute.Queue) },
                        onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                        onOpenAudioEngine = { pushRoute(AppRoute.AudioEngine) },
                        onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                        onBack = { popRoute(AppRoute.PlayerOptions, true) },
                    )

                    AppRoute.SongDetail -> SongDetailScreen({ pushRoute(AppRoute.SourceSwitch) }, { popRoute(AppRoute.SongDetail, true) })
                    AppRoute.SourceSwitch -> SourceSwitchScreen({ popRoute(AppRoute.SourceSwitch) }, { popRoute(AppRoute.SourceSwitch, true) })
                    AppRoute.SeekSpeed -> PlaybackSeekSpeedScreen { popRoute(AppRoute.SeekSpeed, true) }
                    AppRoute.SleepTimer -> SleepTimerScreen { popRoute(AppRoute.SleepTimer, true) }
                    AppRoute.LyricsSettings -> LyricsSettingsScreen { popRoute(AppRoute.LyricsSettings, true) }
                    AppRoute.AudioEngine -> AudioEngineScreen { popRoute(AppRoute.AudioEngine, true) }
                    AppRoute.ListeningStats -> ListeningStatsScreen { popRoute(AppRoute.ListeningStats, true) }
                    AppRoute.CustomFont -> CustomFontScreen { popRoute(AppRoute.CustomFont, true) }

                    AppRoute.RoamingScenes -> RoamingSceneScreen(
                        selectedScene = LibraryStateStore.selectedRoamingScene,
                        onSelectScene = { scene ->
                            LibraryStateStore.selectedRoamingScene = scene
                            PlaybackManager.startRoaming(scene)
                            openNowPlayingPreservingStack()
                        },
                        onBack = { popRoute(AppRoute.RoamingScenes, true) },
                    )

                    AppRoute.ThemePicker -> ThemePickerScreen(currentPreset, onSelectPreset) { popRoute(AppRoute.ThemePicker, true) }

                    AppRoute.Settings -> SettingsScreen(
                        account = account, isLoggedIn = isLoggedIn, engineInfo = engineInfo, signShort = signShort,
                        currentPreset = currentPreset, qualityKey = qualityKey, signerModeKey = signerModeKey,
                        onPreferencesChanged = { newQ, newS -> qualityKey = newQ; signerModeKey = newS; PlaybackManager.preferredQualityKey = newQ },
                        onOpenThemePicker = { pushRoute(AppRoute.ThemePicker) },
                        onOpenDownloads = { pushRoute(AppRoute.Downloads) },
                        onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                        onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                        onOpenAudioEngine = { pushRoute(AppRoute.AudioEngine) },
                        onOpenListeningStats = { pushRoute(AppRoute.ListeningStats) },
                        onOpenCustomFont = { pushRoute(AppRoute.CustomFont) },
                        onOpenQrLogin = { pushRoute(AppRoute.QrLogin) },
                        onAccountRefreshed = { account = it },
                        onLoggedOut = { account = null; isLoggedIn = false; popToBrowse() },
                        onBack = { popRoute(AppRoute.Settings, true) },
                    )
                }
            }
        }
    }
}

private fun readSigningSha256Prefix(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val signingInfo = pkgInfo.signingInfo
        val certBytes = signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            ?: signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
            ?: return@runCatching "未知"
        MessageDigest.getInstance("SHA-256").digest(certBytes).joinToString("") { "%02X".format(it) }.take(12)
    }.getOrDefault("读取失败")
}
