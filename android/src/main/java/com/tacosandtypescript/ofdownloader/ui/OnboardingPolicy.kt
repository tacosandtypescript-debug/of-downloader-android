package com.tacosandtypescript.ofdownloader.ui

/**
 * Decide si hay que mostrar el asistente de bienvenida.
 * Solo en una instalación realmente nueva: quien ya tiene sesión o PIN (actualización de una versión
 * anterior) entra directo y nunca ve el asistente. Una vez terminado no vuelve a aparecer.
 */
object OnboardingPolicy {
    fun shouldShow(done: Boolean?, hasSession: Boolean, hasAppPin: Boolean): Boolean = when {
        done == true -> false
        hasSession || hasAppPin -> false
        else -> true
    }
}
