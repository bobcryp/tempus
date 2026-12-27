package com.eddyizm.tempus.lidarr

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.text.Normalizer
import java.util.Locale

/** An artist as Lidarr's lookup returns it. [id] is set only when Lidarr already has the artist. */
class LidarrArtist(val json: JsonObject) {
    val name: String get() = json.string("artistName").orEmpty()
    val disambiguation: String get() = json.string("disambiguation").orEmpty()
    val foreignArtistId: String get() = json.string("foreignArtistId").orEmpty()
    val id: Int? get() = json.int("id")?.takeIf { it > 0 }
    val monitored: Boolean get() = id != null && json.bool("monitored") == true

    fun coverPath(): String? = json.coverPath("poster")
}

/** An album as Lidarr's lookup returns it, with its artist. */
class LidarrAlbum(val json: JsonObject) {
    val title: String get() = json.string("title").orEmpty()
    val foreignAlbumId: String get() = json.string("foreignAlbumId").orEmpty()
    val albumType: String get() = json.string("albumType").orEmpty()
    val year: String get() = json.string("releaseDate")?.take(4).orEmpty()
    val id: Int? get() = json.int("id")?.takeIf { it > 0 }
    val monitored: Boolean get() = id != null && json.bool("monitored") == true
    val artist: LidarrArtist? get() = json.obj("artist")?.let { LidarrArtist(it) }
    val artistName: String get() = artist?.name.orEmpty()

    fun coverPath(): String? = json.coverPath("cover")
}

class LidarrSearchResult(val artists: List<LidarrArtist>, val albums: List<LidarrAlbum>)

/** Where Lidarr files new music, read from its first root folder. */
class LidarrDefaults(val rootFolderPath: String, val qualityProfileId: Int, val metadataProfileId: Int)

object LidarrJson {
    /** Splits the mixed artist/album list of `/api/v1/search`. */
    fun parseSearch(results: JsonArray): LidarrSearchResult {
        val artists = mutableListOf<LidarrArtist>()
        val albums = mutableListOf<LidarrAlbum>()
        for (element in results) {
            val item = element.asObjectOrNull() ?: continue
            item.obj("artist")?.let { artists += LidarrArtist(it) }
            item.obj("album")?.let { album -> if (album.obj("artist") != null) albums += LidarrAlbum(album) }
        }
        return LidarrSearchResult(artists, albums)
    }

    /** Null when Lidarr has no root folder yet: it cannot add music without one. */
    fun parseDefaults(rootFolders: JsonArray): LidarrDefaults? {
        val folder = rootFolders.firstOrNull()?.asObjectOrNull() ?: return null
        val path = folder.string("path") ?: return null
        return LidarrDefaults(
            rootFolderPath = path,
            qualityProfileId = folder.int("defaultQualityProfileId") ?: 1,
            metadataProfileId = folder.int("defaultMetadataProfileId") ?: 1,
        )
    }

    /**
     * The body for `POST /api/v1/album`. The artist is added with only this album monitored:
     * without `albumsToMonitor`, the refresh that follows an add unmonitors it again.
     */
    fun albumRequest(album: LidarrAlbum, defaults: LidarrDefaults): JsonObject {
        val body = album.json.deepCopy()
        body.addProperty("monitored", true)
        body.add("addOptions", JsonObject().apply { addProperty("searchForNewAlbum", true) })
        val artist = body.obj("artist") ?: JsonObject().also { body.add("artist", it) }
        artist.applyDefaults(defaults)
        artist.addProperty("monitored", true)
        artist.addProperty("monitorNewItems", "none")
        artist.add("addOptions", JsonObject().apply {
            addProperty("monitor", "none")
            add("albumsToMonitor", JsonArray().apply { add(album.foreignAlbumId) })
            addProperty("searchForMissingAlbums", false)
        })
        return body
    }

    /** The body for `POST /api/v1/artist`: every album, present and future, then a search. */
    fun discographyRequest(artist: LidarrArtist, defaults: LidarrDefaults): JsonObject {
        val body = artist.json.deepCopy()
        body.applyDefaults(defaults)
        body.addProperty("monitored", true)
        body.addProperty("monitorNewItems", "all")
        body.add("addOptions", JsonObject().apply {
            addProperty("monitor", "all")
            addProperty("searchForMissingAlbums", true)
        })
        return body
    }

    fun monitorRequest(albumIds: List<Int>): JsonObject = JsonObject().apply {
        add("albumIds", JsonArray().apply { albumIds.forEach { add(it) } })
        addProperty("monitored", true)
    }

    fun albumSearchCommand(albumIds: List<Int>): JsonObject = JsonObject().apply {
        addProperty("name", "AlbumSearch")
        add("albumIds", JsonArray().apply { albumIds.forEach { add(it) } })
    }

    fun artistSearchCommand(artistId: Int): JsonObject = JsonObject().apply {
        addProperty("name", "ArtistSearch")
        addProperty("artistId", artistId)
    }

    /** Lidarr explains a refused request as a list of validation errors. */
    fun errorMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            val parsed = JsonParser.parseString(body)
            val first = if (parsed.isJsonArray) parsed.asJsonArray.firstOrNull() else parsed
            first?.asJsonObject?.let { it.get("errorMessage") ?: it.get("message") }?.asString ?: body.take(200)
        } catch (e: RuntimeException) {
            body.take(200)
        }
    }

    private fun JsonObject.applyDefaults(defaults: LidarrDefaults) {
        addProperty("rootFolderPath", defaults.rootFolderPath)
        addProperty("qualityProfileId", defaults.qualityProfileId)
        addProperty("metadataProfileId", defaults.metadataProfileId)
    }
}

/**
 * Hides what the Subsonic server already has, matching on names because Lidarr and the server
 * share no identifier. Accents, case and punctuation are ignored.
 */
object LidarrFilter {
    fun albums(albums: List<LidarrAlbum>, inLibrary: Collection<Pair<String?, String?>>): List<LidarrAlbum> {
        val owned = inLibrary.map { (title, artist) -> key(title) to key(artist) }.toSet()
        return albums.filter { key(it.title) to key(it.artistName) !in owned }
    }

    fun artists(artists: List<LidarrArtist>, inLibrary: Collection<String?>): List<LidarrArtist> {
        val owned = inLibrary.map { key(it) }.toSet()
        return artists.filter { key(it.name) !in owned }
    }

    fun key(value: String?): String {
        if (value == null) return ""
        val stripped = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return stripped.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), "")
    }
}

private fun JsonElement.asObjectOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null

private fun JsonObject.member(name: String): JsonElement? = get(name)?.takeUnless { it.isJsonNull }

private fun JsonObject.string(name: String): String? =
    member(name)?.takeIf { it.isJsonPrimitive }?.asString

private fun JsonObject.int(name: String): Int? =
    member(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt

private fun JsonObject.bool(name: String): Boolean? =
    member(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

private fun JsonObject.obj(name: String): JsonObject? = member(name)?.asObjectOrNull()

/** The image Lidarr serves itself, so covers come from the user's server and not a third party. */
private fun JsonObject.coverPath(preferred: String): String? {
    val images = member("images")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val list = images.mapNotNull { it.asObjectOrNull() }
    val image = list.firstOrNull { it.string("coverType") == preferred } ?: list.firstOrNull()
    return image?.string("url")
}
