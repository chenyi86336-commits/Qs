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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import com.qishui.watch.state.DownloadUiTracker
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.state.MotionLevel
import com.qishui.watch.state.PowerSaverStore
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
import com.qishui.watch.ui.PowerSaverScreen
import com.qishui.watch.ui.QrLoginScreen
import com.qishui.watch.ui.QishuiPlaylistsScreen
import com.qishui.watch.ui.QueueScreen
import com.qishui.watch.ui.RoamingSceneScreen
import com.qishui.watch.ui.SearchScreen
import com.qishui.watch.ui.SettingsScreen
import com.qishui.watch.ui.SleepTimerScreen
import com.qishui.watch.ui.SourceSwitchScreen
import com.qishui.watch.ui.ThemePickerScreen
import com.qishui.watch.ui.TrackListScreen
import com.qishui.watch.ui.WearBrowseHomeScreen
import com.qishui.watch.ui.WearRippleLyricsPage
import com.qishui.watch.ui.components.AmbientDimOverlay
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.LocalOverlayBlockingFocus
import com.qishui.watch.ui.components.LocalSharedCoverBackdrop
import com.qishui.watch.ui.components.MotionTokens
import com.qishui.watch.ui.components.SharedCoverFlightHost
import com.qishui.watch.ui.components.SharedCoverFlightOverlay
import com.qishui.watch.ui.components.VectorMusicNoteIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearArtworkBackdrop
import com.qishui.watch.ui.components.WearCurvedTimeText
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearPillToastOverlay
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.QishuiWatchTheme
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.theme.ThemeStore
import com.qishui.watch.ui.util.CoverImageCache
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
    data object SourceSwitch : AppRoute
    data object SeekSpeed : AppRoute
    data object SleepTimer : AppRoute
    data object LyricsSettings : AppRoute
    data object AudioEngine : AppRoute
    data object ListeningStats : AppRoute
    data object CustomFont : AppRoute
    data object RoamingScenes : AppRoute
    data object ThemePicker : AppRoute
    data object PowerSaver : AppRoute
    data object Settings : AppRoute
}

private enum class NavTransitionKind { PUSH, POP, SWIPE_POP, FADE }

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
        PowerSaverStore.init(this)
        SearchHistoryStore.init(this)
        ListeningStatsStore.init(this)
        CustomFontStore.init(this)
        DownloadUiTracker.ensureObserving()
        PlaybackManager.ensureConnected(this)

        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            val appearance by AppearanceSettingsStore.state.collectAsState()
            val power by PowerSaverStore.state.collectAsState()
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
            val effectivePowerSaver = power.isEffectivePowerSaver

            LaunchedEffect(playingCover, appearance.hdCoverCacheEnabled, effectivePowerSaver) {
                if (playingCover.isNotBlank()) {
                    val targetPx = if (appearance.hdCoverCacheEnabled && !effectivePowerSaver) 180 else 96
                    val bmp = CoverImageCache.loadBitmap(playingCover, targetPx)
                    if (bmp != null) {
                        coverBitmap = bmp
                        val cached = DynamicColorExtractor.getCachedPalette(playingCover)
                        if (cached != null) {
                            coverSeedColor = cached.first
                            coverFluidPalette = cached.second
                        } else if (!effectivePowerSaver) {
                            val (seed, sixPalette) = withContext(Dispatchers.Default) {
                                val pal = DynamicColorExtractor.extractSixColorPalette(bmp, currentPreset.previewPrimary)
                                DynamicColorExtractor.normalizeAmoledAccent(pal.first()) to pal
                            }
                            DynamicColorExtractor.putCachedPalette(playingCover, seed, sixPalette)
                            coverFluidPalette = sixPalette
                            coverSeedColor = seed
                        }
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
                    LocalSharedCoverBackdrop provides (coverBitmap.takeIf { appearance.shareBackground && !effectivePowerSaver }),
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
private fun BrandedSplashView() {
    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(modifier = Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val baseR = size.minDimension * 0.42f
                    val amp = size.minDimension * 0.036f
                    val p = Path()
                    val steps = 120
                    for (i in 0..steps) {
                        val theta = -PI / 2.0 + (i.toDouble() / steps) * 2.0 * PI
                        val r = baseR + amp * cos(theta * 12.0).toFloat()
                        val x = c.x + r * cos(theta).toFloat()
                        val y = c.y + r * sin(theta).toFloat()
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    p.close()
                    drawPath(p, color = scheme.primaryContainer)
                }
                VectorMusicNoteIcon(color = scheme.primary, size = 24.dp)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = "汽水手表", color = scheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(3.dp))
            Text(text = "正在唤醒音频引擎", color = scheme.onSurfaceVariant, fontSize = 10.sp)
            Spacer(modifier = Modifier.height(8.dp))
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun AutoHidingNamedPageIndicator(pagerState: PagerState, pageNames: List<String>) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.isScrollInProgress, pagerState.currentPage) {
        show = true
        if (!pagerState.isScrollInProgress) {
            delay(1200L)
            show = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (show) 0.94f else 0f,
        animationSpec = tween(if (show) MotionTokens.PAGE_IND_IN_MS else MotionTokens.PAGE_IND_OUT_MS),
        label = "auto_hide_page_ind",
    )
    val scheme = MaterialTheme.colorScheme
    if (alpha > 0.01f) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer { this.alpha = alpha },
        ) {
            val name = pageNames.getOrNull(pagerState.currentPage).orEmpty()
            if (name.isNotBlank()) {
                Text(
                    text = name,
                    color = scheme.onSurface,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.88f))
                        .padding(horizontal = 8.dp, vertical = 1.dp),
                )
            }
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
    val power by PowerSaverStore.state.collectAsState()

    var backStack by remember { mutableStateOf<List<AppRoute>>(listOf(AppRoute.Boot)) }
    var transitionKind by remember { mutableStateOf(NavTransitionKind.FADE) }
    var lastPopUptimeMs by remember { mutableLongStateOf(0L) }
    val currentRoute = backStack.lastOrNull() ?: AppRoute.TopLevel

    // 当 NowPlayingOverlay 位于栈顶时，将底层列表路由保活于下方（保留精确像素滚动位置 + 右滑返回真实露底 + 共享元素精准落回原行！）
    val isNowPlayingOverlayTop = currentRoute == AppRoute.NowPlayingOverlay
    val baseRoute = if (isNowPlayingOverlayTop) {
        backStack.dropLast(1).lastOrNull() ?: AppRoute.TopLevel
    } else {
        currentRoute
    }

    val initialTopPage = remember { if (PlaybackManager.state.value.currentTrack != null) 1 else 0 }
    val topPagerState = rememberPagerState(initialPage = initialTopPage, pageCount = { 3 })
    val overlayPagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    var coldStartLandingSettled by remember { mutableStateOf(false) }

    var engineInfo by remember { mutableStateOf<EngineInitResult?>(null) }
    var account by remember { mutableStateOf<AccountInfo?>(null) }
    var isLoggedIn by remember { mutableStateOf(false) }
    var qualityKey by remember { mutableStateOf("high") }
    var signerModeKey by remember { mutableStateOf("dual") }
    var bootAttempt by remember { mutableIntStateOf(0) }

    var lastTouchUptimeMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var ambientDimActive by remember { mutableStateOf(false) }

    val effectivePowerSaver = power.isEffectivePowerSaver
    val isPlayerSurface = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage != 0) || isNowPlayingOverlayTop

    LaunchedEffect(appearance.aodDimModeEnabled, isPlayerSurface, lastTouchUptimeMs) {
        if (!appearance.aodDimModeEnabled || !isPlayerSurface) {
            ambientDimActive = false
            return@LaunchedEffect
        }
        ambientDimActive = false
        delay(15_000L)
        if (SystemClock.uptimeMillis() - lastTouchUptimeMs >= 14_500L) {
            ambientDimActive = true
        }
    }

    LaunchedEffect(topPagerState.isScrollInProgress) {
        if (topPagerState.isScrollInProgress) coldStartLandingSettled = true
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.TopLevel && !coldStartLandingSettled) {
            delay(2500L)
            coldStartLandingSettled = true
        }
    }

    LaunchedEffect(currentRoute, playbackState.currentTrack?.id, coldStartLandingSettled) {
        if (!coldStartLandingSettled && currentRoute == AppRoute.TopLevel && playbackState.currentTrack != null) {
            coldStartLandingSettled = true
            if (topPagerState.currentPage == 0) topPagerState.scrollToPage(1)
        }
    }

    LaunchedEffect(topPagerState.currentPage) {
        if (!appearance.onboardingHintDismissed && topPagerState.currentPage != initialTopPage) {
            AppearanceSettingsStore.update { it.copy(onboardingHintDismissed = true) }
        }
    }

    fun pushRoute(route: AppRoute) {
        if (backStack.lastOrNull() == route) return
        coldStartLandingSettled = true
        transitionKind = NavTransitionKind.PUSH
        backStack = backStack + route
    }

    fun popRoute(expectedRoute: AppRoute? = null, fromSwipe: Boolean = false) {
        if (backStack.size <= 1) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPopUptimeMs < 380L) return
        if (expectedRoute != null && backStack.lastOrNull() != expectedRoute) return
        lastPopUptimeMs = now
        val poppingOverlay = backStack.lastOrNull() == AppRoute.NowPlayingOverlay
        if (poppingOverlay) {
            val activeId = PlaybackManager.state.value.currentTrack?.id.orEmpty()
            SharedCoverFlightHost.startExitFlight(activeId, coverBitmap, enabled = !effectivePowerSaver)
        }
        transitionKind = if (fromSwipe) NavTransitionKind.SWIPE_POP else NavTransitionKind.POP
        backStack = backStack.dropLast(1)
    }

    fun openNowPlayingPreservingStack(trackId: String) {
        coldStartLandingSettled = true
        scope.launch { overlayPagerState.scrollToPage(0) }
        SharedCoverFlightHost.startEnterFlight(trackId, coverBitmap, enabled = !effectivePowerSaver)
        if (backStack.lastOrNull() != AppRoute.NowPlayingOverlay) {
            transitionKind = NavTransitionKind.PUSH
            backStack = backStack + AppRoute.NowPlayingOverlay
        }
    }

    fun popToBrowse() {
        coldStartLandingSettled = true
        transitionKind = NavTransitionKind.POP
        backStack = listOf(AppRoute.TopLevel)
        scope.launch { topPagerState.animateScrollToPage(0) }
    }

    LaunchedEffect(bootAttempt) {
        coldStartLandingSettled = false
        transitionKind = NavTransitionKind.FADE
        backStack = listOf(AppRoute.Boot)
        val initRes = withContext(Dispatchers.IO) { NativeBridge.initEngine(dataDir) }
        engineInfo = initRes
        if (!initRes.ok) {
            backStack = listOf(AppRoute.BootError(initRes.error.ifBlank { "引擎未能就绪" }))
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
        if (PlaybackManager.state.value.currentTrack != null) {
            coldStartLandingSettled = true
            topPagerState.scrollToPage(1)
        } else {
            topPagerState.scrollToPage(0)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val isViewingLyrics = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 2) ||
        (isNowPlayingOverlayTop && overlayPagerState.currentPage == 1)
    val isViewingPlayer = (currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 1) ||
        (isNowPlayingOverlayTop && overlayPagerState.currentPage == 0) ||
        currentRoute == AppRoute.SeekSpeed

    LaunchedEffect(lifecycleOwner, playbackState.isPlaying, playbackState.currentIndex, isViewingLyrics, isViewingPlayer, ambientDimActive) {
        if (!isViewingLyrics && !isViewingPlayer) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                PlaybackManager.syncPosition()
                val intervalMs = when {
                    ambientDimActive -> 1200L
                    isViewingLyrics && playbackState.isPlaying -> 140L
                    isViewingPlayer && playbackState.isPlaying -> 350L
                    else -> 800L
                }
                delay(intervalMs)
            }
        }
    }

    BackHandler(enabled = ambientDimActive) {
        ambientDimActive = false
        lastTouchUptimeMs = SystemClock.uptimeMillis()
    }

    BackHandler(enabled = !ambientDimActive && backStack.size > 1) {
        if (isNowPlayingOverlayTop && overlayPagerState.currentPage == 1) {
            scope.launch { overlayPagerState.animateScrollToPage(0) }
        } else {
            popRoute(expectedRoute = currentRoute, fromSwipe = false)
        }
    }

    BackHandler(enabled = !ambientDimActive && backStack.size == 1 && currentRoute == AppRoute.TopLevel && topPagerState.currentPage == 2) {
        scope.launch { topPagerState.animateScrollToPage(1) }
    }

    val showTopTimeText = !ambientDimActive && currentRoute !is AppRoute.Boot && currentRoute !is AppRoute.BootError && currentRoute != AppRoute.PlayerVolume
    val fluidEnabledNow = appearance.fluidBackgroundEnabled && !effectivePowerSaver
    val effectiveMotionLevel = if (effectivePowerSaver) MotionLevel.LOW else appearance.motionLevel

    AppScaffold(
        timeText = {
            if (showTopTimeText) {
                WearCurvedTimeText(
                    showBatteryPercent = appearance.showBatteryPercent || effectivePowerSaver,
                    transparentBackground = isPlayerSurface,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(appearance.aodDimModeEnabled) {
                    if (!appearance.aodDimModeEnabled) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(pass = PointerEventPass.Initial)
                            lastTouchUptimeMs = SystemClock.uptimeMillis()
                        }
                    }
                },
        ) {
            // 1. 底层路由层（当 NowPlayingOverlay 打开时，通过 LocalOverlayBlockingFocus 暂停底层表圈抢焦，同时完整保留滚动位置）
            CompositionLocalProvider(LocalOverlayBlockingFocus provides (isNowPlayingOverlayTop || ambientDimActive)) {
                AnimatedContent(
                    targetState = baseRoute,
                    transitionSpec = {
                        if (effectiveMotionLevel == MotionLevel.LOW || transitionKind == NavTransitionKind.FADE) {
                            fadeIn(tween(MotionTokens.NAV_FADE_MS)) togetherWith fadeOut(tween(MotionTokens.FAST_FADE_MS))
                        } else {
                            when (transitionKind) {
                                NavTransitionKind.PUSH -> {
                                    val useFlip = effectiveMotionLevel == MotionLevel.HIGH || appearance.flip3dAnimationEnabled
                                    if (useFlip) {
                                        (scaleIn(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_PUSH_MS), initialScale = 0.84f, transformOrigin = TransformOrigin(0.5f, 0.5f)) +
                                            slideInHorizontally(MotionTokens.decelTween(MotionTokens.NAV_PUSH_MS)) { it / 3 } + fadeIn(tween(MotionTokens.NAV_FADE_IN_MS))) togetherWith
                                            (scaleOut(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_PUSH_OUT_MS), targetScale = 0.86f, transformOrigin = TransformOrigin(0.5f, 0.5f)) +
                                                slideOutHorizontally(MotionTokens.decelTween(MotionTokens.NAV_PUSH_OUT_MS)) { -it / 4 } + fadeOut(tween(MotionTokens.NAV_FADE_OUT_MS)))
                                    } else {
                                        (scaleIn(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_PUSH_MS), initialScale = 0.90f) +
                                            slideInHorizontally(MotionTokens.decelTween(MotionTokens.NAV_PUSH_MS)) { it / 6 } + fadeIn(tween(MotionTokens.NAV_FADE_IN_MS))) togetherWith
                                            (scaleOut(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_PUSH_STD_OUT_MS), targetScale = 0.92f) +
                                                slideOutHorizontally(MotionTokens.decelTween(MotionTokens.NAV_PUSH_STD_OUT_MS)) { -it / 9 } + fadeOut(tween(MotionTokens.NAV_FADE_OUT_MS)))
                                    }
                                }
                                NavTransitionKind.POP -> {
                                    (scaleIn(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_POP_MS), initialScale = 0.92f) +
                                        slideInHorizontally(MotionTokens.decelTween(MotionTokens.NAV_POP_MS)) { -it / 7 } + fadeIn(tween(MotionTokens.NAV_POP_FADE_IN_MS))) togetherWith
                                        (scaleOut(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_POP_OUT_MS), targetScale = 0.92f) +
                                            slideOutHorizontally(MotionTokens.decelTween(MotionTokens.NAV_POP_OUT_MS)) { it / 4 } + fadeOut(tween(MotionTokens.NAV_POP_FADE_OUT_MS)))
                                }
                                NavTransitionKind.SWIPE_POP -> {
                                    (scaleIn(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_SWIPE_SETTLE_MS), initialScale = 0.95f) + fadeIn(tween(MotionTokens.NAV_FADE_OUT_MS))) togetherWith fadeOut(tween(MotionTokens.QUICK_EXIT_MS))
                                }
                                NavTransitionKind.FADE -> fadeIn(tween(MotionTokens.NAV_FADE_MS)) togetherWith fadeOut(tween(MotionTokens.FAST_FADE_MS))
                            }
                        }
                    },
                    label = "app_base_route_transition",
                ) { route ->
                    when (route) {
                        AppRoute.Boot -> BrandedSplashView()

                        is AppRoute.BootError -> {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("启动遇到问题", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                    Text("本地音频引擎未能就绪，请重试", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                    Button(onClick = { bootAttempt += 1 }) { Text("重新启动") }
                                }
                            }
                        }

                        AppRoute.TopLevel, AppRoute.NowPlayingOverlay -> {
                            val topPrimaryColor = MaterialTheme.colorScheme.primary
                            val effectivePalette = remember(fluidPalette, topPrimaryColor) {
                                if (fluidPalette.size >= 6) fluidPalette else DynamicColorExtractor.buildSixColorsFromSeed(topPrimaryColor)
                            }
                            WatchSwipeDismissContainer(edgeOnly = false, enabled = topPagerState.currentPage == 0, onDismiss = onExitApp) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    val bgMode = when {
                                        topPagerState.currentPage == 0 -> 0
                                        fluidEnabledNow -> 1
                                        else -> 2
                                    }
                                    Crossfade(targetState = bgMode, animationSpec = tween(MotionTokens.BG_CROSSFADE_MS), label = "top_bg_crossfade") { mode ->
                                        when (mode) {
                                            0 -> WearPageSurfaceBackdrop()
                                            1 -> FluidCoverBackground(
                                                palette = effectivePalette,
                                                transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                                transitionDirection = playbackState.lastSkipDirection,
                                                isPlaying = playbackState.isPlaying,
                                                brightness = 0.65f,
                                            )
                                            else -> WearArtworkBackdrop(bitmap = coverBitmap, scrimAlpha = 0.88f)
                                        }
                                    }

                                    HorizontalPagerScaffold(
                                        pagerState = topPagerState,
                                        pageIndicator = { AutoHidingNamedPageIndicator(topPagerState, listOf("浏览", "播放", "歌词")) },
                                    ) {
                                        HorizontalPager(state = topPagerState) { page ->
                                            AnimatedPage(pageIndex = page, pagerState = topPagerState) {
                                                when (page) {
                                                    0 -> WearBrowseHomeScreen(
                                                        account = account, isLoggedIn = isLoggedIn, nowPlayingCover = coverBitmap,
                                                        isPageActive = topPagerState.currentPage == 0 && !ambientDimActive && !isNowPlayingOverlayTop,
                                                        onOpenNowPlaying = {
                                                            playbackState.currentTrack?.id?.let { tid ->
                                                                SharedCoverFlightHost.startEnterFlight(tid, coverBitmap, enabled = !effectivePowerSaver)
                                                            }
                                                            scope.launch { topPagerState.animateScrollToPage(1) }
                                                        },
                                                        onOpenDiscoverSearch = { pushRoute(AppRoute.Search) },
                                                        onOpenPlaylists = { pushRoute(AppRoute.Playlists) },
                                                        onStartRoaming = {
                                                            PlaybackManager.startRoaming(LibraryStateStore.selectedRoamingScene)
                                                            scope.launch { topPagerState.animateScrollToPage(1) }
                                                        },
                                                        onOpenLocalAudio = { pushRoute(AppRoute.LocalAudio) },
                                                        onOpenDownloads = { pushRoute(AppRoute.Downloads) },
                                                        onOpenQueue = { pushRoute(AppRoute.Queue) },
                                                        onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                                                        onOpenSettings = { pushRoute(AppRoute.Settings) },
                                                        onOpenQrLogin = { pushRoute(AppRoute.QrLogin) },
                                                    )

                                                    1 -> LxNowPlayingPage(
                                                        state = playbackState, coverBitmap = coverBitmap,
                                                        isPageActive = topPagerState.currentPage == 1 && !ambientDimActive && !isNowPlayingOverlayTop,
                                                        onOpenVolume = { pushRoute(AppRoute.PlayerVolume) },
                                                        onOpenQueue = { pushRoute(AppRoute.Queue) },
                                                        onOpenMore = { pushRoute(AppRoute.PlayerOptions) },
                                                        onOpenLibrary = { scope.launch { topPagerState.animateScrollToPage(0) } },
                                                        onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                                        onOpenPowerSaver = { pushRoute(AppRoute.PowerSaver) },
                                                    )

                                                    else -> WearRippleLyricsPage(
                                                        lyrics = playbackState.lyrics, lyricsLoading = playbackState.lyricsLoading,
                                                        isPlaying = playbackState.isPlaying, isPageActive = topPagerState.currentPage == 2 && !ambientDimActive && !isNowPlayingOverlayTop,
                                                        onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                                                        onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = !appearance.onboardingHintDismissed,
                                        enter = fadeIn(tween(MotionTokens.HINT_ENTER_MS)),
                                        exit = fadeOut(tween(MotionTokens.HINT_EXIT_MS)),
                                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                                    ) {
                                        Text(
                                            text = "左右滑切换 浏览 · 播放 · 歌词",
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f))
                                                .clickable { AppearanceSettingsStore.update { it.copy(onboardingHintDismissed = true) } }
                                                .padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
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
                            onPlayTrack = { list, idx ->
                                PlaybackManager.playQueue(list, idx)
                                openNowPlayingPreservingStack(list.getOrNull(idx)?.id.orEmpty())
                            },
                            onBack = { popRoute(route, true) },
                        )

                        AppRoute.Search -> SearchScreen(
                            isEmbeddedLeftPage = false,
                            onPlayTrack = { list, idx ->
                                PlaybackManager.playQueue(list, idx)
                                openNowPlayingPreservingStack(list.getOrNull(idx)?.id.orEmpty())
                            },
                            onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                            onBack = { popRoute(AppRoute.Search, true) },
                        )

                        AppRoute.LocalAudio -> LocalAudioScreen(
                            onPlayTrack = { list, idx ->
                                PlaybackManager.playQueue(list, idx)
                                openNowPlayingPreservingStack(list.getOrNull(idx)?.id.orEmpty())
                            },
                            onBack = { popRoute(AppRoute.LocalAudio, true) },
                        )

                        AppRoute.Downloads -> DownloadsScreen(
                            onPlayTrack = { list, idx ->
                                PlaybackManager.playQueue(list, idx)
                                openNowPlayingPreservingStack(list.getOrNull(idx)?.id.orEmpty())
                            },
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
                            onOpenVolume = { pushRoute(AppRoute.PlayerVolume) },
                            onOpenSeekSpeed = { pushRoute(AppRoute.SeekSpeed) },
                            onOpenSleepTimer = { pushRoute(AppRoute.SleepTimer) },
                            onOpenSourceSwitch = { pushRoute(AppRoute.SourceSwitch) },
                            onOpenQueue = { pushRoute(AppRoute.Queue) },
                            onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                            onOpenAudioEngine = { pushRoute(AppRoute.AudioEngine) },
                            onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                            onBack = { popRoute(AppRoute.PlayerOptions, true) },
                        )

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
                                openNowPlayingPreservingStack("")
                            },
                            onBack = { popRoute(AppRoute.RoamingScenes, true) },
                        )

                        AppRoute.ThemePicker -> ThemePickerScreen(
                            selectedPreset = currentPreset,
                            onSelectPreset = onSelectPreset,
                            onOpenPowerSaver = { pushRoute(AppRoute.PowerSaver) },
                            onBack = { popRoute(AppRoute.ThemePicker, true) },
                        )

                        AppRoute.PowerSaver -> PowerSaverScreen { popRoute(AppRoute.PowerSaver, true) }

                        AppRoute.Settings -> SettingsScreen(
                            account = account, isLoggedIn = isLoggedIn, engineInfo = engineInfo, signShort = signShort,
                            currentPreset = currentPreset, qualityKey = qualityKey, signerModeKey = signerModeKey,
                            onPreferencesChanged = { newQ, newS -> qualityKey = newQ; signerModeKey = newS; PlaybackManager.preferredQualityKey = newQ },
                            onOpenThemePicker = { pushRoute(AppRoute.ThemePicker) },
                            onOpenPowerSaver = { pushRoute(AppRoute.PowerSaver) },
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

            // 2. 播放浮层（保留底层列表在内存与视图树中：右滑实时露出原列表 + 离开后滚动位置 0 偏移 + 封面精准飞回原行）
            AnimatedVisibility(
                visible = isNowPlayingOverlayTop,
                enter = fadeIn(tween(MotionTokens.NAV_FADE_IN_MS)) +
                    scaleIn(animationSpec = MotionTokens.decelTween(MotionTokens.SHARED_COVER_FLIGHT_MS), initialScale = 0.94f),
                exit = fadeOut(tween(MotionTokens.NAV_POP_FADE_OUT_MS)) +
                    scaleOut(animationSpec = MotionTokens.decelTween(MotionTokens.NAV_POP_OUT_MS), targetScale = 0.94f),
            ) {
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
                        Crossfade(targetState = fluidEnabledNow, animationSpec = tween(MotionTokens.BG_CROSSFADE_MS), label = "overlay_bg_crossfade") { fluid ->
                            if (fluid) {
                                FluidCoverBackground(
                                    palette = effectivePalette,
                                    transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                    transitionDirection = playbackState.lastSkipDirection,
                                    isPlaying = playbackState.isPlaying,
                                    brightness = 0.65f,
                                )
                            } else {
                                WearArtworkBackdrop(bitmap = coverBitmap, scrimAlpha = 0.88f)
                            }
                        }

                        HorizontalPagerScaffold(
                            pagerState = overlayPagerState,
                            pageIndicator = { AutoHidingNamedPageIndicator(overlayPagerState, listOf("播放", "歌词")) },
                        ) {
                            HorizontalPager(state = overlayPagerState) { page ->
                                AnimatedPage(pageIndex = page, pagerState = overlayPagerState) {
                                    when (page) {
                                        0 -> LxNowPlayingPage(
                                            state = playbackState, coverBitmap = coverBitmap,
                                            isPageActive = overlayPagerState.currentPage == 0 && !ambientDimActive,
                                            onOpenVolume = { pushRoute(AppRoute.PlayerVolume) },
                                            onOpenQueue = { pushRoute(AppRoute.Queue) },
                                            onOpenMore = { pushRoute(AppRoute.PlayerOptions) },
                                            onOpenLibrary = { popRoute(expectedRoute = AppRoute.NowPlayingOverlay) },
                                            onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
                                            onOpenPowerSaver = { pushRoute(AppRoute.PowerSaver) },
                                        )

                                        else -> WearRippleLyricsPage(
                                            lyrics = playbackState.lyrics, lyricsLoading = playbackState.lyricsLoading,
                                            isPlaying = playbackState.isPlaying, isPageActive = overlayPagerState.currentPage == 1 && !ambientDimActive,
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

            // 3. 封面共享元素飞入/飞出动画层
            SharedCoverFlightOverlay()

            // 4. 软件微光防烧屏常亮层
            AmbientDimOverlay(
                visible = ambientDimActive,
                playbackState = playbackState,
                onWake = {
                    ambientDimActive = false
                    lastTouchUptimeMs = SystemClock.uptimeMillis()
                },
            )

            // 5. 全局悬浮反馈胶囊
            WearPillToastOverlay()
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
