package id.my.aurely.shared.data.remote

import io.ktor.client.HttpClient

expect fun createApiHttpClient(): HttpClient
