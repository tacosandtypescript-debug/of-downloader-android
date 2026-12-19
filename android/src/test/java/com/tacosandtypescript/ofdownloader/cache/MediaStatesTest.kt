package com.tacosandtypescript.ofdownloader.cache

import com.tacosandtypescript.ofdownloader.data.CachedMediaEntity
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobScope
import com.tacosandtypescript.ofdownloader.data.JobStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaStatesTest {
    private fun media(id: Long, post: Long, kind: String = "IMAGE", isNew: Boolean = false, failedAt: Long = 0, available: Boolean = true) =
        CachedMediaEntity(1, id, post, kind, null, available, 0, 0, "", isNew, 0, failedAt)

    private fun job(scope: String, status: String, postIds: String = "", filter: String = "ALL") = DownloadJobEntity(
        scope = scope, creatorId = 1, creatorUsername = "u", creatorName = "U", postIds = postIds, mediaFilter = filter,
        status = status, totalItems = 0, doneItems = 0, skippedItems = 0, failedItems = 0, bytesDone = 0,
        bytesPerSecond = 0, message = "", createdAt = 0, updatedAt = 0,
    )

    @Test
    fun downloadedBeatsEverythingElse() {
        val item = media(1, 10, isNew = true, failedAt = 5)
        assertEquals(MediaState.DOWNLOADED, MediaStates.stateOf(item, setOf(1L), setOf(1L)))
    }

    @Test
    fun newFailedPendingAndPlain() {
        assertEquals(MediaState.NEW, MediaStates.stateOf(media(1, 10, isNew = true), emptySet(), emptySet()))
        assertEquals(MediaState.FAILED, MediaStates.stateOf(media(1, 10, failedAt = 9), emptySet(), emptySet()))
        assertEquals(MediaState.PENDING, MediaStates.stateOf(media(1, 10, isNew = true, failedAt = 9), emptySet(), setOf(1L)))
        assertEquals(MediaState.NONE, MediaStates.stateOf(media(1, 10), emptySet(), emptySet()))
        // Un medio bloqueado para la cuenta nunca se anuncia como nuevo descargable.
        assertEquals(MediaState.NONE, MediaStates.stateOf(media(1, 10, isNew = true, available = false), emptySet(), emptySet()))
    }

    @Test
    fun pendingFollowsActiveJobsOnly() {
        val all = listOf(media(1, 10), media(2, 10, "VIDEO"), media(3, 11), media(4, 12, available = false))
        val selection = job(JobScope.POSTS, JobStatus.QUEUED, postIds = "10:2,11")
        assertEquals(setOf(2L, 3L), MediaStates.pendingIds(listOf(selection), all, emptySet()))
        assertEquals(emptySet<Long>(), MediaStates.pendingIds(listOf(job(JobScope.POSTS, JobStatus.DONE, "10")), all, emptySet()))
        val whole = job(JobScope.CREATOR, JobStatus.RUNNING, filter = "VIDEOS")
        assertEquals(setOf(2L), MediaStates.pendingIds(listOf(whole), all, emptySet()))
        assertEquals(emptySet<Long>(), MediaStates.pendingIds(listOf(whole), all, setOf(2L)))
    }
}
