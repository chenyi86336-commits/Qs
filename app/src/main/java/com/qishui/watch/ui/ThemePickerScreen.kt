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
                            Text(text = "外观与动态背景")
                        }
                    }

                    item {
                        WearM3SwitchRow(
                            label = "封面动态取色",
                            secondaryLabel = "随专辑封面实时变化主题色",
                            checked = appearance.coverColorsEnabled,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(coverColorsEnabled = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "动态流体背景",
                            secondaryLabel = "播控与歌词页 24Hz 省电流体",
                            checked = appearance.fluidBackgroundEnabled,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(fluidBackgroundEnabled = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "全站共享封面背景",
                            secondaryLabel = "关闭时列表保持纯黑 OLED",
                            checked = appearance.shareBackground,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(shareBackground = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "顶部显示电量百分比",
                            checked = appearance.showBatteryPercent,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(showBatteryPercent = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item { WearM3ListSubHeader(title = "基础配色预设", transformation = SurfaceTransformation(spec)) }

                    for (preset in ThemePreset.entries) {
                        item(key = "preset_${preset.id}") {
                            WearM3RadioRow(
                                label = preset.title,
                                secondaryLabel = preset.subtitle,
                                selected = selectedPreset == preset,
                                onSelect = { onSelectPreset(preset) },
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
