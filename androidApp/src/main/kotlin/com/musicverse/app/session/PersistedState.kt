package com.musicverse.app.session

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.musicverse.app.MusicVerseApp

/**
 * Pengganti `rememberSaveable { mutableStateOf(teks) }` yang juga dicatat ke [SessionSnapshotStore], jadi bertahan
 * setelah app ditutup/di-swipe dari recent (rememberSaveable biasa hanya bertahan rotasi & proses dimatikan sistem).
 * Nilai awal: pulihan sistem > catatan di HP > [default].
 */
@Composable
fun rememberPersistedText(
    key: String,
    default: () -> String = { "" },
): MutableState<String> {
    val store = (LocalContext.current.applicationContext as? MusicVerseApp)?.sessionSnapshot
    val state = rememberSaveable { mutableStateOf(store?.ui(key) ?: default()) }
    LaunchedEffect(state.value) { store?.putUi(key, state.value) }
    return state
}
