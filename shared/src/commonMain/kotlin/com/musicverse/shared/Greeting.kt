package com.musicverse.shared

object Greeting {
    fun hello(): String = "MusicVerse (${currentPlatform().name})"
}
