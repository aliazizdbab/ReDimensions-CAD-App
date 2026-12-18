package com.redimensions.cad.engine.export

import android.content.Context
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.ProjectData
import com.redimensions.cad.model.UnitFormatter
import com.redimensions.cad.model.Vec2
import java.io.File
import java.util.Locale

/**
 * Exports all measured/traced geometry (lines, polylines, rectangles, circles, labels)
 * as a clean, scaled ASCII DXF (AC1009 / R12 compatible with AutoCAD, LibreCAD, FreeCAD, SolidWorks).
 */
object DxfExporter {

    fun export(
        context: Context,
        project: ProjectData,
        settings: AppSettings,
        pageIndex: Int
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val outFile = File(exportDir, "${safeName}_traced.dxf")

        val calById = project.calibrations.associateBy { it.id }
        val fallbackCal = project.calibrations.firstOrNull { it.id == project.activeCalibrationId }
            ?: project.calibrations.firstOrNull()
            ?: CalibrationProfile()
        val unit = settings.displayUnit

        val sb = StringBuilder()
        fun pair(code: Int, value: Any) {
            sb.append(code).append('\n').append(value).append('\n')
        }
        fun fmt(v: Double) = String.format(Locale.US, "%.4f", v)

        // Convert doc point to real-world CAD units (Y flipped back to CAD Y-up)
        fun toCad(p: Vec2, cal: CalibrationProfile): Vec2 {
            val xUnit = UnitFormatter.mmToUnit(p.x * cal.mmPerDocUnitX, unit)
            val yUnit = UnitFormatter.mmToUnit(-p.y * cal.effectiveMmPerDocUnitY, unit)
            return Vec2(xUnit, yUnit)
        }

        // HEADER
        pair(0, "SECTION")
        pair(2, "HEADER")
        pair(9, "\$ACADVER"); pair(1, "AC1009")
        pair(9, "\$INSUNITS")
        pair(70, when (unit) {
            com.redimensions.cad.model.MeasurementUnit.IN -> 1
            com.redimensions.cad.model.MeasurementUnit.FT -> 2
            com.redimensions.cad.model.MeasurementUnit.MM -> 4
            com.redimensions.cad.model.MeasurementUnit.CM -> 5
            com.redimensions.cad.model.MeasurementUnit.M -> 6
        })
        pair(0, "ENDSEC")

        // TABLES (Layers)
        pair(0, "SECTION")
        pair(2, "TABLES")
        pair(0, "TABLE"); pair(2, "LAYER"); pair(70, 3)
        for ((name, aci) in listOf("REDIM_GEOMETRY" to 4, "REDIM_CIRCLES" to 3, "REDIM_LABELS" to 2)) {
            pair(0, "LAYER")
            pair(2, name)
            pair(70, 0)
            pair(62, aci)
            pair(6, "CONTINUOUS")
        }
        pair(0, "ENDTAB")
        pair(0, "ENDSEC")

        // ENTITIES
        pair(0, "SECTION")
        pair(2, "ENTITIES")

        fun writeLine(a: Vec2, b: Vec2, layer: String = "REDIM_GEOMETRY") {
            pair(0, "LINE"); pair(8, layer)
            pair(10, fmt(a.x)); pair(20, fmt(a.y)); pair(30, "0.0")
            pair(11, fmt(b.x)); pair(21, fmt(b.y)); pair(31, "0.0")
        }

        fun writeCircle(c: Vec2, r: Double, layer: String = "REDIM_CIRCLES") {
            pair(0, "CIRCLE"); pair(8, layer)
            pair(10, fmt(c.x)); pair(20, fmt(c.y)); pair(30, "0.0")
            pair(40, fmt(r))
        }

        fun writeText(pos: Vec2, text: String, height: Double = 5.0) {
            pair(0, "TEXT"); pair(8, "REDIM_LABELS")
            pair(10, fmt(pos.x)); pair(20, fmt(pos.y)); pair(30, "0.0")
            pair(40, fmt(height.coerceAtLeast(1.0)))
            pair(1, text)
        }

        val pageItems = project.measurements.filter { it.pageIndex == pageIndex }
        for (item in pageItems) {
            val cal = calById[item.calibrationProfileId] ?: fallbackCal
            val eval = GeometryMath.evaluate(item, cal)
            val cadPts = item.points.map { toCad(it, cal) }

            val valText = when {
                eval.isAngle -> UnitFormatter.formatAngle(eval.primaryValueMmOrDeg)
                eval.isArea -> UnitFormatter.formatArea(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces)
                item.type == MeasurementType.CIRCLE_VECTOR || item.type == MeasurementType.CIRCLE_3PT -> {
                    val rStr = UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
                    val dStr = UnitFormatter.formatLength(eval.secondaryValueMm ?: 0.0, unit, settings.decimalPlaces, settings.imperialFormat)
                    "R=$rStr D=$dStr"
                }
                else -> UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
            }
            val fullLabel = if (item.label.isNotBlank()) "${item.label}: $valText" else valText

            when (item.type) {
                MeasurementType.LINEAR_ALIGNED -> if (cadPts.size >= 2) {
                    writeLine(cadPts[0], cadPts[1])
                    writeText(Vec2((cadPts[0].x + cadPts[1].x) * 0.5, (cadPts[0].y + cadPts[1].y) * 0.5), fullLabel)
                }
                MeasurementType.LINEAR_HORIZONTAL -> if (cadPts.size >= 2) {
                    val b = Vec2(cadPts[1].x, cadPts[0].y)
                    writeLine(cadPts[0], b)
                    writeText(Vec2((cadPts[0].x + b.x) * 0.5, cadPts[0].y), fullLabel)
                }
                MeasurementType.LINEAR_VERTICAL -> if (cadPts.size >= 2) {
                    val b = Vec2(cadPts[0].x, cadPts[1].y)
                    writeLine(cadPts[0], b)
                    writeText(Vec2(cadPts[0].x, (cadPts[0].y + b.y) * 0.5), fullLabel)
                }
                MeasurementType.LINEAR_CHAIN, MeasurementType.ANGLE_3PT -> {
                    for (i in 0 until cadPts.size - 1) writeLine(cadPts[i], cadPts[i + 1])
                    cadPts.getOrNull(1)?.let { writeText(it, fullLabel) }
                }
                MeasurementType.ANGLE_2LINE -> {
                    if (cadPts.size >= 2) writeLine(cadPts[0], cadPts[1])
                    if (cadPts.size >= 4) writeLine(cadPts[2], cadPts[3])
                    eval.center?.let { writeText(toCad(it, cal), fullLabel) }
                }
                MeasurementType.AREA_POLYGON -> {
                    for (i in cadPts.indices) writeLine(cadPts[i], cadPts[(i + 1) % cadPts.size])
                    if (cadPts.isNotEmpty()) {
                        val cx = cadPts.map { it.x }.average()
                        val cy = cadPts.map { it.y }.average()
                        writeText(Vec2(cx, cy), fullLabel)
                    }
                }
                MeasurementType.AREA_RECTANGLE -> if (cadPts.size >= 2) {
                    val p0 = cadPts[0]; val p2 = cadPts[1]
                    val p1 = Vec2(p2.x, p0.y); val p3 = Vec2(p0.x, p2.y)
                    writeLine(p0, p1); writeLine(p1, p2); writeLine(p2, p3); writeLine(p3, p0)
                    writeText(Vec2((p0.x + p2.x) * 0.5, (p0.y + p2.y) * 0.5), fullLabel)
                }
                MeasurementType.CIRCLE_VECTOR, MeasurementType.CIRCLE_3PT, MeasurementType.AREA_CIRCLE -> {
                    val centerDoc = eval.center
                    val rDoc = eval.radiusDoc
                    if (centerDoc != null && rDoc != null && rDoc > 0) {
                        val cCad = toCad(centerDoc, cal)
                        val rCad = UnitFormatter.mmToUnit(cal.docScalarToMm(rDoc), unit)
                        writeCircle(cCad, rCad)
                        writeText(cCad, fullLabel)
                    }
                }
            }
        }

        pair(0, "ENDSEC")
        pair(0, "EOF")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        return outFile
    }
}
