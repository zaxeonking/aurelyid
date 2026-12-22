package id.my.aurely.shared.core.network

class DistinctOnline(
    initial: Boolean,
    private val emit: (Boolean) -> Unit,
) {
    private var last = initial

    fun report(online: Boolean) {
        if (online == last) return
        last = online
        emit(online)
    }
}
