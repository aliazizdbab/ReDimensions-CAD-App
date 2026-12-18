package com.redimensions.cad.engine.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.DocumentWarning
import com.redimensions.cad.model.LoadedDocument
import java.io.File

/**
 * Modular DWG Importer:
 * Inspects AutoCAD DWG binary header version, extracts embedded preview image if present,
 * and presents a clean conversion guide to DXF/PDF when full binary DWG parsing isn't available.
 */
class DwgImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.DWG)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        val bytes = file.readBytes()
        val versionCode = if (bytes.size >= 6) {
            String(bytes, 0, 6, Charsets.US_ASCII)
        } else "UNKNOWN"

        val versionLabel = when (versionCode) {
            "AC1012" -> "AutoCAD R13"
            "AC1014" -> "AutoCAD R14"
            "AC1015" -> "AutoCAD 2000"
            "AC1018" -> "AutoCAD 2004"
            "AC1021" -> "AutoCAD 2007"
            "AC1024" -> "AutoCAD 2010"
            "AC1027" -> "AutoCAD 2013"
            "AC1032" -> "AutoCAD 2018+"
            else -> versionCode
        }

        val previewBitmap = extractEmbeddedPng(bytes)
        val w = previewBitmap?.width?.toDouble() ?: 1200.0
        val h = previewBitmap?.height?.toDouble() ?: 800.0

        return LoadedDocument(
            type = DocumentType.DWG,
            width = w,
            height = h,
            rasterBitmap = previewBitmap,
            hasVectorGeometry = false,
            worldBounds = BoundingBox(0.0, 0.0, w, h),
            warning = DocumentWarning(
                titleAr = "ملف DWG ($versionLabel)",
                titleEn = "DWG File ($versionLabel)",
                messageAr = "تنسيق DWG الثنائي مغلق المصدر. " +
                    (if (previewBitmap != null) "تم استخراج صورة المعاينة المدمجة للقياس المبدئي. " else "") +
                    "للحصول على التقاط هندسي كامل (Vector OSNAP) مع الطبقات، يرجى حفظ الملف بصيغة DXF أو Vector PDF من AutoCAD / ODA File Converter ثم استيراده.",
                messageEn = "Binary DWG is proprietary. " +
                    (if (previewBitmap != null) "Embedded preview image was extracted for raster measurement. " else "") +
                    "For full CAD Vector OSNAP and layer control, export as DXF or Vector PDF from AutoCAD / ODA File Converter and import here."
            )
        )
    }
}

/**
 * Modular SketchUp (.skp) Importer:
 * Reads SketchUp file header, attempts embedded PNG preview extraction, and provides
 * a clean orthographic conversion guide (Top/Front/Side DXF or PDF) without crashing.
 */
class SkpImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.SKP)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        val bytes = file.readBytes()
        val previewBitmap = extractEmbeddedPng(bytes)
        val w = previewBitmap?.width?.toDouble() ?: 1200.0
        val h = previewBitmap?.height?.toDouble() ?: 800.0

        return LoadedDocument(
            type = DocumentType.SKP,
            width = w,
            height = h,
            rasterBitmap = previewBitmap,
            hasVectorGeometry = false,
            worldBounds = BoundingBox(0.0, 0.0, w, h),
            warning = DocumentWarning(
                titleAr = "ملف SketchUp (.skp)",
                titleEn = "SketchUp File (.skp)",
                messageAr = "يتطلب استخراج المساقط الهندسية (Top / Front / Side) من ملفات SKP الثنائية التصدير من SketchUp بصيغة 2D Graphic (DXF أو PDF). " +
                    (if (previewBitmap != null) "تم تحميل المعاينة المدمجة كصورة للقياس السريع." else "يرجى تصدير المسقط المطلوب كـ DXF أو PDF للحصول على دقة CAD كاملة."),
                messageEn = "Extracting exact 2D orthographic views (Top/Front/Side) from binary .skp files works best by exporting 2D Graphic (DXF or PDF) from SketchUp. " +
                    (if (previewBitmap != null) "The embedded thumbnail preview has been loaded for quick raster measurement." else "Please export your orthographic view as DXF or PDF for full CAD snapping.")
            )
        )
    }
}

/**
 * Scans binary CAD/SKP files for an embedded PNG thumbnail (0x89 'P' 'N' 'G' ... 'IEND').
 */
private fun extractEmbeddedPng(bytes: ByteArray): Bitmap? {
    val pngSig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val startIdx = indexOfBytes(bytes, pngSig, 0)
    if (startIdx < 0) return null
    val iendSig = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
    val endIdx = indexOfBytes(bytes, iendSig, startIdx + 8)
    if (endIdx < 0) return null
    val len = (endIdx + 8) - startIdx
    if (len <= 0 || len > 12 * 1024 * 1024) return null
    return try {
        BitmapFactory.decodeByteArray(bytes, startIdx, len)
    } catch (_: Exception) {
        null
    }
}

private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
    outer@ for (i in fromIndex..(haystack.size - needle.size)) {
        for (j in needle.indices) {
            if (haystack[i + j] != needle[j]) continue@outer
        }
        return i
    }
    return -1
}
