package com.redimensions.cad.engine.snap

import com.redimensions.cad.engine.math.GeometryMath
import com.redimensions.cad.model.SnapMode
import com.redimensions.cad.model.SnapResult
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import kotlin.math.cos
import kotlin.math.sin

class VectorSnapEngine {

    private data class Candidate(
        val point: Vec2,
        val mode: SnapMode,
        val dist: Double,
        val priority: Int,
        val circleCenter: Vec2? = null,
        val circleRadius: Double? = null
    )

    fun findSnap(
        cursorWorld: Vec2,
        radiusWorld: Double,
        index: SpatialIndex?,
        enabledModes: Set<SnapMode>,
        hiddenLayers: Set<String>,
        anchorPoint: Vec2? = null
    ): SnapResult? {
        if (index == null || enabledModes.isEmpty()) return null
        val nearby = index.query(cursorWorld, radiusWorld)
            .filter { it.layer !in hiddenLayers }
        if (nearby.isEmpty()) return null

        val candidates = mutableListOf<Candidate>()
        val segments = mutableListOf<Pair<Vec2, Vec2>>()
        val circles = mutableListOf<Pair<Vec2, Double>>()

        fun addIfClose(
            pt: Vec2,
            mode: SnapMode,
            priority: Int,
            cCenter: Vec2? = null,
            cRadius: Double? = null
        ) {
            if (mode !in enabledModes) return
            val d = cursorWorld.distanceTo(pt)
            if (d <= radiusWorld) {
                candidates.add(Candidate(pt, mode, d, priority, cCenter, cRadius))
            }
        }

        for (e in nearby) {
            when (e) {
                is VectorEntity.Line -> {
                    segments.add(e.start to e.end)
                    addIfClose(e.start, SnapMode.ENDPOINT, 1)
                    addIfClose(e.end, SnapMode.ENDPOINT, 1)
                    addIfClose(Vec2((e.start.x + e.end.x) * 0.5, (e.start.y + e.end.y) * 0.5), SnapMode.MIDPOINT, 3)
                    if (anchorPoint != null && SnapMode.PERPENDICULAR in enabledModes) {
                        GeometryMath.perpendicularOnSegment(anchorPoint, e.start, e.end)?.let {
                            addIfClose(it, SnapMode.PERPENDICULAR, 4)
                        }
                    }
                    if (SnapMode.NEAREST in enabledModes) {
                        addIfClose(GeometryMath.closestPointOnSegment(cursorWorld, e.start, e.end), SnapMode.NEAREST, 6)
                    }
                }
                is VectorEntity.Polyline -> {
                    val pts = e.points
                    for (pt in pts) addIfClose(pt, SnapMode.ENDPOINT, 1)
                    val segCount = if (e.closed) pts.size else pts.size - 1
                    for (i in 0 until segCount) {
                        val a = pts[i]
                        val b = pts[(i + 1) % pts.size]
                        segments.add(a to b)
                        addIfClose(Vec2((a.x + b.x) * 0.5, (a.y + b.y) * 0.5), SnapMode.MIDPOINT, 3)
                        if (anchorPoint != null && SnapMode.PERPENDICULAR in enabledModes) {
                            GeometryMath.perpendicularOnSegment(anchorPoint, a, b)?.let {
                                addIfClose(it, SnapMode.PERPENDICULAR, 4)
                            }
                        }
                        if (SnapMode.NEAREST in enabledModes) {
                            addIfClose(GeometryMath.closestPointOnSegment(cursorWorld, a, b), SnapMode.NEAREST, 6)
                        }
                    }
                }
                is VectorEntity.Circle -> {
                    circles.add(e.center to e.radius)
                    addIfClose(e.center, SnapMode.CENTER, 2, e.center, e.radius)
                    // Quadrants
                    val quads = listOf(
                        Vec2(e.center.x + e.radius, e.center.y),
                        Vec2(e.center.x - e.radius, e.center.y),
                        Vec2(e.center.x, e.center.y + e.radius),
                        Vec2(e.center.x, e.center.y - e.radius)
                    )
                    for (q in quads) addIfClose(q, SnapMode.QUADRANT, 3, e.center, e.radius)
                    // Nearest on perimeter (also snaps center/radius info for 1-tap circle measurement)
                    val dir = (cursorWorld - e.center).normalized()
                    if (dir.length() > 0.5) {
                        val onCircumference = e.center + dir * e.radius
                        addIfClose(onCircumference, SnapMode.NEAREST, 5, e.center, e.radius)
                    }
                }
                is VectorEntity.Arc -> {
                    circles.add(e.center to e.radius)
                    addIfClose(e.center, SnapMode.CENTER, 2, e.center, e.radius)
                    val startRad = Math.toRadians(e.startAngleDeg)
                    val endRad = Math.toRadians(e.startAngleDeg + e.sweepAngleDeg)
                    val midRad = Math.toRadians(e.startAngleDeg + e.sweepAngleDeg * 0.5)
                    val pStart = Vec2(e.center.x + e.radius * cos(startRad), e.center.y + e.radius * sin(startRad))
                    val pEnd = Vec2(e.center.x + e.radius * cos(endRad), e.center.y + e.radius * sin(endRad))
                    val pMid = Vec2(e.center.x + e.radius * cos(midRad), e.center.y + e.radius * sin(midRad))
                    addIfClose(pStart, SnapMode.ENDPOINT, 1, e.center, e.radius)
                    addIfClose(pEnd, SnapMode.ENDPOINT, 1, e.center, e.radius)
                    addIfClose(pMid, SnapMode.MIDPOINT, 3, e.center, e.radius)
                    val dir = (cursorWorld - e.center).normalized()
                    if (dir.length() > 0.5) {
                        addIfClose(e.center + dir * e.radius, SnapMode.NEAREST, 5, e.center, e.radius)
                    }
                }
                is VectorEntity.Point -> {
                    addIfClose(e.position, SnapMode.ENDPOINT, 1)
                }
            }
        }

        // Pairwise intersections (capped to keep 60fps guaranteed)
        if (SnapMode.INTERSECTION in enabledModes) {
            val cappedSegs = segments.take(40)
            for (i in cappedSegs.indices) {
                val (a1, a2) = cappedSegs[i]
                for (j in i + 1 until cappedSegs.size) {
                    val (b1, b2) = cappedSegs[j]
                    GeometryMath.segmentIntersection(a1, a2, b1, b2)?.let {
                        addIfClose(it, SnapMode.INTERSECTION, 1)
                    }
                }
                for ((cc, cr) in circles.take(15)) {
                    for (pt in GeometryMath.segmentCircleIntersections(a1, a2, cc, cr)) {
                        addIfClose(pt, SnapMode.INTERSECTION, 1, cc, cr)
                    }
                }
            }
        }

        val best = candidates.minWithOrNull(
            compareBy<Candidate> { it.priority }.thenBy { it.dist }
        ) ?: return null

        return SnapResult(
            point = best.point,
            mode = best.mode,
            sourceCircleCenter = best.circleCenter,
            sourceCircleRadius = best.circleRadius
        )
    }
}
