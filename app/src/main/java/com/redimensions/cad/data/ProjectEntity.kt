package com.redimensions.cad.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sourceFileName: String,
    val localFilePath: String,
    val documentType: String,
    val pageCount: Int,
    val measurementCount: Int,
    val payloadJson: String,
    val updatedAt: Long
)
