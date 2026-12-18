package com.redimensions.cad.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.redimensions.cad.engine.importer.DocumentLoader
import com.redimensions.cad.model.CalibrationProfile
import com.redimensions.cad.model.ProjectBackupBundle
import com.redimensions.cad.model.ProjectData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val dao: ProjectDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun observeProjects(): Flow<List<ProjectData>> =
        dao.observeAll().map { entities ->
            entities.mapNotNull { runCatching { json.decodeFromString<ProjectData>(it.payloadJson) }.getOrNull() }
        }

    suspend fun getProject(id: String): ProjectData? = withContext(Dispatchers.IO) {
        val entity = dao.getById(id) ?: return@withContext null
        runCatching { json.decodeFromString<ProjectData>(entity.payloadJson) }.getOrNull()
    }

    suspend fun saveProject(project: ProjectData) = withContext(Dispatchers.IO) {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        val payload = json.encodeToString(updated)
        dao.upsert(
            ProjectEntity(
                id = updated.id,
                name = updated.name,
                sourceFileName = updated.sourceFileName,
                localFilePath = updated.localFilePath,
                documentType = updated.documentType.name,
                pageCount = updated.pageCount,
                measurementCount = updated.measurements.size,
                payloadJson = payload,
                updatedAt = updated.updatedAt
            )
        )
    }

    suspend fun importFromUri(uri: Uri): ProjectData = withContext(Dispatchers.IO) {
        val fileName = resolveFileName(uri) ?: "blueprint_${System.currentTimeMillis()}.png"
        val mimeType = context.contentResolver.getType(uri)
        val docType = DocumentLoader.detectType(fileName, mimeType)

        val projectId = UUID.randomUUID().toString()
        val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF]"), "_")
        val destFile = File(projectDir, safeName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Cannot read selected file")

        val defaultCal = CalibrationProfile(name = "Main View")
        val project = ProjectData(
            id = projectId,
            name = fileName.substringBeforeLast('.').ifBlank { fileName },
            sourceFileName = fileName,
            localFilePath = destFile.absolutePath,
            documentType = docType,
            activeCalibrationId = defaultCal.id,
            calibrations = listOf(defaultCal),
            measurements = emptyList(),
            updatedAt = System.currentTimeMillis()
        )
        saveProject(project)
        project
    }

    suspend fun deleteProject(id: String) = withContext(Dispatchers.IO) {
        dao.deleteById(id)
        File(context.filesDir, "projects/$id").deleteRecursively()
    }

    suspend fun exportBackupJson(project: ProjectData): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val outFile = File(exportDir, "${safeName}.redim.json")
        val bundle = ProjectBackupBundle(version = 1, project = project)
        outFile.writeText(json.encodeToString(bundle), Charsets.UTF_8)
        outFile
    }

    suspend fun importBackupJson(uri: Uri): ProjectData? = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: return@withContext null
        val bundle = runCatching { json.decodeFromString<ProjectBackupBundle>(text) }.getOrNull()
            ?: return@withContext null
        val restored = bundle.project.copy(updatedAt = System.currentTimeMillis())
        saveProject(restored)
        restored
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
