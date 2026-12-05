package com.subnexa.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Projection of a project id and its cue count, computed in SQL. */
data class ProjectCueCount(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "cueCount") val cueCount: Int
)

/** Room DAO for projects. The interface is also implemented by a fake in unit tests. */
@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun findById(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE videoUri = :uri ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findByVideoUri(uri: String): ProjectEntity?

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    suspend fun all(): List<ProjectEntity>

    @Query("SELECT p.id AS id, (SELECT COUNT(*) FROM cues c WHERE c.projectId = p.id) AS cueCount FROM projects p")
    fun observeCueCounts(): Flow<List<ProjectCueCount>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(project: ProjectEntity): Long

    @Update
    suspend fun update(project: ProjectEntity)

    @Delete
    suspend fun delete(project: ProjectEntity)

    @Query("UPDATE projects SET videoUri = :uri, updatedAt = :now WHERE id = :id")
    suspend fun relink(id: Long, uri: String, now: Long)
}

/** Room DAO for cues. */
@Dao
interface CueDao {
    @Query("SELECT * FROM cues WHERE projectId = :projectId ORDER BY startMs ASC, position ASC")
    fun observe(projectId: Long): Flow<List<CueEntity>>

    @Query("SELECT * FROM cues WHERE projectId = :projectId ORDER BY startMs ASC, position ASC")
    suspend fun list(projectId: Long): List<CueEntity>

    @Query("SELECT COUNT(*) FROM cues WHERE projectId = :projectId")
    fun count(projectId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(cues: List<CueEntity>)

    @Update
    suspend fun updateAll(cues: List<CueEntity>)

    @Delete
    suspend fun deleteAll(cues: List<CueEntity>)

    @Query("DELETE FROM cues WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: Long)

    @Transaction
    @Query("SELECT * FROM cues WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<CueEntity>
}
