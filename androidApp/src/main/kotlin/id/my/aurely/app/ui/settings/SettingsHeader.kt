package id.my.aurely.app.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.pinOnScroll
import id.my.aurely.app.designsystem.unpinOnScroll
import id.my.aurely.app.ui.search.BackPill

@Composable
fun SettingsHeader(
    backText: String,
    onUp: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    titleGap: Dp = 4.dp,
    scroll: ScrollState? = null,
) {
    Column(if (scroll != null) modifier.pinOnScroll(scroll) else modifier) {
        BackPill(backText, onUp, pinned = scroll != null)
        Spacer(Modifier.height(8.dp))
        BasicText(
            title,
            style = MvTheme.type.settingsTitle.copy(color = MvTheme.colors.ink),
            modifier = (if (scroll != null) Modifier.unpinOnScroll(scroll) else Modifier).semantics { heading() },
        )
        Spacer(Modifier.height(titleGap))
    }
}
