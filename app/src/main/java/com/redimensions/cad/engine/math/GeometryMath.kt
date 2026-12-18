package com.redimensions.cad.engine.math

import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.MeasurementItem
import com.redimensions.cad.model.MeasurementType
import com.redimensions.cad.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

data class CircleFitResult(
    val center: Vec2,
    val radius: Double
)

data class ComputedMeasurement(
    val primaryValueMmOrDeg: Double,
    val secondaryValueMm: Double? = null, // e.g., diameter or perimeter
    val isAngle: Boolean = false,
    val isArea: Boolean = false,
    val center: Vec2? = null,
    val radiusDoc: Double? = null
)

object GeometryMath {

    /**
     * Exact circumcircle through 3 non-collinear points.
     * Returns null if points are collinear or coincident.
     */
    fun circleFromThreePoints(p1: Vec2, p2: Vec2, p3: Vec2): CircleFitResult? {
        val ax = p1.x; val ay = p1.y
        val bx = p2.x; val by = p2.y
        val cx = p3.x; val cy = p3.y

        val d = 2.0 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by))
        if (abs(d) < 1e-9) return null

        val aSq = ax * ax + ay * ay
        val bSq = bx * bx + by * by
        val cSq = cx * cx + cy * cy

        val ux = (aSq * (by - cy) + bSq * (cy - ay) + cSq * (ay - by)) / d
        val uy = (aSq * (cx - bx) + bSq * (ax - cx) + cSq * (bx - ax)) / d
        val center = Vec2(ux, uy)
        val radius = center.distanceTo(p1)
        if (!radius.isFinite() || radius <= 1e-9) return null
        return CircleFitResult(center, radius)
    }

    /**
     * Angle at vertex [vertex] formed by rays vertex->p1 and vertex->p2 in degrees [0..180].
     */
    fun angleThreePointsDeg(p1: Vec2, vertex: Vec2, p2: Vec2): Double {
        val v1 = p1 - vertex
        val v2 = p2 - vertex
        val len1 = v1.length()
        val len2 = v2.length()
        if (len1 < 1e-9 || len2 < 1e-9) return 0.0
        val cosTheta = (v1.dot(v2) / (len1 * len2)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosTheta))
    }

    /**
     * Acute/interior angle between two lines (a1-a2) and (b1-b2) in degrees [0..180],
     * plus optional intersection point.
     */
    fun angleTwoLinesDeg(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Pair<Double, Vec2?> {
        val v1 = a2 - a1
        val v2 = b2 - b1
        val len1 = v1.length()
        val len2 = v2.length()
        if (len1 < 1e-9 || len2 < 1e-9) return 0.0 to null
        val cosTheta = (v1.dot(v2) / (len1 * len2)).coerceIn(-1.0, 1.0)
        val deg = Math.toDegrees(acos(cosTheta))
        val inter = infiniteLineIntersection(a1, a2, b1, b2)
        return deg to inter
    }

    /**
     * Polygon area using the Shoelace formula (in document square units).
     */
    fun polygonAreaDoc(points: List<Vec2>): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val curr = points[i]
            val next = points[(i + 1) % points.size]
            sum += curr.x * next.y - next.x * curr.y
        }
        return abs(sum) * 0.5
    }

    fun polygonPerimeterMm(points: List<Vec2>, cal: CalibrationProfile, closed: Boolean = true): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until points.size - 1) {
            total += cal.docLengthToMm(points[i], points[i + 1])
        }
        if (closed && points.size >= 3) {
            total += cal.docLengthToMm(points.last(), points.first())
        }
        return total
    }

    /**
     * Compute real-world measurement values for any MeasurementItem under the given CalibrationProfile.
     */
    fun evaluate(item: MeasurementItem, cal: CalibrationProfile): ComputedMeasurement {
        val pts = item.points
        return when (item.type) {
            MeasurementType.LINEAR_ALIGNED -> {
                val len = if (pts.size >= 2) cal.docLengthToMm(pts[0], pts[1]) else 0.0
                ComputedMeasurement(primaryValueMmOrDeg = len)
            }
            MeasurementType.LINEAR_HORIZONTAL -> {
                val dx = if (pts.size >= 2) abs(pts[1].x - pts[0].x) * cal.mmPerDocUnitX else 0.0
                ComputedMeasurement(primaryValueMmOrDeg = dx)
            }
            MeasurementType.LINEAR_VERTICAL -> {
                val dy = if (pts.size >= 2) abs(pts[1].y - pts[0].y) * cal.effectiveMmPerDocUnitY else 0.0
                ComputedMeasurement(primaryValueMmOrDeg = dy)
            }
            MeasurementType.LINEAR_CHAIN -> {
                val total = polygonPerimeterMm(pts, cal, closed = false)
                ComputedMeasurement(primaryValueMmOrDeg = total)
            }
            MeasurementType.ANGLE_3PT -> {
                val deg = if (pts.size >= 3) angleThreePointsDeg(pts[0], pts[1], pts[2]) else 0.0
                ComputedMeasurement(primaryValueMmOrDeg = deg, isAngle = true)
            }
            MeasurementType.ANGLE_2LINE -> {
                val (deg, inter) = if (pts.size >= 4) {
                    angleTwoLinesDeg(pts[0], pts[1], pts[2], pts[3])
                } else 0.0 to null
                ComputedMeasurement(primaryValueMmOrDeg = deg, isAngle = true, center = inter)
            }
            MeasurementType.CIRCLE_VECTOR -> {
                val c = item.circleCenter ?: pts.firstOrNull()
                val rDoc = item.circleRadiusDoc ?: if (pts.size >= 2) pts[0].distanceTo(pts[1]) else 0.0
                val rMm = cal.docScalarToMm(rDoc)
                ComputedMeasurement(
                    primaryValueMmOrDeg = rMm,
                    secondaryValueMm = rMm * 2.0,
                    center = c,
                    radiusDoc = rDoc
                )
            }
            MeasurementType.CIRCLE_3PT -> {
                val fit = if (pts.size >= 3) circleFromThreePoints(pts[0], pts[1], pts[2]) else null
                val rDoc = fit?.radius ?: item.circleRadiusDoc ?: 0.0
                val rMm = cal.docScalarToMm(rDoc)
                ComputedMeasurement(
                    primaryValueMmOrDeg = rMm,
                    secondaryValueMm = rMm * 2.0,
                    center = fit?.center ?: item.circleCenter,
                    radiusDoc = rDoc
                )
            }
            MeasurementType.AREA_POLYGON -> {
                val areaMm2 = cal.docAreaToMm2(polygonAreaDoc(pts))
                val perimMm = polygonPerimeterMm(pts, cal, closed = true)
                ComputedMeasurement(primaryValueMmOrDeg = areaMm2, secondaryValueMm = perimMm, isArea = true)
            }
            MeasurementType.AREA_RECTANGLE -> {
                if (pts.size >= 2) {
                    val wMm = abs(pts[1].x - pts[0].x) * cal.mmPerDocUnitX
                    val hMm = abs(pts[1].y - pts[0].y) * cal.effectiveMmPerDocUnitY
                    ComputedMeasurement(
                        primaryValueMmOrDeg = wMm * hMm,
                        secondaryValueMm = 2.0 * (wMm + hMm),
                        isArea = true
                    )
                } else {
                    ComputedMeasurement(0.0, 0.0, isArea = true)
                }
            }
            MeasurementType.AREA_CIRCLE -> {
                val rDoc = item.circleRadiusDoc ?: if (pts.size >= 2) pts[0].distanceTo(pts[1]) else 0.0
                val rMm = cal.docScalarToMm(rDoc)
                val areaMm2 = PI * rMm * rMm
                val circMm = 2.0 * PI * rMm
                ComputedMeasurement(
                    primaryValueMmOrDeg = areaMm2,
                    secondaryValueMm = circMm,
                    isArea = true,
                    center = item.circleCenter ?: pts.firstOrNull(),
                    radiusDoc = rDoc
                )
            }
        }
    }

    /**
     * Closest point on segment [a, b] to point [p].
     */
    fun closestPointOnSegment(p: Vec2, a: Vec2, b: Vec2): Vec2 {
        val ab = b - a
        val lenSq = ab.dot(ab)
        if (lenSq < 1e-12) return a
        val t = ((p - a).dot(ab) / lenSq).coerceIn(0.0, 1.0)
        return Vec2(a.x + t * ab.x, a.y + t * ab.y)
    }

    /**
     * Perpendicular foot from [from] onto segment [a, b], or null if projection falls outside segment.
     */
    fun perpendicularOnSegment(from: Vec2, a: Vec2, b: Vec2): Vec2? {
        val ab = b - a
        val lenSq = ab.dot(ab)
        if (lenSq < 1e-12) return null
        val t = (from - a).dot(ab) / lenSq
        if (t < 0.0 || t > 1.0) return null
        return Vec2(a.x + t * ab.x, a.y + t * ab.y)
    }

    /**
     * Segment-segment intersection, or null if parallel or non-overlapping.
     */
    fun segmentIntersection(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Vec2? {
        val r = a2 - a1
        val s = b2 - b1
        val denom = r.cross(s)
        if (abs(denom) < 1e-10) return null
        val qp = b1 - a1
        val t = qp.cross(s) / denom
        val u = qp.cross(r) / denom
        if (t in -1e-6..1.000001 && u in -1e-6..1.000001) {
            return Vec2(a1.x + t * r.x, a1.y + t * r.y)
        }
        return null
    }

    fun infiniteLineIntersection(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Vec2? {
        val r = a2 - a1
        val s = b2 - b1
        val denom = r.cross(s)
        if (abs(denom) < 1e-10) return null
        val t = (b1 - a1).cross(s) / denom
        return Vec2(a1.x + t * r.x, a1.y + t * r.y)
    }

    /**
     * Segment-circle intersection points (0, 1, or 2 points).
     */
    fun segmentCircleIntersections(a: Vec2, b: Vec2, center: Vec2, radius: Double): List<Vec2> {
        val d = b - a
        val f = a - center
        val qa = d.dot(d)
        if (qa < 1e-12) return emptyList()
        val qb = 2.0 * f.dot(d)
        val qc = f.dot(f) - radius * radius
        val disc = qb * qb - 4.0 * qa * qc
        if (disc < 0.0) return emptyList()
        val sqrtDisc = kotlin.math.sqrt(disc)
        val result = mutableListOf<Vec2>()
        val t1 = (-qb - sqrtDisc) / (2.0 * qa)
        val t2 = (-qb + sqrtDisc) / (2.0 * qa)
        if (t1 in 0.0..1.0) result.add(a + d * t1)
        if (t2 in 0.0..1.0 && abs(t2 - t1) > 1e-6) result.add(a + d * t2)
        return result
    }

    /**
     * Apply Ortho (0/90 deg) or Polar (45 deg) angular constraint from [anchor] to [target].
     */
    fun applyAngleConstraint(
        anchor: Vec2,
        target: Vec2,
        ortho: Boolean,
        polar: Boolean
    ): Vec2 {
        if (!ortho && !polar) return target
        val dx = target.x - anchor.x
        val dy = target.y - anchor.y
        val dist = hypot(dx, dy)
        if (dist < 1e-6) return target
        val stepDeg = if (ortho) 90.0 else 45.0
        val angleDeg = Math.toDegrees(atan2(dy, dx))
        val snappedDeg = round(angleDeg / stepDeg) * stepDeg
        val rad = Math.toRadians(snappedDeg)
        return Vec2(anchor.x + cos(rad) * dist, anchor.y + sin(rad) * dist)
    }

    /**
     * Distance from point [p] to a MeasurementItem for tap-selection hit-testing.
     */
    fun distanceToMeasurement(p: Vec2, item: MeasurementItem): Double {
        val pts = item.points
        if (pts.isEmpty()) return Double.POSITIVE_INFINITY
        var best = Double.POSITIVE_INFINITY

        for (pt in pts) {
            best = minOf(best, p.distanceTo(pt))
        }

        when (item.type) {
            MeasurementType.LINEAR_ALIGNED,
            MeasurementType.LINEAR_HORIZONTAL,
            MeasurementType.LINEAR_VERTICAL -> {
                if (pts.size >= 2) {
                    best = minOf(best, p.distanceTo(closestPointOnSegment(p, pts[0], pts[1])))
                }
            }
            MeasurementType.LINEAR_CHAIN,
            MeasurementType.ANGLE_3PT -> {
                for (i in 0 until pts.size - 1) {
                    best = minOf(best, p.distanceTo(closestPointOnSegment(p, pts[i], pts[i + 1])))
                }
            }
            MeasurementType.ANGLE_2LINE -> {
                if (pts.size >= 2) best = minOf(best, p.distanceTo(closestPointOnSegment(p, pts[0], pts[1])))
                if (pts.size >= 4) best = minOf(best, p.distanceTo(closestPointOnSegment(p, pts[2], pts[3])))
            }
            MeasurementType.AREA_POLYGON -> {
                for (i in pts.indices) {
                    val next = pts[(i + 1) % pts.size]
                    best = minOf(best, p.distanceTo(closestPointOnSegment(p, pts[i], next)))
                }
            }
            MeasurementType.AREA_RECTANGLE -> {
                if (pts.size >= 2) {
                    val p0 = pts[0]
                    val p2 = pts[1]
                    val p1 = Vec2(p2.x, p0.y)
                    val p3 = Vec2(p0.x, p2.y)
                    best = minOf(
                        best,
                        p.distanceTo(closestPointOnSegment(p, p0, p1)),
                        p.distanceTo(closestPointOnSegment(p, p1, p2)),
                        p.distanceTo(closestPointOnSegment(p, p2, p3)),
                        p.distanceTo(closestPointOnSegment(p, p3, p0))
                    )
                }
            }
            MeasurementType.CIRCLE_VECTOR,
            MeasurementType.CIRCLE_3PT,
            MeasurementType.AREA_CIRCLE -> {
                val eval = evaluate(item, CalibrationProfile())
                val center = eval.center
                val radius = eval.radiusDoc
                if (center != null && radius != null && radius > 0) {
                    best = minOf(best, abs(p.distanceTo(center) - radius), p.distanceTo(center))
                }
            }
        }
        return best
    }
}
