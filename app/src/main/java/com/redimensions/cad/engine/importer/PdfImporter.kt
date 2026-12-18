package com.redimensions.cad.engine.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PointF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.CadLayer
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.Vec2
import com.redimensions.cad.model.VectorEntity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import java.io.File
import kotlin.math.max

/**
 * Multi-page PDF Importer:
 * 1) Renders page at high DPI using native Android PdfRenderer for crisp display & scanned PDF fallback.
 * 2) Extracts true vector paths (lines, rectangles, curves) using PDFBox-Android PDFGraphicsStreamEngine
 *    mapped into the exact same pixel coordinate system so Vector OSNAP aligns 1:1 with the rendered page.
 */
class PdfImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.PDF)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        PDFBoxResourceLoader.init(context.applicationContext)

        var pageCount = 1
        var renderWidth = 1000
        var renderHeight = 1000
        var safePageIndex = 0
        var bitmap: Bitmap? = null

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                pageCount = renderer.pageCount.coerceAtLeast(1)
                safePageIndex = pageIndex.coerceIn(0, pageCount - 1)
                renderer.openPage(safePageIndex).use { page ->
                    val ptW = page.width.coerceAtLeast(1)
                    val ptH = page.height.coerceAtLeast(1)
                    // Render at high DPI (~3x or capped to 3200px max edge)
                    val maxEdge = 3200.0
                    val scale = (maxEdge / max(ptW, ptH)).coerceIn(1.5, 4.0)
                    renderWidth = (ptW * scale).toInt().coerceAtLeast(1)
                    renderHeight = (ptH * scale).toInt().coerceAtLeast(1)

                    val bmp = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap = bmp
                }
            }
        }

        // Extract vector paths via PDFBox-Android aligned to [0..renderWidth] x [0..renderHeight]
        val vectors = try {
            extractPdfVectors(file, safePageIndex, renderWidth.toDouble(), renderHeight.toDouble())
        } catch (_: Exception) {
            emptyList()
        }

        val layers = if (vectors.isNotEmpty()) {
            listOf(CadLayer("PDF Vectors", 0xFF38BDF8, visible = true))
        } else {
            emptyList()
        }

        return LoadedDocument(
            type = DocumentType.PDF,
            width = renderWidth.toDouble(),
            height = renderHeight.toDouble(),
            pageCount = pageCount,
            currentPage = safePageIndex,
            rasterBitmap = bitmap,
            vectorEntities = vectors,
            layers = layers,
            hasVectorGeometry = vectors.isNotEmpty(),
            worldBounds = BoundingBox(0.0, 0.0, renderWidth.toDouble(), renderHeight.toDouble())
        )
    }

    private fun extractPdfVectors(
        file: File,
        pageIndex: Int,
        targetW: Double,
        targetH: Double
    ): List<VectorEntity> {
        PDDocument.load(file).use { doc ->
            if (pageIndex !in 0 until doc.numberOfPages) return emptyList()
            val page = doc.getPage(pageIndex)
            val cropBox = page.cropBox ?: page.mediaBox
            val scaleX = targetW / cropBox.width.toDouble().coerceAtLeast(1.0)
            val scaleY = targetH / cropBox.height.toDouble().coerceAtLeast(1.0)

            val extractor = VectorPathExtractor(
                page = page,
                offsetX = cropBox.lowerLeftX.toDouble(),
                offsetY = cropBox.lowerLeftY.toDouble(),
                pageHeightPt = cropBox.height.toDouble(),
                scaleX = scaleX,
                scaleY = scaleY
            )
            extractor.processPage(page)
            return extractor.entities
        }
    }

    private class VectorPathExtractor(
        page: PDPage,
        private val offsetX: Double,
        private val offsetY: Double,
        private val pageHeightPt: Double,
        private val scaleX: Double,
        private val scaleY: Double
    ) : PDFGraphicsStreamEngine(page) {

        val entities = mutableListOf<VectorEntity>()
        private var currentSubpath = mutableListOf<Vec2>()
        private var currentPt = Vec2.ZERO
        private val maxEntities = 60_000

        private fun toRenderCoords(x: Float, y: Float): Vec2 {
            val rx = (x.toDouble() - offsetX) * scaleX
            val ry = (pageHeightPt - (y.toDouble() - offsetY)) * scaleY
            return Vec2(rx, ry)
        }

        private fun flushSubpath(closed: Boolean) {
            if (entities.size >= maxEntities) {
                currentSubpath.clear()
                return
            }
            if (currentSubpath.size == 2 && !closed) {
                entities.add(
                    VectorEntity.Line(currentSubpath[0], currentSubpath[1], "PDF Vectors", 0xFF38BDF8)
                )
            } else if (currentSubpath.size >= 2) {
                entities.add(
                    VectorEntity.Polyline(currentSubpath.toList(), closed = closed, "PDF Vectors", 0xFF38BDF8)
                )
            }
            currentSubpath = mutableListOf()
        }

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            if (entities.size >= maxEntities) return
            val pts = listOf(
                toRenderCoords(p0.x, p0.y),
                toRenderCoords(p1.x, p1.y),
                toRenderCoords(p2.x, p2.y),
                toRenderCoords(p3.x, p3.y)
            )
            entities.add(VectorEntity.Polyline(pts, closed = true, "PDF Vectors", 0xFF38BDF8))
        }

        override fun moveTo(x: Float, y: Float) {
            flushSubpath(false)
            currentPt = toRenderCoords(x, y)
            currentSubpath.add(currentPt)
        }

        override fun lineTo(x: Float, y: Float) {
            currentPt = toRenderCoords(x, y)
            currentSubpath.add(currentPt)
        }

        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val p0 = currentPt
            val p1 = toRenderCoords(x1, y1)
            val p2 = toRenderCoords(x2, y2)
            val p3 = toRenderCoords(x3, y3)
            for (step in 1..8) {
                val t = step / 8.0
                val u = 1.0 - t
                val bx = u*u*u*p0.x + 3*u*u*t*p1.x + 3*u*t*t*p2.x + t*t*t*p3.x
                val by = u*u*u*p0.y + 3*u*u*t*p1.y + 3*u*t*t*p2.y + t*t*t*p3.y
                currentSubpath.add(Vec2(bx, by))
            }
            currentPt = p3
        }

        override fun getCurrentPoint(): PointF = PointF(currentPt.x.toFloat(), currentPt.y.toFloat())

        override fun closePath() {
            flushSubpath(true)
        }

        override fun endPath() {
            currentSubpath.clear()
        }

        override fun strokePath() {
            flushSubpath(false)
        }

        override fun fillPath(windingRule: Path.FillType?) {
            flushSubpath(true)
        }

        override fun fillAndStrokePath(windingRule: Path.FillType?) {
            flushSubpath(true)
        }

        override fun clip(windingRule: Path.FillType?) {
            // Do not include clipping rectangles as snap geometry
            currentSubpath.clear()
        }

        override fun drawImage(pdImage: PDImage?) {}
        override fun shadingFill(shadingName: COSName?) {}
    }
}
