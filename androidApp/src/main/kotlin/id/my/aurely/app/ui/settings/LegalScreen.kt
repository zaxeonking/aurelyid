package id.my.aurely.app.ui.settings

import id.my.aurely.app.designsystem.mvTap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvScrollProgressBar
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvProgress
import id.my.aurely.app.designsystem.mvIn
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.pinOnScroll
import id.my.aurely.app.ui.search.BackPill
import id.my.aurely.shared.legal.LEGAL_CONTACT_URL
import id.my.aurely.shared.legal.LegalBlock
import id.my.aurely.shared.legal.LegalDoc

/** Layar `/settings/privacy` dan `/settings/terms` (legacy `LegalPage` + `LegalDocument`, nada aplikasi). */
@Composable
fun LegalScreen(
    doc: LegalDoc,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val body: TextStyle = MvTheme.type.body.copy(color = c.ink.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 24.sp)
    val scroll = rememberScrollState()
    Box(modifier.fillMaxSize()) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BackPill(stringResource(R.string.nav_settings), onUp, Modifier.pinOnScroll(scroll).padding(bottom = 8.dp), pinned = true) // legacy mb-4 (16) = 8 + spacedBy 8
        BasicText(doc.title, style = MvTheme.type.pageTitle.copy(color = c.ink), modifier = Modifier.mvIn(0).semantics { heading() })
        BasicText(
            stringResource(R.string.legal_updated, doc.updated),
            style = MvTheme.type.body.copy(color = c.inkMuted), // legacy `text-sm`
            modifier = Modifier.mvIn(1),
        )
        BasicText(doc.intro, style = body, modifier = Modifier.mvIn(2).padding(top = 16.dp))
        doc.sections.forEachIndexed { sectionIndex, section ->
            BasicText(
                section.title,
                style = MvTheme.type.sectionTitle.copy(color = c.ink),
                modifier = Modifier.mvIn(3 + sectionIndex).padding(top = 32.dp).semantics { heading() }, // legacy mt-10 (40) = 32 + spacedBy 8
            )
            Column(Modifier.mvIn(3 + sectionIndex), verticalArrangement = Arrangement.spacedBy(12.dp)) { // legacy mt-2 = spacedBy 8
                section.body.forEach { block ->
                    when (block) {
                        is LegalBlock.Paragraph -> BasicText(block.text, style = body)
                        is LegalBlock.Bullets ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                                block.items.forEach { item ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        BasicText("•", style = body.copy(color = c.accent))
                                        BasicText(item, style = body, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                    }
                }
            }
        }
        val shape = MvTheme.shapes.surface // legacy rounded-lg
        val uri = LocalUriHandler.current
        Column(
            modifier = Modifier.mvIn(3 + doc.sections.size).padding(top = 32.dp).fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(stringResource(R.string.legal_contact), style = MvTheme.type.sectionTitle.copy(color = c.ink), modifier = Modifier.semantics { heading() })
            BasicText(
                stringResource(R.string.legal_contact_issues),
                style = body.copy(color = c.accent, textDecoration = TextDecoration.Underline),
                modifier = Modifier.mvTap { uri.openUri(LEGAL_CONTACT_URL) },
            )
        }
    }
    // Gaya 8 (progress bar): sejauh mana dokumen sudah dibaca.
    MvScrollProgressBar(
        progress = { scroll.mvProgress() },
        color = c.accent,
        modifier = Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding()),
    )
    }
}
