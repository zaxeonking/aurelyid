package id.my.aurely.shared.account.sync

fun mergeMarks(local: Set<String>?, cloud: Set<String>?, base: Set<String>): Set<String> {
    val l = local ?: base
    val c = cloud ?: base
    return (l + c).filterTo(LinkedHashSet()) { (it in l && it in c) || it !in base }
}
