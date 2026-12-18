package com.trazo.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtworkDao {
    @Query("SELECT * FROM artworks ORDER BY updatedAt DESC")
    fun observeAllArtworks(): Flow<List<ArtworkEntity>>

    @Query("SELECT * FROM artworks WHERE id = :id LIMIT 1")
    suspend fun getArtworkById(id: String): ArtworkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtwork(artwork: ArtworkEntity)

    @Update
    suspend fun updateArtwork(artwork: ArtworkEntity)

    @Query("DELETE FROM artworks WHERE id = :id")
    suspend fun deleteArtworkById(id: String)
}

@Dao
interface BrushDao {
    @Query("SELECT * FROM brushes ORDER BY isBuiltIn DESC, sortOrder ASC, name ASC")
    fun observeAllBrushes(): Flow<List<BrushEntity>>

    @Query("SELECT COUNT(*) FROM brushes")
    suspend fun countBrushes(): Int

    @Query("SELECT id FROM brushes WHERE isBuiltIn = 1")
    suspend fun getBuiltInBrushIds(): List<String>

    @Query("SELECT * FROM brushes WHERE isBuiltIn = 1")
    suspend fun getBuiltInBrushes(): List<BrushEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrush(brush: BrushEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrushes(brushes: List<BrushEntity>)

    @Query("DELETE FROM brushes WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomBrush(id: String)
}
