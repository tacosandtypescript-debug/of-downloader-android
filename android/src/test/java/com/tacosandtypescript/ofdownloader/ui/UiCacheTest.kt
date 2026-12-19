package com.tacosandtypescript.ofdownloader.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UiCacheTest {
    @Test fun freshnessAndAccountIsolation() {
        val c = UiCache()
        assertNull(c.subscriptions("1"))
        c.putSubscriptions("1", emptyList())
        val s = c.subscriptions("1")
        assertNotNull(s)
        assertNull("otra cuenta no ve datos ajenos", c.subscriptions("2"))
        assertTrue(c.isFresh(s, 1000, s!!.at + 999))
        assertFalse(c.isFresh(s, 1000, s.at + 1000))
        assertFalse(c.isFresh(null, 1000))
    }
    @Test fun clearDropsEverything() {
        val c = UiCache()
        c.putSubscriptions("1", emptyList()); c.putProfile("1", JSONObject()); c.storageBytes = 5
        c.clear()
        assertNull(c.subscriptions("1")); assertNull(c.profile("1")); assertEquals(-1L, c.storageBytes)
    }
}
