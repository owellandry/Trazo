package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "artworks")
data class ArtworkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val widthPx: Int,
    val heightPx: Int,
    val backgroundColorArgb: Int,
    val isCompleted: Boolean = false,
    val tagsCsv: String = "",
    val strokeCount: Int = 0,
    val storageBytes: Long = 0L,
    val thumbnailPath: String = "",
    val journalPath: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun tagsList(): List<String> =
        tagsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}
