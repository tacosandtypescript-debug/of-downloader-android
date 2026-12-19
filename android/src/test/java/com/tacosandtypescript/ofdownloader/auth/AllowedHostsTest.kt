package com.tacosandtypescript.ofdownloader.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowedHostsTest {
    @Test
    fun onlyOnlyFansHostsReceiveTheSession() {
        assertTrue(AllowedHosts.isOnlyFansHost("onlyfans.com"))
        assertTrue(AllowedHosts.isOnlyFansHost("cdn3.onlyfans.com"))
        assertTrue(AllowedHosts.isOnlyFansHost("API.OnlyFans.com"))
        listOf("evilonlyfans.com", "onlyfans.com.evil.com", "accounts.google.com", "", null)
            .forEach { assertFalse(it.toString(), AllowedHosts.isOnlyFansHost(it)) }
    }
}
