package com.redimensions.cad.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class MeasurementUnit(
    val symbol: String,
    val millimetersPerUnit: Double,
    val isImperial: Boolean
) {
    MM("mm", 1.0, false),
    CM("cm", 10.0, false),
    M("m", 1000.0, false),
    IN("in", 25.4, true),
    FT("ft", 304.8, true);

    fun areaSymbol(): String = "${symbol}²"
}

@Serializable
enum class ImperialFormat {
    DECIMAL,
    FRACTION_16,
    FRACTION_32,
    FRACTION_64,
    FEET_INCHES_16,
    FEET_INCHES_32,
    FEET_INCHES_64
}

/**
 * CalibrationProfile maps document units (pixels/points/CAD units) into real-world millimeters.
 * Storing internal scale in mm per document unit allows instant unit switching without recalibration.
 * Optional separate scaleY supports Axis Skew Check for distorted scanned drawings.
 */
@Serializable
data class CalibrationProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Main View (1:1)",
    val mmPerDocUnitX: Double = 1.0,
    val mmPerDocUnitY: Double = 1.0,
    val independentXY: Boolean = false,
    val referencePointA: Vec2? = null,
    val referencePointB: Vec2? = null,
    val referenceRealValue: Double? = null,
    val referenceUnit: MeasurementUnit = MeasurementUnit.MM,
    val pageIndex: Int = 0,
    val isCalibrated: Boolean = false
) {
    val effectiveMmPerDocUnitY: Double
        get() = if (independentXY) mmPerDocUnitY else mmPerDocUnitX

    fun docDeltaToMm(dx: Double, dy: Double): Vec2 {
        return Vec2(dx * mmPerDocUnitX, dy * effectiveMmPerDocUnitY)
    }

    fun docLengthToMm(p1: Vec2, p2: Vec2): Double {
        val mmDelta = docDeltaToMm(p2.x - p1.x, p2.y - p1.y)
        return mmDelta.length()
    }

    fun docScalarToMm(value: Double): Double {
        return value * ((mmPerDocUnitX + effectiveMmPerDocUnitY) * 0.5)
    }

    fun docAreaToMm2(docArea: Double): Double {
        return docArea * mmPerDocUnitX * effectiveMmPerDocUnitY
    }

    companion object {
        fun fromTwoPoints(
            id: String = UUID.randomUUID().toString(),
            name: String,
            p1: Vec2,
            p2: Vec2,
            realValue: Double,
            unit: MeasurementUnit,
            pageIndex: Int = 0
        ): CalibrationProfile {
            val docDist = p1.distanceTo(p2).coerceAtLeast(1e-9)
            val realMm = realValue * unit.millimetersPerUnit
            val scale = realMm / docDist
            return CalibrationProfile(
                id = id,
                name = name,
                mmPerDocUnitX = scale,
                mmPerDocUnitY = scale,
                independentXY = false,
                referencePointA = p1,
                referencePointB = p2,
                referenceRealValue = realValue,
                referenceUnit = unit,
                pageIndex = pageIndex,
                isCalibrated = true
            )
        }
    }
}
