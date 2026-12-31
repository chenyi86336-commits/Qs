package com.qishui.watch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.lx.LxTrackMatcher
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.ui.DownloadsScreen
import com.qishui.watch.ui.LocalFileBrowserScreen
import com.qishui.watch.ui.LxImportQrScreen
import com.qishui.watch.ui.LxNowPlayingPage
import com.qishui.watch.ui.LxSourceScreen
import com.qishui.watch.ui.LyricsSettingsScreen
import com.qishui.watch.ui.PlayerOptionsScreen
import com.qishui.watch.ui.PlayerVolumeScreen
import com.qishui.watch.ui.QrLoginScreen
import com.qishui.watch.ui.QishuiPlaylistsScreen
import com.qishui.watch.ui.QueueScreen
import com.qishui.watch.ui.RoamingSceneScreen
import com.qishui.watch.ui.SearchScreen
import com.qishui.watch.ui.SettingsScreen
import com.qishui.watch.ui.ThemePickerScreen
import com.qishui.watch.ui.TrackListScreen
import com.qishui.watch.ui.WearBrowseHomeScreen
import com.qishui.watch.ui.WearRippleLyricsPage
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.WatchFloatingClock
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.QishuiWatchTheme
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.theme.ThemeStore
import com.qishui.watch.ui.util.CoverImageCache
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface AppRoute {
    data object Boot : AppRoute
    data class BootError(val message: String) : AppRoute
    data object TopLevel : AppRoute
    data object QrLogin : AppRoute
    data object Playlists : AppRoute
    data class PlaylistDetail(val playlist: PlaylistItem) : AppRoute
    data object Search : AppRoute
    data object Downloads : AppRoute
    data object Queue : AppRoute
    data object LxSources : AppRoute
    data object LocalFileBrowser : AppRoute
    data object LxImportQr : AppRoute
    data object PlayerVolume : AppRoute
    data object PlayerOptions : AppRoute
    data object LyricsSettings : AppRoute
    data object RoamingScenes : AppRoute
    data object ThemePicker : AppRoute
    data object Settings : AppRoute
}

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
        PlaybackManager.ensureConnected(this)

        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            var coverSeedColor by remember { mutableStateOf<Color?>(null) }
            var coverFluidPalette by remember {
                mutableStateOf(DynamicColorExtractor.buildSixColorsFromSeed(Color(0xFFB9C6FF)))
            }

            val playbackState by PlaybackManager.state.collectAsState()
            val playingCover = playbackState.currentTrack?.cover.orEmpty()
            LaunchedEffect(playingCover, currentPreset) {
                if (playingCover.isNotBlank()) {
                    val bmp = CoverImageCache.loadBitmap(playingCover, 72)
                    if (bmp != null) {
                        val (seed, sixPalette) = withContext(Dispatchers.Default) {
                            val pal = DynamicColorExtractor.extractSixColorPalette(bmp, currentPreset.previewPrimary)
                            DynamicColorExtractor.normalizeAmoledAccent(pal.first()) to pal
                        }
                        coverFluidPalette = sixPalette
                        if (currentPreset == ThemePreset.DYNAMIC_COVER) {
                            coverSeedColor = seed
                        }
                    }
                } else {
                    coverSeedColor = null
                    coverFluidPalette = DynamicColorExtractor.buildSixColorsFromSeed(currentPreset.previewPrimary)
                }
            }

            QishuiWatchTheme(
                preset = currentPreset,
                coverSeedColor = coverSeedColor,
            ) {
                QishuiWatchApp(
                    dataDir = dataDir,
                    signShort = signShort,
                    currentPreset = currentPreset,
                    fluidPalette = coverFluidPalette,
                    onSelectPreset = { newPreset ->
                        currentPreset = newPreset
                        ThemeStore.savePreset(this@MainActivity, newPreset)
                        if (newPreset != ThemePreset.DYNAMIC_COVER) {
                            coverFluidPalette = DynamicColorExtractor.buildSixColorsFromSeed(newPreset.previewPrimary)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun QishuiWatchApp(
    dataDir: String,
    signShort: String,
    currentPreset: ThemePreset,
    fluidPalette: List<Color>,
    onSelectPreset: (ThemePreset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()

    // 轻量页面导航栈（对齐 WearMusicApp.kt backStack，支持任意层平滑返回与一键回到播放页）
    var backStack by remember { mutableStateOf<List<AppRoute>>(listOf(AppRoute.Boot)) }
    val currentRoute = backStack.lastOrNull() ?: AppRoute.TopLevel

    // 顶层三屏 Pager（1:1 对齐 lx-music-compose WearTopLevelPager）：
    // Page 0 = 浏览主菜单 | Page 1 = 播控主屏（默认启动落点） | Page 2 = 沉浸歌词屏
    val topPagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })

    var engineInfo by remember { mutableStateOf<EngineInitResult?>(null) }
    var account by remember { mutableStateOf<AccountInfo?>(null) }
    var isLoggedIn by remember { mutableStateOf(false) }
    var qualityKey by remember { mutableStateOf("high") }
    var signerModeKey by remember { mutableStateOf("dual") }
    var bootAttempt by remember { mutableIntStateOf(0) }

    fun pushRoute(route: AppRoute) {
        if (backStack.lastOrNull() == route) return
        backStack = backStack + route
    }

    fun popRoute() {
        if (backStack.size > 1) {
            backStack = backStack.dropLast(1)
        }
    }

    fun popToNowPlaying() {
        backStack = listOf(AppRoute.TopLevel)
        scope.launch { topPagerState.animateScrollToPage(1) }
    }

    fun popToBrowse() {
        backStack = listOf(AppRoute.TopLevel)
        scope.launch { topPagerState.animateScrollToPage(0) }
    }

    LaunchedEffect(bootAttempt) {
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
            if (acct.ok && acct.loggedIn) {
                account = acct
            }
            // 后台预热歌单数量供浏览菜单副标题展示
            scope.launch(Dispatchers.IO) {
                val pls = NativeBridge.getMyPlaylists("", 30)
                if (pls.ok) {
                    LibraryStateStore.myPlaylists = pls.playlists
                    LibraryStateStore.myPlaylistsLoaded = true
                }
            }
        }
        // 启动直接进入三屏顶层界面（若无正在播放曲目可右滑浏览或直接用落雪搜歌，免强制登录卡门）
        backStack = listOf(AppRoute.TopLevel)
    }

    // 同步播放器进度供播控进度环与歌词页 60fps/120ms 驱动
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, playbackState.isPlaying, playbackState.currentIndex) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                PlaybackManager.syncPosition()
                delay(if (playbackState.isPlaying) 120L else 500L)
            }
        }
    }

    BackHandler(enabled = backStack.size > 1) {
        popRoute()
    }
    BackHandler(enabled = backStack.size == 1 && currentRoute == AppRoute.TopLevel && topPagerState.currentPage != 1) {
        scope.launch { topPagerState.animateScrollToPage(1) }
    }

    val isPlayerSurface = currentRoute == AppRoute.TopLevel && topPagerState.currentPage != 0

    AppScaffold(
        timeText = {
            if (currentRoute !is AppRoute.Boot && currentRoute !is AppRoute.BootError) {
                WatchFloatingClock(
                    isPlayerOverlay = isPlayerSurface,
                    showPullHandle = false,
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(130))
                },
                label = "app_route_transition",
            ) { route ->
                when (route) {
                    AppRoute.Boot -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            AmbientBackdropCanvas(intensity = 0.9f)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                QishuiLoadingRing(size = 32.dp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "汽水手表",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "v9.0 双引擎启动中...",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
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
                                Text("内核启动失败", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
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
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Page 1（播控）与 Page 2（歌词）共享同一套动态封面流体背景（与 WearTopLevelPager 一致）
                            if (topPagerState.currentPage == 0) {
                                AmbientBackdropCanvas(accentColor = topPrimaryColor, intensity = 0.55f)
                            } else {
                                FluidCoverBackground(
                                    palette = effectivePalette,
                                    transitionKey = playbackState.currentTrack?.id.orEmpty(),
                                    transitionDirection = playbackState.lastSkipDirection,
                                    isPlaying = playbackState.isPlaying,
                                    brightness = if (topPagerState.currentPage == 2) 0.80f else 0.78f,
                                )
                            }

                            HorizontalPager(
                                state = topPagerState,
                                beyondViewportPageCount = 1,
                                modifier = Modifier.fillMaxSize(),
                            ) { page ->
                                when (page) {
                                    0 -> WearBrowseHomeScreen(
                                        account = account,
                                        isLoggedIn = isLoggedIn,
                                        onOpenDiscoverSearch = { pushRoute(AppRoute.Search) },
                                        onOpenPlaylists = { pushRoute(AppRoute.Playlists) },
                                        onStartRoaming = {
                                            PlaybackManager.startRoaming(LibraryStateStore.selectedRoamingScene)
                                            scope.launch { topPagerState.animateScrollToPage(1) }
                                        },
                                        onOpenRoamingScenes = { pushRoute(AppRoute.RoamingScenes) },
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
                                        positionMs = playbackState.positionMs,
                                        onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                                        onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                                    )
                                }
                            }

                            // 底部 3 点页码指示器（浏览 / 播控 / 歌词）
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (idx in 0 until 3) {
                                    val active = topPagerState.currentPage == idx
                                    val dotW by animateDpAsState(
                                        targetValue = if (active) 11.dp else 4.dp,
                                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 460f),
                                        label = "top_dot_$idx",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(width = dotW, height = 3.5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.28f)
                                            ),
                                    )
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
                                popToBrowse()
                            },
                        )
                    }

                    AppRoute.Playlists -> {
                        QishuiPlaylistsScreen(
                            account = account,
                            onOpenPlaylist = { pl -> pushRoute(AppRoute.PlaylistDetail(pl)) },
                            onBack = ::popRoute,
                        )
                    }

                    is AppRoute.PlaylistDetail -> {
                        TrackListScreen(
                            playlist = route.playlist,
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                popToNowPlaying()
                            },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.Search -> {
                        SearchScreen(
                            isEmbeddedLeftPage = false,
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                popToNowPlaying()
                            },
                            onOpenLxSources = { pushRoute(AppRoute.LxSources) },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.Downloads -> {
                        DownloadsScreen(
                            onPlayTrack = { trackList, idx ->
                                PlaybackManager.playQueue(trackList, idx)
                                popToNowPlaying()
                            },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.Queue -> {
                        QueueScreen(onBack = ::popRoute)
                    }

                    AppRoute.LxSources -> {
                        LxSourceScreen(
                            onOpenLocalFileBrowser = { pushRoute(AppRoute.LocalFileBrowser) },
                            onOpenQrImport = { pushRoute(AppRoute.LxImportQr) },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.LocalFileBrowser -> {
                        LocalFileBrowserScreen(onBack = ::popRoute)
                    }

                    AppRoute.LxImportQr -> {
                        LxImportQrScreen(onBack = ::popRoute)
                    }

                    AppRoute.PlayerVolume -> {
                        PlayerVolumeScreen(onBack = ::popRoute)
                    }

                    AppRoute.PlayerOptions -> {
                        PlayerOptionsScreen(
                            qualityKey = qualityKey,
                            signerModeKey = signerModeKey,
                            onQualityChanged = { newQ ->
                                qualityKey = newQ
                                PlaybackManager.preferredQualityKey = newQ
                            },
                            onOpenQueue = { pushRoute(AppRoute.Queue) },
                            onOpenLyricsSettings = { pushRoute(AppRoute.LyricsSettings) },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.LyricsSettings -> {
                        LyricsSettingsScreen(onBack = ::popRoute)
                    }

                    AppRoute.RoamingScenes -> {
                        RoamingSceneScreen(
                            selectedScene = LibraryStateStore.selectedRoamingScene,
                            onSelectScene = { scene ->
                                LibraryStateStore.selectedRoamingScene = scene
                                PlaybackManager.startRoaming(scene)
                                popToNowPlaying()
                            },
                            onBack = ::popRoute,
                        )
                    }

                    AppRoute.ThemePicker -> {
                        ThemePickerScreen(
                            selectedPreset = currentPreset,
                            onSelectPreset = onSelectPreset,
                            onBack = ::popRoute,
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
                            onBack = ::popRoute,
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
