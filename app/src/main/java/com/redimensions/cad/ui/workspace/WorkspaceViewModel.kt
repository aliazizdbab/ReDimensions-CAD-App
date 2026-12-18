package com.redimensions.cad.ui.workspace

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.redimensions.cad.data.ProjectRepository
import com.redimensions.cad.data.SettingsStore
import com.redimensions.cad.engine.export.AnnotatedExporter
import com.redimensions.cad.engine.export.CsvExporter
import com.redimensions.cad.engine.export.DxfExporter
import com.redimensions.cad.engine.importer.DocumentLoader
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.MeasurementItem
import com.redimensions.cad.model.MeasurementTool
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.MeasurementUnit
import com.redimensions.cad.model.ProjectData
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.Vec2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class WorkspaceUiState(
    val project: ProjectData? = null,
    val document: LoadedDocument? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val currentPage: Int = 0,
    val activeTool: MeasurementTool = MeasurementTool.LINEAR_ALIGNED,
    val draftPoints: List<Vec2> = emptyList(),
    val selectedMeasurementId: String? = null,
    val cursorWorld: Vec2? = null,
    val activeSnap: SnapResult? = null,
    val zoomPercent: Float = 100f,
    val pendingCalibrationPair: Pair<Vec2, Vec2>? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val showPdfVectorOverlay: Boolean = false,
    val toolbarCollapsed: Boolean = false,
    val dismissWarning: Boolean = false
)

class WorkspaceViewModel(
    private val appContext: Context,
    private val repository: ProjectRepository,
    private val settingsStore: SettingsStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsStore.settings

    private val undoStack = ArrayDeque<List<MeasurementItem>>()
    private val redoStack = ArrayDeque<List<MeasurementItem>>()
    private var preDragSnapshot: List<MeasurementItem>? = null

    fun openProject(projectId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, dismissWarning = false) }
            val project = repository.getProject(projectId)
            if (project == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Project not found") }
                return@launch
            }
            undoStack.clear()
            redoStack.clear()
            loadPage(project, project.lastPageIndex)
        }
    }

    fun switchPage(newPage: Int) {
        val project = _uiState.value.project ?: return
        val doc = _uiState.value.document ?: return
        val safePage = newPage.coerceIn(0, doc.pageCount - 1)
        if (safePage == _uiState.value.currentPage) return
        viewModelScope.launch {
            val updated = project.copy(lastPageIndex = safePage)
            repository.saveProject(updated)
            loadPage(updated, safePage)
        }
    }

    private suspend fun loadPage(project: ProjectData, pageIndex: Int) {
        _uiState.update { it.copy(isLoading = true, draftPoints = emptyList(), selectedMeasurementId = null) }
        try {
            val file = File(project.localFilePath)
            val loaded = DocumentLoader.loadDocument(appContext, file, project.documentType, pageIndex)
            val updatedProject = if (project.pageCount != loaded.pageCount) {
                project.copy(pageCount = loaded.pageCount, lastPageIndex = loaded.currentPage)
                    .also { repository.saveProject(it) }
            } else project

            _uiState.update {
                it.copy(
                    project = updatedProject,
                    document = loaded,
                    currentPage = loaded.currentPage,
                    isLoading = false,
                    errorMessage = null,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty()
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    project = project,
                    isLoading = false,
                    errorMessage = e.message ?: "Failed to load document"
                )
            }
        }
    }

    fun activeCalibration(): CalibrationProfile {
        val proj = _uiState.value.project ?: return CalibrationProfile()
        return proj.calibrations.firstOrNull { it.id == proj.activeCalibrationId }
            ?: proj.calibrations.firstOrNull()
            ?: CalibrationProfile()
    }

    fun selectTool(tool: MeasurementTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                draftPoints = emptyList(),
                selectedMeasurementId = if (tool == MeasurementTool.SELECT) it.selectedMeasurementId else null
            )
        }
    }

    fun onCursorMoved(world: Vec2, snap: SnapResult?, zoomPercent: Float) {
        _uiState.update { it.copy(cursorWorld = world, activeSnap = snap, zoomPercent = zoomPercent) }
    }

    fun onPointCommitted(point: Vec2, snap: SnapResult?) {
        val state = _uiState.value
        val project = state.project ?: return
        val tool = state.activeTool

        if (tool == MeasurementTool.CALIBRATE_2PT) {
            val pts = state.draftPoints + point
            if (pts.size >= 2) {
                _uiState.update {
                    it.copy(
                        draftPoints = emptyList(),
                        pendingCalibrationPair = pts[0] to pts[1]
                    )
                }
            } else {
                _uiState.update { it.copy(draftPoints = pts) }
            }
            return
        }

        // Direct 1-tap vector circle measurement when snapping onto a vector circle/arc
        if (tool == MeasurementTool.CIRCLE_VECTOR) {
            val cCenter = snap?.sourceCircleCenter
            val cRadius = snap?.sourceCircleRadius
            if (cCenter != null && cRadius != null && cRadius > 0) {
                val item = MeasurementItem(
                    type = MeasurementType.CIRCLE_VECTOR,
                    points = listOf(cCenter, Vec2(cCenter.x + cRadius, cCenter.y)),
                    pageIndex = state.currentPage,
                    calibrationProfileId = project.activeCalibrationId,
                    circleCenter = cCenter,
                    circleRadiusDoc = cRadius,
                    colorArgb = 0xFF10B981
                )
                addMeasurement(item)
                return
            }
            // Fallback: 2-point center + edge circle
            val pts = state.draftPoints + point
            if (pts.size >= 2) {
                val r = pts[0].distanceTo(pts[1])
                addMeasurement(
                    MeasurementItem(
                        type = MeasurementType.CIRCLE_VECTOR,
                        points = pts,
                        pageIndex = state.currentPage,
                        calibrationProfileId = project.activeCalibrationId,
                        circleCenter = pts[0],
                        circleRadiusDoc = r,
                        colorArgb = 0xFF10B981
                    )
                )
                _uiState.update { it.copy(draftPoints = emptyList()) }
            } else {
                _uiState.update { it.copy(draftPoints = pts) }
            }
            return
        }

        val pts = state.draftPoints + point
        val required = when (tool) {
            MeasurementTool.LINEAR_ALIGNED,
            MeasurementTool.LINEAR_HORIZONTAL,
            MeasurementTool.LINEAR_VERTICAL,
            MeasurementTool.AREA_RECTANGLE,
            MeasurementTool.AREA_CIRCLE -> 2
            MeasurementTool.ANGLE_3PT,
            MeasurementTool.CIRCLE_3PT -> 3
            MeasurementTool.ANGLE_2LINE -> 4
            MeasurementTool.LINEAR_CHAIN,
            MeasurementTool.AREA_POLYGON -> Int.MAX_VALUE
            else -> return
        }

        if (pts.size >= required) {
            val item = buildMeasurementItem(tool, pts, state.currentPage, project.activeCalibrationId)
            if (item != null) addMeasurement(item)
            _uiState.update { it.copy(draftPoints = emptyList()) }
        } else {
            _uiState.update { it.copy(draftPoints = pts) }
        }
    }

    fun finishMultiPointDraft() {
        val state = _uiState.value
        val project = state.project ?: return
        val pts = state.draftPoints
        val minPts = if (state.activeTool == MeasurementTool.AREA_POLYGON) 3 else 2
        if (pts.size >= minPts) {
            val item = buildMeasurementItem(state.activeTool, pts, state.currentPage, project.activeCalibrationId)
            if (item != null) addMeasurement(item)
        }
        _uiState.update { it.copy(draftPoints = emptyList()) }
    }

    fun cancelDraft() {
        _uiState.update { it.copy(draftPoints = emptyList()) }
    }

    private fun buildMeasurementItem(
        tool: MeasurementTool,
        pts: List<Vec2>,
        pageIndex: Int,
        calId: String?
    ): MeasurementItem? {
        return when (tool) {
            MeasurementTool.LINEAR_ALIGNED -> MeasurementItem(type = MeasurementType.LINEAR_ALIGNED, points = pts, pageIndex = pageIndex, calibrationProfileId = calId)
            MeasurementTool.LINEAR_HORIZONTAL -> MeasurementItem(type = MeasurementType.LINEAR_HORIZONTAL, points = pts, pageIndex = pageIndex, calibrationProfileId = calId)
            MeasurementTool.LINEAR_VERTICAL -> MeasurementItem(type = MeasurementType.LINEAR_VERTICAL, points = pts, pageIndex = pageIndex, calibrationProfileId = calId)
            MeasurementTool.LINEAR_CHAIN -> MeasurementItem(type = MeasurementType.LINEAR_CHAIN, points = pts, pageIndex = pageIndex, calibrationProfileId = calId)
            MeasurementTool.ANGLE_3PT -> MeasurementItem(type = MeasurementType.ANGLE_3PT, points = pts, pageIndex = pageIndex, calibrationProfileId = calId, colorArgb = 0xFFF59E0B)
            MeasurementTool.ANGLE_2LINE -> MeasurementItem(type = MeasurementType.ANGLE_2LINE, points = pts, pageIndex = pageIndex, calibrationProfileId = calId, colorArgb = 0xFFF59E0B)
            MeasurementTool.CIRCLE_3PT -> {
                val fit = GeometryMath.circleFromThreePoints(pts[0], pts[1], pts[2]) ?: return null
                MeasurementItem(
                    type = MeasurementType.CIRCLE_3PT,
                    points = pts,
                    pageIndex = pageIndex,
                    calibrationProfileId = calId,
                    circleCenter = fit.center,
                    circleRadiusDoc = fit.radius,
                    colorArgb = 0xFF10B981
                )
            }
            MeasurementTool.AREA_POLYGON -> MeasurementItem(type = MeasurementType.AREA_POLYGON, points = pts, pageIndex = pageIndex, calibrationProfileId = calId, colorArgb = 0xFFA855F7)
            MeasurementTool.AREA_RECTANGLE -> MeasurementItem(type = MeasurementType.AREA_RECTANGLE, points = pts, pageIndex = pageIndex, calibrationProfileId = calId, colorArgb = 0xFFA855F7)
            MeasurementTool.AREA_CIRCLE -> MeasurementItem(
                type = MeasurementType.AREA_CIRCLE,
                points = pts,
                pageIndex = pageIndex,
                calibrationProfileId = calId,
                circleCenter = pts[0],
                circleRadiusDoc = pts[0].distanceTo(pts[1]),
                colorArgb = 0xFFA855F7
            )
            else -> null
        }
    }

    private fun pushUndo(current: List<MeasurementItem>) {
        if (undoStack.size >= 60) undoStack.removeFirst()
        undoStack.addLast(current)
        redoStack.clear()
    }

    private fun updateMeasurements(newList: List<MeasurementItem>, recordUndo: Boolean = true) {
        val project = _uiState.value.project ?: return
        if (recordUndo) pushUndo(project.measurements)
        val updated = project.copy(measurements = newList)
        _uiState.update {
            it.copy(
                project = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        viewModelScope.launch { repository.saveProject(updated) }
    }

    private fun addMeasurement(item: MeasurementItem) {
        val project = _uiState.value.project ?: return
        updateMeasurements(project.measurements + item, recordUndo = true)
    }

    fun selectMeasurement(id: String?) {
        _uiState.update { it.copy(selectedMeasurementId = id) }
    }

    fun deleteMeasurement(id: String) {
        val project = _uiState.value.project ?: return
        val target = project.measurements.firstOrNull { it.id == id } ?: return
        if (target.locked) return
        updateMeasurements(project.measurements.filterNot { it.id == id }, recordUndo = true)
        if (_uiState.value.selectedMeasurementId == id) {
            _uiState.update { it.copy(selectedMeasurementId = null) }
        }
    }

    fun clearPageMeasurements() {
        val project = _uiState.value.project ?: return
        val page = _uiState.value.currentPage
        val remaining = project.measurements.filter { it.pageIndex != page || it.locked }
        updateMeasurements(remaining, recordUndo = true)
        _uiState.update { it.copy(selectedMeasurementId = null) }
    }

    fun updateSelectedMeasurement(label: String, colorArgb: Long, locked: Boolean) {
        val project = _uiState.value.project ?: return
        val id = _uiState.value.selectedMeasurementId ?: return
        val updatedList = project.measurements.map {
            if (it.id == id) it.copy(label = label, colorArgb = colorArgb, locked = locked) else it
        }
        updateMeasurements(updatedList, recordUndo = true)
    }

    fun moveControlPoint(measurementId: String, pointIndex: Int, newPoint: Vec2) {
        val project = _uiState.value.project ?: return
        if (preDragSnapshot == null) {
            preDragSnapshot = project.measurements
        }
        val updatedList = project.measurements.map { item ->
            if (item.id == measurementId && !item.locked && pointIndex in item.points.indices) {
                val newPts = item.points.toMutableList().apply { this[pointIndex] = newPoint }
                when (item.type) {
                    MeasurementType.CIRCLE_3PT -> {
                        val fit = GeometryMath.circleFromThreePoints(newPts[0], newPts[1], newPts[2])
                        item.copy(points = newPts, circleCenter = fit?.center ?: item.circleCenter, circleRadiusDoc = fit?.radius ?: item.circleRadiusDoc)
                    }
                    MeasurementType.CIRCLE_VECTOR, MeasurementType.AREA_CIRCLE -> {
                        val r = if (newPts.size >= 2) newPts[0].distanceTo(newPts[1]) else item.circleRadiusDoc
                        item.copy(points = newPts, circleCenter = newPts[0], circleRadiusDoc = r)
                    }
                    else -> item.copy(points = newPts)
                }
            } else item
        }
        val updated = project.copy(measurements = updatedList)
        _uiState.update { it.copy(project = updated) }
    }

    fun finishControlPointDrag() {
        val snap = preDragSnapshot ?: return
        preDragSnapshot = null
        val project = _uiState.value.project ?: return
        pushUndo(snap)
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
        viewModelScope.launch { repository.saveProject(project) }
    }

    fun undo() {
        val project = _uiState.value.project ?: return
        if (undoStack.isEmpty()) return
        redoStack.addLast(project.measurements)
        val prev = undoStack.removeLast()
        val updated = project.copy(measurements = prev)
        _uiState.update {
            it.copy(
                project = updated,
                selectedMeasurementId = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        viewModelScope.launch { repository.saveProject(updated) }
    }

    fun redo() {
        val project = _uiState.value.project ?: return
        if (redoStack.isEmpty()) return
        undoStack.addLast(project.measurements)
        val next = redoStack.removeLast()
        val updated = project.copy(measurements = next)
        _uiState.update {
            it.copy(
                project = updated,
                selectedMeasurementId = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        viewModelScope.launch { repository.saveProject(updated) }
    }

    fun applyCalibration(
        profileName: String,
        realValue: Double,
        unit: MeasurementUnit,
        independentXY: Boolean,
        ySkewRatio: Double,
        createNewProfile: Boolean
    ) {
        val state = _uiState.value
        val project = state.project ?: return
        val pair = state.pendingCalibrationPair ?: return
        if (realValue <= 0.0) return

        val base = CalibrationProfile.fromTwoPoints(
            id = if (createNewProfile) java.util.UUID.randomUUID().toString() else activeCalibration().id,
            name = profileName.ifBlank { "Scale ${project.calibrations.size + 1}" },
            p1 = pair.first,
            p2 = pair.second,
            realValue = realValue,
            unit = unit,
            pageIndex = state.currentPage
        ).let {
            if (independentXY && ySkewRatio > 0.0) {
                it.copy(independentXY = true, mmPerDocUnitY = it.mmPerDocUnitX * ySkewRatio)
            } else it
        }

        val updatedCals = if (createNewProfile || project.calibrations.none { it.id == base.id }) {
            project.calibrations + base
        } else {
            project.calibrations.map { if (it.id == base.id) base else it }
        }

        val updatedProject = project.copy(
            calibrations = updatedCals,
            activeCalibrationId = base.id
        )
        settingsStore.update { it.copy(displayUnit = unit) }
        _uiState.update {
            it.copy(
                project = updatedProject,
                pendingCalibrationPair = null,
                activeTool = MeasurementTool.LINEAR_ALIGNED
            )
        }
        viewModelScope.launch { repository.saveProject(updatedProject) }
    }

    fun dismissCalibrationDialog() {
        _uiState.update { it.copy(pendingCalibrationPair = null) }
    }

    fun selectCalibrationProfile(profileId: String) {
        val project = _uiState.value.project ?: return
        val updated = project.copy(activeCalibrationId = profileId)
        _uiState.update { it.copy(project = updated) }
        viewModelScope.launch { repository.saveProject(updated) }
    }

    fun toggleLayer(layerName: String) {
        val project = _uiState.value.project ?: return
        val newHidden = if (layerName in project.hiddenLayers) {
            project.hiddenLayers - layerName
        } else {
            project.hiddenLayers + layerName
        }
        val updated = project.copy(hiddenLayers = newHidden)
        _uiState.update { it.copy(project = updated) }
        viewModelScope.launch { repository.saveProject(updated) }
    }

    fun togglePdfVectorOverlay() {
        _uiState.update { it.copy(showPdfVectorOverlay = !it.showPdfVectorOverlay) }
    }

    fun toggleToolbarCollapsed() {
        _uiState.update { it.copy(toolbarCollapsed = !it.toolbarCollapsed) }
    }

    fun dismissWarningBanner() {
        _uiState.update { it.copy(dismissWarning = true) }
    }

    fun exportAndShare(activityContext: Context, format: String) {
        val state = _uiState.value
        val project = state.project ?: return
        val doc = state.document ?: return
        val curSettings = settings.value

        viewModelScope.launch {
            val file: File = withContext(Dispatchers.IO) {
                when (format) {
                    "PNG" -> AnnotatedExporter.exportPng(appContext, project, doc, curSettings, state.currentPage)
                    "PDF" -> AnnotatedExporter.exportPdf(appContext, project, doc, curSettings, state.currentPage)
                    "CSV" -> CsvExporter.export(appContext, project, curSettings)
                    "DXF" -> DxfExporter.export(appContext, project, curSettings, state.currentPage)
                    else -> repository.exportBackupJson(project)
                }
            }
            val mime = when (format) {
                "PNG" -> "image/png"
                "PDF" -> "application/pdf"
                "CSV" -> "text/csv"
                "DXF" -> "application/dxf"
                else -> "application/json"
            }
            val uri = FileProvider.getUriForFile(
                activityContext,
                "${activityContext.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activityContext.startActivity(Intent.createChooser(intent, file.name))
        }
    }
}
