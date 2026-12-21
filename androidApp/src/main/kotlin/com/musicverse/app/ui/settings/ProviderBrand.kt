package com.musicverse.app.ui.settings

import androidx.compose.ui.graphics.Color
import com.musicverse.app.R
import com.musicverse.shared.sync.SyncProvider

internal val AppleRed = Color(0xFFFA243C)

/** Nama layanan (satu tempat, supaya menambah layanan tidak perlu mengubah `if (spotify) ... else ytm` di banyak layar). */
internal fun providerNameRes(p: SyncProvider): Int =
    when (p) {
        SyncProvider.Spotify -> R.string.account_sync_spotify
        SyncProvider.YoutubeMusic -> R.string.account_sync_ytm
        SyncProvider.AppleMusic -> R.string.account_sync_apple
    }

internal fun providerBrandColor(p: SyncProvider): Color =
    when (p) {
        SyncProvider.Spotify -> SpotifyGreen
        SyncProvider.YoutubeMusic -> YoutubeRed
        SyncProvider.AppleMusic -> AppleRed
    }

/** Keterangan satu baris di kartu akun saat belum masuk. */
internal fun providerDescRes(p: SyncProvider): Int =
    when (p) {
        SyncProvider.Spotify -> R.string.settings_account_spotify_desc
        SyncProvider.YoutubeMusic -> R.string.settings_account_ytm_desc
        SyncProvider.AppleMusic -> R.string.settings_account_apple_desc
    }

/** Teks tombol masuk pada kartu akun saat belum masuk. */
internal fun providerConnectRes(p: SyncProvider): Int = if (p == SyncProvider.Spotify) R.string.settings_account_connect else R.string.account_sync_sign_in

internal fun providerFeatureRes(p: SyncProvider): Int =
    when (p) {
        SyncProvider.Spotify -> R.string.account_connect_feat_spotify
        SyncProvider.YoutubeMusic -> R.string.account_connect_feat_ytm
        SyncProvider.AppleMusic -> R.string.account_connect_feat_apple
    }

internal fun providerWarningRes(p: SyncProvider): Int =
    when (p) {
        SyncProvider.Spotify -> R.string.account_sync_spotify_web_warning
        SyncProvider.YoutubeMusic -> R.string.account_sync_ytm_warning
        SyncProvider.AppleMusic -> R.string.account_sync_apple_warning
    }
