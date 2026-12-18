package com.redimensions.cad.engine.snap

import android.graphics.Bitmap
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Smart Raster Snap for scanned PDFs and raster blueprint images (PNG/JPG/WebP).
 * Inspects a small pixel window around the cursor, computes local luminance contrast,
 * Sobel edge gradients, and corner/intersection responses to magnetically lock onto
 * dark technical drawing lines and line junctions at 60fps.
 */
class RasterSnapEngine {

    fun findSnap(
        cursorWorld: Vec2,
        searchRadiusPx: Int,
        bitmap: Bitmap?
    ): SnapResult? {
        if (bitmap == null || bitmap.isRecycled) return null
        val r = searchRadiusPx.coerceIn(6, 28)
        val cx = cursorWorld.x.roundToInt()
        val cy = cursorWorld.y.roundToInt()

        val x0 = (cx - r - 1).coerceAtLeast(0)
        val y0 = (cy - r - 1).coerceAtLeast(0)
        val x1 = (cx + r + 1).coerceAtMost(bitmap.width - 1)
        val y1 = (cy + r + 1).coerceAtMost(bitmap.height - 1)
        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        if (w < 5 || h < 5) return null

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, x0, y0, w, h)

        val luma = FloatArray(w * h)
        var meanLuma = 0f
        for (i in pixels.indices) {
            val px = pixels[i]
            val red = (px shr 16) and 0xFF
            val green = (px shr 8) and 0xFF
            val blue = px and 0xFF
            val y = 0.299f * red + 0.587f * green + 0.114f * blue
            luma[i] = y
            meanLuma += y
        }
        meanLuma /= pixels.size.toFloat()

        // Detect whether drawing lines are dark-on-light (typical blueprint/PDF) or light-on-dark
        val darkLines = meanLuma > 110f

        var bestScore = 0f
        var bestX = -1
        var bestY = -1

        for (ly in 1 until h - 1) {
            val wy = y0 + ly
            for (lx in 1 until w - 1) {
                val wx = x0 + lx
                val dist = hypot((wx - cursorWorld.x), (wy - cursorWorld.y)).toFloat()
                if (dist > r) continue

                val idx = ly * w + lx
                val c = luma[idx]
                // Contrast relative to local background
                val lineContrast = if (darkLines) (meanLuma - c) else (c - meanLuma)
                if (lineContrast < 28f) continue

                // Sobel gradients
                val gx = -luma[idx - w - 1] + luma[idx - w + 1] -
                    2f * luma[idx - 1] + 2f * luma[idx + 1] -
                    luma[idx + w - 1] + luma[idx + w + 1]
                val gy = -luma[idx - w - 1] - 2f * luma[idx - w] - luma[idx - w + 1] +
                    luma[idx + w - 1] + 2f * luma[idx + w] + luma[idx + w + 1]
                val edgeMag = hypot(gx.toDouble(), gy.toDouble()).toFloat()

                // Corner/intersection bonus: dark neighbors along BOTH horizontal and vertical axes
                val hContrast = abs(luma[idx - 1] - meanLuma) + abs(luma[idx + 1] - meanLuma)
                val vContrast = abs(luma[idx - w] - meanLuma) + abs(luma[idx + w] - meanLuma)
                val junctionBonus = minOf(hContrast, vContrast) * 0.65f

                // Distance falloff favors closer snap targets
                val proximityWeight = 1f - (dist / (r + 2f)) * 0.55f
                val score = (lineContrast * 1.4f + edgeMag * 0.25f + junctionBonus) * proximityWeight

                if (score > bestScore) {
                    bestScore = score
                    bestX = wx
                    bestY = wy
                }
            }
        }

        if (bestX < 0 || bestScore < 42f) return null
        return SnapResult(
            point = Vec2(bestX.toDouble(), bestY.toDouble()),
            mode = SnapMode.RASTER_SMART
        )
    }
}
