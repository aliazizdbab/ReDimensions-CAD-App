package com.redimensions.cad.engine.importer

import android.content.Context
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.CadLayer
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Native Kotlin ASCII + Binary DXF parser supporting:
 * LINE, LWPOLYLINE (with bulge & closed flag), POLYLINE/VERTEX, CIRCLE, ARC, ELLIPSE, SPLINE, POINT,
 * and LAYER tables with ACI color mapping.
 */
class DxfImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.DXF)

    private data class GroupPair(val code: Int, val value: String)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        val pairs = if (isBinaryDxf(file)) readBinaryPairs(file) else readAsciiPairs(file)
        return parsePairs(pairs)
    }

    private fun isBinaryDxf(file: File): Boolean {
        val header = ByteArray(22)
        FileInputStream(file).use { input ->
            if (input.read(header) < 22) return false
        }
        val sig = String(header, Charsets.US_ASCII)
        return sig.startsWith("AutoCAD Binary DXF")
    }

    private fun readAsciiPairs(file: File): List<GroupPair> {
        val pairs = ArrayList<GroupPair>(4096)
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8)).use { br ->
            while (true) {
                val codeLine = br.readLine() ?: break
                val valLine = br.readLine() ?: break
                val code = codeLine.trim().toIntOrNull() ?: continue
                pairs.add(GroupPair(code, valLine.trim()))
            }
        }
        return pairs
    }

    private fun readBinaryPairs(file: File): List<GroupPair> {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        // Skip 22-byte sentinel "AutoCAD Binary DXF\r\n\u001a\u0000"
        if (bytes.size < 22) return emptyList()
        buf.position(22)
        val pairs = ArrayList<GroupPair>(4096)
        while (buf.remaining() >= 2) {
            val code = buf.short.toInt()
            val valueStr = when {
                code in 0..9 || code == 100 || code == 102 || code == 105 ||
                    code in 300..369 || code in 390..399 || code in 410..419 ||
                    code in 430..439 || code in 470..479 || code == 999 || code in 1000..1009 -> {
                    readNullTerminatedString(buf)
                }
                code in 10..59 || code in 110..149 || code in 210..239 || code in 460..469 || code in 1010..1059 -> {
                    if (buf.remaining() < 8) break
                    buf.double.toString()
                }
                code in 60..79 || code in 170..179 || code in 270..289 || code in 370..389 ||
                    code in 400..409 || code in 1060..1070 -> {
                    if (buf.remaining() < 2) break
                    buf.short.toInt().toString()
                }
                code in 90..99 || code in 420..429 || code in 440..459 || code == 1071 -> {
                    if (buf.remaining() < 4) break
                    buf.int.toString()
                }
                code in 160..169 -> {
                    if (buf.remaining() < 8) break
                    buf.long.toString()
                }
                code in 290..299 -> {
                    if (buf.remaining() < 1) break
                    buf.get().toInt().toString()
                }
                else -> readNullTerminatedString(buf)
            }
            pairs.add(GroupPair(code, valueStr))
        }
        return pairs
    }

    private fun readNullTerminatedString(buf: ByteBuffer): String {
        val sb = StringBuilder()
        while (buf.hasRemaining()) {
            val b = buf.get()
            if (b == 0.toByte()) break
            sb.append(b.toInt().toChar())
        }
        return sb.toString().trim()
    }

    private fun parsePairs(pairs: List<GroupPair>): LoadedDocument {
        val layersMap = linkedMapOf<String, CadLayer>()
        layersMap["0"] = CadLayer("0", 0xFFE2E8F0, true)

        val rawEntities = mutableListOf<VectorEntity>()
        var section = ""
        var i = 0

        while (i < pairs.size) {
            val p = pairs[i]
            if (p.code == 0 && p.value == "SECTION") {
                if (i + 1 < pairs.size && pairs[i + 1].code == 2) {
                    section = pairs[i + 1].value.uppercase()
                    i += 2
                    continue
                }
            }
            if (p.code == 0 && p.value == "ENDSEC") {
                section = ""
                i++
                continue
            }

            if (section == "TABLES" && p.code == 0 && p.value == "LAYER") {
                i++
                var name = "0"
                var aciColor = 7
                var visible = true
                while (i < pairs.size && pairs[i].code != 0) {
                    when (pairs[i].code) {
                        2 -> name = pairs[i].value
                        62 -> {
                            val c = pairs[i].value.toIntOrNull() ?: 7
                            visible = c >= 0
                            aciColor = abs(c)
                        }
                    }
                    i++
                }
                layersMap[name] = CadLayer(name, aciToArgb(aciColor), visible)
                continue
            }

            if (section == "ENTITIES" && p.code == 0) {
                val entityType = p.value.uppercase()
                i++
                val fields = mutableListOf<GroupPair>()
                while (i < pairs.size && pairs[i].code != 0) {
                    fields.add(pairs[i])
                    i++
                }

                when (entityType) {
                    "LINE" -> parseLine(fields, layersMap)?.let(rawEntities::add)
                    "CIRCLE" -> parseCircle(fields, layersMap)?.let(rawEntities::add)
                    "ARC" -> parseArc(fields, layersMap)?.let(rawEntities::add)
                    "LWPOLYLINE" -> parseLwPolyline(fields, layersMap)?.let(rawEntities::add)
                    "ELLIPSE" -> parseEllipse(fields, layersMap)?.let(rawEntities::add)
                    "SPLINE" -> parseSpline(fields, layersMap)?.let(rawEntities::add)
                    "POINT" -> parsePoint(fields, layersMap)?.let(rawEntities::add)
                    "POLYLINE" -> {
                        val layer = fields.firstOrNull { it.code == 8 }?.value ?: "0"
                        val flags = fields.firstOrNull { it.code == 70 }?.value?.toIntOrNull() ?: 0
                        val closed = (flags and 1) != 0
                        val color = resolveColor(fields, layer, layersMap)
                        val pts = mutableListOf<Vec2>()
                        while (i < pairs.size) {
                            if (pairs[i].code == 0 && pairs[i].value.uppercase() == "VERTEX") {
                                i++
                                var vx = 0.0; var vy = 0.0
                                while (i < pairs.size && pairs[i].code != 0) {
                                    when (pairs[i].code) {
                                        10 -> vx = pairs[i].value.toDoubleOrNull() ?: vx
                                        20 -> vy = pairs[i].value.toDoubleOrNull() ?: vy
                                    }
                                    i++
                                }
                                pts.add(Vec2(vx, vy))
                            } else if (pairs[i].code == 0 && pairs[i].value.uppercase() == "SEQEND") {
                                i++
                                while (i < pairs.size && pairs[i].code != 0) i++
                                break
                            } else {
                                i++
                            }
                        }
                        if (pts.size >= 2) {
                            layersMap.putIfAbsent(layer, CadLayer(layer, color, true))
                            rawEntities.add(VectorEntity.Polyline(pts, closed, layer, color))
                        }
                    }
                }
                continue
            }
            i++
        }

        // Flip Y-axis from CAD Y-up to Android screen Y-down while preserving exact metric distances
        val flippedEntities = flipYEntities(rawEntities)
        val bounds = computeBounds(flippedEntities)

        return LoadedDocument(
            type = DocumentType.DXF,
            width = bounds.width.coerceAtLeast(1.0),
            height = bounds.height.coerceAtLeast(1.0),
            pageCount = 1,
            currentPage = 0,
            rasterBitmap = null,
            vectorEntities = flippedEntities,
            layers = layersMap.values.toList(),
            hasVectorGeometry = flippedEntities.isNotEmpty(),
            worldBounds = bounds
        )
    }

    private fun parseLine(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0
        var layer = "0"
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> x1 = f.value.toDoubleOrNull() ?: x1
                20 -> y1 = f.value.toDoubleOrNull() ?: y1
                11 -> x2 = f.value.toDoubleOrNull() ?: x2
                21 -> y2 = f.value.toDoubleOrNull() ?: y2
            }
        }
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Line(Vec2(x1, y1), Vec2(x2, y2), layer, color)
    }

    private fun parseCircle(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var cx = 0.0; var cy = 0.0; var r = 0.0; var layer = "0"
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> cx = f.value.toDoubleOrNull() ?: cx
                20 -> cy = f.value.toDoubleOrNull() ?: cy
                40 -> r = f.value.toDoubleOrNull() ?: r
            }
        }
        if (r <= 0.0) return null
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Circle(Vec2(cx, cy), r, layer, color)
    }

    private fun parseArc(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var cx = 0.0; var cy = 0.0; var r = 0.0
        var startDeg = 0.0; var endDeg = 0.0; var layer = "0"
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> cx = f.value.toDoubleOrNull() ?: cx
                20 -> cy = f.value.toDoubleOrNull() ?: cy
                40 -> r = f.value.toDoubleOrNull() ?: r
                50 -> startDeg = f.value.toDoubleOrNull() ?: startDeg
                51 -> endDeg = f.value.toDoubleOrNull() ?: endDeg
            }
        }
        if (r <= 0.0) return null
        var sweep = endDeg - startDeg
        if (sweep <= 0.0) sweep += 360.0
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Arc(Vec2(cx, cy), r, startDeg, sweep, layer, color)
    }

    private fun parseLwPolyline(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var layer = "0"
        var flags = 0
        val vertices = mutableListOf<Triple<Double, Double, Double>>() // x, y, bulge
        var curX: Double? = null
        var curY: Double? = null
        var curBulge = 0.0

        fun flushVertex() {
            if (curX != null && curY != null) {
                vertices.add(Triple(curX!!, curY!!, curBulge))
                curX = null; curY = null; curBulge = 0.0
            }
        }

        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                70 -> flags = f.value.toIntOrNull() ?: flags
                10 -> {
                    flushVertex()
                    curX = f.value.toDoubleOrNull()
                }
                20 -> curY = f.value.toDoubleOrNull()
                42 -> curBulge = f.value.toDoubleOrNull() ?: 0.0
            }
        }
        flushVertex()
        if (vertices.size < 2) return null

        val closed = (flags and 1) != 0
        val outPts = mutableListOf<Vec2>()
        val segCount = if (closed) vertices.size else vertices.size - 1
        for (idx in 0 until segCount) {
            val (x1, y1, bulge) = vertices[idx]
            val (x2, y2, _) = vertices[(idx + 1) % vertices.size]
            val p1 = Vec2(x1, y1)
            val p2 = Vec2(x2, y2)
            outPts.add(p1)
            if (abs(bulge) > 1e-4) {
                outPts.addAll(tessellateBulge(p1, p2, bulge))
            }
        }
        if (!closed) {
            val last = vertices.last()
            outPts.add(Vec2(last.first, last.second))
        }

        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Polyline(outPts, closed, layer, color)
    }

    private fun tessellateBulge(p1: Vec2, p2: Vec2, bulge: Double): List<Vec2> {
        val chord = p1.distanceTo(p2)
        if (chord < 1e-9) return emptyList()
        val theta = 4.0 * kotlin.math.atan(bulge)
        val radius = abs(chord / (2.0 * sin(theta / 2.0)))
        val mid = Vec2((p1.x + p2.x) * 0.5, (p1.y + p2.y) * 0.5)
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val perpLen = kotlin.math.hypot(dx, dy)
        val nx = -dy / perpLen
        val ny = dx / perpLen
        val sagittaOffset = (chord * 0.5) / tan(theta / 2.0)
        val center = Vec2(mid.x + nx * sagittaOffset, mid.y + ny * sagittaOffset)
        val a1 = atan2(p1.y - center.y, p1.x - center.x)
        val steps = 10
        return (1 until steps).map { s ->
            val a = a1 + theta * (s.toDouble() / steps)
            Vec2(center.x + radius * cos(a), center.y + radius * sin(a))
        }
    }

    private fun parseEllipse(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var cx = 0.0; var cy = 0.0; var mx = 1.0; var my = 0.0
        var ratio = 1.0; var startParam = 0.0; var endParam = 2.0 * PI; var layer = "0"
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> cx = f.value.toDoubleOrNull() ?: cx
                20 -> cy = f.value.toDoubleOrNull() ?: cy
                11 -> mx = f.value.toDoubleOrNull() ?: mx
                21 -> my = f.value.toDoubleOrNull() ?: my
                40 -> ratio = f.value.toDoubleOrNull() ?: ratio
                41 -> startParam = f.value.toDoubleOrNull() ?: startParam
                42 -> endParam = f.value.toDoubleOrNull() ?: endParam
            }
        }
        val a = kotlin.math.hypot(mx, my)
        if (a <= 1e-9) return null
        val b = a * ratio
        val rot = atan2(my, mx)
        val cosR = cos(rot); val sinR = sin(rot)
        val steps = 40
        val pts = (0..steps).map { s ->
            val t = startParam + (endParam - startParam) * (s.toDouble() / steps)
            val lx = a * cos(t)
            val ly = b * sin(t)
            Vec2(cx + lx * cosR - ly * sinR, cy + lx * sinR + ly * cosR)
        }
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Polyline(pts, closed = abs((endParam - startParam) - 2.0 * PI) < 1e-3, layer, color)
    }

    private fun parseSpline(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var layer = "0"
        val ctrlPts = mutableListOf<Vec2>()
        var curX: Double? = null
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> curX = f.value.toDoubleOrNull()
                20 -> {
                    val y = f.value.toDoubleOrNull()
                    if (curX != null && y != null) {
                        ctrlPts.add(Vec2(curX!!, y))
                        curX = null
                    }
                }
            }
        }
        if (ctrlPts.size < 2) return null
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Polyline(ctrlPts, closed = false, layer, color)
    }

    private fun parsePoint(fields: List<GroupPair>, layers: MutableMap<String, CadLayer>): VectorEntity? {
        var x = 0.0; var y = 0.0; var layer = "0"
        for (f in fields) {
            when (f.code) {
                8 -> layer = f.value
                10 -> x = f.value.toDoubleOrNull() ?: x
                20 -> y = f.value.toDoubleOrNull() ?: y
            }
        }
        val color = resolveColor(fields, layer, layers)
        layers.putIfAbsent(layer, CadLayer(layer, color, true))
        return VectorEntity.Point(Vec2(x, y), layer, color)
    }

    private fun resolveColor(
        fields: List<GroupPair>,
        layer: String,
        layers: Map<String, CadLayer>
    ): Long {
        val aci = fields.firstOrNull { it.code == 62 }?.value?.toIntOrNull()
        if (aci != null && aci > 0 && aci != 256) return aciToArgb(aci)
        return layers[layer]?.colorArgb ?: 0xFFE2E8F0
    }

    private fun flipYEntities(entities: List<VectorEntity>): List<VectorEntity> {
        if (entities.isEmpty()) return emptyList()
        var maxY = Double.NEGATIVE_INFINITY
        for (e in entities) maxY = max(maxY, e.bounds.maxY)
        if (!maxY.isFinite()) maxY = 0.0

        fun flip(p: Vec2) = Vec2(p.x, maxY - p.y)

        return entities.map { e ->
            when (e) {
                is VectorEntity.Line -> e.copy(start = flip(e.start), end = flip(e.end))
                is VectorEntity.Polyline -> e.copy(points = e.points.map(::flip))
                is VectorEntity.Circle -> e.copy(center = flip(e.center))
                is VectorEntity.Arc -> {
                    // Flipping Y mirrors angles: newStart = -start - sweep
                    val newStart = -(e.startAngleDeg + e.sweepAngleDeg)
                    e.copy(center = flip(e.center), startAngleDeg = newStart, sweepAngleDeg = e.sweepAngleDeg)
                }
                is VectorEntity.Point -> e.copy(position = flip(e.position))
            }
        }
    }

    private fun computeBounds(entities: List<VectorEntity>): BoundingBox {
        if (entities.isEmpty()) return BoundingBox(0.0, 0.0, 1000.0, 1000.0)
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (e in entities) {
            val b = e.bounds
            minX = min(minX, b.minX); minY = min(minY, b.minY)
            maxX = max(maxX, b.maxX); maxY = max(maxY, b.maxY)
        }
        return BoundingBox(minX, minY, maxX, maxY)
    }

    private fun aciToArgb(aci: Int): Long = when (aci) {
        1 -> 0xFFEF4444 // Red
        2 -> 0xFFFACC15 // Yellow
        3 -> 0xFF22C55E // Green
        4 -> 0xFF06B6D4 // Cyan
        5 -> 0xFF3B82F6 // Blue
        6 -> 0xFFD946EF // Magenta
        7 -> 0xFFE2E8F0 // White/Light
        8 -> 0xFF94A3B8 // Gray
        9 -> 0xFFCBD5E1 // Light Gray
        30 -> 0xFFF97316 // Orange
        else -> 0xFFCBD5E1
    }
}
