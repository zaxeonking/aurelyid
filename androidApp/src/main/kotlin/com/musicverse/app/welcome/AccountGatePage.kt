package com.musicverse.app.welcome

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.together.cleanMemberName
import kotlinx.coroutines.launch

/**
 * Pengguna LAMA (onboarding sudah dilewati dulu) yang belum punya identitas: tidak login Google dan belum punya
 * profil Guest. Dulu mereka cukup tanpa akun; sekarang tiap pengguna harus punya salah satunya.
 * Dipakai oleh [WelcomeGate] sebelum isi aplikasi dibuka; sekali salah satunya ada, gate ini tidak muncul lagi.
 */
internal suspend fun needsAccountGate(app: MusicVerseApp): Boolean {
    // `currentUser` Firebase dipulihkan dari disk secara sinkron: sudah login = tidak perlu gate.
    if (app.isFirebaseSignedIn()) return false
    app.guestProfileStore.load()
    return app.guestProfileStore.name.value == null
}

private val GateMaxWidth = 480.dp

@Composable
internal fun AccountGateScreen(
    app: MusicVerseApp,
    onDone: () -> Unit,
) {
    OnbTheme {
        val c = MvTheme.colors
        val context = LocalContext.current
        val model = app.accountAuthModel
        val ui by model.ui.collectAsState()
        val scope = rememberCoroutineScope()
        // false = pilihan (Guest / Google); true = isi nama Guest.
        var guestStep by rememberSaveable { mutableStateOf(false) }
        var guestName by rememberSaveable { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }

        BackHandler(enabled = guestStep && !saving) { guestStep = false }

        Box(
            Modifier
                .fillMaxSize()
                .background(c.bg)
                // Isi aplikasi sudah dikomposisi di baliknya: ketukan tidak boleh tembus.
                .pointerInput(Unit) {}
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = GateMaxWidth)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!guestStep) {
                    Badge(UserIcon)
                    Title(stringResource(R.string.gate_title))
                    Body(stringResource(R.string.gate_body))
                    Spacer(Modifier.height(24.dp))
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OnbOption(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            icon = SparkIcon,
                            title = stringResource(R.string.gate_guest),
                            enabled = !ui.busy,
                        ) { guestStep = true }
                        OnbOption(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            icon = CloudIcon,
                            title = stringResource(R.string.gate_google),
                            enabled = !ui.busy,
                        ) {
                            model.signIn(context, context.getString(R.string.default_web_client_id)) { onDone() }
                        }
                    }
                    if (ui.busy) com.musicverse.app.designsystem.MvLoadingDotsBlock(height = 56.dp)
                    val error = ui.message
                    if (error != null && !ui.messageOk) Body(error)
                    Body(stringResource(R.string.gate_note))
                } else {
                    // Nama (wajib) + foto (opsional): layar yang sama dengan onboarding pengguna baru.
                    ProfilePage(app, name = guestName, onName = { guestName = it })
                    Spacer(Modifier.height(20.dp))
                    MvButton(
                        text = stringResource(R.string.gate_continue),
                        onClick = {
                            if (!saving && cleanMemberName(guestName) != null) {
                                saving = true
                                scope.launch {
                                    // Simpan dulu, baru masuk: profil Guest tidak boleh hilang bila proses mati.
                                    app.guestProfileStore.save(guestName)
                                    onDone()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        variant = if (cleanMemberName(guestName) == null) MvButtonVariant.Secondary else MvButtonVariant.Primary,
                        enabled = !saving && cleanMemberName(guestName) != null,
                        loading = saving,
                        large = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    MvButton(
                        text = stringResource(R.string.gate_back),
                        onClick = { if (!saving) guestStep = false },
                        modifier = Modifier.fillMaxWidth(),
                        variant = MvButtonVariant.Secondary,
                    )
                }
            }
        }
    }
}
