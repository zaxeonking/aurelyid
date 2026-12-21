package com.musicverse.app.ui.image

import android.util.Base64
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.GUEST_PROFILE_BACKUP_KEY
import com.musicverse.shared.data.storage.parseBackupFile
import org.json.JSONObject

/** Isi cadangan untuk profil Guest; kosong bila belum ada profil Guest. */
suspend fun guestProfileBackupItems(
    profile: GuestProfileStore,
    avatars: ProfileAvatarStore,
): Map<String, String> {
    profile.load()
    val name = profile.name.value ?: return emptyMap()
    val json = JSONObject().put("name", name)
    avatars.localCopy(GUEST_AVATAR_ID)?.let { (bytes, mime) ->
        json.put("photo", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("mime", mime)
    }
    return mapOf(GUEST_PROFILE_BACKUP_KEY to json.toString())
}

/** Pasang profil Guest dari cadangan (menimpa). Cadangan lama atau isi rusak = profil di HP dibiarkan. */
suspend fun restoreGuestProfile(
    backupText: String,
    profile: GuestProfileStore,
    avatars: ProfileAvatarStore,
) {
    val raw = (parseBackupFile(backupText) as? Outcome.Ok)?.value?.items?.get(GUEST_PROFILE_BACKUP_KEY) ?: return
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
    val name = json.optString("name")
    if (name.isBlank()) return
    profile.save(name)
    val photo = runCatching { Base64.decode(json.optString("photo"), Base64.NO_WRAP) }.getOrNull()
    if (photo != null && photo.isNotEmpty()) avatars.importBytes(photo, json.optString("mime"), GUEST_AVATAR_ID)
}
