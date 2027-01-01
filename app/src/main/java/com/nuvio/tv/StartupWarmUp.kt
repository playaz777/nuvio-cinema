package com.nuvio.tv

import android.app.Application
import android.content.Context
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import kotlin.concurrent.thread

/**
 * Starts work that the first activity would otherwise sit and wait for.
 *
 * On the Chromecast the main thread slept 160 to 610 ms while the backend client was built for
 * injection, then again for a preferences file. Both are needed on every launch, so they begin while
 * the application is still being created.
 */
internal object StartupWarmUp {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Services {
        fun supabaseClient(): SupabaseClient
    }

    private val preferenceFiles = listOf(
        "app_locale", "server_configuration", "member_access_snapshot", "nuvio_sync_client_identity",
        "nuvio_simkl_auth", "image_performance", "startup_splash", "external_playback_pending"
    )

    fun start(application: Application) {
        // Each call only starts the system's own background load of that file.
        preferenceFiles.forEach { application.getSharedPreferences(it, Context.MODE_PRIVATE) }
        thread(name = "startup-warm-up", isDaemon = true) {
            // A failure here is not final: injection builds the client again and reports the error.
            runCatching { EntryPointAccessors.fromApplication(application, Services::class.java).supabaseClient() }
                .onFailure { Log.w("StartupWarmUp", "Backend client was not ready early", it) }
        }
    }
}
