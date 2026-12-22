package id.my.aurely.app.session

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import id.my.aurely.app.AurelyApp

@Composable
fun rememberPersistedText(
    key: String,
    default: () -> String = { "" },
): MutableState<String> {
    val store = (LocalContext.current.applicationContext as? AurelyApp)?.sessionSnapshot
    val state = rememberSaveable { mutableStateOf(store?.ui(key) ?: default()) }
    LaunchedEffect(state.value) { store?.putUi(key, state.value) }
    return state
}
