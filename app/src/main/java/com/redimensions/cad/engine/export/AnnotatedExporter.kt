package com.redimensions.cad.engine.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import com.redimensions.cad.model.AppSettings
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.LoadedDocument
import com.redimensions.cad.model.ProjectData
import com.redimensions.cad.ui.canvas.CadRenderer
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object AnnotatedExporter {

    fun exportPng(
        context: Context,
        project: ProjectData,
        doc: LoadedDocument,
        settings: AppSettings,
        pageIndex: Int
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val outFile = File(exportDir, "${safeName}_annotated.png")

        val bitmap = renderAnnotatedBitmap(project, doc, settings, pageIndex, maxEdge = 3200)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
        return outFile
    }

    fun exportPdf(
        context: Context,
        project: ProjectData,
        doc: LoadedDocument,
        settings: AppSettings,
        pageIndex: Int
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val outFile = File(exportDir, "${safeName}_annotated.pdf")

        val bitmap = renderAnnotatedBitmap(project, doc, settings, pageIndex, maxEdge = 2800)
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create()
        val page = pdf.startPage(pageInfo)
        page.canvas.drawBitmap(bitmap, 0f, 0f, null)
        pdf.finishPage(page)

        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
        bitmap.recycle()
        return outFile
    }

    private fun renderAnnotatedBitmap(
        project: ProjectData,
        doc: LoadedDocument,
        settings: AppSettings,
        pageIndex: Int,
        maxEdge: Int
    ): Bitmap {
        val bounds = doc.worldBounds
        val w = bounds.width.coerceAtLeast(100.0)
        val h = bounds.height.coerceAtLeast(100.0)
        val scale = (maxEdge.toDouble() / max(w, h)).coerceIn(0.2, 4.0)
        val outW = (w * scale).toInt().coerceAtLeast(100)
        val outH = (h * scale).toInt().coerceAtLeast(100)

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (doc.rasterBitmap != null) Color.WHITE else if (settings.darkTheme) 0xFF0B1120.toInt() else Color.WHITE)

        canvas.save()
        canvas.scale(scale.toFloat(), scale.toFloat())
        canvas.translate(-bounds.minX.toFloat(), -bounds.minY.toFloat())

        val renderer = CadRenderer()
        // Scale annotation density proportionally to output image size (~2.4 at 2400px)
        val exportDensity = (max(outW, outH).toFloat() / 950f).coerceIn(1.5f, 3.5f)
        renderer.drawDocument(
            canvas = canvas,
            doc = doc,
            hiddenLayers = project.hiddenLayers,
            zoomScale = scale.toFloat(),
            darkTheme = settings.darkTheme,
            density = exportDensity
        )

        val calById = project.calibrations.associateBy { it.id }
        val activeCal = calById[project.activeCalibrationId]
            ?: project.calibrations.firstOrNull()
            ?: CalibrationProfile()
        val pageMeasurements = project.measurements.filter { it.pageIndex == pageIndex }

        renderer.drawMeasurements(
            canvas = canvas,
            measurements = pageMeasurements,
            calibrations = calById,
            activeCalibration = activeCal,
            settings = settings,
            zoomScale = scale.toFloat(),
            selectedId = null,
            density = exportDensity
        )
        canvas.restore()
        return bitmap
    }
}
