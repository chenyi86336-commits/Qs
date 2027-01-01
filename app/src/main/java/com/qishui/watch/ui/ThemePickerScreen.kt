package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.MotionLevel
import com.qishui.watch.state.PowerSaverStore
import com.qishui.watch.ui.components.VectorBatterySaverIcon
import com.qishui.watch.ui.components.VectorCheckIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.theme.ThemePreset

@Composable
private fun DualColorSwatch(primary: Color, secondary: Color) {
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .offset(x = 9.dp)
                .clip(CircleShape)
                .background(secondary)
                .border(1.dp, Color.Black.copy(alpha = 0.55f), CircleShape),
        )
        Box(
            modifier = Modifier
                .size(15.dp)
                .clip(CircleShape)
                .background(primary)
                .border(1.dp, Color.Black.copy(alpha = 0.65f), CircleShape),
        )
    }
}

@Composable
fun ThemePickerScreen(
    selectedPreset: ThemePreset,
    onSelectPreset: (ThemePreset) -> Unit,
    onOpenPowerSaver: () -> Unit = {},
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val power by PowerSaverStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val isPowerPreset = power.isEffectivePowerSaver
    val isImmersivePreset = !isPowerPreset && appearance.motionLevel == MotionLevel.HIGH && appearance.rhythmVisualizerEnabled
    val isBalancedPreset = !isPowerPreset && !isImmersivePreset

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

                    item { WearM3ListSubHeader("一键视觉预设", transformation = SurfaceTransformation(spec)) }
                    item {
                        WearM3RadioRow(
                            label = "均衡 (推荐)",
                            secondaryLabel = "流体背景 + 花瓣旋转 · 省电顺滑",
                            selected = isBalancedPreset,
                            onSelect = { AppearanceSettingsStore.applyPresetBalanced(); WearToastHost.show("已切至均衡预设") },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                    item {
                        WearM3RadioRow(
                            label = "沉浸视觉",
                            secondaryLabel = "全开律动条与立体翻转 · 耗电较高",
                            selected = isImmersivePreset,
                            onSelect = { AppearanceSettingsStore.applyPresetImmersive(); WearToastHost.show("已切至沉浸预设") },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                    item {
                        WearM3RadioRow(
                            label = "省电静谧",
                            secondaryLabel = "无损停动画与流体 · 退出自动还原",
                            selected = isPowerPreset,
                            onSelect = { AppearanceSettingsStore.applyPresetPowerSaver(); WearToastHost.show("已开启省电模式") },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "省电自动策略详情",
                            secondaryLabel = power.shortSummary(),
                            showChevron = true,
                            onClick = onOpenPowerSaver,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorBatterySaverIcon(scheme.primary, 18.dp) },
                        )
                    }

                    item { WearM3ListSubHeader("主题配色", transformation = SurfaceTransformation(spec)) }
                    for (preset in ThemePreset.entries) {
                        item(key = "preset_${preset.id}") {
                            val selected = selectedPreset == preset
                            WearM3ListButton(
                                label = preset.title,
                                secondaryLabel = preset.subtitle,
                                highlighted = selected,
                                leadingSlotSize = 26.dp,
                                onClick = { WearHaptics.tick(view); onSelectPreset(preset); WearToastHost.show("主题: ${preset.title}") },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { DualColorSwatch(preset.previewPrimary, preset.previewSecondary) },
                                trailingContent = if (selected) { { VectorCheckIcon(color = scheme.primary, size = 17.dp) } } else null,
                            )
                        }
                    }

                    item { WearM3ListSubHeader("页面转场动效", transformation = SurfaceTransformation(spec)) }
                    for (lv in MotionLevel.entries) {
                        item(key = "ml_${lv.id}") {
                            WearM3RadioRow(
                                label = lv.label, secondaryLabel = lv.desc, selected = appearance.motionLevel == lv,
                                onSelect = { AppearanceSettingsStore.update { it.copy(motionLevel = lv, flip3dAnimationEnabled = lv == MotionLevel.HIGH) } },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item { WearM3ListSubHeader("视觉细节", transformation = SurfaceTransformation(spec)) }
                    item { WearM3SwitchRow("封面动态取色", appearance.coverColorsEnabled, { v -> AppearanceSettingsStore.update { it.copy(coverColorsEnabled = v) } }, secondaryLabel = "随当前专辑配色 · 极低耗电", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("动态流体背景", appearance.fluidBackgroundEnabled, { v -> AppearanceSettingsStore.update { it.copy(fluidBackgroundEnabled = v) } }, secondaryLabel = "切歌波浪微光 · 中等耗电", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("花瓣播放旋转", appearance.petalRotateEnabled, { v -> AppearanceSettingsStore.update { it.copy(petalRotateEnabled = v) } }, secondaryLabel = "播放时外环缓慢自转 · 轻度耗电", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("实时律动指示器", appearance.rhythmVisualizerEnabled, { v -> AppearanceSettingsStore.update { it.copy(rhythmVisualizerEnabled = v) } }, secondaryLabel = "播控页音频跳动条 · 增加耗电", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("3D 封面流模式", appearance.coverFlowEnabled, { v -> AppearanceSettingsStore.update { it.copy(coverFlowEnabled = v) } }, secondaryLabel = "歌单默认 3D 翻页（可随时切回列表）", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("Hi-Res 音质角标", appearance.hiResBadgeEnabled, { v -> AppearanceSettingsStore.update { it.copy(hiResBadgeEnabled = v) } }, secondaryLabel = "播控页显示 Hi-Res / SQ / HQ 标", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("高清封面缓存", appearance.hdCoverCacheEnabled, { v -> AppearanceSettingsStore.update { it.copy(hdCoverCacheEnabled = v) } }, secondaryLabel = "封面更清晰 · 略增内存占用", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("全站共享背景", appearance.shareBackground, { v -> AppearanceSettingsStore.update { it.copy(shareBackground = v) } }, secondaryLabel = "列表页底层透出暗调模糊封面", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }

                    item { WearM3ListSubHeader("屏幕与顶栏", transformation = SurfaceTransformation(spec)) }
                    item {
                        WearM3SwitchRow(
                            label = "微光防烧屏常亮",
                            secondaryLabel = "软件微光(非系统AOD) · 15秒闲置暗屏 · 较耗电",
                            checked = appearance.aodDimModeEnabled,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(aodDimModeEnabled = v) } },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                    item {
                        WearM3SwitchRow(
                            label = "顶栏电量显示",
                            secondaryLabel = "在顶部弯曲时间旁显示电量 %",
                            checked = appearance.showBatteryPercent,
                            onCheckedChange = { v -> AppearanceSettingsStore.update { it.copy(showBatteryPercent = v) } },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }
            }
        }
    }
}
