package com.musicverse.shared.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit

// Batas ATAS milik OkHttp; batas waktu sebenarnya per permintaan (15/30 dtk) dipegang ApiHttp. Tanpa ini OkHttp
// memakai 10 dtk (baca) yang akan memutus endpoint 30 dtk lebih awal. Angka ini [I], belum diuji.
private const val CONNECT_TIMEOUT_SECONDS = 30L
private const val READ_TIMEOUT_SECONDS = 60L

actual fun createApiHttpClient(): HttpClient =
    HttpClient(OkHttp) {
        engine {
            config {
                connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
        }
    }
