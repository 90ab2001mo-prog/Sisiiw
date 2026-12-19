package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BotSettings
import com.example.model.BotState
import com.example.model.BotTelemetry
import com.example.model.ResolutionStatus
import com.example.model.TemplateManifest
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ClashGold
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.DarkElixirBlue
import com.example.ui.theme.ElixirViolet
import com.example.ui.theme.EmeraldLive
import kotlinx.coroutines.delay

@Composable
fun ControlTab(
    telemetry: BotTelemetry,
    settings: BotSettings,
    manifest: TemplateManifest,
    isCapturing: Boolean,
    isAccessibilityConnected: Boolean,
    resolutionStatus: ResolutionStatus,
    captureResolution: Pair<Int, Int>,
    onStartBot: () -> Unit,
    onStopBot: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestProjection: () -> Unit,
    onStopProjection: () -> Unit,
    onOpenCalibration: () -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(telemetry.isRunning) {
        while (telemetry.isRunning) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val calibratedCount = remember(manifest) { manifest.templates.count { it.calibrated } }
    val totalCount = manifest.templates.size.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Resolution mismatch alert
        AnimatedVisibility(visible = resolutionStatus.isMismatch) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CrimsonStop.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().testTag("resolution_mismatch_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = "تحذير دقة الشاشة",
                        tint = AmberWarn,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.resolution_warning,
                            resolutionStatus.currentWidth,
                            resolutionStatus.currentHeight,
                            resolutionStatus.referenceWidth,
                            resolutionStatus.referenceHeight,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Hero control banner (landscape 2-column split)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (telemetry.isRunning) EmeraldLive.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = if (telemetry.isRunning) {
                                listOf(EmeraldLive.copy(alpha = 0.14f), Color.Transparent)
                            } else {
                                listOf(ClashGold.copy(alpha = 0.10f), Color.Transparent)
                            }
                        )
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        telemetry.isPausedForBreak -> AmberWarn
                                        telemetry.isRunning -> EmeraldLive
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                )
                        )
                        Text(
                            text = when {
                                telemetry.isPausedForBreak -> stringResource(R.string.status_break)
                                telemetry.isRunning -> "${stringResource(R.string.status_running)} • ${telemetry.currentState.labelAr}"
                                else -> stringResource(R.string.status_stopped)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "الاستراتيجية: ${settings.strategy.labelAr} • النشر: ${settings.deployTaps} نقرة • محاولات البحث: ${telemetry.searchAttempts}/${settings.maxSearchAttempts}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    telemetry.stopReason?.takeIf { !telemetry.isRunning }?.let { reason ->
                        Text(
                            text = "آخر سبب إيقاف: $reason",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = onOpenCalibration,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("open_calibration_button"),
                    ) {
                        Icon(Icons.Rounded.Crop, contentDescription = "معايرة", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("معايرة ($calibratedCount/$totalCount)")
                    }

                    Button(
                        onClick = if (telemetry.isRunning) onStopBot else onStartBot,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (telemetry.isRunning) CrimsonStop else ClashGold,
                            contentColor = if (telemetry.isRunning) Color.White else MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag(if (telemetry.isRunning) "stop_bot_button" else "start_bot_button"),
                    ) {
                        Icon(
                            if (telemetry.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (telemetry.isRunning) "إيقاف" else "تشغيل",
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (telemetry.isRunning) R.string.btn_stop_bot else R.string.btn_start_bot),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Permission & readiness cards row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReadinessCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.AccessibilityNew,
                title = "إمكانية الوصول (Accessibility)",
                subtitle = if (isAccessibilityConnected) "متصل وجاهز للنقر والزر العائم" else "غير مفعّل — افتح الإعدادات",
                isReady = isAccessibilityConnected,
                actionLabel = if (isAccessibilityConnected) "إعدادات" else "تفعيل",
                testTag = "accessibility_permission_button",
                onAction = onOpenAccessibilitySettings,
            )

            ReadinessCard(
                modifier = Modifier.weight(1f),
                icon = if (isCapturing) Icons.Rounded.ScreenShare else Icons.Rounded.StopScreenShare,
                title = "تصوير الشاشة (MediaProjection)",
                subtitle = if (isCapturing) {
                    val (w, h) = captureResolution
                    "نشط محليًا (${w}x${h}) • ~500ms"
                } else {
                    "غير نشط — امنح الإذن لالتقاط الفريمات"
                },
                isReady = isCapturing,
                actionLabel = if (isCapturing) "إيقاف" else "منح",
                testTag = "projection_permission_button",
                onAction = if (isCapturing) onStopProjection else onRequestProjection,
            )

            ReadinessCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.AutoFixHigh,
                title = "القوالب المعايَرة",
                subtitle = "$calibratedCount من $totalCount جاهز • دقة ${resolutionStatus.currentWidth}x${resolutionStatus.currentHeight}",
                isReady = calibratedCount >= 5,
                actionLabel = "معايرة",
                testTag = "calibration_shortcut_button",
                onAction = onOpenCalibration,
            )
        }

        // Telemetry metrics strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricTile(
                modifier = Modifier.weight(1f),
                label = "الذهب المقروء",
                value = formatNumber(telemetry.lastLoot.gold),
                sub = "الحد: ${formatNumber(settings.minGold)}",
                accent = ClashGold,
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                label = "الإكسير المقروء",
                value = formatNumber(telemetry.lastLoot.elixir),
                sub = "الحد: ${formatNumber(settings.minElixir)}",
                accent = ElixirViolet,
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                label = "الدارك المقروء",
                value = formatNumber(telemetry.lastLoot.dark),
                sub = "الحد: ${formatNumber(settings.minDark)}",
                accent = DarkElixirBlue,
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                label = "المعارك / الثقة",
                value = "${telemetry.battlesCompleted} معركة",
                sub = "ثقة: ${(telemetry.lastConfidence * 100).toInt()}%",
                accent = EmeraldLive,
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                label = "الاستراحة القادمة",
                value = if (telemetry.isRunning) formatCountdown(telemetry.nextBreakMs - nowMs) else "--:--",
                sub = if (telemetry.isPausedForBreak) formatCountdown(telemetry.breakEndsMs - nowMs) else "كل ${settings.breakIntervalMinMinutes}-${settings.breakIntervalMaxMinutes}د",
                accent = AmberWarn,
            )
        }

        // Explicit 11-state pipeline visualizer
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = ClashGold, modifier = Modifier.size(18.dp))
                    Text("مخطط آلة الحالات (FSM)", style = MaterialTheme.typography.titleMedium)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BotState.entries.forEach { st ->
                        val active = telemetry.currentState == st
                        Surface(
                            color = if (active) ClashGold.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) ClashGold else MaterialTheme.colorScheme.outline,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = st.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) ClashGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = st.labelAr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (isReady) EmeraldLive.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else icon,
                    contentDescription = title,
                    tint = if (isReady) EmeraldLive else AmberWarn,
                    modifier = Modifier.size(22.dp),
                )
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag),
                ) {
                    Text(actionLabel)
                }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    sub: String,
    accent: Color,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun formatNumber(value: Int): String = when {
    value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000f)
    value >= 1_000 -> "${value / 1_000}K"
    else -> value.toString()
}

private fun formatCountdown(remainingMs: Long): String {
    if (remainingMs <= 0L) return "00:00"
    val totalSec = remainingMs / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}
