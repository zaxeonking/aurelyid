package id.my.aurely.shared.home

fun greetingForHour(hour: Int): String =
    when {
        hour < 4 -> "Good evening"
        hour < 11 -> "Good morning"
        hour < 15 -> "Good afternoon"
        hour < 18 -> "Good evening"
        else -> "Good evening"
    }
