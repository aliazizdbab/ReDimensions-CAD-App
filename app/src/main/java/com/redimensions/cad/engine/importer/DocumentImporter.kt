package com.redimensions.cad.engine.importer

import android.content.Context
import com.redimensions.cad.model.DocumentType
import com.redimensions.cad.model.LoadedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

interface DocumentImporter {
    val supportedTypes: Set<DocumentType>
    suspend fun load(context: Context, file: File, pageIndex: Int = 0): LoadedDocument
}

object DocumentLoader {
    private val importers: List<DocumentImporter> = listOf(
        ImageImporter(),
        SvgImporter(),
        DxfImporter(),
        PdfImporter(),
        DwgImporter(),
        SkpImporter()
    )

    fun detectType(fileName: String, mimeType: String? = null): DocumentType {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> DocumentType.PDF
            "svg" -> DocumentType.SVG
            "dxf" -> DocumentType.DXF
            "dwg" -> DocumentType.DWG
            "skp" -> DocumentType.SKP
            "png", "jpg", "jpeg", "webp", "bmp" -> DocumentType.IMAGE
            else -> when {
                mimeType?.contains("pdf", ignoreCase = true) == true -> DocumentType.PDF
                mimeType?.contains("svg", ignoreCase = true) == true -> DocumentType.SVG
                mimeType?.contains("dxf", ignoreCase = true) == true -> DocumentType.DXF
                mimeType?.contains("dwg", ignoreCase = true) == true -> DocumentType.DWG
                else -> DocumentType.IMAGE
            }
        }
    }

    suspend fun loadDocument(
        context: Context,
        file: File,
        type: DocumentType,
        pageIndex: Int = 0
    ): LoadedDocument = withContext(Dispatchers.IO) {
        val importer = importers.firstOrNull { type in it.supportedTypes }
            ?: throw IllegalArgumentException("No importer registered for $type")
        importer.load(context, file, pageIndex)
    }
}
