package com.qishui.watch.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.player.CueSheetParser
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorWaveformIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearTrackRow
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private fun hasLocalAudioPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) return true
    return ContextCompat.checkSelfPermission(context, requiredAudioPermission()) == PackageManager.PERMISSION_GRANTED
}

private fun scanDeviceAudioTracks(context: Context): List<TrackItem> {
    val result = ArrayList<TrackItem>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
    )
    runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (cursor.moveToNext() && result.size < 200) {
                val id = cursor.getLong(idIdx)
                val title = cursor.getString(titleIdx)?.trim().orEmpty().ifBlank { "未知音频" }
                val rawArtist = cursor.getString(artistIdx)?.trim().orEmpty()
                val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "本地音乐" else rawArtist
                val album = cursor.getString(albumIdx)?.trim().orEmpty()
                val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                if (durMs in 1..4999) continue
                val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                result.add(TrackItem(PlaybackManager.LOCAL_URI_PREFIX + contentUri, title, artist, album, durMs, "", false, false))
            }
        }
    }
    return result
}

private fun scanCueTracks(): List<TrackItem> {
    val sdRoot = Environment.getExternalStorageDirectory()
    val dirs = listOf(File(sdRoot, "Music"), File(sdRoot, "Download"), File(sdRoot, "Documents"))
    val all = ArrayList<TrackItem>()
    for (d in dirs) {
        if (d.exists() && d.isDirectory) all.addAll(CueSheetParser.scanCueTracksInDirectory(d, maxDepth = 3))
    }
    return all.distinctBy { it.id }
}

@Composable
fun LocalAudioScreen(
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val playback by PlaybackManager.state.collectAsState()

    var permitted by remember { mutableStateOf(hasLocalAudioPermission(context)) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 本地歌曲, 1 = CUE 分轨
    var loading by remember { mutableStateOf(false) }
    var localTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var cueTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted || hasLocalAudioPermission(context)
        if (permitted) reloadTick += 1
    }

    LaunchedEffect(permitted, reloadTick) {
        if (!permitted) return@LaunchedEffect
        loading = true
        val (loc, cue) = withContext(Dispatchers.IO) { scanDeviceAudioTracks(context) to scanCueTracks() }
        localTracks = loc
        cueTracks = cue
        loading = false
    }

    val showing = if (activeTab == 0) localTracks else cueTracks

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(text = "本地与 CUE")
                }
            }

            if (permitted) {
                item {
                    WearSegmentedTabRow(
                        leftLabel = "音频 (${localTracks.size})",
                        rightLabel = "CUE (${cueTracks.size})",
                        selectedIndex = activeTab,
                        onSelect = { activeTab = it },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }

            if (!permitted) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VectorWaveformIcon(color = scheme.primary, size = 26.dp)
                        Text(text = "需要音频权限以扫描本地与 CUE 分轨", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            } else if (loading) {
                item { Box(modifier = Modifier.padding(vertical = 18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
            } else if (showing.isEmpty()) {
                item {
                    Text(
                        text = if (activeTab == 0) "未扫描到手表本地音频" else "未在 Music/Download 发现 .cue 分轨文件",
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                    )
                }
            } else {
                item {
                    Row(modifier = Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        WearM3ListButton(
                            label = "播放全部 (${showing.size})", highlighted = true,
                            onClick = { onPlayTrack(showing, 0) },
                            modifier = Modifier.weight(1f).height(42.dp),
                            leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                        )
                        FilledTonalIconButton(onClick = { reloadTick += 1 }, modifier = Modifier.size(42.dp)) {
                            VectorRefreshIcon(color = scheme.onSurface, size = 18.dp)
                        }
                    }
                }

                itemsIndexed(showing, key = { idx, t -> "${t.id}_$idx" }) { index, track ->
                    val isCurrent = playback.currentTrack?.id == track.id
                    WearTrackRow(
                        track = track, onClick = { onPlayTrack(showing, index) },
                        isCurrent = isCurrent, isPlaying = isCurrent && playback.isPlaying,
                        sourceBadge = if (activeTab == 1) "CUE" else "本地",
                        transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                    )
                }
            }
        }
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            if (!permitted) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = { permLauncher.launch(requiredAudioPermission()) },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary),
                        ) { Text(text = "授予音频权限") }
                    },
                ) { listBody(it) }
            } else {
                ScreenScaffold(scrollState = listState) { listBody(it) }
            }
        }
    }
}
