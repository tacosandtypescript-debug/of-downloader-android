package com.tacosandtypescript.ofdownloader.engine

import android.content.Context
import android.os.Build
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.tacosandtypescript.ofdownloader.OfDownloaderApp
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Trabajo de WorkManager que ejecuta una descarga en segundo plano.
 * Corre como servicio en primer plano de tipo dataSync, con notificación visible.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as OfDownloaderApp).container
        val jobs = container.database.jobs()
        val jobId = inputData.getLong(KEY_JOB_ID, -1L)
        val job = if (jobId > 0) jobs.find(jobId) else null
        if (job == null) return Result.failure()
        // Pausadas, terminadas o canceladas: no hay nada que hacer.
        if (job.status == JobStatus.PAUSED || job.status == JobStatus.DONE || job.status == JobStatus.CANCELLED) {
            return Result.success()
        }

        val session = container.session.load()
        if (session == null) {
            jobs.setStatus(jobId, JobStatus.FAILED, MSG_NO_SESSION, System.currentTimeMillis())
            return Result.failure()
        }

        setForegroundSafely(job)
        jobs.setStatus(jobId, JobStatus.RUNNING, "Descargando…", System.currentTimeMillis())

        val runner = DownloadJobRunner(
            job = job.copy(status = JobStatus.RUNNING),
            client = OfApiClient(session, container.rules),
            downloader = MediaDownloader(session, container.mediaVault),
            database = container.database,
            vault = container.mediaVault,
            shouldStop = { isStopped },
        )

        return try {
            when (val result = runner.run()) {
                DownloadJobRunner.RunResult.Completed -> {
                    jobs.setStatus(jobId, JobStatus.DONE, "Completada", System.currentTimeMillis())
                    Result.success()
                }
                DownloadJobRunner.RunResult.Stopped -> {
                    // Si la parada no la pidió el usuario (p. ej. se perdió la red), vuelve a la cola.
                    jobs.setStatusIf(jobId, JobStatus.RUNNING, JobStatus.QUEUED, MSG_WAITING, System.currentTimeMillis())
                    Result.success()
                }
                DownloadJobRunner.RunResult.AuthFailed -> {
                    jobs.setStatus(jobId, JobStatus.FAILED, MSG_AUTH, System.currentTimeMillis())
                    Result.failure()
                }
                is DownloadJobRunner.RunResult.Failed -> {
                    jobs.setStatus(jobId, JobStatus.FAILED, result.message, System.currentTimeMillis())
                    Result.failure()
                }
            }
        } catch (cancellation: CancellationException) {
            withContext(NonCancellable) {
                jobs.setStatusIf(jobId, JobStatus.RUNNING, JobStatus.QUEUED, MSG_WAITING, System.currentTimeMillis())
            }
            throw cancellation
        }
    }

    private suspend fun setForegroundSafely(job: DownloadJobEntity) {
        val notificationId = NOTIFICATION_BASE + (job.id % 10_000).toInt()
        // Privacidad: sin nombre de creador ni miniaturas en la notificación (visible en la pantalla de bloqueo).
        val title = "Descargando contenido"
        val notification = NotificationCompat.Builder(applicationContext, OfDownloaderApp.DOWNLOADS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText("OF Downloader")
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
        try {
            setForeground(info)
        } catch (_: Exception) {
            // Android puede negar el servicio en primer plano; la descarga sigue en segundo plano.
        }
    }

    companion object {
        const val KEY_JOB_ID = "job_id"
        private const val NOTIFICATION_BASE = 4_000
        private const val MSG_NO_SESSION = "Conecta tu cuenta antes de descargar."
        private const val MSG_AUTH = "La sesión caducó. Vuelve a conectar la cuenta."
        private const val MSG_WAITING = "En espera de conexión…"
    }
}
