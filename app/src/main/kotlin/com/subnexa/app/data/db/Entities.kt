package com.subnexa.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.subnexa.app.data.model.SubtitleStyle

/** Where a project's subtitles came from. Shown as the source badge in the library. */
enum class SourceType { EMBEDDED, WHISPER, IMPORTED, MANUAL }

/** One subtitle project. All times are milliseconds. */
@Entity(
    tableName = "projects",
    indices = [Index(value = ["updatedAt"]), Index(value = ["name"])]
)
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val videoUri: String,
    val durationMs: Long,
    val thumbnailPath: String? = null,
    val sourceType: SourceType = SourceType.MANUAL,
    val language: String? = null,
    val styleJson: String = SubtitleStyle.defaultJson,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** One cue. Invariants (start < end, ordered, non-overlapping) are enforced in :subtitle-core. */
@Entity(
    tableName = "cues",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId", "startMs"])]
)
data class CueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val position: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

