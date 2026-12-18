package com.redimensions.cad.ui.workspace

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Pentagon
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.redimensions.cad.data.SettingsStore
import com.redimensions.cad.model.AppLanguage
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.MeasurementTool
import com.redimensions.cad.model.MeasurementUnit
import com.redimensions.cad.model.UnitFormatter
import com.redimensions.cad.ui.canvas.CadCanvasView
import com.redimensions.cad.util.AppStrings

@Composable
fun WorkspaceScreen(
    viewModel: WorkspaceViewModel,
    settingsStore: SettingsStore,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val strings = remember(settings.language) { AppStrings(settings.language) }
    val context = LocalContext.current

    var canvasViewRef by remember { mutableStateOf<CadCanvasView?>(null) }
    var showSnapDialog by remember { mutableStateOf(false) }
    var showLayerDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showEditSelectedDialog by remember { mutableStateOf(false) }
    var showMeasurementsList by remember { mutableStateOf(false) }

    val project = state.project
    val activeCal = viewModel.activeCalibration()
    val pageMeasurements = remember(project?.measurements, state.currentPage) {
        project?.measurements?.filter { it.pageIndex == state.currentPage }.orEmpty()
    }
    val selectedMeasurement = remember(pageMeasurements, state.selectedMeasurementId) {
        pageMeasurements.firstOrNull { it.id == state.selectedMeasurementId }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. Fullscreen 60fps Native CAD Canvas
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                CadCanvasView(ctx).also { view ->
                    canvasViewRef = view
                    view.onPointCommitted = { pt, snap -> viewModel.onPointCommitted(pt, snap) }
                    view.onSelectMeasurement = { id -> viewModel.selectMeasurement(id) }
                    view.onEraseMeasurement = { id -> viewModel.deleteMeasurement(id) }
                    view.onControlPointMoved = { id, idx, pt -> viewModel.moveControlPoint(id, idx, pt) }
                    view.onControlPointDragFinished = { viewModel.finishControlPointDrag() }
                    view.onCursorMoved = { pt, snap, zoom -> viewModel.onCursorMoved(pt, snap, zoom) }
                }
            },
            update = { view ->
                view.document = state.document
                view.measurements = pageMeasurements
                view.calibrationsById = project?.calibrations?.associateBy { it.id }.orEmpty()
                view.activeCalibration = activeCal
                view.settings = settings
                view.hiddenLayers = project?.hiddenLayers.orEmpty()
                view.activeTool = state.activeTool
                view.draftPoints = state.draftPoints
                view.selectedMeasurementId = state.selectedMeasurementId
                view.showPdfVectorOverlay = state.showPdfVectorOverlay
            }
        )

        // Loading indicator
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x990B1120)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        // 2. Floating Top HUD Bar
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = project?.name ?: "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val scaleLabel = if (activeCal.isCalibrated) {
                            "${activeCal.name} (${settings.displayUnit.symbol})"
                        } else {
                            strings.notCalibrated
                        }
                        Text(
                            text = "$scaleLabel • ${state.zoomPercent.toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeCal.isCalibrated) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                            maxLines = 1
                        )
                    }

                    // Instant unit switcher chip
                    AssistChip(
                        onClick = {
                            val units = MeasurementUnit.entries
                            val next = units[(units.indexOf(settings.displayUnit) + 1) % units.size]
                            settingsStore.update { it.copy(displayUnit = next) }
                        },
                        label = {
                            Text(
                                settings.displayUnit.symbol,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    )

                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = state.canUndo,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = strings.undo, modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = state.canRedo,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = strings.redo, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { showMeasurementsList = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = strings.measurementsList, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { showExportDialog = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Share, contentDescription = strings.exportTitle, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = strings.settings, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Live Coordinates + Snap Mode + Multi-page PDF HUD Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                ) {
                    val c = state.cursorWorld
                    val xStr = if (c != null) UnitFormatter.formatCoordinate(c.x * activeCal.mmPerDocUnitX, settings.displayUnit, settings.decimalPlaces) else "—"
                    val yStr = if (c != null) UnitFormatter.formatCoordinate(c.y * activeCal.effectiveMmPerDocUnitY, settings.displayUnit, settings.decimalPlaces) else "—"
                    val snapTag = state.activeSnap?.mode?.name?.take(6)?.let { " | ⌖$it" } ?: ""
                    Text(
                        text = "X:$xStr  Y:$yStr ${settings.displayUnit.symbol}$snapTag",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                // Multi-page PDF switcher
                val pageCount = state.document?.pageCount ?: 1
                if (pageCount > 1) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.switchPage(state.currentPage - 1) },
                                enabled = state.currentPage > 0,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                "${state.currentPage + 1}/$pageCount",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { viewModel.switchPage(state.currentPage + 1) },
                                enabled = state.currentPage < pageCount - 1,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // DWG/SKP Fallback Warning Banner
            val warning = state.document?.warning
            if (warning != null && !state.dismissWarning) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (settings.language == AppLanguage.ARABIC) warning.titleAr else warning.titleEn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = if (settings.language == AppLanguage.ARABIC) warning.messageAr else warning.messageEn,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = { viewModel.dismissWarningBanner() }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Contextual Tool Hint / Multi-Point Action Bar
            val toolHint = when (state.activeTool) {
                MeasurementTool.CALIBRATE_2PT -> strings.calibrateHint
                MeasurementTool.LINEAR_CHAIN -> strings.chainHint
                MeasurementTool.AREA_POLYGON -> strings.polygonHint
                MeasurementTool.CIRCLE_3PT -> strings.circle3PtHint
                MeasurementTool.ANGLE_3PT -> strings.angle3PtHint
                MeasurementTool.ANGLE_2LINE -> strings.angle2LineHint
                MeasurementTool.CIRCLE_VECTOR -> strings.vectorCircleHint
                else -> null
            }
            if (toolHint != null || selectedMeasurement != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (selectedMeasurement != null) {
                            Text(
                                text = selectedMeasurement.label.ifBlank { selectedMeasurement.type.name },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showEditSelectedDialog = true }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.editMeasurement, fontSize = 12.sp)
                            }
                        } else if (toolHint != null) {
                            Text(
                                text = toolHint,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.draftPoints.isNotEmpty()) {
                                val isMulti = state.activeTool == MeasurementTool.LINEAR_CHAIN ||
                                    state.activeTool == MeasurementTool.AREA_POLYGON
                                if (isMulti) {
                                    TextButton(onClick = { viewModel.finishMultiPointDraft() }) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(strings.done, fontSize = 12.sp)
                                    }
                                }
                                IconButton(onClick = { viewModel.cancelDraft() }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = strings.cancel, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Collapsible Floating Bottom CAD Toolbars
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Quick precision toggles strip (OSNAP, Ortho, Polar, Layers, Rotate, Fit, Collapse)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = settings.enabledSnaps.isNotEmpty(),
                        onClick = { showSnapDialog = true },
                        leadingIcon = { Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.snapSettings, fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = settings.orthoEnabled,
                        onClick = {
                            settingsStore.update { it.copy(orthoEnabled = !it.orthoEnabled, polarEnabled = false) }
                        },
                        label = { Text(strings.ortho, fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = settings.polarEnabled,
                        onClick = {
                            settingsStore.update { it.copy(polarEnabled = !it.polarEnabled, orthoEnabled = false) }
                        },
                        label = { Text(strings.polar, fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = { showLayerDialog = true },
                        leadingIcon = { Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.layers, fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = {
                            settingsStore.update {
                                it.copy(annotationScale = (it.annotationScale - 0.15f).coerceAtLeast(0.7f))
                            }
                        },
                        label = { Text("A-", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    )
                    AssistChip(
                        onClick = {
                            settingsStore.update {
                                it.copy(annotationScale = (it.annotationScale + 0.15f).coerceAtMost(2.5f))
                            }
                        },
                        label = { Text("A+", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    )
                    AssistChip(
                        onClick = { canvasViewRef?.rotateBy(90f) },
                        leadingIcon = { Icon(Icons.Default.Rotate90DegreesCw, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("90°", fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = { canvasViewRef?.fitToScreen() },
                        leadingIcon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.resetView, fontSize = 11.sp) }
                    )
                }

                Spacer(Modifier.width(4.dp))
                FilledTonalIconButton(
                    onClick = { viewModel.toggleToolbarCollapsed() },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        if (state.toolbarCollapsed) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                }
            }

            // Main Measurement Tool Ribbon
            AnimatedVisibility(visible = !state.toolbarCollapsed) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 6.dp
                ) {
                    val tools = listOf(
                        MeasurementTool.SELECT to Icons.Default.TouchApp,
                        MeasurementTool.CALIBRATE_2PT to Icons.Default.Straighten,
                        MeasurementTool.LINEAR_ALIGNED to Icons.Default.LinearScale,
                        MeasurementTool.LINEAR_HORIZONTAL to Icons.Default.LinearScale,
                        MeasurementTool.LINEAR_VERTICAL to Icons.Default.LinearScale,
                        MeasurementTool.LINEAR_CHAIN to Icons.Default.Add,
                        MeasurementTool.ANGLE_3PT to Icons.Default.Architecture,
                        MeasurementTool.ANGLE_2LINE to Icons.Default.Architecture,
                        MeasurementTool.CIRCLE_VECTOR to Icons.Default.RadioButtonUnchecked,
                        MeasurementTool.CIRCLE_3PT to Icons.Default.RadioButtonUnchecked,
                        MeasurementTool.AREA_POLYGON to Icons.Default.Pentagon,
                        MeasurementTool.AREA_RECTANGLE to Icons.Default.CropSquare,
                        MeasurementTool.AREA_CIRCLE to Icons.Default.RadioButtonUnchecked,
                        MeasurementTool.ERASER to Icons.Default.DeleteSweep
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tools.forEach { (tool, icon) ->
                            val selected = state.activeTool == tool
                            ToolButton(
                                label = strings.toolName(tool),
                                icon = icon,
                                selected = selected,
                                onClick = { viewModel.selectTool(tool) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    if (state.pendingCalibrationPair != null && project != null) {
        CalibrationDialog(
            strings = strings,
            activeProfile = activeCal,
            allProfiles = project.calibrations,
            defaultUnit = settings.displayUnit,
            onApply = { name, value, unit, indepXY, yRatio, createNew ->
                viewModel.applyCalibration(name, value, unit, indepXY, yRatio, createNew)
            },
            onSelectExisting = { viewModel.selectCalibrationProfile(it) },
            onDismiss = { viewModel.dismissCalibrationDialog() }
        )
    }

    if (showSnapDialog) {
        SnapSettingsDialog(
            strings = strings,
            settings = settings,
            onToggleSnap = { mode ->
                settingsStore.update { cur ->
                    val next = if (mode in cur.enabledSnaps) cur.enabledSnaps - mode else cur.enabledSnaps + mode
                    cur.copy(enabledSnaps = next)
                }
            },
            onToggleOrtho = { settingsStore.update { it.copy(orthoEnabled = !it.orthoEnabled, polarEnabled = false) } },
            onTogglePolar = { settingsStore.update { it.copy(polarEnabled = !it.polarEnabled, orthoEnabled = false) } },
            onToggleLoupe = { settingsStore.update { it.copy(loupeEnabled = !it.loupeEnabled) } },
            onDismiss = { showSnapDialog = false }
        )
    }

    if (showLayerDialog) {
        LayerPanelDialog(
            strings = strings,
            layers = state.document?.layers.orEmpty(),
            hiddenLayers = project?.hiddenLayers.orEmpty(),
            showPdfOverlay = state.showPdfVectorOverlay,
            isPdfWithVectors = state.document?.type == DocumentType.PDF && state.document?.hasVectorGeometry == true,
            onToggleLayer = { viewModel.toggleLayer(it) },
            onTogglePdfOverlay = { viewModel.togglePdfVectorOverlay() },
            onDismiss = { showLayerDialog = false }
        )
    }

    if (showEditSelectedDialog && selectedMeasurement != null) {
        MeasurementEditDialog(
            strings = strings,
            item = selectedMeasurement,
            onSave = { lbl, col, lck ->
                viewModel.updateSelectedMeasurement(lbl, col, lck)
                showEditSelectedDialog = false
            },
            onDelete = {
                viewModel.deleteMeasurement(selectedMeasurement.id)
                showEditSelectedDialog = false
            },
            onDismiss = { showEditSelectedDialog = false }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            strings = strings,
            onExport = { fmt -> viewModel.exportAndShare(context, fmt) },
            onDismiss = { showExportDialog = false }
        )
    }

    if (showMeasurementsList) {
        MeasurementsListDialog(
            strings = strings,
            measurements = pageMeasurements,
            calibrations = project?.calibrations?.associateBy { it.id }.orEmpty(),
            activeCalibration = activeCal,
            settings = settings,
            onSelect = { id ->
                viewModel.selectTool(MeasurementTool.SELECT)
                viewModel.selectMeasurement(id)
            },
            onDismiss = { showMeasurementsList = false }
        )
    }
}

@Composable
private fun ToolButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = bg
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, color = fg, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
    }
}
