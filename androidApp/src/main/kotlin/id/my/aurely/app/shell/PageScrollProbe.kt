package id.my.aurely.app.shell

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

@Stable
class PageScrollProbe {
    var topTick by mutableIntStateOf(0)
        private set

    fun reportNearTop() {
        topTick++
    }
}

val LocalPageScrollProbe = staticCompositionLocalOf<PageScrollProbe?> { null }
