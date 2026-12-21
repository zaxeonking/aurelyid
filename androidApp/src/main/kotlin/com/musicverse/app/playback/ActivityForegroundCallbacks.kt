package com.musicverse.app.playback

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Meneruskan `onActivityStarted`/`onActivityStopped` ke [PlaybackHost] (Fase 12, irisan 12.6) supaya mesin tahu
 * aplikasi di depan atau di latar belakang (`AppForegrounded`/`AppBackgrounded`). [host] malas: instance pertama
 * dibuat di sini saat Activity pertama dimulai (thread utama, R12-10).
 */
class ActivityForegroundCallbacks(
    private val host: () -> PlaybackHost,
    private val onStopped: () -> Unit = {},
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) = host().activityStarted()

    override fun onActivityStopped(activity: Activity) {
        onStopped()
        host().activityStopped()
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = onStopped()

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
