package id.my.aurely.app.roles

enum class AccountRole { Admin, Collaborator }

internal data class RoleList(val admin: Set<String> = emptySet(), val collaborator: Set<String> = emptySet()) {
    fun of(fid: String?): AccountRole? =
        when {
            fid == null -> null
            fid in admin -> AccountRole.Admin
            fid in collaborator -> AccountRole.Collaborator
            else -> null
        }
}
