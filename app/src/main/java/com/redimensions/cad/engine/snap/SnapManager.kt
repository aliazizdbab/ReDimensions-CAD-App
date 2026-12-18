package com.redimensions.cad.engine.snap

import android.graphics.Bitmap
import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.Vec2

class SnapManager(
    private val vectorSnapEngine: VectorSnapEngine = VectorSnapEngine(),
    private val rasterSnapEngine: RasterSnapEngine = RasterSnapEngine()
) {
    fun resolvePoint(
        rawWorld: Vec2,
        snapRadiusWorld: Double,
        spatialIndex: SpatialIndex?,
        rasterBitmap: Bitmap?,
        enabledSnaps: Set<SnapMode>,
        hiddenLayers: Set<String>,
        anchorPoint: Vec2?,
        orthoEnabled: Boolean,
        polarEnabled: Boolean
    ): Pair<Vec2, SnapResult?> {
        val constrained = if (anchorPoint != null && (orthoEnabled || polarEnabled)) {
            GeometryMath.applyAngleConstraint(anchorPoint, rawWorld, orthoEnabled, polarEnabled)
        } else {
            rawWorld
        }

        // 1. Try CAD Vector OSNAP first
        val vectorModes = enabledSnaps - SnapMode.RASTER_SMART
        if (spatialIndex != null && vectorModes.isNotEmpty()) {
            val vSnap = vectorSnapEngine.findSnap(
                cursorWorld = constrained,
                radiusWorld = snapRadiusWorld,
                index = spatialIndex,
                enabledModes = vectorModes,
                hiddenLayers = hiddenLayers,
                anchorPoint = anchorPoint
            )
            if (vSnap != null) return vSnap.point to vSnap
        }

        // 2. Fallback to Smart Raster Snap for images / scanned PDFs
        if (SnapMode.RASTER_SMART in enabledSnaps && rasterBitmap != null) {
            val rSnap = rasterSnapEngine.findSnap(
                cursorWorld = constrained,
                searchRadiusPx = snapRadiusWorld.toInt().coerceIn(8, 26),
                bitmap = rasterBitmap
            )
            if (rSnap != null) return rSnap.point to rSnap
        }

        return constrained to null
    }
}
