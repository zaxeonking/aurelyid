package id.my.aurely.shared

object Greeting {
    fun hello(): String = "Aurely (${currentPlatform().name})"
}
