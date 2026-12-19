package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ResolutionStatus
import com.example.model.TemplateManifest
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ClashGold
import com.example.ui.theme.CrimsonStop
import com.example.ui.theme.EmeraldLive

@Composable
fun TemplatesTab(
    manifest: TemplateManifest,
    resolutionStatus: ResolutionStatus,
    storagePath: String,
    onOpenCalibration: () -> Unit,
    onDeleteTemplate: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("قوالب الرؤية الحاسوبية (templates.json)", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "الدقة المرجعية: ${if (resolutionStatus.hasReference) "${resolutionStatus.referenceWidth}x${resolutionStatus.referenceHeight}" else "غير معايرة بعد"} • المسار: $storagePath",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (resolutionStatus.isMismatch) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onOpenCalibration,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClashGold,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("templates_open_calibration_button"),
            ) {
                Icon(Icons.Rounded.Crop, contentDescription = "معايرة", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("فتح شاشة المعايرة")
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 230.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(manifest.templates, key = { it.name }) { spec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (spec.calibrated) EmeraldLive.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (spec.calibrated) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (spec.calibrated) "معاير" else "غير معاير",
                                    tint = if (spec.calibrated) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(spec.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            }
                            if (spec.calibrated) {
                                IconButton(
                                    onClick = { onDeleteTemplate(spec.name) },
                                    modifier = Modifier.testTag("delete_template_${spec.name}"),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "حذف القالب",
                                        tint = CrimsonStop,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Text(
                            text = "${spec.name}.png",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClashGold,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = if (spec.width > 0) "${spec.width}×${spec.height}" else "—",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = "عتبة: ${(spec.threshold * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
