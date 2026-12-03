package io.github.magcargoj.clearcast

import android.app.Application
import io.github.magcargoj.clearcast.data.db.ClearCastDatabase
import io.github.magcargoj.clearcast.data.network.ItunesSearchClient
import io.github.magcargoj.clearcast.data.prefs.SettingsRepository
import io.github.magcargoj.clearcast.data.repo.PodcastRepository
import io.github.magcargoj.clearcast.worker.FeedRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ClearCastApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val database: ClearCastDatabase by lazy {
        ClearCastDatabase.getInstance(this)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(this)
    }

    val itunesSearchClient: ItunesSearchClient by lazy {
        ItunesSearchClient(okHttpClient)
    }

    val podcastRepository: PodcastRepository by lazy {
        PodcastRepository(
            context = this,
            db = database,
            settingsRepository = settingsRepository,
            okHttpClient = okHttpClient,
            searchClient = itunesSearchClient
        )
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            val settings = settingsRepository.getSettings()
            FeedRefreshWorker.schedule(this@ClearCastApp, settings.downloadOnWifiOnly)
        }
    }
}
