package id.my.aurely.shared.account.sync

/**
 * Gabungan tiga arah untuk daftar tanda (podcast/album). [base] = hasil sync terakhir di perangkat ini.
 * `null` = tidak ada nilai (bukan "dikosongkan"), jadi tidak dianggap penghapusan.
 * Id bertahan bila ada di kedua sisi, atau baru ditambah di salah satu sisi (belum ada di [base]).
 */
fun mergeMarks(local: Set<String>?, cloud: Set<String>?, base: Set<String>): Set<String> {
    val l = local ?: base
    val c = cloud ?: base
    return (l + c).filterTo(LinkedHashSet()) { (it in l && it in c) || it !in base }
}
