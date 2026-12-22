package id.my.aurely.shared.home

fun formatIdNumber(n: Long): String {
    val digits = n.toString()
    val out = StringBuilder()
    for ((i, ch) in digits.withIndex()) {
        if (i > 0 && (digits.length - i) % 3 == 0) out.append('.')
        out.append(ch)
    }
    return out.toString()
}
