package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.state.AutoPowerSaverPolicy
import com.qishui.watch.state.PowerSaverStore
import com.qishui.watch.state.PowerSaverTriggerReason
import com.qishui.watch.ui.components.VectorBatterySaverIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearToastHost

@Composable
fun PowerSaverScreen(onBack: () -> Unit) {
    val view = LocalView.current
    val power by PowerSaverStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val statusTitle = when (power.triggerReason) {
        PowerSaverTriggerReason.MANUAL -> "省电中 · 手动开启"
        PowerSaverTriggerReason.SYSTEM -> "省电中 · 手表系统省电"
        PowerSaverTriggerReason.LOW_BATTERY -> "省电中 · 电量 ${power.batteryPercent}%"
        PowerSaverTriggerReason.NONE -> if (power.isCharging) "充电中 (${power.batteryPercent}%)" else "当前正常 (${power.batteryPercent}%)"
    }
    val statusSub = when (power.triggerReason) {
        PowerSaverTriggerReason.MANUAL -> "关闭下方「手动省电」即可无损恢复原外观"
        PowerSaverTriggerReason.SYSTEM -> "关闭手表系统省电或插电后自动恢复"
        PowerSaverTriggerReason.LOW_BATTERY -> "充至 ${power.exitThreshold}% 或插入充电自动恢复"
        PowerSaverTriggerReason.NONE -> if (power.isCharging) "充电时自动省电策略暂停，拔电后自动评估" else "未触发省电，所有外观按你的设置运行"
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
                        ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            Text(text = "省电模式")
                        }
                    }

                    // 1. 当前实时省电状态与退出指引（纯展示卡）
                    item {
                        WearInfoCard(
                            title = statusTitle,
                            subtitle = statusSub,
                            highlighted = power.isEffectivePowerSaver,
                            leading = {
                                VectorBatterySaverIcon(
                                    color = if (power.isEffectivePowerSaver) scheme.primary else scheme.onSurfaceVariant,
                                    size = 20.dp,
                                )
                            },
                        )
                    }

                    // 2. 手动省电总开关（独立于外观设置，退出无损还原）
                    item {
                        WearM3SwitchRow(
                            label = "手动省电模式",
                            secondaryLabel = "随时开启或关闭，不修改你的外观开关",
                            checked = power.manualEnabled,
                            onCheckedChange = { enabled ->
                                PowerSaverStore.setManualEnabled(enabled)
                                WearToastHost.show(if (enabled) "已开启省电模式" else "已关闭手动省电")
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    // 3. 自动策略三选一
                    item { WearM3ListSubHeader("自动触发策略（充电时暂停）", transformation = SurfaceTransformation(spec)) }
                    for (policy in AutoPowerSaverPolicy.entries) {
                        item(key = "ps_pol_${policy.id}") {
                            WearM3RadioRow(
                                label = policy.label,
                                secondaryLabel = policy.desc,
                                selected = power.autoPolicy == policy,
                                onSelect = {
                                    PowerSaverStore.setAutoPolicy(policy)
                                    val shortName = policy.label.substringBefore(" (")
                                    WearToastHost.show("策略: $shortName")
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    // 4. 低电量阈值三档（10% / 20% / 30%，带 +5% 防抖迟滞）
                    if (power.autoPolicy == AutoPowerSaverPolicy.LOW_BATTERY) {
                        item { WearM3ListSubHeader("低电量阈值（+${5}% 迟滞防抖）", transformation = SurfaceTransformation(spec)) }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                for (th in PowerSaverStore.THRESHOLD_OPTIONS) {
                                    val selected = power.lowBatteryThreshold == th
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerLow)
                                            .clickable {
                                                if (!selected) {
                                                    WearHaptics.tick(view)
                                                    PowerSaverStore.setLowBatteryThreshold(th)
                                                    WearToastHost.show("低于 ${th}% 自动省电，充至 ${th + 5}% 恢复")
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${th}%",
                                            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 5. 诚实透明降耗明细
                    item { WearM3ListSubHeader("省电开启后会降低", transformation = SurfaceTransformation(spec)) }
                    item {
                        WearInfoCard(
                            title = "动画与渲染降耗（不影响播歌）",
                            subtitle = "停流体与花瓣旋转 · 关律动/倒影/模糊 · 转场降为淡入淡出 · 歌词整行高亮 · 封面降为普通分辨率。退出后自动恢复原设置。",
                        )
                    }
                }
            }
        }
    }
}
