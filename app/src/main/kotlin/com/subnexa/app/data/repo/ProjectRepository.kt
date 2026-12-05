package com.subnexa.app.data.repo

import com.subnexa.app.data.db.CueDao
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.data.db.ProjectDao
import com.subnexa.app.data.db.ProjectEntity
import com.subnexa.app.data.db.SourceType
import com.subnexa.app.data.media.ThumbnailSource
import com.subnexa.app.data.media.VideoInfo
import com.subnexa.app.data.media.VideoMetadataReader
import com.subnexa.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Sort options offered in the library. */
enum class ProjectSort { RECENT, NAME, DURATION }

/** Card data: project plus its cue count. */
data class ProjectSummary(val project: ProjectEntity, val cueCount: Int)

/** Payload kept in memory so a delete can be undone from the snackbar. */
data class DeletedProject(val project: ProjectEntity, val cues: List<CueEntity>)

/** Checks whether a stored video URI is still readable. */
interface VideoAccessChecker {
    fun canRead(uri: String): Boolean
}

/** All project operations used by the library and editor. */
interface ProjectRepository {
    fun observeProjects(sort: ProjectSort): Flow<List<ProjectSummary>>
    suspend fun get(id: Long): ProjectEntity?
    suspend fun getByVideoUri(uri: String): ProjectEntity?
    suspend fun create(videoUri: String, source: SourceType = SourceType.MANUAL, name: String? = null): Long
    suspend fun createManual(name: String, durationMs: Long = 0L): Long
    suspend fun rename(id: Long, name: String)
    suspend fun duplicate(id: Long): Long?
    suspend fun delete(id: Long): DeletedProject?
    suspend fun restore(deleted: DeletedProject): Long
    suspend fun relink(id: Long, videoUri: String)
    suspend fun updateProject(project: ProjectEntity)
    fun observeCueCount(projectId: Long): Flow<Int>
}

/** Room-backed implementation. Android-specific work is behind interfaces. */
@Singleton
class ProjectRepositoryImpl @Inject constructor(
    private val projectDao: ProjectDao,
    private val cueDao: CueDao,
    private val metadata: VideoMetadataReader,
    private val thumbnails: ThumbnailSource,
    private val defaultStyle: DefaultStyleProvider,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) : ProjectRepository {

    override fun observeProjects(sort: ProjectSort): Flow<List<ProjectSummary>> =
        combine(projectDao.observeAll(), projectDao.observeCueCounts()) { projects, counts ->
            val byId: Map<Long, Int> = counts.associate { it.id to it.cueCount }
            val summaries = projects.map { ProjectSummary(it, byId[it.id] ?: 0) }
            when (sort) {
                ProjectSort.RECENT -> summaries.sortedByDescending { it.project.updatedAt }
                ProjectSort.NAME -> summaries.sortedWith(
                    compareBy(String.CASE_INSENSITIVE_ORDER) { it.project.name }
                )
                ProjectSort.DURATION -> summaries.sortedByDescending { it.project.durationMs }
            }
        }

    override suspend fun get(id: Long): ProjectEntity? = withContext(dispatcher) { projectDao.findById(id) }

    override suspend fun getByVideoUri(uri: String): ProjectEntity? = withContext(dispatcher) {
        projectDao.findByVideoUri(uri)
    }

    override suspend fun create(videoUri: String, source: SourceType, name: String?): Long = withContext(dispatcher) {
        val info: VideoInfo = metadata.read(videoUri)
        val now = System.currentTimeMillis()
        val project = ProjectEntity(
            name = uniqueName(name ?: info.name),
            videoUri = videoUri,
            durationMs = info.durationMs,
            sourceType = source,
            styleJson = defaultStyle.defaultStyleJson(),
            createdAt = now,
            updatedAt = now
        )
        val id = projectDao.insert(project)
        val path = thumbnails.capture(id, videoUri)
        if (path != null) projectDao.update(project.copy(id = id, thumbnailPath = path))
        id
    }

    override suspend fun createManual(name: String, durationMs: Long): Long = withContext(dispatcher) {
        val now = System.currentTimeMillis()
        projectDao.insert(
            ProjectEntity(
                name = uniqueName(name),
                videoUri = "",
                durationMs = durationMs,
                sourceType = SourceType.MANUAL,
                styleJson = defaultStyle.defaultStyleJson(),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    override suspend fun rename(id: Long, name: String): Unit = withContext(dispatcher) {
        projectDao.findById(id)?.let { project ->
            projectDao.update(project.copy(name = name, updatedAt = System.currentTimeMillis()))
        }
        Unit
    }

    override suspend fun duplicate(id: Long): Long? = withContext(dispatcher) {
        val source = projectDao.findById(id) ?: return@withContext null
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = 0,
            name = uniqueName("${source.name} copy"),
            createdAt = now,
            updatedAt = now
        )
        val newId = projectDao.insert(copy)
        val cues = cueDao.list(id).map { it.copy(id = 0, projectId = newId) }
        if (cues.isNotEmpty()) cueDao.insertAll(cues)
        newId
    }

    override suspend fun delete(id: Long): DeletedProject? = withContext(dispatcher) {
        val project = projectDao.findById(id) ?: return@withContext null
        val cues = cueDao.list(id)
        projectDao.delete(project)
        DeletedProject(project, cues)
    }

    override suspend fun restore(deleted: DeletedProject): Long = withContext(dispatcher) {
        val newId = projectDao.insert(deleted.project.copy(id = 0, updatedAt = System.currentTimeMillis()))
        if (deleted.cues.isNotEmpty()) {
            cueDao.insertAll(deleted.cues.map { it.copy(id = 0, projectId = newId) })
        }
        newId
    }

    override suspend fun relink(id: Long, videoUri: String) = withContext(dispatcher) {
        projectDao.relink(id, videoUri, System.currentTimeMillis())
    }

    override suspend fun updateProject(project: ProjectEntity) = withContext(dispatcher) {
        projectDao.update(project.copy(updatedAt = System.currentTimeMillis()))
    }

    override fun observeCueCount(projectId: Long): Flow<Int> = cueDao.count(projectId)

    private suspend fun uniqueName(base: String): String {
        val existing = projectDao.all().map { it.name }.toHashSet()
        if (base !in existing) return base
        var suffix = 2
        while ("$base ($suffix)" in existing) suffix++
        return "$base ($suffix)"
    }
}

