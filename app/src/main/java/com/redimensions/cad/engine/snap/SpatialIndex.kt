package com.redimensions.cad.engine.snap

import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import kotlin.math.floor
import kotlin.math.max

/**
 * Uniform grid spatial hash for O(1) amortized neighborhood queries on up to 100k vector entities.
 */
class SpatialIndex(
    entities: List<VectorEntity>,
    bounds: BoundingBox
) {
    private val cellSize: Double
    private val grid = HashMap<Long, MutableList<VectorEntity>>()
    private val largeEntities = mutableListOf<VectorEntity>()

    init {
        val span = max(bounds.width, bounds.height).coerceAtLeast(1.0)
        cellSize = (span / 64.0).coerceAtLeast(1e-3)

        for (e in entities) {
            val b = e.bounds
            val minCx = cellCoord(b.minX)
            val maxCx = cellCoord(b.maxX)
            val minCy = cellCoord(b.minY)
            val maxCy = cellCoord(b.maxY)
            val cellSpan = (maxCx - minCx + 1L) * (maxCy - minCy + 1L)
            if (cellSpan > 64L) {
                largeEntities.add(e)
            } else {
                for (cx in minCx..maxCx) {
                    for (cy in minCy..maxCy) {
                        val key = pack(cx, cy)
                        grid.getOrPut(key) { mutableListOf() }.add(e)
                    }
                }
            }
        }
    }

    fun query(center: Vec2, radius: Double): List<VectorEntity> {
        val box = BoundingBox(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
        val minCx = cellCoord(box.minX)
        val maxCx = cellCoord(box.maxX)
        val minCy = cellCoord(box.minY)
        val maxCy = cellCoord(box.maxY)

        val result = LinkedHashSet<VectorEntity>()
        for (e in largeEntities) {
            if (e.bounds.intersects(box)) result.add(e)
        }
        for (cx in minCx..maxCx) {
            for (cy in minCy..maxCy) {
                val list = grid[pack(cx, cy)] ?: continue
                for (e in list) {
                    if (e.bounds.intersects(box)) result.add(e)
                }
            }
        }
        return result.toList()
    }

    private fun cellCoord(v: Double): Int = floor(v / cellSize).toInt()

    private fun pack(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFFFFFFL)
}
