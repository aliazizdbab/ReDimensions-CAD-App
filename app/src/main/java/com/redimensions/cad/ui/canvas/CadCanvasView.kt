package com.redimensions.cad.ui.canvas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.engine.snap.SnapManager
import com.redimensions.cad.engine.snap.SpatialIndex
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.MeasurementItem
import com.redimensions.cad.model.MeasurementTool
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.Vec2
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class CadCanvasView(context: Context) : View(context) {

    var document: LoadedDocument? = null
        set(value) {
            val changed = field !== value
            field = value
            if (changed && value != null) {
                spatialIndex = if (value.vectorEntities.isNotEmpty()) {
                    SpatialIndex(value.vectorEntities, value.worldBounds)
                } else null
                if (width > 0 && height > 0) fitToScreen() else pendingFit = true
            }
            invalidate()
        }

    var measurements: List<MeasurementItem> = emptyList()
        set(value) { field = value; invalidate() }

    var calibrationsById: Map<String, CalibrationProfile> = emptyMap()
        set(value) { field = value; invalidate() }

    var activeCalibration: CalibrationProfile = CalibrationProfile()
        set(value) { field = value; invalidate() }

    var settings: AppSettings = AppSettings()
        set(value) { field = value; invalidate() }

    var hiddenLayers: Set<String> = emptySet()
        set(value) { field = value; invalidate() }

    var activeTool: MeasurementTool = MeasurementTool.LINEAR_ALIGNED
        set(value) { field = value; invalidate() }

    var draftPoints: List<Vec2> = emptyList()
        set(value) { field = value; invalidate() }

    var selectedMeasurementId: String? = null
        set(value) { field = value; invalidate() }

    var showPdfVectorOverlay: Boolean = false
        set(value) { field = value; invalidate() }

    // Callbacks
    var onPointCommitted: ((Vec2, SnapResult?) -> Unit)? = null
    var onSelectMeasurement: ((String?) -> Unit)? = null
    var onEraseMeasurement: ((String) -> Unit)? = null
    var onControlPointMoved: ((String, Int, Vec2) -> Unit)? = null
    var onControlPointDragFinished: (() -> Unit)? = null
    var onCursorMoved: ((Vec2, SnapResult?, Float) -> Unit)? = null

    private val renderer = CadRenderer()
    private val snapManager = SnapManager()
    private var spatialIndex: SpatialIndex? = null

    // Camera transform (World -> Screen)
    private var camScale: Float = 1f
    private var baseFitScale: Float = 1f
    private var camTx: Float = 0f
    private var camTy: Float = 0f
    private var camRotationDeg: Float = 0f
    private var pendingFit: Boolean = false

    // Interaction state
    private var isMultiTouch = false
    private var prevMidX = 0f
    private var prevMidY = 0f
    private var prevSpan = 1f
    private var prevAngleDeg = 0f

    private var activeTouchScreenX = 0f
    private var activeTouchScreenY = 0f
    private var isTouchingSingle = false
    private var singleDownX = 0f
    private var singleDownY = 0f
    private var isPanningSingle = false

    // Control point dragging in SELECT mode
    private var draggingMeasurementId: String? = null
    private var draggingPointIndex: Int = -1

    // Live cursor / hover state
    private var liveWorldCursor: Vec2? = null
    private var liveSnap: SnapResult? = null
    private var isStylusHovering = false

    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC38BDF8.toInt()
        strokeWidth = 1.6f
        style = Paint.Style.STROKE
    }

    private val loupeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF38BDF8.toInt()
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val loupeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88000000.toInt()
        style = Paint.Style.FILL
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (pendingFit && document != null && w > 0 && h > 0) {
            pendingFit = false
            fitToScreen()
        }
    }

    fun fitToScreen() {
        val doc = document ?: return
        if (width <= 0 || height <= 0) {
            pendingFit = true
            return
        }
        val b = doc.worldBounds
        val dw = b.width.toFloat().coerceAtLeast(1f)
        val dh = b.height.toFloat().coerceAtLeast(1f)
        val pad = 0.88f
        baseFitScale = minOf((width * pad) / dw, (height * pad) / dh).coerceAtLeast(1e-4f)
        camScale = baseFitScale
        camRotationDeg = 0f
        camTx = width * 0.5f - b.center.x.toFloat() * camScale
        camTy = height * 0.5f - b.center.y.toFloat() * camScale
        invalidate()
    }

    fun rotateBy(deltaDeg: Float) {
        val cx = width * 0.5f
        val cy = height * 0.5f
        val centerWorld = screenToWorld(cx, cy)
        camRotationDeg = (camRotationDeg + deltaDeg) % 360f
        val newScreen = worldToScreen(centerWorld)
        camTx += (cx - newScreen.first)
        camTy += (cy - newScreen.second)
        invalidate()
    }

    fun currentZoomPercent(): Float {
        return (camScale / baseFitScale.coerceAtLeast(1e-5f)) * 100f
    }

    private fun buildWorldToScreenMatrix(): Matrix {
        val m = Matrix()
        val doc = document
        val pivotX = doc?.worldBounds?.center?.x?.toFloat() ?: 0f
        val pivotY = doc?.worldBounds?.center?.y?.toFloat() ?: 0f
        m.postTranslate(-pivotX, -pivotY)
        m.postScale(camScale, camScale)
        m.postRotate(camRotationDeg)
        m.postTranslate(pivotX * camScale + camTx, pivotY * camScale + camTy)
        return m
    }

    private fun screenToWorld(sx: Float, sy: Float): Vec2 {
        val m = buildWorldToScreenMatrix()
        val inv = Matrix()
        if (!m.invert(inv)) return Vec2.ZERO
        val pts = floatArrayOf(sx, sy)
        inv.mapPoints(pts)
        return Vec2(pts[0].toDouble(), pts[1].toDouble())
    }

    private fun worldToScreen(w: Vec2): Pair<Float, Float> {
        val m = buildWorldToScreenMatrix()
        val pts = floatArrayOf(w.x.toFloat(), w.y.toFloat())
        m.mapPoints(pts)
        return pts[0] to pts[1]
    }

    private fun snapAtScreen(sx: Float, sy: Float): Pair<Vec2, SnapResult?> {
        val rawWorld = screenToWorld(sx, sy)
        val snapRadiusPx = settings.snapRadiusDp * resources.displayMetrics.density
        val snapRadiusWorld = (snapRadiusPx / camScale.coerceAtLeast(1e-4f)).toDouble()
        val anchor = draftPoints.lastOrNull()
        return snapManager.resolvePoint(
            rawWorld = rawWorld,
            snapRadiusWorld = snapRadiusWorld,
            spatialIndex = spatialIndex,
            rasterBitmap = document?.rasterBitmap,
            enabledSnaps = settings.enabledSnaps,
            hiddenLayers = hiddenLayers,
            anchorPoint = anchor,
            orthoEnabled = settings.orthoEnabled,
            polarEnabled = settings.polarEnabled
        )
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_MOVE -> {
                isStylusHovering = true
                activeTouchScreenX = event.x
                activeTouchScreenY = event.y
                val (pt, snap) = snapAtScreen(event.x, event.y)
                liveWorldCursor = pt
                liveSnap = snap
                onCursorMoved?.invoke(pt, snap, currentZoomPercent())
                invalidate()
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                isStylusHovering = false
                if (!isTouchingSingle) {
                    liveWorldCursor = null
                    liveSnap = null
                    invalidate()
                }
                return true
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val pointerCount = event.pointerCount

        if (pointerCount >= 2) {
            isTouchingSingle = false
            draggingMeasurementId = null
            draggingPointIndex = -1
            val x0 = event.getX(0); val y0 = event.getY(0)
            val x1 = event.getX(1); val y1 = event.getY(1)
            val midX = (x0 + x1) * 0.5f
            val midY = (y0 + y1) * 0.5f
            val span = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(10f)
            val angleDeg = Math.toDegrees(atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())).toFloat()

            if (!isMultiTouch || action == MotionEvent.ACTION_POINTER_DOWN) {
                isMultiTouch = true
                prevMidX = midX; prevMidY = midY
                prevSpan = span; prevAngleDeg = angleDeg
            } else if (action == MotionEvent.ACTION_MOVE) {
                val scaleFactor = span / prevSpan
                val minScale = baseFitScale * 0.1f
                val maxScale = baseFitScale * 50.0f // 5000% max zoom!
                val targetScale = (camScale * scaleFactor).coerceIn(minScale, maxScale)

                val beforeWorld = screenToWorld(prevMidX, prevMidY)
                camScale = targetScale
                // Smooth free rotation when two fingers twist intentionally (> 1.5 deg)
                var dAngle = angleDeg - prevAngleDeg
                while (dAngle > 180f) dAngle -= 360f
                while (dAngle < -180f) dAngle += 360f
                if (kotlin.math.abs(dAngle) > 0.35f) {
                    camRotationDeg = (camRotationDeg + dAngle) % 360f
                }

                val afterScreen = worldToScreen(beforeWorld)
                camTx += (midX - afterScreen.first)
                camTy += (midY - afterScreen.second)

                prevMidX = midX; prevMidY = midY
                prevSpan = span; prevAngleDeg = angleDeg
                onCursorMoved?.invoke(beforeWorld, null, currentZoomPercent())
                invalidate()
            }
            return true
        }

        if (isMultiTouch) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                isMultiTouch = false
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                singleDownX = event.x
                singleDownY = event.y
                activeTouchScreenX = event.x
                activeTouchScreenY = event.y
                isPanningSingle = false

                if (activeTool == MeasurementTool.SELECT) {
                    // Check if grabbing a control handle of the selected measurement
                    val selected = measurements.firstOrNull { it.id == selectedMeasurementId }
                    if (selected != null && !selected.locked) {
                        val hitRadiusPx = 28f * resources.displayMetrics.density
                        val hitRadiusWorld = (hitRadiusPx / camScale.coerceAtLeast(1e-4f)).toDouble()
                        val rawWorld = screenToWorld(event.x, event.y)
                        val idx = selected.points.indexOfFirst { it.distanceTo(rawWorld) <= hitRadiusWorld }
                        if (idx >= 0) {
                            draggingMeasurementId = selected.id
                            draggingPointIndex = idx
                            isTouchingSingle = true
                            val (pt, snap) = snapAtScreen(event.x, event.y)
                            liveWorldCursor = pt
                            liveSnap = snap
                            invalidate()
                            return true
                        }
                    }
                    isTouchingSingle = true
                    return true
                }

                if (activeTool == MeasurementTool.ERASER) {
                    val hitId = findHitMeasurementId(event.x, event.y)
                    if (hitId != null) onEraseMeasurement?.invoke(hitId)
                    return true
                }

                // Precision placement mode: activate crosshair + loupe while dragging, commit on release
                isTouchingSingle = true
                val (pt, snap) = snapAtScreen(event.x, event.y)
                liveWorldCursor = pt
                liveSnap = snap
                onCursorMoved?.invoke(pt, snap, currentZoomPercent())
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isTouchingSingle) return true
                activeTouchScreenX = event.x
                activeTouchScreenY = event.y

                if (draggingMeasurementId != null && draggingPointIndex >= 0) {
                    val (pt, snap) = snapAtScreen(event.x, event.y)
                    liveWorldCursor = pt
                    liveSnap = snap
                    onControlPointMoved?.invoke(draggingMeasurementId!!, draggingPointIndex, pt)
                    onCursorMoved?.invoke(pt, snap, currentZoomPercent())
                    invalidate()
                    return true
                }

                if (activeTool == MeasurementTool.SELECT) {
                    val dx = event.x - singleDownX
                    val dy = event.y - singleDownY
                    if (!isPanningSingle && hypot(dx.toDouble(), dy.toDouble()) > 10.0) {
                        isPanningSingle = true
                    }
                    if (isPanningSingle) {
                        camTx += dx
                        camTy += dy
                        singleDownX = event.x
                        singleDownY = event.y
                        invalidate()
                    }
                    return true
                }

                val (pt, snap) = snapAtScreen(event.x, event.y)
                liveWorldCursor = pt
                liveSnap = snap
                onCursorMoved?.invoke(pt, snap, currentZoomPercent())
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (draggingMeasurementId != null) {
                    draggingMeasurementId = null
                    draggingPointIndex = -1
                    isTouchingSingle = false
                    liveWorldCursor = null
                    liveSnap = null
                    onControlPointDragFinished?.invoke()
                    invalidate()
                    return true
                }

                if (activeTool == MeasurementTool.SELECT) {
                    if (!isPanningSingle) {
                        val hitId = findHitMeasurementId(event.x, event.y)
                        onSelectMeasurement?.invoke(hitId)
                    }
                    isTouchingSingle = false
                    isPanningSingle = false
                    invalidate()
                    return true
                }

                if (isTouchingSingle && activeTool != MeasurementTool.ERASER) {
                    val (pt, snap) = snapAtScreen(event.x, event.y)
                    onPointCommitted?.invoke(pt, snap)
                }
                isTouchingSingle = false
                if (!isStylusHovering) {
                    liveWorldCursor = null
                    liveSnap = null
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isTouchingSingle = false
                isMultiTouch = false
                draggingMeasurementId = null
                draggingPointIndex = -1
                if (!isStylusHovering) {
                    liveWorldCursor = null
                    liveSnap = null
                }
                invalidate()
                return true
            }
        }
        return true
    }

    private fun findHitMeasurementId(sx: Float, sy: Float): String? {
        val worldPt = screenToWorld(sx, sy)
        val hitRadiusPx = 26f * resources.displayMetrics.density
        val hitRadiusWorld = (hitRadiusPx / camScale.coerceAtLeast(1e-4f)).toDouble()
        var bestId: String? = null
        var bestDist = hitRadiusWorld
        for (m in measurements) {
            val d = GeometryMath.distanceToMeasurement(worldPt, m)
            if (d < bestDist) {
                bestDist = d
                bestId = m.id
            }
        }
        return bestId
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bgColor = if (settings.darkTheme) 0xFF0B1120.toInt() else 0xFFF1F5F9.toInt()
        canvas.drawColor(bgColor)
        drawBackgroundGrid(canvas)

        val doc = document ?: return
        val matrix = buildWorldToScreenMatrix()

        canvas.save()
        canvas.concat(matrix)
        renderScene(canvas, doc, camScale)
        canvas.restore()

        // Stylus hover crosshair
        if (isStylusHovering && liveWorldCursor != null) {
            val (sx, sy) = worldToScreen(liveWorldCursor!!)
            drawScreenCrosshair(canvas, sx, sy, 22f * resources.displayMetrics.density)
        }

        // Floating Precision Loupe (Magnifier) above finger/stylus when actively placing or adjusting a point
        val showLoupe = settings.loupeEnabled &&
            isTouchingSingle &&
            !isPanningSingle &&
            liveWorldCursor != null &&
            (activeTool != MeasurementTool.SELECT || draggingMeasurementId != null) &&
            activeTool != MeasurementTool.ERASER

        if (showLoupe) {
            drawPrecisionLoupe(canvas, doc, liveWorldCursor!!)
        }
    }

    private fun renderScene(canvas: Canvas, doc: LoadedDocument, effectiveScale: Float) {
        val density = resources.displayMetrics.density
        renderer.drawDocument(
            canvas = canvas,
            doc = doc,
            hiddenLayers = hiddenLayers,
            zoomScale = effectiveScale,
            darkTheme = settings.darkTheme,
            drawPdfVectorsOverlay = showPdfVectorOverlay,
            density = density
        )
        renderer.drawMeasurements(
            canvas = canvas,
            measurements = measurements,
            calibrations = calibrationsById,
            activeCalibration = activeCalibration,
            settings = settings,
            zoomScale = effectiveScale,
            selectedId = selectedMeasurementId,
            canvasRotationDeg = camRotationDeg,
            density = density
        )
        if (draftPoints.isNotEmpty()) {
            renderer.drawDraftPreview(
                canvas = canvas,
                tool = activeTool,
                draftPoints = draftPoints,
                hoverPoint = liveWorldCursor,
                cal = activeCalibration,
                settings = settings,
                zoomScale = effectiveScale,
                canvasRotationDeg = camRotationDeg,
                density = density
            )
        }
        liveSnap?.let {
            renderer.drawSnapMarker(canvas, it, effectiveScale, density = density)
        }
    }

    private fun drawPrecisionLoupe(canvas: Canvas, doc: LoadedDocument, targetWorld: Vec2) {
        val density = resources.displayMetrics.density
        val radius = 64f * density
        val offsetUp = 115f * density

        var cx = activeTouchScreenX.coerceIn(radius + 16f * density, width - radius - 16f * density)
        var cy = activeTouchScreenY - offsetUp
        if (cy < radius + 16f * density) {
            // If near top edge, place loupe to the side instead of clipping
            cy = (activeTouchScreenY + 18f * density).coerceIn(radius + 16f * density, height - radius - 16f * density)
            cx = if (activeTouchScreenX > width * 0.5f) {
                activeTouchScreenX - offsetUp
            } else {
                activeTouchScreenX + offsetUp
            }.coerceIn(radius + 16f * density, width - radius - 16f * density)
        }

        // Shadow ring
        canvas.drawCircle(cx, cy + 4f * density, radius + 3f * density, loupeShadowPaint)

        val clipPath = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        val loupeScale = (camScale * settings.loupeZoomFactor).coerceAtMost(baseFitScale * 80f)

        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawColor(if (settings.darkTheme) 0xFF0B1120.toInt() else 0xFFFFFFFF.toInt())

        val loupeMatrix = Matrix()
        loupeMatrix.postTranslate(-targetWorld.x.toFloat(), -targetWorld.y.toFloat())
        loupeMatrix.postScale(loupeScale, loupeScale)
        loupeMatrix.postRotate(camRotationDeg)
        loupeMatrix.postTranslate(cx, cy)

        canvas.save()
        canvas.concat(loupeMatrix)
        renderScene(canvas, doc, loupeScale)
        canvas.restore()

        // Fine precision crosshair inside loupe
        drawScreenCrosshair(canvas, cx, cy, radius)
        canvas.restore()

        // Loupe outer ring
        loupeBorderPaint.color = if (liveSnap != null) 0xFF10B981.toInt() else 0xFF38BDF8.toInt()
        canvas.drawCircle(cx, cy, radius, loupeBorderPaint)
    }

    private fun drawScreenCrosshair(canvas: Canvas, cx: Float, cy: Float, armLen: Float) {
        val gap = 6f * resources.displayMetrics.density
        canvas.drawLine(cx - armLen, cy, cx - gap, cy, crosshairPaint)
        canvas.drawLine(cx + gap, cy, cx + armLen, cy, crosshairPaint)
        canvas.drawLine(cx, cy - armLen, cx, cy - gap, crosshairPaint)
        canvas.drawLine(cx, cy + gap, cx, cy + armLen, crosshairPaint)
    }

    private fun drawBackgroundGrid(canvas: Canvas) {
        val spacing = 36f * resources.displayMetrics.density
        gridPaint.color = if (settings.darkTheme) 0x1638BDF8 else 0x140F172A
        var x = 0f
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            x += spacing
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            y += spacing
        }
    }
}
