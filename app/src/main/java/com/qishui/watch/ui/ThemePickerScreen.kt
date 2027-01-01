package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.theme.ThemePreset

@Composable
fun ThemePickerScreen(
    selectedPreset: ThemePreset,
    onSelectPreset: (ThemePreset) -> Unit,
    onBack: () -> Unit,
) {
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "外观与动效") } }

                    item { WearM3ListSubHeader("视觉与交互", transformation = SurfaceTransformation(spec)) }
                    item { WearM3SwitchRow("3D 封面流模式", appearance.coverFlowEnabled, { v -> AppearanceSettingsStore.update { it.copy(coverFlowEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("封面动态取色", appearance.coverColorsEnabled, { v -> AppearanceSettingsStore.update { it.copy(coverColorsEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("动态流体背景", appearance.fluidBackgroundEnabled, { v -> AppearanceSettingsStore.update { it.copy(fluidBackgroundEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("3D 立体翻转动画", appearance.flip3dAnimationEnabled, { v -> AppearanceSettingsStore.update { it.copy(flip3dAnimationEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("实时律动指示器", appearance.rhythmVisualizerEnabled, { v -> AppearanceSettingsStore.update { it.copy(rhythmVisualizerEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("Hi-Res 音质角标", appearance.hiResBadgeEnabled, { v -> AppearanceSettingsStore.update { it.copy(hiResBadgeEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("高清封面缓存", appearance.hdCoverCacheEnabled, { v -> AppearanceSettingsStore.update { it.copy(hdCoverCacheEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("全站共享背景", appearance.shareBackground, { v -> AppearanceSettingsStore.update { it.copy(shareBackground = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }

                    item { WearM3ListSubHeader("显示与省电", transformation = SurfaceTransformation(spec)) }
                    item { WearM3SwitchRow("AOD 微光常亮", appearance.aodDimModeEnabled, { v -> AppearanceSettingsStore.update { it.copy(aodDimModeEnabled = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("省电模式", appearance.powerSaverEnabled, { v -> AppearanceSettingsStore.update { it.copy(powerSaverEnabled = v, aodDimModeEnabled = if (v) true else it.aodDimModeEnabled) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("顶栏电量", appearance.showBatteryPercent, { v -> AppearanceSettingsStore.update { it.copy(showBatteryPercent = v) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }

                    item { WearM3ListSubHeader("预设配色", transformation = SurfaceTransformation(spec)) }
                    for (preset in ThemePreset.entries) {
                        item(key = "preset_${preset.id}") {
                            WearM3RadioRow(preset.title, selectedPreset == preset, { onSelectPreset(preset) }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                        }
                    }
                }
            }
        }
    }
}
