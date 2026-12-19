package com.tacosandtypescript.ofdownloader.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPolicyTest {
    @Test fun freshInstallShowsWizard() = assertTrue(OnboardingPolicy.shouldShow(done = null, hasSession = false, hasAppPin = false))
    @Test fun neverRepeatsOnceDone() = assertFalse(OnboardingPolicy.shouldShow(done = true, hasSession = false, hasAppPin = false))
    @Test fun existingSessionSkipsWizard() = assertFalse(OnboardingPolicy.shouldShow(done = null, hasSession = true, hasAppPin = false))
    @Test fun existingPinSkipsWizard() = assertFalse(OnboardingPolicy.shouldShow(done = null, hasSession = false, hasAppPin = true))
    @Test fun explicitNotDoneOnFreshStillShows() = assertTrue(OnboardingPolicy.shouldShow(done = false, hasSession = false, hasAppPin = false))
}
