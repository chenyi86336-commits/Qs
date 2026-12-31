package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.FeedScene
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RoamingSceneScreen(
    selectedScene: FeedScene,
    onSelectScene: (FeedScene) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var scenes by remember { mutableStateOf<List<FeedScene>>(listOf(FeedScene.DEFAULT)) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        val res = withContext(Dispatchers.IO) { NativeBridge.getFeedModes() }
        loading = false
        if (res.ok && res.scenes.isNotEmpty()) {
            scenes = (listOf(FeedScene.DEFAULT) + res.scenes).distinctBy { "${it.sceneModeId}_${it.subQueueType}" }
        }
    }

    val grouped = remember(scenes) {
        scenes.groupBy { it.blockTitle.ifBlank { "漫游电台" } }
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = "漫游场景")
                        }
                    }

                    if (loading && scenes.size <= 1) {
                        item {
                            Box(modifier = Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            }
                        }
                    }

                    for ((blockTitle, itemsInGroup) in grouped) {
                        item(key = "grp_$blockTitle") {
                            WearM3ListSubHeader(title = blockTitle, transformation = SurfaceTransformation(spec))
                        }
                        items(itemsInGroup, key = { "sc_${it.sceneModeId}_${it.subQueueType}_${it.text}" }) { scene ->
                            val isSelected = scene.sceneModeId == selectedScene.sceneModeId &&
                                scene.subQueueType == selectedScene.subQueueType
                            WearM3RadioRow(
                                label = scene.text,
                                selected = isSelected,
                                onSelect = { onSelectScene(scene) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }
                }
            }
        }
    }
}
