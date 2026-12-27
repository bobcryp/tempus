package com.eddyizm.tempus.lidarr

import android.os.Handler
import android.os.Looper
import com.google.gson.JsonArray
import retrofit2.Call
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** What came of asking Lidarr for an album or a discography. */
enum class LidarrOutcome {
    /** Lidarr did not have it and is now looking for it. */
    REQUESTED,

    /** Lidarr already had it; it is now monitored and a new search was started. */
    SEARCH_RESTARTED,
}

class LidarrException(val reason: Reason, message: String? = null) : Exception(message) {
    enum class Reason { NOT_CONFIGURED, UNREACHABLE, UNAUTHORIZED, NO_ROOT_FOLDER, REJECTED }
}

/**
 * Talks to Lidarr off the main thread and answers on it. Adding takes several calls in a row,
 * so they run as blocking calls on a single background thread.
 */
object LidarrRepository {
    fun interface Callback<T> {
        fun onResult(value: T?, error: LidarrException?)
    }

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Returns Lidarr's version, to confirm the address and key before they are relied on. */
    @JvmStatic
    fun testConnection(address: String?, apiKey: String?, callback: Callback<String>) {
        run(callback) {
            val service = LidarrClient.service(address, apiKey)
                ?: throw LidarrException(LidarrException.Reason.NOT_CONFIGURED)
            val status = service.status().fetch()
            status?.get("version")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        }
    }

    @JvmStatic
    fun search(term: String, callback: Callback<LidarrSearchResult>) {
        run(callback) { LidarrJson.parseSearch(requireService().search(term).fetchArray()) }
    }

    @JvmStatic
    fun requestAlbum(album: LidarrAlbum, callback: Callback<LidarrOutcome>) {
        run(callback) {
            val service = requireService()
            val existing = service.albumByForeignId(album.foreignAlbumId).fetchArray()
                .firstOrNull()?.asJsonObject?.let { LidarrAlbum(it) }
            val id = existing?.id
            if (id != null) {
                if (!existing.monitored) service.monitorAlbums(LidarrJson.monitorRequest(listOf(id))).fetch()
                service.command(LidarrJson.albumSearchCommand(listOf(id))).fetch()
                LidarrOutcome.SEARCH_RESTARTED
            } else {
                service.addAlbum(LidarrJson.albumRequest(album, defaults(service))).fetch()
                LidarrOutcome.REQUESTED
            }
        }
    }

    @JvmStatic
    fun requestDiscography(artist: LidarrArtist, callback: Callback<LidarrOutcome>) {
        run(callback) {
            val service = requireService()
            val existing = service.artistByForeignId(artist.foreignArtistId).fetchArray()
                .firstOrNull()?.asJsonObject
            val id = existing?.let { LidarrArtist(it).id }
            if (existing != null && id != null) {
                existing.addProperty("monitored", true)
                existing.addProperty("monitorNewItems", "all")
                service.updateArtist(id, existing).fetch()
                val albumIds = service.albumsOfArtist(id).fetchArray()
                    .mapNotNull { LidarrAlbum(it.asJsonObject).id }
                if (albumIds.isNotEmpty()) service.monitorAlbums(LidarrJson.monitorRequest(albumIds)).fetch()
                service.command(LidarrJson.artistSearchCommand(id)).fetch()
                LidarrOutcome.SEARCH_RESTARTED
            } else {
                service.addArtist(LidarrJson.discographyRequest(artist, defaults(service))).fetch()
                LidarrOutcome.REQUESTED
            }
        }
    }

    private fun requireService(): LidarrService =
        LidarrClient.service() ?: throw LidarrException(LidarrException.Reason.NOT_CONFIGURED)

    private fun defaults(service: LidarrService): LidarrDefaults =
        LidarrJson.parseDefaults(service.rootFolders().fetchArray())
            ?: throw LidarrException(LidarrException.Reason.NO_ROOT_FOLDER)

    private fun <T> run(callback: Callback<T>, block: () -> T) {
        executor.execute {
            val result = try {
                Result.success(block())
            } catch (e: LidarrException) {
                Result.failure(e)
            } catch (e: IOException) {
                Result.failure(LidarrException(LidarrException.Reason.UNREACHABLE, e.message))
            } catch (e: RuntimeException) {
                Result.failure(LidarrException(LidarrException.Reason.REJECTED, e.message))
            }
            main.post {
                callback.onResult(result.getOrNull(), result.exceptionOrNull() as LidarrException?)
            }
        }
    }

    private fun <T> Call<T>.fetch(): T? {
        val response = execute()
        if (response.code() == 401) throw LidarrException(LidarrException.Reason.UNAUTHORIZED)
        if (!response.isSuccessful) {
            throw LidarrException(LidarrException.Reason.REJECTED, LidarrJson.errorMessage(response.errorBody()?.string()))
        }
        return response.body()
    }

    private fun Call<JsonArray>.fetchArray(): JsonArray = fetch() ?: JsonArray()
}
