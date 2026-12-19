package com.tacosandtypescript.ofdownloader.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShareHelperTest {
    @Test
    fun mixesKindsIntoWildcard() {
        assertEquals("image/*", ShareHelper.combinedMime(listOf("IMAGE", "IMAGE")))
        assertEquals("video/*", ShareHelper.combinedMime(listOf("VIDEO")))
        assertEquals("*/*", ShareHelper.combinedMime(listOf("IMAGE", "VIDEO")))
    }

    @Test
    fun onlyFilesInsideTheMediaRootAreShared() {
        val root = File.createTempFile("media", "").let { it.delete(); it.mkdirs(); it }
        val inside = File(root, "a/b.jpg").also { it.parentFile.mkdirs(); it.writeText("x") }
        val outside = File.createTempFile("secret", ".db").also { it.writeText("y") }
        val traversal = File(root, "../${outside.name}")
        assertTrue(ShareHelper.isInsideRoot(root, inside))
        assertFalse(ShareHelper.isInsideRoot(root, outside))
        assertFalse(ShareHelper.isInsideRoot(root, traversal))
        assertFalse(ShareHelper.isInsideRoot(root, File(root, "missing.jpg")))
        root.deleteRecursively(); outside.delete()
    }
}
