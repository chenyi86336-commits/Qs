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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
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
import com.qishui.watch.ui.DownloadsScreen
import com.qishui.watch.ui.HomePlaylistScreen
import com.qishui.watch.ui.LocalFileBrowserScreen
import com.qishui.watch.ui.LxImportQrScreen
import com.qishui.watch.ui.LxSourceScreen
import com.qishui.watch.ui.PlayerScreen
import com.qishui.watch.ui.QrLoginScreen
import com.qishui.watch.ui.QueueScreen
import com.qishui.watch.ui.RoamingSceneScreen
import com.qishui.watch.ui.SearchScreen
import com.qishui.watch.ui.SettingsScreen
import com.qishui.watch.ui.ThemePickerScreen
import com.qishui.watch.ui.TrackListScreen
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.WatchFloatingClock
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.QishuiWatchTheme
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.theme.ThemeStore
import com.qishui.watch.ui.util.CoverImageCache
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface BaseRoute {
    data object Boot : BaseRoute
    data class BootError(val message: String) : BaseRoute
    data object QrLogin : BaseRoute
    data object Home : BaseRoute
    data class PlaylistDetail(val playlist: PlaylistItem) : BaseRoute
    data object Downloads : BaseRoute
    data object LxSources : BaseRoute
    data object LocalFileBrowser : BaseRoute
    data object LxImportQr : BaseRoute
    data object ThemePicker : BaseRoute
    data object Settings : BaseRoute
}

private enum class OverlayMode {
    NONE,
    PLAYER,
    QUEUE,
    ROAMING_SCENES,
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
        PlaybackManager.ensureConnected(this)

        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            var coverSeedColor by remember { mutableStateOf<Color?>(null) }
            var coverFluidPalette by remember {
                mutableStateOf(DynamicColorExtractor.buildSixColorsFromSeed(ThemePreset.MINT_SODA.previewPrimary))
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
                    onCoverColorExtracted = { color, palette ->
                        coverSeedColor = color
                        coverFluidPalette = palette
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
    onCoverColorExtracted: (Color, List<Color>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var baseRoute by remember { mutableStateOf<BaseRoute>(BaseRoute.Boot) }
    var previousBaseRoute by remember { mutableStateOf<BaseRoute>(BaseRoute.Home) }
    var lxSourcesReturnRoute by remember { mutableStateOf<BaseRoute>(BaseRoute.Home) }
    var overlayMode by remember { mutableStateOf(OverlayMode.NONE) }
    var sceneReturnOverlay by remember { mutableStateOf(OverlayMode.NONE) }

    // 主屏左右双页：第 0 页（左页）= 落雪+汽水双引擎搜歌，第 1 页（默认主屏）= 汽水歌单与漫游
    val homePagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    var selectedRoamingScene by remember { mutableStateOf(LibraryStateStore.selectedRoamingScene) }
    var engineInfo by remember { mutableStateOf<EngineInitResult?>(null) }
    var account by remember { mutableStateOf<AccountInfo?>(null) }
    var qualityKey by remember { mutableStateOf("high") }
    var signerModeKey by remember { mutableStateOf("dual") }
    var bootAttempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(bootAttempt) {
        baseRoute = BaseRoute.Boot
        val initRes = withContext(Dispatchers.IO) {
            NativeBridge.initEngine(dataDir)
        }
        engineInfo = initRes
        if (!initRes.ok) {
            baseRoute = BaseRoute.BootError(initRes.error.ifBlank { "32 位引擎初始化失败" })
            return@LaunchedEffect
        }
        qualityKey = initRes.quality
        signerModeKey = initRes.signerMode
        PlaybackManager.preferredQualityKey = initRes.quality
        DownloadManager.refresh()

        if (initRes.loggedIn) {
            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
            if (acct.ok && acct.loggedIn) {
                account = acct
            }
            baseRoute = BaseRoute.Home
        } else {
            baseRoute = BaseRoute.QrLogin
        }
    }

    BackHandler(enabled = overlayMode != OverlayMode.NONE) {
        overlayMode = when (overlayMode) {
            OverlayMode.QUEUE -> OverlayMode.PLAYER
            OverlayMode.ROAMING_SCENES -> sceneReturnOverlay
            OverlayMode.PLAYER -> OverlayMode.NONE
            OverlayMode.NONE -> OverlayMode.NONE
        }
    }

    BackHandler(enabled = overlayMode == OverlayMode.NONE && baseRoute == BaseRoute.Home && homePagerState.currentPage == 0) {
        scope.launch { homePagerState.animateScrollToPage(1) }
    }

    val canBaseNavigateBack = overlayMode == OverlayMode.NONE && (
        baseRoute is BaseRoute.PlaylistDetail ||
            baseRoute is BaseRoute.Downloads ||
            baseRoute is BaseRoute.LxSources ||
            baseRoute is BaseRoute.LocalFileBrowser ||
            baseRoute is BaseRoute.LxImportQr ||
            baseRoute is BaseRoute.Settings ||
            baseRoute is BaseRoute.ThemePicker
        )
    BackHandler(enabled = canBaseNavigateBack) {
        baseRoute = when (baseRoute) {
            is BaseRoute.ThemePicker -> previousBaseRoute
            is BaseRoute.LocalFileBrowser -> BaseRoute.LxSources
            is BaseRoute.LxImportQr -> BaseRoute.LxSources
            is BaseRoute.LxSources -> lxSourcesReturnRoute
            else -> BaseRoute.Home
        }
    }

    AppScaffold(
        timeText = {
            if (baseRoute !is BaseRoute.Boot && baseRoute !is BaseRoute.BootError) {
                WatchFloatingClock(
                    isPlayerOverlay = overlayMode == OverlayMode.PLAYER,
                    showPullHandle = overlayMode == OverlayMode.PLAYER,
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = baseRoute,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(140))
                },
                label = "base_route_transition",
            ) { target ->
                when (target) {
                    BaseRoute.Boot -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                QishuiLoadingRing(size = 32.dp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "汽水手表",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "正在启动双引擎内核...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    is BaseRoute.BootError -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "内核启动失败",
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = target.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Button(onClick = { bootAttempt += 1 }) {
                                    Text("重试")
                                }
                            }
                        }
                    }

                    BaseRoute.QrLogin -> {
                        QrLoginScreen(
                            onLoginSuccess = {
                                baseRoute = BaseRoute.Home
                            },
                        )
                    }

                    BaseRoute.Home -> {
                        HorizontalPager(
                            state = homePagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            if (page == 0) {
                                SearchScreen(
                                    isEmbeddedLeftPage = true,
                                    onPlayTrack = { trackList, index ->
                                        PlaybackManager.playQueue(trackList, index)
                                        overlayMode = OverlayMode.PLAYER
                                    },
                                    onOpenLxSources = {
                                        lxSourcesReturnRoute = BaseRoute.Home
                                        baseRoute = BaseRoute.LxSources
                                    },
                                    onBack = {
                                        scope.launch { homePagerState.animateScrollToPage(1) }
                                    },
                                )
                            } else {
                                HomePlaylistScreen(
                                    account = account,
                                    currentPreset = currentPreset,
                                    selectedRoamingScene = selectedRoamingScene,
                                    onSelectPlaylist = { pl ->
                                        baseRoute = BaseRoute.PlaylistDetail(pl)
                                    },
                                    onStartRoaming = { scene ->
                                        selectedRoamingScene = scene
                                        PlaybackManager.startRoaming(scene)
                                        overlayMode = OverlayMode.PLAYER
                                    },
                                    onOpenRoamingScenes = {
                                        sceneReturnOverlay = OverlayMode.NONE
                                        overlayMode = OverlayMode.ROAMING_SCENES
                                    },
                                    onOpenDownloads = {
                                        baseRoute = BaseRoute.Downloads
                                    },
                                    onOpenLxSources = {
                                        lxSourcesReturnRoute = BaseRoute.Home
                                        baseRoute = BaseRoute.LxSources
                                    },
                                    onOpenPlayer = {
                                        overlayMode = OverlayMode.PLAYER
                                    },
                                    onOpenSearch = {
                                        scope.launch { homePagerState.animateScrollToPage(0) }
                                    },
                                    onOpenThemePicker = {
                                        previousBaseRoute = BaseRoute.Home
                                        baseRoute = BaseRoute.ThemePicker
                                    },
                                    onOpenSettings = {
                                        baseRoute = BaseRoute.Settings
                                    },
                                    onNeedRelogin = {
                                        baseRoute = BaseRoute.QrLogin
                                    },
                                    onCoverColorExtracted = onCoverColorExtracted,
                                    onAccountUpdated = { acct ->
                                        account = acct
                                    },
                                )
                            }
                        }
                    }

                    is BaseRoute.PlaylistDetail -> {
                        TrackListScreen(
                            playlist = target.playlist,
                            currentPreset = currentPreset,
                            onCoverColorExtracted = onCoverColorExtracted,
                            onPlayTrack = { trackList, index ->
                                PlaybackManager.playQueue(trackList, index)
                                overlayMode = OverlayMode.PLAYER
                            },
                            onOpenPlayer = {
                                overlayMode = OverlayMode.PLAYER
                            },
                            onBack = { baseRoute = BaseRoute.Home },
                        )
                    }

                    BaseRoute.Downloads -> {
                        DownloadsScreen(
                            onPlayTrack = { trackList, index ->
                                PlaybackManager.playQueue(trackList, index)
                                overlayMode = OverlayMode.PLAYER
                            },
                            onBack = { baseRoute = BaseRoute.Home },
                        )
                    }

                    BaseRoute.LxSources -> {
                        LxSourceScreen(
                            onOpenLocalFileBrowser = {
                                baseRoute = BaseRoute.LocalFileBrowser
                            },
                            onOpenQrImport = {
                                baseRoute = BaseRoute.LxImportQr
                            },
                            onBack = { baseRoute = lxSourcesReturnRoute },
                        )
                    }

                    BaseRoute.LocalFileBrowser -> {
                        LocalFileBrowserScreen(
                            onBack = { baseRoute = BaseRoute.LxSources },
                        )
                    }

                    BaseRoute.LxImportQr -> {
                        LxImportQrScreen(
                            onBack = { baseRoute = BaseRoute.LxSources },
                        )
                    }

                    BaseRoute.ThemePicker -> {
                        ThemePickerScreen(
                            selectedPreset = currentPreset,
                            onSelectPreset = onSelectPreset,
                            onBack = { baseRoute = previousBaseRoute },
                        )
                    }

                    BaseRoute.Settings -> {
                        SettingsScreen(
                            account = account,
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
                            onOpenThemePicker = {
                                previousBaseRoute = BaseRoute.Settings
                                baseRoute = BaseRoute.ThemePicker
                            },
                            onOpenDownloads = {
                                baseRoute = BaseRoute.Downloads
                            },
                            onOpenLxSources = {
                                lxSourcesReturnRoute = BaseRoute.Settings
                                baseRoute = BaseRoute.LxSources
                            },
                            onAccountRefreshed = { acct ->
                                account = acct
                            },
                            onLoggedOut = {
                                account = null
                                overlayMode = OverlayMode.NONE
                                baseRoute = BaseRoute.QrLogin
                            },
                            onBack = { baseRoute = BaseRoute.Home },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = overlayMode == OverlayMode.PLAYER,
                enter = fadeIn(animationSpec = tween(200)),
                exit = fadeOut(animationSpec = tween(160)),
            ) {
                PlayerScreen(
                    fluidPalette = fluidPalette,
                    qualityKey = qualityKey,
                    signerModeKey = signerModeKey,
                    onQualityChanged = { newQ ->
                        qualityKey = newQ
                        PlaybackManager.preferredQualityKey = newQ
                    },
                    onOpenQueue = { overlayMode = OverlayMode.QUEUE },
                    onOpenRoamingScenes = {
                        sceneReturnOverlay = OverlayMode.PLAYER
                        overlayMode = OverlayMode.ROAMING_SCENES
                    },
                    onBack = { overlayMode = OverlayMode.NONE },
                )
            }

            AnimatedVisibility(
                visible = overlayMode == OverlayMode.QUEUE,
                enter = fadeIn(animationSpec = tween(180)),
                exit = fadeOut(animationSpec = tween(140)),
            ) {
                QueueScreen(
                    onBack = { overlayMode = OverlayMode.PLAYER },
                )
            }

            AnimatedVisibility(
                visible = overlayMode == OverlayMode.ROAMING_SCENES,
                enter = fadeIn(animationSpec = tween(180)),
                exit = fadeOut(animationSpec = tween(140)),
            ) {
                RoamingSceneScreen(
                    selectedScene = selectedRoamingScene,
                    onSelectScene = { scene ->
                        selectedRoamingScene = scene
                        LibraryStateStore.selectedRoamingScene = scene
                        PlaybackManager.startRoaming(scene)
                        overlayMode = OverlayMode.PLAYER
                    },
                    onBack = { overlayMode = sceneReturnOverlay },
                )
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
