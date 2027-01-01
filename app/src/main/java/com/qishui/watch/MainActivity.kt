package com.qishui.watch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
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
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.state.SearchHistoryStore
import com.qishui.watch.ui.DownloadsScreen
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
    data object RoamingScenes : AppRoute
    data object ThemePicker : AppRoute
    data object Settings : AppRoute
}

private enum class NavTransitionKind {
    PUSH,
    POP,
    SWIPE_POP,
    FADE,
}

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

        LxSourceManager.init(this)
        LxTrackMatcher.init(this)
        LyricsSettingsStore.init(this)
        AppearanceSettingsStore.init(this)
        SearchHistoryStore.init(this)
        PlaybackManager.ensureConnected(this)

        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            val appearance by AppearanceSettingsStore.state.collectAsState()
            var coverSeedColor by remember { mutableStateOf<Color?>(null) }
            var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
            var coverFluidPalette by remember {
                mutableStateOf(DynamicColorExtractor.buildSixColorsFromSeed(Color(0xFFA7B6CB)))
            }

            val playingCoverFlow = remember {
                PlaybackManager.state.map { it.currentTrack?.cover.orEmpty() }.distinctUntilChanged()
            }
            val playingCover by playingCoverFlow.collectAsState(initial = "")

            LaunchedEffect(playingCover) {
                if (playingCover.isNotBlank()) {
                    val bmp = CoverImageCache.loadBitmap(playingCover, 96)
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
                        onExitApp = {
                            // 退出界面回到表盘，后台 MediaSessionService 继续无缝播歌
                            finish()
                        },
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
        if (pagerState.isScrollInProgress) {
            show = true
        } else {
            show = true
            delay(1100L)
            show = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (show) 0.92f else 0f,
        animationSpec = tween(durationMillis = if (show) 120 else 320),
        label = "auto_hide_page_ind",
    )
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

    /**
     * 路由核验 + 380ms 防连弹 `popRoute`：
     * 彻底杜绝 Wear OS 系统边缘返回与页面内右滑手势同时触发导致“一返回连退两层直跳主页”！
     */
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
                if (pls.ok) {
                    LibraryStateStore.myPlaylists = pls.playlists
                    LibraryStateStore.myPlaylistsLoaded = true
                }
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

    // 子页面返回：严格只退一层（受 380ms 防双弹保护）
    BackHandler(enabled = backStack.size > 1) {
        if (currentRoute == AppRoute.NowPlayingOverlay && overlayPagerState.currentPage == 1) {
            scope.launch { overlayPagerState.animateScrollToPage(0) }
        } else {
            popRoute(expectedRoute = currentRoute, fromSwipe = false)
        }
    }

    // 顶层三屏返回逻辑（彻底修复卡死无法退出应用！）：
    // - 仅在 Page 2（歌词页）拦截返回 -> 回到 Page 1（播控）
    // - 在 Page 1（播控）和 Page 0（浏览）绝不拦截返回 -> 右滑边缘返回或按实体返回键直接平滑退出应用到表盘！
    BackHandler(enabled = backStack.size == 1 && currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 2) {
        scope.launch { topPagerState.animateScrollToPage(1) }
    }

    val isPlayerSurface = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage != 0) ||
        currentRoute == AppRoute.NowPlayingOverlay

    val showTopTimeText = currentRoute !is AppRoute.Boot &&
        currentRoute !is AppRoute.BootError &&
        currentRoute != AppRoute.PlayerVolume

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
            // 旗舰级 Wear OS MD3 Expressive 方向景深过渡动画（前进缩放浮入 / 返回景深退场 / 滑动无感衔接）
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    when (transitionKind) {
                        NavTransitionKind.PUSH -> {
                            (scaleIn(
                                initialScale = 0.90f,
                                animationSpec = tween(250, easing = ExpressiveDecelEasing),
                            ) + slideInHorizontally(
                                animationSpec = tween(250, easing = ExpressiveDecelEasing),
                            ) { it / 6 } + fadeIn(tween(200))) togetherWith
                                (scaleOut(
                                    targetScale = 0.92f,
                                    animationSpec = tween(210, easing = ExpressiveDecelEasing),
                                ) + slideOutHorizontally(
                                    animationSpec = tween(210, easing = ExpressiveDecelEasing),
                                ) { -it / 9 } + fadeOut(tween(160)))
                        }

                        NavTransitionKind.POP -> {
                            (scaleIn(
                                initialScale = 0.92f,
                                animationSpec = tween(230, easing = ExpressiveDecelEasing),
                            ) + slideInHorizontally(
                                animationSpec = tween(230, easing = ExpressiveDecelEasing),
                            ) { -it / 7 } + fadeIn(tween(190))) togetherWith
                                (scaleOut(
                                    targetScale = 0.92f,
                                    animationSpec = tween(200, easing = ExpressiveDecelEasing),
                                ) + slideOutHorizontally(
                                    animationSpec = tween(200, easing = ExpressiveDecelEasing),
                                ) { it / 4 } + fadeOut(tween(150)))
                        }

                        NavTransitionKind.SWIPE_POP -> {
                            (scaleIn(
                                initialScale = 0.95f,
                                animationSpec = tween(190, easing = ExpressiveDecelEasing),
                            ) + fadeIn(tween(160))) togetherWith fadeOut(tween(70))
                        }

                        NavTransitionKind.FADE -> {
                            fadeIn(tween(200)) togetherWith fadeOut(tween(140))
                        }
                    }
                },
                label = "app_route_transition",
            ) { route ->
                when (route) {
                    AppRoute.Boot -> {
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "汽水手表",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    is AppRoute.BootError -> {
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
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
                        // 在最左页（Page 0 浏览页）向右滑动直接跟手平滑退出应用到表盘！
                        WatchSwipeDismissContainer(
                            edgeOnly = false,
                            enabled = topPagerState.currentPage == 0,
                            onDismiss = onExitApp,
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (topPagerState.currentPage == 0) {
                                    WearPageSurfaceBackdrop()
                                } else if (appearance.fluidBackgroundEnabled) {
                                    FluidCoverBackground(
                                        palette = effectivePalette,
                                        transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                        transitionDirection = playbackState.lastSkipDirection,
                                        isPlaying = playbackState.isPlaying,
                                        brightness = if (topPagerState.currentPage == 2) 0.84f else 0.82f,
                                    )
                                } else {
                                    WearArtworkBackdrop(
                                        bitmap = coverBitmap,
                                        scrimAlpha = 0.84f,
                                    )
                                }

                                HorizontalPagerScaffold(
                                    pagerState = topPagerState,
                                    pageIndicator = { AutoHidingPageIndicator(pagerState = topPagerState) },
                                ) {
                                    HorizontalPager(state = topPagerState) { page ->
                                        AnimatedPage(pageIndex = page, pagerState = topPagerState) {
                                            when (page) {
                                                0 -> WearBrowseHomeScreen(
                                                    account = account,
                                                    isLoggedIn = isLoggedIn,
                                                    onOpenNowPlaying = {
                                                        scope.launch { topPagerState.animateScrollToPage(1) }
                                                    },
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
                                                    onOpenLibrary = {
                                                        scope.launch { topPagerState.animateScrollToPage(0) }
                                                    },
                                                    onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                                )

                                                else -> WearRippleLyricsPage(
                                                    lyrics = playbackState.lyrics,
                                                    lyricsLoading = playbackState.lyricsLoading,
                                                    isPlaying = playbackState.isPlaying,
                                                    isPageActive = topPagerState.currentPage == 2,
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
                            edgeOnly = false,
                            enabled = overlayPagerState.currentPage == 0,
                            onDismiss = { popRoute(expectedRoute = AppRoute.NowPlayingOverlay, fromSwipe = true) },
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (appearance.fluidBackgroundEnabled) {
                                    FluidCoverBackground(
                                        palette = effectivePalette,
                                        transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                        transitionDirection = playbackState.lastSkipDirection,
                                        isPlaying = playbackState.isPlaying,
                                        brightness = if (overlayPagerState.currentPage == 1) 0.84f else 0.82f,
                                    )
                                } else {
                                    WearArtworkBackdrop(
                                        bitmap = coverBitmap,
                                        scrimAlpha = 0.84f,
                                    )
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
                                                    lyrics = playbackState.lyrics,
                                                    lyricsLoading = playbackState.lyricsLoading,
                                                    isPlaying = playbackState.isPlaying,
                                                    isPageActive = overlayPagerState.currentPage == 1,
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

                    AppRoute.QrLogin -> {
                        QrLoginScreen(
                            onLoginSuccess = {
                                isLoggedIn = true
                                scope.launch(Dispatchers.IO) {
                                    val acct = NativeBridge.getAccountInfo()
                                    if (acct.ok && acct.loggedIn) account = acct
                                }
                                popRoute(expectedRoute = AppRoute.QrLogin)
                            },
                        )
                    }

                    AppRoute.Playlists -> {
                        QishuiPlaylistsScreen(
                            account = account,
                            onOpenPlaylist = { pl -> pushRoute(AppRoute.PlaylistDetail(pl)) },
                            onBack = { popRoute(expectedRoute = AppRoute.Playlists, fromSwipe = true) },
                        )
                    }

                    is AppRoute.PlaylistDetail -> {
                        TrackListScreen(
                            playlist = route.playlist,
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                openNowPlayingPreservingStack()
                            },
                            onBack = { popRoute(expectedRoute = route, fromSwipe = true) },
                        )
                    }

                    AppRoute.Search -> {
                        SearchScreen(
                            isEmbeddedLeftPage = false,
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                openNowPlayingPreservingStack()
                            },
                            onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                            onBack = { popRoute(expectedRoute = AppRoute.Search, fromSwipe = true) },
                        )
                    }

                    AppRoute.LocalAudio -> {
                        LocalAudioScreen(
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                openNowPlayingPreservingStack()
                            },
                            onBack = { popRoute(expectedRoute = AppRoute.LocalAudio, fromSwipe = true) },
                        )
                    }

                    AppRoute.Downloads -> {
                        DownloadsScreen(
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                openNowPlayingPreservingStack()
                            },
                            onBack = { popRoute(expectedRoute = AppRoute.Downloads, fromSwipe = true) },
                        )
                    }

                    AppRoute.Queue -> {
                        QueueScreen(onBack = { popRoute(expectedRoute = AppRoute.Queue, fromSwipe = true) })
                    }

                    AppRoute.LxSources -> {
                        LxSourceScreen(
                            onOpenLocalFileBrowser = { pushRoute(AppRoute.LocalFileBrowser) },
                            onOpenQrImport = { pushRoute(AppRoute.LxImportQr) },
                            onBack = { popRoute(expectedRoute = AppRoute.LxSources, fromSwipe = true) },
                        )
                    }

                    AppRoute.LocalFileBrowser -> {
                        LocalFileBrowserScreen(onBack = { popRoute(expectedRoute = AppRoute.LocalFileBrowser, fromSwipe = true) })
                    }

                    AppRoute.LxImportQr -> {
                        LxImportQrScreen(onBack = { popRoute(expectedRoute = AppRoute.LxImportQr, fromSwipe = true) })
                    }

                    AppRoute.PlayerVolume -> {
                        PlayerVolumeScreen(onBack = { popRoute(expectedRoute = AppRoute.PlayerVolume, fromSwipe = true) })
                    }

                    AppRoute.PlayerOptions -> {
                        PlayerOptionsScreen(
                            qualityKey = qualityKey,
                            signerModeKey = signerModeKey,
                            onQualityChanged = { newQ ->
                                qualityKey = newQ
                                PlaybackManager.preferredQualityKey = newQ
                            },
                            onOpenSongDetail = { pushRoute(AppRoute.SongDetail) },
                            onOpenSeekSpeed = { pushRoute(AppRoute.SeekSpeed) },
                            onOpenSleepTimer = { pushRoute(AppRoute.SleepTimer) },
                            onOpenSourceSwitch = { pushRoute(AppRoute.SourceSwitch) },
                            onOpenQueue = { pushRoute(AppRoute.Queue) },
                            onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                            onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                            onBack = { popRoute(expectedRoute = AppRoute.PlayerOptions, fromSwipe = true) },
                        )
                    }

                    AppRoute.SongDetail -> {
                        SongDetailScreen(
                            onOpenSourceSwitch = { pushRoute(AppRoute.SourceSwitch) },
                            onBack = { popRoute(expectedRoute = AppRoute.SongDetail, fromSwipe = true) },
                        )
                    }

                    AppRoute.SourceSwitch -> {
                        SourceSwitchScreen(
                            onSelectedAndPop = { popRoute(expectedRoute = AppRoute.SourceSwitch) },
                            onBack = { popRoute(expectedRoute = AppRoute.SourceSwitch, fromSwipe = true) },
                        )
                    }

                    AppRoute.SeekSpeed -> {
                        PlaybackSeekSpeedScreen(onBack = { popRoute(expectedRoute = AppRoute.SeekSpeed, fromSwipe = true) })
                    }

                    AppRoute.SleepTimer -> {
                        SleepTimerScreen(onBack = { popRoute(expectedRoute = AppRoute.SleepTimer, fromSwipe = true) })
                    }

                    AppRoute.LyricsSettings -> {
                        LyricsSettingsScreen(onBack = { popRoute(expectedRoute = AppRoute.LyricsSettings, fromSwipe = true) })
                    }

                    AppRoute.RoamingScenes -> {
                        RoamingSceneScreen(
                            selectedScene = LibraryStateStore.selectedRoamingScene,
                            onSelectScene = { scene ->
                                LibraryStateStore.selectedRoamingScene = scene
                                PlaybackManager.startRoaming(scene)
                                openNowPlayingPreservingStack()
                            },
                            onBack = { popRoute(expectedRoute = AppRoute.RoamingScenes, fromSwipe = true) },
                        )
                    }

                    AppRoute.ThemePicker -> {
                        ThemePickerScreen(
                            selectedPreset = currentPreset,
                            onSelectPreset = onSelectPreset,
                            onBack = { popRoute(expectedRoute = AppRoute.ThemePicker, fromSwipe = true) },
                        )
                    }

                    AppRoute.Settings -> {
                        SettingsScreen(
                            account = account,
                            isLoggedIn = isLoggedIn,
                            engineInfo = engineInfo,
                            signShort = signShort,
                            currentPreset = currentPreset,
                            qualityKey = qualityKey,
                            signerModeKey = signerModeKey,
                            onPreferencesChanged = { newQ, newS ->
                                qualityKey = newQ
                                signerModeKey = newS
                                PlaybackManager.preferredQualityKey = newQ
                            },
                            onOpenThemePicker = { pushRoute(AppRoute.ThemePicker) },
                            onOpenDownloads = { pushRoute(AppRoute.Downloads) },
                            onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                            onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                            onOpenQrLogin = { pushRoute(AppRoute.QrLogin) },
                            onAccountRefreshed = { acct -> account = acct },
                            onLoggedOut = {
                                account = null
                                isLoggedIn = false
                                popToBrowse()
                            },
                            onBack = { popRoute(expectedRoute = AppRoute.Settings, fromSwipe = true) },
                        )
                    }
                }
            }
        }
    }
}

private fun readSigningSha256Prefix(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val signingInfo = pkgInfo.signingInfo
        val certBytes = signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            ?: signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
            ?: return@runCatching "未知"
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        digest.joinToString(separator = "") { b -> "%02X".format(b) }.take(12)
    }.getOrDefault("读取失败")
}
