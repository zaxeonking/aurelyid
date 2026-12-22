package id.my.aurely.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

object MvWebHost {
    private var count by mutableIntStateOf(0)
    val active: Boolean get() = count > 0

    internal fun enter() {
        count++
    }

    internal fun leave() {
        if (count > 0) count--
    }
}

@Composable
fun MvWebHostEffect() {
    DisposableEffect(Unit) {
        MvWebHost.enter()
        onDispose { MvWebHost.leave() }
    }
}
