package com.redimensions.cad.model

import kotlinx.serialization.Serializable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@Serializable
data class Vec2(
    val x: Double,
    val y: Double
) {
    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Double) = Vec2(x * scalar, y * scalar)
    operator fun div(scalar: Double) = Vec2(x / scalar, y / scalar)

    fun length(): Double = hypot(x, y)
    fun distanceTo(other: Vec2): Double = hypot(x - other.x, y - other.y)
    fun dot(other: Vec2): Double = x * other.x + y * other.y
    fun cross(other: Vec2): Double = x * other.y - y * other.x

    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-12) Vec2(x / len, y / len) else ZERO
    }

    companion object {
        val ZERO = Vec2(0.0, 0.0)
    }
}

@Serializable
data class BoundingBox(
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double
) {
    val width: Double get() = max(0.0, maxX - minX)
    val height: Double get() = max(0.0, maxY - minY)
    val center: Vec2 get() = Vec2((minX + maxX) * 0.5, (minY + maxY) * 0.5)

    fun expand(padding: Double) = BoundingBox(
        minX - padding, minY - padding, maxX + padding, maxY + padding
    )

    fun intersects(other: BoundingBox): Boolean {
        return maxX >= other.minX && minX <= other.maxX &&
            maxY >= other.minY && minY <= other.maxY
    }

    fun contains(p: Vec2): Boolean {
        return p.x in minX..maxX && p.y in minY..maxY
    }

    companion object {
        fun fromPoints(points: List<Vec2>): BoundingBox {
            if (points.isEmpty()) return BoundingBox(0.0, 0.0, 1000.0, 1000.0)
            var minX = Double.POSITIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            for (p in points) {
                minX = min(minX, p.x)
                minY = min(minY, p.y)
                maxX = max(maxX, p.x)
                maxY = max(maxY, p.y)
            }
            return BoundingBox(minX, minY, maxX, maxY)
        }
    }
}

@Serializable
data class CadLayer(
    val name: String,
    val colorArgb: Long = 0xFFCBD5E1,
    val visible: Boolean = true
)

sealed interface VectorEntity {
    val layer: String
    val colorArgb: Long
    val bounds: BoundingBox

    data class Line(
        val start: Vec2,
        val end: Vec2,
        override val layer: String = "0",
        override val colorArgb: Long = 0xFFE2E8F0
    ) : VectorEntity {
        override val bounds: BoundingBox = BoundingBox(
            min(start.x, end.x), min(start.y, end.y),
            max(start.x, end.x), max(start.y, end.y)
        )
    }

    data class Polyline(
        val points: List<Vec2>,
        val closed: Boolean = false,
        override val layer: String = "0",
        override val colorArgb: Long = 0xFFE2E8F0
    ) : VectorEntity {
        override val bounds: BoundingBox = BoundingBox.fromPoints(points)
    }

    data class Circle(
        val center: Vec2,
        val radius: Double,
        override val layer: String = "0",
        override val colorArgb: Long = 0xFFE2E8F0
    ) : VectorEntity {
        override val bounds: BoundingBox = BoundingBox(
            center.x - radius, center.y - radius,
            center.x + radius, center.y + radius
        )
    }

    data class Arc(
        val center: Vec2,
        val radius: Double,
        val startAngleDeg: Double,
        val sweepAngleDeg: Double,
        override val layer: String = "0",
        override val colorArgb: Long = 0xFFE2E8F0
    ) : VectorEntity {
        override val bounds: BoundingBox = BoundingBox(
            center.x - radius, center.y - radius,
            center.x + radius, center.y + radius
        )
    }

    data class Point(
        val position: Vec2,
        override val layer: String = "0",
        override val colorArgb: Long = 0xFFE2E8F0
    ) : VectorEntity {
        override val bounds: BoundingBox = BoundingBox(
            position.x, position.y, position.x, position.y
        )
    }
}

@Serializable
enum class DocumentType {
    IMAGE,
    PDF,
    SVG,
    DXF,
    DWG,
    SKP
}

data class DocumentWarning(
    val titleAr: String,
    val titleEn: String,
    val messageAr: String,
    val messageEn: String
)

data class LoadedDocument(
    val type: DocumentType,
    val width: Double,
    val height: Double,
    val pageCount: Int = 1,
    val currentPage: Int = 0,
    val rasterBitmap: android.graphics.Bitmap? = null,
    val vectorEntities: List<VectorEntity> = emptyList(),
    val layers: List<CadLayer> = emptyList(),
    val hasVectorGeometry: Boolean = vectorEntities.isNotEmpty(),
    val worldBounds: BoundingBox = BoundingBox(0.0, 0.0, width.coerceAtLeast(1.0), height.coerceAtLeast(1.0)),
    val warning: DocumentWarning? = null
)
