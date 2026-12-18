package com.redimensions.cad.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AppLanguage {
    ARABIC,
    ENGLISH
}

@Serializable
data class AppSettings(
    val language: AppLanguage = AppLanguage.ARABIC,
    val darkTheme: Boolean = true,
    val displayUnit: MeasurementUnit = MeasurementUnit.MM,
    val decimalPlaces: Int = 2,
    val imperialFormat: ImperialFormat = ImperialFormat.DECIMAL,
    val snapRadiusDp: Float = 26f,
    val annotationScale: Float = 1.15f,
    val loupeEnabled: Boolean = true,
    val loupeZoomFactor: Float = 3.5f,
    val orthoEnabled: Boolean = false,
    val polarEnabled: Boolean = false,
    val enabledSnaps: Set<SnapMode> = setOf(
        SnapMode.ENDPOINT,
        SnapMode.MIDPOINT,
        SnapMode.CENTER,
        SnapMode.QUADRANT,
        SnapMode.INTERSECTION,
        SnapMode.PERPENDICULAR,
        SnapMode.NEAREST,
        SnapMode.RASTER_SMART
    )
)

@Serializable
data class ProjectData(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceFileName: String,
    val localFilePath: String,
    val documentType: DocumentType,
    val pageCount: Int = 1,
    val lastPageIndex: Int = 0,
    val activeCalibrationId: String? = null,
    val calibrations: List<CalibrationProfile> = listOf(CalibrationProfile()),
    val measurements: List<MeasurementItem> = emptyList(),
    val hiddenLayers: Set<String> = emptySet(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class ProjectBackupBundle(
    val version: Int = 1,
    val project: ProjectData
)
