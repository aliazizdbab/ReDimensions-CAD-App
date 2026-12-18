package com.redimensions.cad.engine.importer

import android.content.Context
import android.graphics.Color
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.CadLayer
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class SvgImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.SVG)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        val entities = mutableListOf<VectorEntity>()
        val layerSet = linkedMapOf<String, Long>()
        var vbWidth = 1000.0
        var vbHeight = 1000.0
        var vbMinX = 0.0
        var vbMinY = 0.0
        var hasViewBox = false

        val matrixStack = ArrayDeque<Affine2D>()
        matrixStack.addLast(Affine2D.IDENTITY)
        val layerStack = ArrayDeque<String>()
        layerStack.addLast("SVG")

        FileInputStream(file).use { input ->
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(input, null)

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase()
                        val transformAttr = parser.getAttributeValue(null, "transform")
                        val localM = if (transformAttr != null) parseTransform(transformAttr) else Affine2D.IDENTITY
                        val combinedM = matrixStack.last().multiply(localM)
                        matrixStack.addLast(combinedM)

                        val groupId = if (tag == "g") {
                            parser.getAttributeValue(null, "inkscape:label")
                                ?: parser.getAttributeValue(null, "id")
                                ?: layerStack.last()
                        } else {
                            layerStack.last()
                        }
                        layerStack.addLast(groupId)

                        val color = parseSvgColor(
                            parser.getAttributeValue(null, "stroke")
                                ?: extractStyleProp(parser.getAttributeValue(null, "style"), "stroke")
                        )
                        val layer = layerStack.last()

                        when (tag) {
                            "svg" -> {
                                val vb = parser.getAttributeValue(null, "viewBox")
                                if (vb != null) {
                                    val nums = extractNumbers(vb)
                                    if (nums.size >= 4) {
                                        vbMinX = nums[0]; vbMinY = nums[1]
                                        vbWidth = nums[2].coerceAtLeast(1.0)
                                        vbHeight = nums[3].coerceAtLeast(1.0)
                                        hasViewBox = true
                                    }
                                } else {
                                    val wAttr = parseLengthAttr(parser.getAttributeValue(null, "width"))
                                    val hAttr = parseLengthAttr(parser.getAttributeValue(null, "height"))
                                    if (wAttr != null && hAttr != null) {
                                        vbWidth = wAttr; vbHeight = hAttr
                                    }
                                }
                            }
                            "line" -> {
                                val x1 = parseLengthAttr(parser.getAttributeValue(null, "x1")) ?: 0.0
                                val y1 = parseLengthAttr(parser.getAttributeValue(null, "y1")) ?: 0.0
                                val x2 = parseLengthAttr(parser.getAttributeValue(null, "x2")) ?: 0.0
                                val y2 = parseLengthAttr(parser.getAttributeValue(null, "y2")) ?: 0.0
                                entities.add(
                                    VectorEntity.Line(
                                        combinedM.apply(Vec2(x1, y1)),
                                        combinedM.apply(Vec2(x2, y2)),
                                        layer, color
                                    )
                                )
                                layerSet.putIfAbsent(layer, color)
                            }
                            "rect" -> {
                                val x = parseLengthAttr(parser.getAttributeValue(null, "x")) ?: 0.0
                                val y = parseLengthAttr(parser.getAttributeValue(null, "y")) ?: 0.0
                                val w = parseLengthAttr(parser.getAttributeValue(null, "width")) ?: 0.0
                                val h = parseLengthAttr(parser.getAttributeValue(null, "height")) ?: 0.0
                                if (w > 0 && h > 0) {
                                    val pts = listOf(
                                        combinedM.apply(Vec2(x, y)),
                                        combinedM.apply(Vec2(x + w, y)),
                                        combinedM.apply(Vec2(x + w, y + h)),
                                        combinedM.apply(Vec2(x, y + h))
                                    )
                                    entities.add(VectorEntity.Polyline(pts, closed = true, layer, color))
                                    layerSet.putIfAbsent(layer, color)
                                }
                            }
                            "circle" -> {
                                val cx = parseLengthAttr(parser.getAttributeValue(null, "cx")) ?: 0.0
                                val cy = parseLengthAttr(parser.getAttributeValue(null, "cy")) ?: 0.0
                                val r = parseLengthAttr(parser.getAttributeValue(null, "r")) ?: 0.0
                                if (r > 0) {
                                    val c = combinedM.apply(Vec2(cx, cy))
                                    val rScaled = r * combinedM.avgScale()
                                    entities.add(VectorEntity.Circle(c, rScaled, layer, color))
                                    layerSet.putIfAbsent(layer, color)
                                }
                            }
                            "ellipse" -> {
                                val cx = parseLengthAttr(parser.getAttributeValue(null, "cx")) ?: 0.0
                                val cy = parseLengthAttr(parser.getAttributeValue(null, "cy")) ?: 0.0
                                val rx = parseLengthAttr(parser.getAttributeValue(null, "rx")) ?: 0.0
                                val ry = parseLengthAttr(parser.getAttributeValue(null, "ry")) ?: 0.0
                                if (rx > 0 && ry > 0) {
                                    val pts = (0 until 48).map { i ->
                                        val a = 2.0 * PI * i / 48.0
                                        combinedM.apply(Vec2(cx + rx * cos(a), cy + ry * sin(a)))
                                    }
                                    entities.add(VectorEntity.Polyline(pts, closed = true, layer, color))
                                    layerSet.putIfAbsent(layer, color)
                                }
                            }
                            "polyline", "polygon" -> {
                                val ptsAttr = parser.getAttributeValue(null, "points") ?: ""
                                val nums = extractNumbers(ptsAttr)
                                val pts = mutableListOf<Vec2>()
                                var i = 0
                                while (i + 1 < nums.size) {
                                    pts.add(combinedM.apply(Vec2(nums[i], nums[i + 1])))
                                    i += 2
                                }
                                if (pts.size >= 2) {
                                    entities.add(
                                        VectorEntity.Polyline(pts, closed = (tag == "polygon"), layer, color)
                                    )
                                    layerSet.putIfAbsent(layer, color)
                                }
                            }
                            "path" -> {
                                val d = parser.getAttributeValue(null, "d")
                                if (!d.isNullOrBlank()) {
                                    val parsed = parseSvgPathData(d, combinedM, layer, color)
                                    entities.addAll(parsed)
                                    if (parsed.isNotEmpty()) layerSet.putIfAbsent(layer, color)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (matrixStack.size > 1) matrixStack.removeLast()
                        if (layerStack.size > 1) layerStack.removeLast()
                    }
                }
                eventType = parser.next()
            }
        }

        val bounds = if (hasViewBox) {
            BoundingBox(vbMinX, vbMinY, vbMinX + vbWidth, vbMinY + vbHeight)
        } else if (entities.isNotEmpty()) {
            computeBounds(entities)
        } else {
            BoundingBox(0.0, 0.0, vbWidth, vbHeight)
        }

        val layers = layerSet.map { (name, col) -> CadLayer(name = name, colorArgb = col, visible = true) }

        return LoadedDocument(
            type = DocumentType.SVG,
            width = bounds.width.coerceAtLeast(1.0),
            height = bounds.height.coerceAtLeast(1.0),
            pageCount = 1,
            currentPage = 0,
            rasterBitmap = null,
            vectorEntities = entities,
            layers = layers,
            hasVectorGeometry = entities.isNotEmpty(),
            worldBounds = bounds
        )
    }

    private fun parseSvgPathData(
        d: String,
        m: Affine2D,
        layer: String,
        color: Long
    ): List<VectorEntity> {
        val result = mutableListOf<VectorEntity>()
        val tokenRegex = Regex("""[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
        val tokens = tokenRegex.findAll(d).map { it.value }.toList()
        var idx = 0
        var cmd = 'M'
        var cur = Vec2.ZERO
        var startPt = Vec2.ZERO
        var currentPoly = mutableListOf<Vec2>()

        fun flushPoly(closed: Boolean) {
            if (currentPoly.size >= 2) {
                result.add(VectorEntity.Polyline(currentPoly.toList(), closed = closed, layer = layer, colorArgb = color))
            }
            currentPoly = mutableListOf()
        }

        fun nextNum(): Double? {
            if (idx >= tokens.size) return null
            val v = tokens[idx].toDoubleOrNull() ?: return null
            idx++
            return v
        }

        while (idx < tokens.size) {
            val tok = tokens[idx]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                idx++
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    flushPoly(false)
                    cur = if (cmd == 'm') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    startPt = cur
                    currentPoly.add(m.apply(cur))
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextNum() ?: break
                    val y = nextNum() ?: break
                    cur = if (cmd == 'l') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    currentPoly.add(m.apply(cur))
                }
                'H', 'h' -> {
                    val x = nextNum() ?: break
                    cur = if (cmd == 'h') Vec2(cur.x + x, cur.y) else Vec2(x, cur.y)
                    currentPoly.add(m.apply(cur))
                }
                'V', 'v' -> {
                    val y = nextNum() ?: break
                    cur = if (cmd == 'v') Vec2(cur.x, cur.y + y) else Vec2(cur.x, y)
                    currentPoly.add(m.apply(cur))
                }
                'C', 'c' -> {
                    val x1 = nextNum() ?: break; val y1 = nextNum() ?: break
                    val x2 = nextNum() ?: break; val y2 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val p0 = cur
                    val p1 = if (cmd == 'c') Vec2(cur.x + x1, cur.y + y1) else Vec2(x1, y1)
                    val p2 = if (cmd == 'c') Vec2(cur.x + x2, cur.y + y2) else Vec2(x2, y2)
                    val p3 = if (cmd == 'c') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    for (step in 1..12) {
                        val t = step / 12.0
                        val u = 1.0 - t
                        val bx = u*u*u*p0.x + 3*u*u*t*p1.x + 3*u*t*t*p2.x + t*t*t*p3.x
                        val by = u*u*u*p0.y + 3*u*u*t*p1.y + 3*u*t*t*p2.y + t*t*t*p3.y
                        currentPoly.add(m.apply(Vec2(bx, by)))
                    }
                    cur = p3
                }
                'Q', 'q' -> {
                    val x1 = nextNum() ?: break; val y1 = nextNum() ?: break
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    val p0 = cur
                    val p1 = if (cmd == 'q') Vec2(cur.x + x1, cur.y + y1) else Vec2(x1, y1)
                    val p2 = if (cmd == 'q') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    for (step in 1..10) {
                        val t = step / 10.0
                        val u = 1.0 - t
                        val bx = u*u*p0.x + 2*u*t*p1.x + t*t*p2.x
                        val by = u*u*p0.y + 2*u*t*p1.y + t*t*p2.y
                        currentPoly.add(m.apply(Vec2(bx, by)))
                    }
                    cur = p2
                }
                'S', 's', 'T', 't' -> {
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    if (cmd == 'S' || cmd == 's') {
                        val x2 = nextNum() ?: break; val y2 = nextNum() ?: break
                        cur = if (cmd == 's') Vec2(cur.x + x2, cur.y + y2) else Vec2(x2, y2)
                    } else {
                        cur = if (cmd == 't') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    }
                    currentPoly.add(m.apply(cur))
                }
                'A', 'a' -> {
                    nextNum() ?: break; nextNum() ?: break // rx, ry
                    nextNum() ?: break; nextNum() ?: break; nextNum() ?: break // rot, largeArc, sweep
                    val x = nextNum() ?: break; val y = nextNum() ?: break
                    cur = if (cmd == 'a') Vec2(cur.x + x, cur.y + y) else Vec2(x, y)
                    currentPoly.add(m.apply(cur))
                }
                'Z', 'z' -> {
                    flushPoly(true)
                    cur = startPt
                }
                else -> idx++
            }
        }
        flushPoly(false)
        return result
    }

    private fun parseLengthAttr(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(Regex("[a-zA-Z%]+$"), "")
        return cleaned.toDoubleOrNull()
    }

    private fun extractNumbers(raw: String): List<Double> {
        val regex = Regex("""[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
        return regex.findAll(raw).mapNotNull { it.value.toDoubleOrNull() }.toList()
    }

    private fun extractStyleProp(style: String?, prop: String): String? {
        if (style.isNullOrBlank()) return null
        return style.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$prop:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
    }

    private fun parseSvgColor(raw: String?): Long {
        if (raw.isNullOrBlank() || raw.equals("none", true)) return 0xFFE2E8F0
        return try {
            Color.parseColor(raw.trim()).toLong() and 0xFFFFFFFFL
        } catch (_: Exception) {
            0xFFE2E8F0
        }
    }

    private fun computeBounds(entities: List<VectorEntity>): BoundingBox {
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (e in entities) {
            val b = e.bounds
            minX = min(minX, b.minX); minY = min(minY, b.minY)
            maxX = max(maxX, b.maxX); maxY = max(maxY, b.maxY)
        }
        if (!minX.isFinite()) return BoundingBox(0.0, 0.0, 1000.0, 1000.0)
        return BoundingBox(minX, minY, maxX, maxY)
    }

    private data class Affine2D(
        val a: Double, val b: Double,
        val c: Double, val d: Double,
        val e: Double, val f: Double
    ) {
        fun apply(p: Vec2): Vec2 = Vec2(a * p.x + c * p.y + e, b * p.x + d * p.y + f)

        fun multiply(o: Affine2D): Affine2D = Affine2D(
            a = a * o.a + c * o.b,
            b = b * o.a + d * o.b,
            c = a * o.c + c * o.d,
            d = b * o.c + d * o.d,
            e = a * o.e + c * o.f + e,
            f = b * o.e + d * o.f + f
        )

        fun avgScale(): Double {
            val sx = kotlin.math.hypot(a, b)
            val sy = kotlin.math.hypot(c, d)
            return ((sx + sy) * 0.5).coerceAtLeast(1e-6)
        }

        companion object {
            val IDENTITY = Affine2D(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        }
    }

    private fun parseTransform(attr: String): Affine2D {
        var result = Affine2D.IDENTITY
        val regex = Regex("""(\w+)\s*\(([^)]*)\)""")
        for (match in regex.findAll(attr)) {
            val fn = match.groupValues[1].lowercase()
            val nums = extractNumbers(match.groupValues[2])
            val m = when (fn) {
                "translate" -> Affine2D(1.0, 0.0, 0.0, 1.0, nums.getOrElse(0) { 0.0 }, nums.getOrElse(1) { 0.0 })
                "scale" -> {
                    val sx = nums.getOrElse(0) { 1.0 }
                    val sy = nums.getOrElse(1) { sx }
                    Affine2D(sx, 0.0, 0.0, sy, 0.0, 0.0)
                }
                "rotate" -> {
                    val deg = nums.getOrElse(0) { 0.0 }
                    val rad = Math.toRadians(deg)
                    val cosA = cos(rad); val sinA = sin(rad)
                    if (nums.size >= 3) {
                        val cx = nums[1]; val cy = nums[2]
                        Affine2D(1.0, 0.0, 0.0, 1.0, cx, cy)
                            .multiply(Affine2D(cosA, sinA, -sinA, cosA, 0.0, 0.0))
                            .multiply(Affine2D(1.0, 0.0, 0.0, 1.0, -cx, -cy))
                    } else {
                        Affine2D(cosA, sinA, -sinA, cosA, 0.0, 0.0)
                    }
                }
                "matrix" -> if (nums.size >= 6) {
                    Affine2D(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5])
                } else Affine2D.IDENTITY
                else -> Affine2D.IDENTITY
            }
            result = result.multiply(m)
        }
        return result
    }
}
