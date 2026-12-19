package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AttackStrategy
import com.example.model.BotSettings
import com.example.ui.theme.ClashGold
import com.example.ui.theme.DarkElixirBlue
import com.example.ui.theme.ElixirViolet
import com.example.ui.theme.EmeraldLive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTab(
    settings: BotSettings,
    onUpdate: ((BotSettings) -> BotSettings) -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("إعدادات الهجوم والقرية", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "تُحفظ تلقائيًا محليًا داخل DataStore بدون اتصال بالإنترنت",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("reset_settings_button"),
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = "إعادة الافتراضي")
                Spacer(Modifier.height(0.dp))
                Text(stringResource(R.string.btn_reset_settings))
            }
        }

        // Two-column layout ideal for landscape
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Left column: Minimum Loot + Search Attempts
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("الحد الأدنى للنهب", style = MaterialTheme.typography.titleMedium)

                    LabeledSlider(
                        label = "الذهب الأدنى",
                        valueText = "${settings.minGold / 1000}K",
                        value = settings.minGold.toFloat(),
                        range = 0f..1_200_000f,
                        color = ClashGold,
                        testTag = "min_gold_slider",
                        onChange = { v -> onUpdate { it.copy(minGold = (v.toInt() / 10_000) * 10_000) } },
                    )
                    LabeledSlider(
                        label = "الإكسير الأدنى",
                        valueText = "${settings.minElixir / 1000}K",
                        value = settings.minElixir.toFloat(),
                        range = 0f..1_200_000f,
                        color = ElixirViolet,
                        testTag = "min_elixir_slider",
                        onChange = { v -> onUpdate { it.copy(minElixir = (v.toInt() / 10_000) * 10_000) } },
                    )
                    LabeledSlider(
                        label = "الدارك الأدنى",
                        valueText = "${settings.minDark}",
                        value = settings.minDark.toFloat(),
                        range = 0f..12_000f,
                        color = DarkElixirBlue,
                        testTag = "min_dark_slider",
                        onChange = { v -> onUpdate { it.copy(minDark = (v.toInt() / 100) * 100) } },
                    )
                    LabeledSlider(
                        label = "محاولات البحث قبل القبول",
                        valueText = "${settings.maxSearchAttempts} محاولة",
                        value = settings.maxSearchAttempts.toFloat(),
                        range = 1f..30f,
                        color = EmeraldLive,
                        testTag = "max_search_slider",
                        onChange = { v -> onUpdate { it.copy(maxSearchAttempts = v.toInt()) } },
                    )
                }
            }

            // Right column: Strategy + Timing + Toggles
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("الاستراتيجية والنشر", style = MaterialTheme.typography.titleMedium)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AttackStrategy.entries.forEach { strat ->
                            val selected = settings.strategy == strat
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdate {
                                        it.copy(
                                            strategy = strat,
                                            deployTaps = strat.defaultDeployTaps,
                                        )
                                    }
                                },
                                label = { Text(strat.labelAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ClashGold.copy(alpha = 0.22f),
                                    selectedLabelColor = ClashGold,
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("strategy_chip_${strat.id}"),
                            )
                        }
                    }

                    Text(
                        settings.strategy.descriptionAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    LabeledSlider(
                        label = "عدد نقرات النشر",
                        valueText = "${settings.deployTaps} نقرة",
                        value = settings.deployTaps.toFloat(),
                        range = 4f..45f,
                        color = ClashGold,
                        testTag = "deploy_taps_slider",
                        onChange = { v -> onUpdate { it.copy(deployTaps = v.toInt()) } },
                    )

                    LabeledSlider(
                        label = "الحد الأدنى للتأخير بين النقرات",
                        valueText = "${settings.tapDelayMinMs}ms",
                        value = settings.tapDelayMinMs.toFloat(),
                        range = 200f..1000f,
                        color = EmeraldLive,
                        testTag = "delay_min_slider",
                        onChange = { v ->
                            val nextMin = (v.toInt() / 25) * 25
                            onUpdate {
                                it.copy(
                                    tapDelayMinMs = nextMin,
                                    tapDelayMaxMs = maxOf(it.tapDelayMaxMs, nextMin + 100),
                                )
                            }
                        },
                    )

                    LabeledSlider(
                        label = "الحد الأقصى للتأخير بين النقرات",
                        valueText = "${settings.tapDelayMaxMs}ms",
                        value = settings.tapDelayMaxMs.toFloat(),
                        range = 350f..2000f,
                        color = EmeraldLive,
                        testTag = "delay_max_slider",
                        onChange = { v ->
                            val nextMax = (v.toInt() / 25) * 25
                            onUpdate { it.copy(tapDelayMaxMs = maxOf(nextMax, it.tapDelayMinMs + 50)) }
                        },
                    )
                }
            }
        }

        // Village Automation Toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ToggleItem(
                    modifier = Modifier.weight(1f),
                    title = "جمع الموارد",
                    checked = settings.enableCollectResources,
                    testTag = "toggle_collect",
                    onToggle = { c -> onUpdate { it.copy(enableCollectResources = c) } },
                )
                ToggleItem(
                    modifier = Modifier.weight(1f),
                    title = "إزالة العوائق",
                    checked = settings.enableClearObstacles,
                    testTag = "toggle_obstacles",
                    onToggle = { c -> onUpdate { it.copy(enableClearObstacles = c) } },
                )
                ToggleItem(
                    modifier = Modifier.weight(1f),
                    title = "تدريب الجيش",
                    checked = settings.enableTrainTroops,
                    testTag = "toggle_train",
                    onToggle = { c -> onUpdate { it.copy(enableTrainTroops = c) } },
                )
                ToggleItem(
                    modifier = Modifier.weight(1f),
                    title = "طلب القوات",
                    checked = settings.enableRequestTroops,
                    testTag = "toggle_request",
                    onToggle = { c -> onUpdate { it.copy(enableRequestTroops = c) } },
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    color: androidx.compose.ui.graphics.Color,
    testTag: String,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = color)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun ToggleItem(
    modifier: Modifier = Modifier,
    title: String,
    checked: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = EmeraldLive,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}
