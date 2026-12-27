package com.qishui.watch

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.ui.HomePlaylistScreen
import com.qishui.watch.ui.QrLoginScreen
import com.qishui.watch.ui.SettingsScreen
import com.qishui.watch.ui.ThemePickerScreen
import com.qishui.watch.ui.TrackListScreen
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.theme.QishuiWatchTheme
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.theme.ThemeStore
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface AppRoute {
    data object Boot : AppRoute
    data class BootError(val message: String) : AppRoute
    data object QrLogin : AppRoute
    data object Home : AppRoute
    data class PlaylistDetail(val playlist: PlaylistItem) : AppRoute
    data object ThemePicker : AppRoute
    data object Settings : AppRoute
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        val initialPreset = ThemeStore.loadPreset(this)

        setContent {
            var currentPreset by remember { mutableStateOf(initialPreset) }
            var coverSeedColor by remember { mutableStateOf<Color?>(null) }

            QishuiWatchTheme(
                preset = currentPreset,
                coverSeedColor = coverSeedColor,
            ) {
                QishuiWatchApp(
                    dataDir = dataDir,
                    signShort = signShort,
                    currentPreset = currentPreset,
                    onSelectPreset = { newPreset ->
                        currentPreset = newPreset
                        ThemeStore.savePreset(this@MainActivity, newPreset)
                    },
                    onCoverColorExtracted = { color ->
                        coverSeedColor = color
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
    onSelectPreset: (ThemePreset) -> Unit,
    onCoverColorExtracted: (Color) -> Unit,
) {
    var route by remember { mutableStateOf<AppRoute>(AppRoute.Boot) }
    var previousRoute by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
    var engineInfo by remember { mutableStateOf<EngineInitResult?>(null) }
    var account by remember { mutableStateOf<AccountInfo?>(null) }
    var bootAttempt by remember { mutableStateOf(0) }

    LaunchedEffect(bootAttempt) {
        route = AppRoute.Boot
        val initRes = withContext(Dispatchers.IO) {
            NativeBridge.initEngine(dataDir)
        }
        engineInfo = initRes
        if (!initRes.ok) {
            route = AppRoute.BootError(initRes.error.ifBlank { "32 位引擎初始化失败" })
            return@LaunchedEffect
        }
        if (initRes.loggedIn) {
            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
            if (acct.ok && acct.loggedIn) {
                account = acct
                route = AppRoute.Home
            } else {
                route = AppRoute.QrLogin
            }
        } else {
            route = AppRoute.QrLogin
        }
    }

    val canNavigateBack = route is AppRoute.PlaylistDetail ||
        route is AppRoute.Settings ||
        route is AppRoute.ThemePicker

    BackHandler(enabled = canNavigateBack) {
        route = when (route) {
            is AppRoute.ThemePicker -> previousRoute
            else -> AppRoute.Home
        }
    }

    AppScaffold {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "app_route_transition",
        ) { target ->
            when (target) {
                AppRoute.Boot -> {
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
                                text = "正在初始化内核...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                is AppRoute.BootError -> {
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

                AppRoute.QrLogin -> {
                    QrLoginScreen(
                        onLoginSuccess = {
                            route = AppRoute.Home
                        },
                    )
                }

                AppRoute.Home -> {
                    HomePlaylistScreen(
                        account = account,
                        currentPreset = currentPreset,
                        onSelectPlaylist = { pl ->
                            route = AppRoute.PlaylistDetail(pl)
                        },
                        onOpenThemePicker = {
                            previousRoute = AppRoute.Home
                            route = AppRoute.ThemePicker
                        },
                        onOpenSettings = {
                            route = AppRoute.Settings
                        },
                        onNeedRelogin = {
                            route = AppRoute.QrLogin
                        },
                        onCoverColorExtracted = onCoverColorExtracted,
                        onAccountUpdated = { acct ->
                            account = acct
                        },
                    )
                }

                is AppRoute.PlaylistDetail -> {
                    TrackListScreen(
                        playlist = target.playlist,
                        currentPreset = currentPreset,
                        onCoverColorExtracted = onCoverColorExtracted,
                        onBack = { route = AppRoute.Home },
                    )
                }

                AppRoute.ThemePicker -> {
                    ThemePickerScreen(
                        selectedPreset = currentPreset,
                        onSelectPreset = onSelectPreset,
                        onBack = { route = previousRoute },
                    )
                }

                AppRoute.Settings -> {
                    SettingsScreen(
                        account = account,
                        engineInfo = engineInfo,
                        signShort = signShort,
                        currentPreset = currentPreset,
                        onOpenThemePicker = {
                            previousRoute = AppRoute.Settings
                            route = AppRoute.ThemePicker
                        },
                        onLoggedOut = {
                            account = null
                            route = AppRoute.QrLogin
                        },
                        onBack = { route = AppRoute.Home },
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
