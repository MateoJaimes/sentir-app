package com.example.sentir_app.domain

object ApiEndpoint {
    const val DEFAULT_BASE = "https://sentir-soa-swart.vercel.app/api/v1"
    private val previousHosts = setOf("sentir-api.vercel.app", "sentir-api-campus-agro.vercel.app")

    fun needsMigration(savedBase: String?): Boolean {
        if (savedBase == null) return true
        val uri = runCatching { java.net.URI(savedBase.trim().trimEnd('/')) }.getOrNull()
        return uri?.host?.lowercase() in previousHosts
    }
}
