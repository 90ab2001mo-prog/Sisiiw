package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.ClashGold

private enum class DashboardRoute(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    CONTROL(R.string.nav_control, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Tune, Icons.Outlined.Tune),
    TEMPLATES(R.string.nav_templates, Icons.Rounded.Crop, Icons.Outlined.Crop),
    LOGS(R.string.nav_logs, Icons.Rounded.Terminal, Icons.Outlined.Terminal),
}

@Composable
fun MainScreen(
    viewModel: BotViewModel,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestProjection: () -> Unit,
    onStopProjection: () -> Unit,
    onOpenCalibration: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val manifest by viewModel.manifest.collectAsStateWithLifecycle()
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val captureResolution by viewModel.captureResolution.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val resolutionStatus by viewModel.resolutionStatus.collectAsStateWithLifecycle()

    var route by rememberSaveable { mutableStateOf(DashboardRoute.CONTROL) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            NavigationRail(
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxHeight(),
                header = {
                    Text(
                        text = "CP",
                        style = MaterialTheme.typography.titleLarge,
                        color = ClashGold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                    )
                },
            ) {
                DashboardRoute.entries.forEach { item ->
                    val selected = route == item
                    NavigationRailItem(
                        selected = selected,
                        onClick = { route = item },
                        icon = {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = stringResource(item.labelRes),
                            )
                        },
                        label = { Text(stringResource(item.labelRes)) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = ClashGold,
                            selectedTextColor = ClashGold,
                            indicatorColor = ClashGold.copy(alpha = 0.16f),
                        ),
                        modifier = Modifier.testTag("nav_${item.name.lowercase()}"),
                    )
                }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outline)

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (route) {
                    DashboardRoute.CONTROL -> ControlTab(
                        telemetry = telemetry,
                        settings = settings,
                        manifest = manifest,
                        isCapturing = isCapturing,
                        isAccessibilityConnected = isAccessibilityConnected,
                        resolutionStatus = resolutionStatus,
                        captureResolution = captureResolution,
                        onStartBot = viewModel::startBot,
                        onStopBot = viewModel::stopBot,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onRequestProjection = onRequestProjection,
                        onStopProjection = onStopProjection,
                        onOpenCalibration = onOpenCalibration,
                    )

                    DashboardRoute.SETTINGS -> SettingsTab(
                        settings = settings,
                        onUpdate = viewModel::updateSettings,
                        onReset = viewModel::resetSettings,
                    )

                    DashboardRoute.TEMPLATES -> TemplatesTab(
                        manifest = manifest,
                        resolutionStatus = resolutionStatus,
                        storagePath = viewModel.getTemplateStoragePath(),
                        onOpenCalibration = onOpenCalibration,
                        onDeleteTemplate = viewModel::deleteTemplate,
                    )

                    DashboardRoute.LOGS -> LogsTab(
                        logs = logs,
                        onClear = viewModel::clearLogs,
                    )
                }
            }
        }
    }
}
