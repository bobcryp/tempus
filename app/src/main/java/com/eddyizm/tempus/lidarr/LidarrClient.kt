package com.eddyizm.tempus.lidarr

import com.eddyizm.tempus.util.Preferences
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Builds the Lidarr API client from the address and key entered in the settings. */
object LidarrClient {
    private var cachedFor: Pair<HttpUrl, String>? = null
    private var cached: LidarrService? = null

    /** The base URL, with a trailing slash so relative API paths resolve under it. */
    @JvmStatic
    fun baseUrl(address: String?): HttpUrl? {
        val trimmed = address?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "http://$trimmed"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        return if (url.encodedPath.endsWith("/")) url else url.newBuilder().addPathSegment("").build()
    }

    /** Lidarr serves covers under its own address; image paths it returns are absolute. */
    @JvmStatic
    fun coverUrl(path: String?): String? {
        if (path.isNullOrEmpty()) return null
        return baseUrl(Preferences.getLidarrUrl())?.resolve(path)?.toString()
    }

    @JvmStatic
    fun isConfigured(): Boolean =
        Preferences.isLidarrEnabled() && baseUrl(Preferences.getLidarrUrl()) != null &&
            !Preferences.getLidarrApiKey().isNullOrBlank()

    @Synchronized
    fun service(): LidarrService? {
        if (!isConfigured()) return null
        return service(Preferences.getLidarrUrl(), Preferences.getLidarrApiKey())
    }

    @Synchronized
    fun service(address: String?, apiKey: String?): LidarrService? {
        val url = baseUrl(address) ?: return null
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return null
        val wanted = url to key
        cached?.let { if (cachedFor == wanted) return it }

        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("X-Api-Key", key).build())
            }
            .build()

        val service = Retrofit.Builder()
            .baseUrl(url)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(LidarrService::class.java)
        cachedFor = wanted
        cached = service
        return service
    }
}
