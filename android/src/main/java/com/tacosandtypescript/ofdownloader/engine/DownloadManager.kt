package com.tacosandtypescript.ofdownloader.engine

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobScope
import com.tacosandtypescript.ofdownloader.data.JobStatus
import com.tacosandtypescript.ofdownloader.settings.MediaFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Creador al que se descarga: datos que la descarga necesita guardar. */
data class CreatorTarget(
    val id: Long,
    val username: String,
    val name: String,
    val estimatedItems: Int,
)

/** Crea, pausa, reanuda y cancela descargas sobre WorkManager y la tabla de trabajos. */
class DownloadManager(
    private val context: Context,
    private val database: AppDatabase,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun observeJobs(): Flow<List<DownloadJobEntity>> = database.jobs().observeAll()

    private val uiScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** Consulta única compartida entre Inicio y Descargas; conserva el último valor 60 s (`null` = sin cargar). */
    val jobsState: kotlinx.coroutines.flow.StateFlow<List<DownloadJobEntity>?> by lazy {
        observeJobs().map<List<DownloadJobEntity>, List<DownloadJobEntity>?> { it }.also { com.tacosandtypescript.ofdownloader.ui.UiPerf.count("db_jobs_flow") }
            .stateIn(uiScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(60_000, 60_000), null)
    }

    suspend fun startCreator(creator: CreatorTarget, filter: MediaFilter): Long =
        insertAndEnqueue(
            DownloadJobEntity(
                scope = JobScope.CREATOR,
                creatorId = creator.id,
                creatorUsername = creator.username,
                creatorName = creator.name,
                postIds = "",
                mediaFilter = filter.name,
                status = JobStatus.QUEUED,
                totalItems = creator.estimatedItems,
                doneItems = 0,
                skippedItems = 0,
                failedItems = 0,
                bytesDone = 0,
                bytesPerSecond = 0,
                message = "En cola",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )

    /**
     * Inicia la descarga completa de todos los creadores indicados, siempre con la regla de máxima calidad
     * (la selección de versión es única y no depende del botón). No crea trabajos duplicados: se omiten los
     * creadores que ya tienen una descarga completa en cola, en curso o pausada; los archivos ya guardados
     * tampoco se repiten. Devuelve cuántos trabajos nuevos se crearon.
     */
    suspend fun startAll(creators: List<CreatorTarget>, filter: MediaFilter): Int {
        val active = database.jobs().observeAll().first()
            .filter { it.scope == JobScope.CREATOR && it.status in setOf(JobStatus.QUEUED, JobStatus.RUNNING, JobStatus.PAUSED) }
            .map { it.creatorId }.toSet()
        var started = 0
        for (creator in creators) {
            if (creator.id in active) continue
            startCreator(creator, filter)
            started++
        }
        return started
    }

    suspend fun startPosts(creator: CreatorTarget, postIds: List<Long>, filter: MediaFilter): Long =
        insertAndEnqueue(
            DownloadJobEntity(
                scope = JobScope.POSTS,
                creatorId = creator.id,
                creatorUsername = creator.username,
                creatorName = creator.name,
                postIds = postIds.joinToString(","),
                mediaFilter = filter.name,
                status = JobStatus.QUEUED,
                totalItems = postIds.size,
                doneItems = 0,
                skippedItems = 0,
                failedItems = 0,
                bytesDone = 0,
                bytesPerSecond = 0,
                message = "En cola",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )

    /** Descarga medios concretos: `selection` mapea publicación → medios (null = todos). */
    suspend fun startSelection(creator: CreatorTarget, selection: Map<Long, Set<Long>?>, filter: MediaFilter): Long =
        insertAndEnqueue(
            DownloadJobEntity(
                scope = JobScope.POSTS,
                creatorId = creator.id,
                creatorUsername = creator.username,
                creatorName = creator.name,
                postIds = SelectionCodec.encode(selection),
                mediaFilter = filter.name,
                status = JobStatus.QUEUED,
                totalItems = selection.values.sumOf { it?.size ?: 1 },
                doneItems = 0,
                skippedItems = 0,
                failedItems = 0,
                bytesDone = 0,
                bytesPerSecond = 0,
                message = "En cola",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            ),
        )

    /** Reintenta un trabajo terminado con fallos: los archivos ya guardados se omiten, así no hay duplicados. */
    suspend fun retry(job: DownloadJobEntity): Long {
        val now = System.currentTimeMillis()
        return insertAndEnqueue(
            job.copy(
                id = 0,
                status = JobStatus.QUEUED,
                doneItems = 0,
                skippedItems = 0,
                failedItems = 0,
                bytesDone = 0,
                bytesPerSecond = 0,
                message = "En cola",
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun pause(jobId: Long) {
        database.jobs().setStatus(jobId, JobStatus.PAUSED, "Pausada", System.currentTimeMillis())
        withContext(Dispatchers.IO) { workManager.cancelUniqueWork(workName(jobId)) }
    }

    suspend fun resume(jobId: Long) {
        database.jobs().setStatus(jobId, JobStatus.QUEUED, "En cola", System.currentTimeMillis())
        enqueue(jobId)
    }

    suspend fun cancel(jobId: Long) {
        database.jobs().setStatus(jobId, JobStatus.CANCELLED, "Cancelada", System.currentTimeMillis())
        withContext(Dispatchers.IO) { workManager.cancelUniqueWork(workName(jobId)) }
    }

    suspend fun clearFinished() {
        database.jobs().deleteFinished()
    }

    /**
     * Tras reiniciar la app, una descarga "en curso" sin trabajo activo se marca como pausada
     * para que el usuario pueda reanudarla.
     */
    suspend fun reconcile() {
        withContext(Dispatchers.IO) {
            for (job in database.jobs().unfinished()) {
                val infos = workManager.getWorkInfosForUniqueWork(workName(job.id)).get()
                val active = infos.any { info ->
                    info.state == WorkInfo.State.ENQUEUED ||
                        info.state == WorkInfo.State.RUNNING ||
                        info.state == WorkInfo.State.BLOCKED
                }
                if (!active) {
                    database.jobs().setStatus(
                        job.id,
                        JobStatus.PAUSED,
                        "Interrumpida. Pulsa reanudar para continuar.",
                        System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private suspend fun insertAndEnqueue(job: DownloadJobEntity): Long {
        val id = database.jobs().insert(job)
        enqueue(id)
        return id
    }

    private fun enqueue(jobId: Long) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_JOB_ID to jobId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(workName(jobId), ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val TAG = "of-downloads"
        fun workName(jobId: Long): String = "download-job-$jobId"
    }
}
