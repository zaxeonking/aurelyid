package id.my.aurely.shared.domain.download.local

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.LocalAudioDto

sealed interface LocalScanError {
    data object Permission : LocalScanError

    data object Unsupported : LocalScanError

    data object Failed : LocalScanError
}

interface LocalAudioPermission {
    fun isGranted(): Boolean

    suspend fun request(): Boolean
}

interface LocalAudioSource {
    suspend fun scan(): Outcome<List<LocalAudioDto>, LocalScanError>

    suspend fun cover(id: String): Outcome<String?, LocalScanError>
}
