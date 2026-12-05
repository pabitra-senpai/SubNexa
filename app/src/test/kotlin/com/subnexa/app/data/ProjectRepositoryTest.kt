package com.subnexa.app.data

import com.subnexa.app.data.db.CueDao
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.data.db.ProjectCueCount
import com.subnexa.app.data.db.ProjectDao
import com.subnexa.app.data.db.ProjectEntity
import com.subnexa.app.data.db.SourceType
import com.subnexa.app.data.media.ThumbnailSource
import com.subnexa.app.data.media.VideoInfo
import com.subnexa.app.data.media.VideoMetadataReader
import com.subnexa.app.data.repo.DefaultStyleProvider
import com.subnexa.app.data.repo.ProjectRepositoryImpl
import com.subnexa.app.data.repo.ProjectSort
import com.subnexa.app.data.model.SubtitleStyle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared in-memory state for the DAO fakes. */
private class FakeStore {
    var nextProjectId = 1L
    var nextCueId = 1L
    val projects = mutableListOf<ProjectEntity>()
    val cues = mutableListOf<CueEntity>()
    val projectsFlow = MutableStateFlow<List<ProjectEntity>>(emptyList())
    val countsFlow = MutableStateFlow<List<ProjectCueCount>>(emptyList())

    fun refresh() {
        projectsFlow.value = projects.toList()
        countsFlow.value = projects.map {
            ProjectCueCount(it.id, cues.count { cue -> cue.projectId == it.id })
        }
    }
}

private class FakeProjectDao(private val store: FakeStore) : ProjectDao {
    override fun observeAll(): Flow<List<ProjectEntity>> = store.projectsFlow
    override fun observeCueCounts(): Flow<List<ProjectCueCount>> = store.countsFlow
    override suspend fun findById(id: Long): ProjectEntity? = store.projects.find { it.id == id }
    override suspend fun findByVideoUri(uri: String): ProjectEntity? = store.projects.find { it.videoUri == uri }
    override suspend fun all(): List<ProjectEntity> = store.projects.toList()
    override suspend fun insert(project: ProjectEntity): Long {
        val id = store.nextProjectId++
        store.projects.add(project.copy(id = id))
        store.refresh()
        return id
    }
    override suspend fun update(project: ProjectEntity) {
        val index = store.projects.indexOfFirst { it.id == project.id }
        if (index >= 0) store.projects[index] = project
        store.refresh()
    }
    override suspend fun delete(project: ProjectEntity) {
        store.projects.removeAll { it.id == project.id }
        store.cues.removeAll { it.projectId == project.id }
        store.refresh()
    }
    override suspend fun relink(id: Long, uri: String, now: Long) {
        val index = store.projects.indexOfFirst { it.id == id }
        if (index >= 0) store.projects[index] = store.projects[index].copy(videoUri = uri, updatedAt = now)
        store.refresh()
    }
}

private class FakeCueDao(private val store: FakeStore) : CueDao {
    override fun observe(projectId: Long): Flow<List<CueEntity>> = MutableStateFlow(
        store.cues.filter { it.projectId == projectId }
    )
    override suspend fun list(projectId: Long): List<CueEntity> = store.cues.filter { it.projectId == projectId }
    override fun count(projectId: Long): Flow<Int> = MutableStateFlow(store.cues.count { it.projectId == projectId })
    override suspend fun insertAll(cues: List<CueEntity>) {
        cues.forEach { store.cues.add(it.copy(id = store.nextCueId++)) }
        store.refresh()
    }
    override suspend fun updateAll(cues: List<CueEntity>) {
        cues.forEach { cue ->
            val index = store.cues.indexOfFirst { it.id == cue.id }
            if (index >= 0) store.cues[index] = cue
        }
        store.refresh()
    }
    override suspend fun deleteAll(cues: List<CueEntity>) {
        val ids = cues.map { it.id }.toSet()
        store.cues.removeAll { it.id in ids }
        store.refresh()
    }
    override suspend fun deleteForProject(projectId: Long) {
        store.cues.removeAll { it.projectId == projectId }
        store.refresh()
    }
    override suspend fun findByIds(ids: List<Long>): List<CueEntity> = store.cues.filter { it.id in ids }
}

private class FakeMetadata : VideoMetadataReader {
    var name = "Episode 04.mkv"
    override suspend fun read(uri: String): VideoInfo = VideoInfo(name, 1_450_000L)
}

private class FakeThumbnails : ThumbnailSource {
    override suspend fun capture(projectId: Long, videoUri: String): String = "/cache/$projectId.jpg"
}

private class FakeDefaultStyle : DefaultStyleProvider {
    override suspend fun defaultStyleJson(): String = SubtitleStyle.defaultJson
}

class ProjectRepositoryTest {
    private val store = FakeStore()
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
    private val repository = ProjectRepositoryImpl(
        FakeProjectDao(store),
        FakeCueDao(store),
        FakeMetadata(),
        FakeThumbnails(),
        FakeDefaultStyle(),
        dispatcher
    )

    @Test
    fun `create uses file name and duration and caches a thumbnail`() = runBlocking {
        val id = repository.create("content://video/1")
        val project = repository.get(id)
        assertNotNull(project)
        assertEquals("Episode 04.mkv", project!!.name)
        assertEquals(1_450_000L, project.durationMs)
        assertEquals(SourceType.MANUAL, project.sourceType)
        assertEquals("/cache/$id.jpg", project.thumbnailPath)
    }

    @Test
    fun `duplicate import gets numeric suffix`() = runBlocking {
        val first = repository.create("content://video/1")
        val second = repository.create("content://video/2")
        assertEquals("Episode 04.mkv", repository.get(first)!!.name)
        assertEquals("Episode 04.mkv (2)", repository.get(second)!!.name)
    }

    @Test
    fun `rename duplicate delete and undo preserve cues`() = runBlocking {
        val id = repository.create("content://video/1")
        val dao = FakeCueDao(store)
        dao.insertAll(listOf(CueEntity(projectId = id, position = 0, startMs = 0, endMs = 1000, text = "Hello")))

        repository.rename(id, "Renamed")
        assertEquals("Renamed", repository.get(id)!!.name)

        val copyId = repository.duplicate(id)!!
        assertEquals("Renamed copy", repository.get(copyId)!!.name)
        assertEquals(1, repository.get(id)!!.let { store.cues.count { c -> c.projectId == copyId } })
        assertTrue(store.cues.first { it.projectId == copyId }.id != store.cues.first { it.projectId == id }.id)

        val deleted = repository.delete(id)
        assertNotNull(deleted)
        assertEquals(1, deleted!!.cues.size)
        assertNull(repository.get(id))

        val restoredId = repository.restore(deleted)
        assertNotNull(repository.get(restoredId))
        assertEquals(1, store.cues.count { it.projectId == restoredId })
    }

    @Test
    fun `sorting by name duration and recency`() = runBlocking {
        val a = repository.create("content://video/a")
        val b = repository.create("content://video/b")
        repository.rename(a, "Zebra")
        repository.rename(b, "Alpha")

        val byName = repository.observeProjects(ProjectSort.NAME).first()
        assertEquals("Alpha", byName.first().project.name)

        store.projects.find { it.id == a }!!.let { store.projects[store.projects.indexOf(it)] = it.copy(durationMs = 9_000_000L) }
        store.refresh()
        val byDuration = repository.observeProjects(ProjectSort.DURATION).first()
        assertEquals(a, byDuration.first().project.id)

        val byRecent = repository.observeProjects(ProjectSort.RECENT).first()
        assertEquals(2, byRecent.size)
    }

    @Test
    fun `relink replaces the video uri`() = runBlocking {
        val id = repository.create("content://video/1")
        repository.relink(id, "content://video/new")
        assertEquals("content://video/new", repository.get(id)!!.videoUri)
    }
}
