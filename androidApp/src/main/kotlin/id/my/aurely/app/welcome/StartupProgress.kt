package id.my.aurely.app.welcome

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class StartupProgress {
    private val fontsFlow = MutableStateFlow(false)
    private val launchFlow = MutableStateFlow(false)
    private val configFlow = MutableStateFlow(false)
    private val revealedFlow = MutableStateFlow(false)
    private val splashFlow = MutableStateFlow(false)
    private val onboardingFlow = MutableStateFlow(false)

    val onboardingDone: StateFlow<Boolean> get() = onboardingFlow

    fun onboardingSettled() {
        onboardingFlow.value = true
    }

    val splashDone: StateFlow<Boolean> get() = splashFlow

    val config: StateFlow<Boolean> get() = configFlow

    val fonts: StateFlow<Boolean> get() = fontsFlow

    val launch: StateFlow<Boolean> get() = launchFlow

    val revealed: StateFlow<Boolean> get() = revealedFlow

    fun fontsSettled() {
        fontsFlow.value = true
    }

    fun configSettled() {
        configFlow.value = true
    }

    fun launchSettled() {
        launchFlow.value = true
    }

    fun splashSettled() {
        splashFlow.value = true
    }

    fun revealSettled() {
        revealedFlow.value = true
    }
}
