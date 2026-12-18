package com.redimensions.cad.engine.export

import android.content.Context
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.ProjectData
import com.redimensions.cad.model.UnitFormatter
import java.io.File
import java.util.Locale

object CsvExporter {

    fun export(
        context: Context,
        project: ProjectData,
        settings: AppSettings
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val outFile = File(exportDir, "${safeName}_measurements.csv")

        val calById = project.calibrations.associateBy { it.id }
        val fallbackCal = project.calibrations.firstOrNull { it.id == project.activeCalibrationId }
            ?: project.calibrations.firstOrNull()
            ?: CalibrationProfile()

        val sb = StringBuilder()
        // UTF-8 BOM for Excel Arabic support
        sb.append('\uFEFF')
        sb.appendLine("ID,Label,Type,PrimaryValue,SecondaryValue,Unit,Page,CalibrationProfile,X1,Y1,X2,Y2")

        project.measurements.forEachIndexed { index, item ->
            val cal = calById[item.calibrationProfileId] ?: fallbackCal
            val eval = GeometryMath.evaluate(item, cal)
            val unit = settings.displayUnit
            val primaryStr = when {
                eval.isAngle -> UnitFormatter.formatAngle(eval.primaryValueMmOrDeg, 2)
                eval.isArea -> UnitFormatter.formatArea(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces)
                else -> UnitFormatter.formatLength(
                    eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat
                )
            }
            val secondaryStr = eval.secondaryValueMm?.let { sec ->
                val prefix = when (item.type) {
                    MeasurementType.CIRCLE_VECTOR, MeasurementType.CIRCLE_3PT -> "Ø "
                    MeasurementType.AREA_POLYGON, MeasurementType.AREA_RECTANGLE, MeasurementType.AREA_CIRCLE -> "P: "
                    else -> ""
                }
                prefix + UnitFormatter.formatLength(sec, unit, settings.decimalPlaces, settings.imperialFormat)
            } ?: ""

            val p1 = item.points.getOrNull(0)
            val p2 = item.points.getOrNull(1)
            val x1 = p1?.let { UnitFormatter.formatCoordinate(it.x * cal.mmPerDocUnitX, unit, settings.decimalPlaces) } ?: ""
            val y1 = p1?.let { UnitFormatter.formatCoordinate(it.y * cal.effectiveMmPerDocUnitY, unit, settings.decimalPlaces) } ?: ""
            val x2 = p2?.let { UnitFormatter.formatCoordinate(it.x * cal.mmPerDocUnitX, unit, settings.decimalPlaces) } ?: ""
            val y2 = p2?.let { UnitFormatter.formatCoordinate(it.y * cal.effectiveMmPerDocUnitY, unit, settings.decimalPlaces) } ?: ""

            val unitLabel = when {
                eval.isAngle -> "deg"
                eval.isArea -> unit.areaSymbol()
                else -> unit.symbol
            }

            sb.appendLine(
                listOf(
                    (index + 1).toString(),
                    escapeCsv(item.label.ifBlank { "M-${index + 1}" }),
                    item.type.name,
                    escapeCsv(primaryStr),
                    escapeCsv(secondaryStr),
                    escapeCsv(unitLabel),
                    (item.pageIndex + 1).toString(),
                    escapeCsv(cal.name),
                    x1, y1, x2, y2
                ).joinToString(",")
            )
        }

        outFile.writeText(sb.toString(), Charsets.UTF_8)
        return outFile
    }

    private fun escapeCsv(s: String): String {
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"${s.replace("\"", "\"\"")}\""
        } else s
    }
}
