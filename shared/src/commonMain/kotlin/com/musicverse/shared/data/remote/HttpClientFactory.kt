package com.musicverse.shared.data.remote

import io.ktor.client.HttpClient

/**
 * `HttpClient` Ktor dengan engine milik platform (Android: OkHttp). Batas waktu per permintaan dipegang
 * [ApiHttp] lewat `TimeoutPolicy`, bukan plugin `HttpTimeout`. Pemanggil memiliki siklus hidup klien
 * (`close()` bila perlu); satu instance dipakai bersama oleh semua klien API.
 */
expect fun createApiHttpClient(): HttpClient
