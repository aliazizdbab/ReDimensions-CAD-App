package com.redimensions.cad.ui.canvas

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.MeasurementItem
import com.redimensions.cad.model.MeasurementTool
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.UnitFormatter
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * High-performance native Android Canvas (Skia) CAD renderer shared between
 * the interactive 60fps workspace canvas, the Precision Loupe, and PNG/PDF export.
 */
class CadRenderer {

    private val vectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val measureFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xDD0F172A.toInt()
    }

    private val labelBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF8FAFC.toInt()
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val snapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun drawDocument(
        canvas: Canvas,
        doc: LoadedDocument,
        hiddenLayers: Set<String>,
        zoomScale: Float,
        darkTheme: Boolean,
        drawPdfVectorsOverlay: Boolean = false,
        density: Float = 2.5f
    ) {
        // 1. Raster blueprint/PDF page
        val bmp = doc.rasterBitmap
        if (bmp != null && !bmp.isRecycled) {
            canvas.drawBitmap(bmp, 0f, 0f, bitmapPaint)
        }

        // 2. Vector geometry (DXF, SVG, or optional PDF vector overlay)
        val shouldDrawVectors = doc.vectorEntities.isNotEmpty() &&
            (bmp == null || drawPdfVectorsOverlay)
        if (shouldDrawVectors) {
            val dpToWorld = density / zoomScale.coerceAtLeast(1e-6f)
            vectorPaint.strokeWidth = (1.3f * dpToWorld)
            val fallbackColor = if (darkTheme) 0xFFE2E8F0.toInt() else 0xFF0F172A.toInt()

            for (entity in doc.vectorEntities) {
                if (entity.layer in hiddenLayers) continue
                vectorPaint.color = if (entity.colorArgb == 0xFFE2E8F0L && !darkTheme) {
                    fallbackColor
                } else {
                    entity.colorArgb.toInt()
                }
                when (entity) {
                    is VectorEntity.Line -> {
                        canvas.drawLine(
                            entity.start.x.toFloat(), entity.start.y.toFloat(),
                            entity.end.x.toFloat(), entity.end.y.toFloat(),
                            vectorPaint
                        )
                    }
                    is VectorEntity.Polyline -> {
                        if (entity.points.size >= 2) {
                            val path = Path()
                            path.moveTo(entity.points[0].x.toFloat(), entity.points[0].y.toFloat())
                            for (i in 1 until entity.points.size) {
                                path.lineTo(entity.points[i].x.toFloat(), entity.points[i].y.toFloat())
                            }
                            if (entity.closed) path.close()
                            canvas.drawPath(path, vectorPaint)
                        }
                    }
                    is VectorEntity.Circle -> {
                        canvas.drawCircle(
                            entity.center.x.toFloat(),
                            entity.center.y.toFloat(),
                            entity.radius.toFloat(),
                            vectorPaint
                        )
                    }
                    is VectorEntity.Arc -> {
                        val r = entity.radius.toFloat()
                        val rect = RectF(
                            entity.center.x.toFloat() - r,
                            entity.center.y.toFloat() - r,
                            entity.center.x.toFloat() + r,
                            entity.center.y.toFloat() + r
                        )
                        canvas.drawArc(
                            rect,
                            entity.startAngleDeg.toFloat(),
                            entity.sweepAngleDeg.toFloat(),
                            false,
                            vectorPaint
                        )
                    }
                    is VectorEntity.Point -> {
                        val s = 3.5f * dpToWorld
                        val px = entity.position.x.toFloat()
                        val py = entity.position.y.toFloat()
                        canvas.drawLine(px - s, py, px + s, py, vectorPaint)
                        canvas.drawLine(px, py - s, px, py + s, vectorPaint)
                    }
                }
            }
        }
    }

    fun drawMeasurements(
        canvas: Canvas,
        measurements: List<MeasurementItem>,
        calibrations: Map<String, CalibrationProfile>,
        activeCalibration: CalibrationProfile,
        settings: AppSettings,
        zoomScale: Float,
        selectedId: String?,
        canvasRotationDeg: Float = 0f,
        density: Float = 2.5f
    ) {
        val dpToWorld = (density * settings.annotationScale.coerceIn(0.6f, 3.0f)) /
            zoomScale.coerceAtLeast(1e-6f)
        for (item in measurements) {
            val cal = calibrations[item.calibrationProfileId] ?: activeCalibration
            val isSelected = item.id == selectedId
            drawSingleMeasurement(
                canvas = canvas,
                item = item,
                cal = cal,
                settings = settings,
                invZoom = dpToWorld,
                isSelected = isSelected,
                canvasRotationDeg = canvasRotationDeg
            )
        }
    }

    fun drawDraftPreview(
        canvas: Canvas,
        tool: MeasurementTool,
        draftPoints: List<Vec2>,
        hoverPoint: Vec2?,
        cal: CalibrationProfile,
        settings: AppSettings,
        zoomScale: Float,
        canvasRotationDeg: Float = 0f,
        density: Float = 2.5f
    ) {
        if (draftPoints.isEmpty()) return
        val dpToWorld = (density * settings.annotationScale.coerceIn(0.6f, 3.0f)) /
            zoomScale.coerceAtLeast(1e-6f)
        val previewPts = if (hoverPoint != null) draftPoints + hoverPoint else draftPoints

        if (tool == MeasurementTool.CALIBRATE_2PT) {
            measurePaint.color = 0xFFF59E0B.toInt()
            measurePaint.strokeWidth = 2.8f * dpToWorld
            if (previewPts.size >= 2) {
                canvas.drawLine(
                    previewPts[0].x.toFloat(), previewPts[0].y.toFloat(),
                    previewPts[1].x.toFloat(), previewPts[1].y.toFloat(),
                    measurePaint
                )
            }
            for (pt in previewPts) {
                drawHandle(canvas, pt, dpToWorld, 0xFFF59E0B.toInt(), true)
            }
            return
        }

        val type = toolToType(tool) ?: return
        val draftItem = MeasurementItem(
            id = "draft",
            type = type,
            points = previewPts,
            colorArgb = 0xFFF59E0B
        )
        drawSingleMeasurement(
            canvas = canvas,
            item = draftItem,
            cal = cal,
            settings = settings,
            invZoom = dpToWorld,
            isSelected = true,
            canvasRotationDeg = canvasRotationDeg
        )
    }

    fun drawSnapMarker(
        canvas: Canvas,
        snap: SnapResult,
        zoomScale: Float,
        density: Float = 2.5f
    ) {
        val invZoom = density / zoomScale.coerceAtLeast(1e-6f)
        val s = 9f * invZoom
        val x = snap.point.x.toFloat()
        val y = snap.point.y.toFloat()
        snapPaint.strokeWidth = 2.2f * invZoom
        snapPaint.color = when (snap.mode) {
            SnapMode.RASTER_SMART -> 0xFFFB923C.toInt()
            SnapMode.INTERSECTION -> 0xFFF43F5E.toInt()
            SnapMode.CENTER -> 0xFF22C55E.toInt()
            else -> 0xFF10B981.toInt()
        }

        when (snap.mode) {
            SnapMode.ENDPOINT -> {
                // Square
                canvas.drawRect(x - s, y - s, x + s, y + s, snapPaint)
            }
            SnapMode.MIDPOINT -> {
                // Triangle
                val path = Path().apply {
                    moveTo(x, y - s * 1.15f)
                    lineTo(x - s, y + s * 0.9f)
                    lineTo(x + s, y + s * 0.9f)
                    close()
                }
                canvas.drawPath(path, snapPaint)
            }
            SnapMode.CENTER -> {
                // Circle + Crosshair
                canvas.drawCircle(x, y, s, snapPaint)
                canvas.drawLine(x - s * 1.3f, y, x + s * 1.3f, y, snapPaint)
                canvas.drawLine(x, y - s * 1.3f, x, y + s * 1.3f, snapPaint)
            }
            SnapMode.QUADRANT -> {
                // Diamond
                val path = Path().apply {
                    moveTo(x, y - s * 1.1f)
                    lineTo(x + s * 1.1f, y)
                    lineTo(x, y + s * 1.1f)
                    lineTo(x - s * 1.1f, y)
                    close()
                }
                canvas.drawPath(path, snapPaint)
            }
            SnapMode.INTERSECTION -> {
                // X
                canvas.drawLine(x - s, y - s, x + s, y + s, snapPaint)
                canvas.drawLine(x + s, y - s, x - s, y + s, snapPaint)
            }
            SnapMode.PERPENDICULAR -> {
                // Right-angle symbol
                canvas.drawLine(x - s, y + s, x + s, y + s, snapPaint)
                canvas.drawLine(x - s, y - s, x - s, y + s, snapPaint)
                canvas.drawRect(x - s, y, x, y + s, snapPaint)
            }
            SnapMode.NEAREST -> {
                // Hourglass
                val path = Path().apply {
                    moveTo(x - s * 0.8f, y - s * 0.8f)
                    lineTo(x + s * 0.8f, y - s * 0.8f)
                    lineTo(x - s * 0.8f, y + s * 0.8f)
                    lineTo(x + s * 0.8f, y + s * 0.8f)
                    close()
                }
                canvas.drawPath(path, snapPaint)
            }
            SnapMode.RASTER_SMART -> {
                // Magnetic target reticle
                canvas.drawCircle(x, y, s * 0.9f, snapPaint)
                canvas.drawLine(x - s * 1.4f, y, x - s * 0.4f, y, snapPaint)
                canvas.drawLine(x + s * 0.4f, y, x + s * 1.4f, y, snapPaint)
                canvas.drawLine(x, y - s * 1.4f, x, y - s * 0.4f, snapPaint)
                canvas.drawLine(x, y + s * 0.4f, x, y + s * 1.4f, snapPaint)
            }
        }
    }

    private fun drawSingleMeasurement(
        canvas: Canvas,
        item: MeasurementItem,
        cal: CalibrationProfile,
        settings: AppSettings,
        invZoom: Float,
        isSelected: Boolean,
        canvasRotationDeg: Float
    ) {
        val pts = item.points
        if (pts.isEmpty()) return
        val color = if (isSelected) 0xFFFACC15.toInt() else item.colorArgb.toInt()
        measurePaint.color = color
        measurePaint.strokeWidth = (if (isSelected) 3.0f else 2.2f) * invZoom
        dashedPaint.color = color
        dashedPaint.strokeWidth = 1.4f * invZoom
        dashedPaint.pathEffect = DashPathEffect(floatArrayOf(8f * invZoom, 6f * invZoom), 0f)

        val eval = GeometryMath.evaluate(item, cal)
        val unit = settings.displayUnit

        val mainValueStr = when {
            eval.isAngle -> UnitFormatter.formatAngle(eval.primaryValueMmOrDeg, 1)
            eval.isArea -> UnitFormatter.formatArea(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces)
            item.type == MeasurementType.CIRCLE_VECTOR || item.type == MeasurementType.CIRCLE_3PT -> {
                val r = UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
                val d = UnitFormatter.formatLength(eval.secondaryValueMm ?: 0.0, unit, settings.decimalPlaces, settings.imperialFormat)
                "R $r | Ø $d"
            }
            else -> UnitFormatter.formatLength(eval.primaryValueMmOrDeg, unit, settings.decimalPlaces, settings.imperialFormat)
        }
        val tagText = if (item.label.isNotBlank()) "${item.label}: $mainValueStr" else mainValueStr

        when (item.type) {
            MeasurementType.LINEAR_ALIGNED -> if (pts.size >= 2) {
                drawDimensionLine(canvas, pts[0], pts[1], invZoom, color)
                val mid = Vec2((pts[0].x + pts[1].x) * 0.5, (pts[0].y + pts[1].y) * 0.5)
                drawLabelPill(canvas, mid, tagText, invZoom, color, canvasRotationDeg)
            }
            MeasurementType.LINEAR_HORIZONTAL -> if (pts.size >= 2) {
                val projB = Vec2(pts[1].x, pts[0].y)
                canvas.drawLine(pts[1].x.toFloat(), pts[1].y.toFloat(), projB.x.toFloat(), projB.y.toFloat(), dashedPaint)
                drawDimensionLine(canvas, pts[0], projB, invZoom, color)
                val mid = Vec2((pts[0].x + projB.x) * 0.5, pts[0].y)
                drawLabelPill(canvas, mid, "ΔX $tagText", invZoom, color, canvasRotationDeg)
            }
            MeasurementType.LINEAR_VERTICAL -> if (pts.size >= 2) {
                val projB = Vec2(pts[0].x, pts[1].y)
                canvas.drawLine(pts[1].x.toFloat(), pts[1].y.toFloat(), projB.x.toFloat(), projB.y.toFloat(), dashedPaint)
                drawDimensionLine(canvas, pts[0], projB, invZoom, color)
                val mid = Vec2(pts[0].x, (pts[0].y + projB.y) * 0.5)
                drawLabelPill(canvas, mid, "ΔY $tagText", invZoom, color, canvasRotationDeg)
            }
            MeasurementType.LINEAR_CHAIN -> {
                for (i in 0 until pts.size - 1) {
                    drawDimensionLine(canvas, pts[i], pts[i + 1], invZoom, color)
                    val segMm = cal.docLengthToMm(pts[i], pts[i + 1])
                    val segText = UnitFormatter.formatLength(segMm, unit, settings.decimalPlaces, settings.imperialFormat)
                    val mid = Vec2((pts[i].x + pts[i + 1].x) * 0.5, (pts[i].y + pts[i + 1].y) * 0.5)
                    drawLabelPill(canvas, mid, segText, invZoom, color, canvasRotationDeg)
                }
                if (pts.size >= 3) {
                    drawLabelPill(canvas, pts.last(), "Σ $tagText", invZoom, color, canvasRotationDeg)
                }
            }
            MeasurementType.ANGLE_3PT -> {
                if (pts.size >= 2) {
                    canvas.drawLine(pts[1].x.toFloat(), pts[1].y.toFloat(), pts[0].x.toFloat(), pts[0].y.toFloat(), measurePaint)
                }
                if (pts.size >= 3) {
                    canvas.drawLine(pts[1].x.toFloat(), pts[1].y.toFloat(), pts[2].x.toFloat(), pts[2].y.toFloat(), measurePaint)
                    drawAngleArc(canvas, pts[1], pts[0], pts[2], invZoom)
                    drawLabelPill(canvas, pts[1], tagText, invZoom, color, canvasRotationDeg)
                }
            }
            MeasurementType.ANGLE_2LINE -> {
                if (pts.size >= 2) {
                    canvas.drawLine(pts[0].x.toFloat(), pts[0].y.toFloat(), pts[1].x.toFloat(), pts[1].y.toFloat(), measurePaint)
                }
                if (pts.size >= 4) {
                    canvas.drawLine(pts[2].x.toFloat(), pts[2].y.toFloat(), pts[3].x.toFloat(), pts[3].y.toFloat(), measurePaint)
                    val labelPt = eval.center ?: Vec2((pts[0].x + pts[3].x) * 0.5, (pts[0].y + pts[3].y) * 0.5)
                    drawLabelPill(canvas, labelPt, tagText, invZoom, color, canvasRotationDeg)
                }
            }
            MeasurementType.CIRCLE_VECTOR,
            MeasurementType.CIRCLE_3PT,
            MeasurementType.AREA_CIRCLE -> {
                val center = eval.center
                val radius = eval.radiusDoc
                if (center != null && radius != null && radius > 0) {
                    if (item.type == MeasurementType.AREA_CIRCLE) {
                        measureFillPaint.color = (color and 0x00FFFFFF) or 0x26000000
                        canvas.drawCircle(center.x.toFloat(), center.y.toFloat(), radius.toFloat(), measureFillPaint)
                    }
                    canvas.drawCircle(center.x.toFloat(), center.y.toFloat(), radius.toFloat(), measurePaint)
                    // Center crosshair
                    val cs = 9f * invZoom
                    canvas.drawLine(center.x.toFloat() - cs, center.y.toFloat(), center.x.toFloat() + cs, center.y.toFloat(), measurePaint)
                    canvas.drawLine(center.x.toFloat(), center.y.toFloat() - cs, center.x.toFloat(), center.y.toFloat() + cs, measurePaint)
                    // Radius leader line
                    val edgePt = Vec2(center.x + radius * 0.7071, center.y - radius * 0.7071)
                    canvas.drawLine(center.x.toFloat(), center.y.toFloat(), edgePt.x.toFloat(), edgePt.y.toFloat(), dashedPaint)
                    drawLabelPill(canvas, center, tagText, invZoom, color, canvasRotationDeg)
                }
            }
            MeasurementType.AREA_POLYGON -> {
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts[0].x.toFloat(), pts[0].y.toFloat())
                        for (i in 1 until pts.size) lineTo(pts[i].x.toFloat(), pts[i].y.toFloat())
                        if (pts.size >= 3) close()
                    }
                    if (pts.size >= 3) {
                        measureFillPaint.color = (color and 0x00FFFFFF) or 0x26000000
                        canvas.drawPath(path, measureFillPaint)
                    }
                    canvas.drawPath(path, measurePaint)
                    val cx = pts.map { it.x }.average()
                    val cy = pts.map { it.y }.average()
                    drawLabelPill(canvas, Vec2(cx, cy), tagText, invZoom, color, canvasRotationDeg)
                }
            }
            MeasurementType.AREA_RECTANGLE -> if (pts.size >= 2) {
                val left = minOf(pts[0].x, pts[1].x).toFloat()
                val top = minOf(pts[0].y, pts[1].y).toFloat()
                val right = maxOf(pts[0].x, pts[1].x).toFloat()
                val bottom = maxOf(pts[0].y, pts[1].y).toFloat()
                measureFillPaint.color = (color and 0x00FFFFFF) or 0x26000000
                canvas.drawRect(left, top, right, bottom, measureFillPaint)
                canvas.drawRect(left, top, right, bottom, measurePaint)
                val mid = Vec2((left + right) * 0.5, (top + bottom) * 0.5)
                drawLabelPill(canvas, mid, tagText, invZoom, color, canvasRotationDeg)
            }
        }

        // Control point handles
        for (pt in pts) {
            drawHandle(canvas, pt, invZoom, color, isSelected)
        }
    }

    private fun drawDimensionLine(canvas: Canvas, a: Vec2, b: Vec2, invZoom: Float, color: Int) {
        canvas.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), measurePaint)
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-6) return
        val ux = dx / len
        val uy = dy / len
        val arrowLen = (11.0 * invZoom).coerceAtMost(len * 0.35)
        val arrowW = arrowLen * 0.42

        fun drawArrow(tip: Vec2, dirX: Double, dirY: Double) {
            val baseX = tip.x + dirX * arrowLen
            val baseY = tip.y + dirY * arrowLen
            val px = -dirY * arrowW
            val py = dirX * arrowW
            val path = Path().apply {
                moveTo(tip.x.toFloat(), tip.y.toFloat())
                lineTo((baseX + px).toFloat(), (baseY + py).toFloat())
                lineTo((baseX - px).toFloat(), (baseY - py).toFloat())
                close()
            }
            measureFillPaint.color = color
            canvas.drawPath(path, measureFillPaint)
        }

        drawArrow(a, ux, uy)
        drawArrow(b, -ux, -uy)
    }

    private fun drawAngleArc(canvas: Canvas, vertex: Vec2, p1: Vec2, p2: Vec2, invZoom: Float) {
        val r = minOf(p1.distanceTo(vertex), p2.distanceTo(vertex), 36.0 * invZoom).toFloat()
        if (r <= 1e-3f) return
        val a1 = Math.toDegrees(atan2(p1.y - vertex.y, p1.x - vertex.x))
        val a2 = Math.toDegrees(atan2(p2.y - vertex.y, p2.x - vertex.x))
        var sweep = a2 - a1
        while (sweep > 180.0) sweep -= 360.0
        while (sweep < -180.0) sweep += 360.0
        val rect = RectF(
            vertex.x.toFloat() - r, vertex.y.toFloat() - r,
            vertex.x.toFloat() + r, vertex.y.toFloat() + r
        )
        canvas.drawArc(rect, a1.toFloat(), sweep.toFloat(), false, measurePaint)
    }

    private fun drawHandle(canvas: Canvas, pt: Vec2, invZoom: Float, color: Int, selected: Boolean) {
        val r = (if (selected) 7f else 4.5f) * invZoom
        measureFillPaint.color = if (selected) 0xFF0F172A.toInt() else color
        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), r, measureFillPaint)
        if (selected) {
            measurePaint.color = color
            measurePaint.strokeWidth = 2.2f * invZoom
            canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), r, measurePaint)
        }
    }

    private fun drawLabelPill(
        canvas: Canvas,
        worldPos: Vec2,
        text: String,
        invZoom: Float,
        accentColor: Int,
        canvasRotationDeg: Float
    ) {
        canvas.save()
        canvas.translate(worldPos.x.toFloat(), worldPos.y.toFloat())
        // Counter-rotate so labels always stay upright for the user
        if (canvasRotationDeg != 0f) {
            canvas.rotate(-canvasRotationDeg)
        }
        val textSize = 14f * invZoom
        labelTextPaint.textSize = textSize
        val textW = labelTextPaint.measureText(text)
        val padH = 8f * invZoom
        val padV = 5f * invZoom
        val boxW = textW + padH * 2f
        val boxH = textSize + padV * 2f
        val offsetY = -18f * invZoom

        val rect = RectF(
            -boxW * 0.5f,
            offsetY - boxH * 0.5f,
            boxW * 0.5f,
            offsetY + boxH * 0.5f
        )
        val corner = 6f * invZoom
        canvas.drawRoundRect(rect, corner, corner, labelBgPaint)
        labelBorderPaint.color = accentColor
        labelBorderPaint.strokeWidth = 1.4f * invZoom
        canvas.drawRoundRect(rect, corner, corner, labelBorderPaint)

        val fm = labelTextPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(text, 0f, baseline, labelTextPaint)
        canvas.restore()
    }

    private fun toolToType(tool: MeasurementTool): MeasurementType? = when (tool) {
        MeasurementTool.LINEAR_ALIGNED -> MeasurementType.LINEAR_ALIGNED
        MeasurementTool.LINEAR_HORIZONTAL -> MeasurementType.LINEAR_HORIZONTAL
        MeasurementTool.LINEAR_VERTICAL -> MeasurementType.LINEAR_VERTICAL
        MeasurementTool.LINEAR_CHAIN -> MeasurementType.LINEAR_CHAIN
        MeasurementTool.ANGLE_3PT -> MeasurementType.ANGLE_3PT
        MeasurementTool.ANGLE_2LINE -> MeasurementType.ANGLE_2LINE
        MeasurementTool.CIRCLE_VECTOR -> MeasurementType.CIRCLE_VECTOR
        MeasurementTool.CIRCLE_3PT -> MeasurementType.CIRCLE_3PT
        MeasurementTool.AREA_POLYGON -> MeasurementType.AREA_POLYGON
        MeasurementTool.AREA_RECTANGLE -> MeasurementType.AREA_RECTANGLE
        MeasurementTool.AREA_CIRCLE -> MeasurementType.AREA_CIRCLE
        else -> null
    }
}
