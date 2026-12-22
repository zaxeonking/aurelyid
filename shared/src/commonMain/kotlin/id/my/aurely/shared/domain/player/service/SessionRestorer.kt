package id.my.aurely.shared.domain.player.service

import id.my.aurely.shared.domain.player.PlayerEvent
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.repository.PlayerSessionRepository

suspend fun restoreSavedSession(
    sessions: PlayerSessionRepository,
    dispatch: (PlayerEvent) -> Unit,
): Boolean {
    val session = sessions.load() ?: return false
    dispatch(UserAction.RestoreSession(session, sessions.prefs()))
    return true
}
