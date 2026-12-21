package com.musicverse.shared.home

/**
 * Sapaan menurut jam lokal 0-23 (legacy `getGreeting`): < 4 malam, < 11 pagi, < 15 siang, < 18 sore, selain itu malam.
 * Jam diberikan pemanggil (zona waktu perangkat); fungsi ini tidak membaca jam.
 */
fun greetingForHour(hour: Int): String =
    when {
        hour < 4 -> "Good evening"
        hour < 11 -> "Good morning"
        hour < 15 -> "Good afternoon"
        hour < 18 -> "Good evening"
        else -> "Good evening"
    }
