package com.redimensions.cad.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class MeasurementType {
    LINEAR_ALIGNED,
    LINEAR_HORIZONTAL,
    LINEAR_VERTICAL,
    LINEAR_CHAIN,
    ANGLE_3PT,
    ANGLE_2LINE,
    CIRCLE_VECTOR,
    CIRCLE_3PT,
    AREA_POLYGON,
    AREA_RECTANGLE,
    AREA_CIRCLE
}

@Serializable
enum class MeasurementTool {
    SELECT,
    CALIBRATE_2PT,
    LINEAR_ALIGNED,
    LINEAR_HORIZONTAL,
    LINEAR_VERTICAL,
    LINEAR_CHAIN,
    ANGLE_3PT,
    ANGLE_2LINE,
    CIRCLE_VECTOR,
    CIRCLE_3PT,
    AREA_POLYGON,
    AREA_RECTANGLE,
    AREA_CIRCLE,
    ERASER
}

@Serializable
enum class SnapMode {
    ENDPOINT,
    MIDPOINT,
    CENTER,
    QUADRANT,
    INTERSECTION,
    PERPENDICULAR,
    NEAREST,
    RASTER_SMART
}

data class SnapResult(
    val point: Vec2,
    val mode: SnapMode,
    val sourceCircleCenter: Vec2? = null,
    val sourceCircleRadius: Double? = null
)

@Serializable
data class MeasurementItem(
    val id: String = UUID.randomUUID().toString(),
    val type: MeasurementType,
    val points: List<Vec2>,
    val label: String = "",
    val colorArgb: Long = 0xFF38BDF8,
    val locked: Boolean = false,
    val pageIndex: Int = 0,
    val calibrationProfileId: String? = null,
    val circleCenter: Vec2? = null,
    val circleRadiusDoc: Double? = null,
    val createdAt: Long = System.currentTimeMillis()
)
