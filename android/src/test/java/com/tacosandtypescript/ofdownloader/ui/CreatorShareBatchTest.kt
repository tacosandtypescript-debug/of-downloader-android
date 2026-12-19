package com.tacosandtypescript.ofdownloader.ui

import com.tacosandtypescript.ofdownloader.share.ShareHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class CreatorShareBatchTest {
    @Test fun batchesRespectSuggestedMax() {
        assertEquals(listOf(30, 30, 5), ShareHelper.batches((1..65).toList()).map { it.size })
    }
    @Test fun emptyHasNoBatches() = assertEquals(0, ShareHelper.batches(emptyList<Int>()).size)
}
