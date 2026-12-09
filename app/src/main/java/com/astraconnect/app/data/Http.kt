package com.astraconnect.app.data

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Ein HTTP-Client für die ganze App (App, Hintergrund-Job, Widgets, Ladelimit). So teilen sich alle Abrufe
 * Verbindungen, TLS-Sitzungen und Threads, statt bei jedem Job einen neuen Client aufzubauen.
 */
object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
    }
}
