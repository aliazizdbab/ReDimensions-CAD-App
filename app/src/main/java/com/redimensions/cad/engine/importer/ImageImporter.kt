package com.redimensions.cad.engine.importer

import android.content.Context
import android.graphics.BitmapFactory
import com.redimensions.cad.model.BoundingBox
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.LoadedDocument
import java.io.File
import kotlin.math.max

class ImageImporter : DocumentImporter {
    override val supportedTypes = setOf(DocumentType.IMAGE)

    override suspend fun load(context: Context, file: File, pageIndex: Int): LoadedDocument {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val rawW = boundsOpts.outWidth.coerceAtLeast(1)
        val rawH = boundsOpts.outHeight.coerceAtLeast(1)

        // Cap decoded bitmap to 4096px max edge to keep memory safe while preserving fine blueprint lines
        val maxEdge = 4096
        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxEdge) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalStateException("Unable to decode image file: ${file.name}")

        val w = bmp.width.toDouble()
        val h = bmp.height.toDouble()
        return LoadedDocument(
            type = DocumentType.IMAGE,
            width = w,
            height = h,
            pageCount = 1,
            currentPage = 0,
            rasterBitmap = bmp,
            vectorEntities = emptyList(),
            layers = emptyList(),
            hasVectorGeometry = false,
            worldBounds = BoundingBox(0.0, 0.0, w, h)
        )
    }
}
