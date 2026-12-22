package id.my.aurely.shared.core.text

internal const val JS_WS_BODY =
    "\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

internal const val JS_SPACE = "[$JS_WS_BODY]"

internal const val JS_ANY = "[^\\n\\r\\u2028\\u2029]"

internal const val JS_WORD_BOUNDARY =
    "(?:(?<=[A-Za-z0-9_])(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]))"

internal const val JS_END = "(?![\\s\\S])"
