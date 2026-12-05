package com.subnexa.app.data.repo

import com.subnexa.app.data.db.CueDao
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Cue persistence used by the editor and the transcription service. */
interface CueRepository {
    fun observe(projectId: Long): Flow<List<CueEntity>>
    suspend fun list(projectId: Long): List<CueEntity>
    suspend fun replace(projectId: Long, cues: List<CueEntity>)
    suspend fun append(cues: List<CueEntity>)
    suspend fun update(cues: List<CueEntity>)
    suspend fun delete(cues: List<CueEntity>)
}

/** Room-backed cue storage. All changes are made off the main thread. */
@Singleton
class CueRepositoryImpl @Inject constructor(
    private val cueDao: CueDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) : CueRepository {
    override fun observe(projectId: Long): Flow<List<CueEntity>> = cueDao.observe(projectId)

    override suspend fun list(projectId: Long): List<CueEntity> = withContext(dispatcher) {
        cueDao.list(projectId)
    }

    override suspend fun replace(projectId: Long, cues: List<CueEntity>) = withContext(dispatcher) {
        cueDao.deleteForProject(projectId)
        if (cues.isNotEmpty()) cueDao.insertAll(cues)
    }

    override suspend fun append(cues: List<CueEntity>) = withContext(dispatcher) {
        if (cues.isNotEmpty()) cueDao.insertAll(cues)
    }

    override suspend fun update(cues: List<CueEntity>) = withContext(dispatcher) {
        if (cues.isNotEmpty()) cueDao.updateAll(cues)
    }

    override suspend fun delete(cues: List<CueEntity>) = withContext(dispatcher) {
        if (cues.isNotEmpty()) cueDao.deleteAll(cues)
    }
}
