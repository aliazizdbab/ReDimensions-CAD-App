package com.redimensions.cad.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CadLayer
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.MeasurementItem
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.MeasurementUnit
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.UnitFormatter
import com.redimensions.cad.util.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalibrationDialog(
    strings: AppStrings,
    activeProfile: CalibrationProfile,
    allProfiles: List<CalibrationProfile>,
    defaultUnit: MeasurementUnit,
    onApply: (name: String, value: Double, unit: MeasurementUnit, indepXY: Boolean, yRatio: Double, createNew: Boolean) -> Unit,
    onSelectExisting: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var profileName by remember { mutableStateOf(activeProfile.name) }
    var valueText by remember { mutableStateOf(activeProfile.referenceRealValue?.toString() ?: "") }
    var selectedUnit by remember { mutableStateOf(defaultUnit) }
    var independentXY by remember { mutableStateOf(activeProfile.independentXY) }
    var ySkewText by remember { mutableStateOf("1.00") }
    var createNew by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Straighten, contentDescription = null) },
        title = { Text(strings.calibrationTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text(strings.realDistance) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(strings.unitLabel, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MeasurementUnit.entries.forEach { u ->
                        FilterChip(
                            selected = selectedUnit == u,
                            onClick = { selectedUnit = u },
                            label = { Text(u.symbol) }
                        )
                    }
                }

                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    label = { Text(strings.profileName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = createNew, onCheckedChange = { createNew = it })
                    Text(strings.addNewProfile, style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = independentXY, onCheckedChange = { independentXY = it })
                    Text(strings.axisSkewCheck, style = MaterialTheme.typography.bodySmall)
                }

                if (independentXY) {
                    OutlinedTextField(
                        value = ySkewText,
                        onValueChange = { ySkewText = it },
                        label = { Text(strings.yScaleFactor) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (allProfiles.size > 1) {
                    HorizontalDivider()
                    Text(strings.calibrationProfiles, style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        allProfiles.forEach { prof ->
                            FilterChip(
                                selected = prof.id == activeProfile.id,
                                onClick = {
                                    onSelectExisting(prof.id)
                                    onDismiss()
                                },
                                label = { Text(prof.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = valueText.replace(',', '.').toDoubleOrNull()
                    if (v != null && v > 0.0) {
                        val yRatio = ySkewText.replace(',', '.').toDoubleOrNull() ?: 1.0
                        onApply(profileName, v, selectedUnit, independentXY, yRatio, createNew)
                    }
                }
            ) { Text(strings.apply) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun SnapSettingsDialog(
    strings: AppStrings,
    settings: AppSettings,
    onToggleSnap: (SnapMode) -> Unit,
    onToggleOrtho: () -> Unit,
    onTogglePolar: () -> Unit,
    onToggleLoupe: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.snapSettings) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.ortho)
                    Switch(checked = settings.orthoEnabled, onCheckedChange = { onToggleOrtho() })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.polar)
                    Switch(checked = settings.polarEnabled, onCheckedChange = { onTogglePolar() })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.loupeEnableLabel)
                    Switch(checked = settings.loupeEnabled, onCheckedChange = { onToggleLoupe() })
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SnapMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleSnap(mode) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = mode in settings.enabledSnaps,
                            onCheckedChange = { onToggleSnap(mode) }
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.snapName(mode), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(strings.done) }
        }
    )
}

@Composable
fun LayerPanelDialog(
    strings: AppStrings,
    layers: List<CadLayer>,
    hiddenLayers: Set<String>,
    showPdfOverlay: Boolean,
    isPdfWithVectors: Boolean,
    onToggleLayer: (String) -> Unit,
    onTogglePdfOverlay: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Layers, contentDescription = null) },
        title = { Text(strings.layers) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isPdfWithVectors) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PDF Vector Overlay", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = showPdfOverlay, onCheckedChange = { onTogglePdfOverlay() })
                    }
                    HorizontalDivider()
                }
                if (layers.isEmpty()) {
                    Text(strings.noLayers, style = MaterialTheme.typography.bodyMedium)
                } else {
                    layers.forEach { layer ->
                        val visible = layer.name !in hiddenLayers
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleLayer(layer.name) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(layer.colorArgb))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = layer.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(checked = visible, onCheckedChange = { onToggleLayer(layer.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(strings.close) }
        }
    )
}

@Composable
fun MeasurementEditDialog(
    strings: AppStrings,
    item: MeasurementItem,
    onSave: (label: String, colorArgb: Long, locked: Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember(item.id) { mutableStateOf(item.label) }
    var colorArgb by remember(item.id) { mutableStateOf(item.colorArgb) }
    var locked by remember(item.id) { mutableStateOf(item.locked) }

    val palette = listOf(
        0xFF38BDF8L, 0xFFF59E0BL, 0xFF10B981L, 0xFFA855F7L,
        0xFFF43F5EL, 0xFFFACC15L, 0xFF22D3EEL, 0xFFFFFFFFL
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.editMeasurement) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(strings.customLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(strings.colorLabel, style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    palette.forEach { col ->
                        val selected = col == colorArgb
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(col))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) Color.White else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { colorArgb = col },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.lockMeasurement, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = locked, onCheckedChange = { locked = it })
                }

                if (!locked) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.delete, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(label, colorArgb, locked) }) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun ExportDialog(
    strings: AppStrings,
    onExport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Share, contentDescription = null) },
        title = { Text(strings.exportTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(
                    "PNG" to strings.exportPng,
                    "PDF" to strings.exportPdf,
                    "CSV" to strings.exportCsv,
                    "DXF" to strings.exportDxf,
                    "BACKUP" to strings.exportBackup
                )
                options.forEach { (fmt, title) ->
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExport(fmt)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(title, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        }
    )
}

@Composable
fun MeasurementsListDialog(
    strings: AppStrings,
    measurements: List<MeasurementItem>,
    calibrations: Map<String, CalibrationProfile>,
    activeCalibration: CalibrationProfile,
    settings: AppSettings,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.measurementsList} (${measurements.size})") },
        text = {
            if (measurements.isEmpty()) {
                Text(strings.noMeasurementsYet, style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    measurements.forEachIndexed { idx, item ->
                        val cal = calibrations[item.calibrationProfileId] ?: activeCalibration
                        val eval = GeometryMath.evaluate(item, cal)
                        val unit = settings.displayUnit
                        val valueText = when {
                            eval.isAngle -> UnitFormatter.formatAngle(eval.primaryValueMmOrDeg, 1)
                            eval.isArea -> UnitFormatter.formatArea(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces)
                            item.type == MeasurementType.CIRCLE_VECTOR || item.type == MeasurementType.CIRCLE_3PT -> {
                                val r = UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
                                val d = UnitFormatter.formatLength(eval.secondaryValueMm ?: 0.0, unit, settings.decimalPlaces, settings.imperialFormat)
                                "R $r | Ø $d"
                            }
                            else -> UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelect(item.id)
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(item.colorArgb))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label.ifBlank { "#${idx + 1} • ${item.type.name}" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = valueText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.close) }
        }
    )
}
