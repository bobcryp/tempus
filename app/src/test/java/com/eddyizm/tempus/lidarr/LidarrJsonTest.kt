package com.eddyizm.tempus.lidarr

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LidarrJsonTest {

    private val searchResponse = JsonParser.parseString(
        """
        [
          {"foreignId": "a1", "artist": {"artistName": "Daft Punk", "foreignArtistId": "a1",
            "images": [{"coverType": "banner", "url": "/b.jpg"}, {"coverType": "poster", "url": "/p.jpg"}]}},
          {"foreignId": "r1", "id": 4, "album": {"id": 4, "title": "Discovery", "foreignAlbumId": "r1",
            "releaseDate": "2001-03-12T00:00:00Z", "monitored": true,
            "artist": {"artistName": "Daft Punk", "foreignArtistId": "a1"},
            "images": [{"coverType": "cover", "url": "/MediaCoverProxy/x/c.jpg"}]}},
          {"foreignId": "r2", "album": {"title": "No artist", "foreignAlbumId": "r2"}}
        ]
        """
    ).asJsonArray

    private val defaults = LidarrDefaults("/music/", 2, 3)

    @Test
    fun parseSearch_splitsArtistsAndAlbums() {
        val result = LidarrJson.parseSearch(searchResponse)

        assertEquals(listOf("Daft Punk"), result.artists.map { it.name })
        assertEquals(listOf("Discovery"), result.albums.map { it.title })
        val album = result.albums.single()
        assertEquals("2001", album.year)
        assertEquals(4, album.id)
        assertTrue(album.monitored)
        assertEquals("Daft Punk", album.artistName)
        assertEquals("/MediaCoverProxy/x/c.jpg", album.coverPath())
        assertEquals("/p.jpg", result.artists.single().coverPath())
        assertNull(result.artists.single().id)
    }

    @Test
    fun parseDefaults_readsFirstRootFolder() {
        val folders = JsonParser.parseString(
            """[{"path": "/music/", "defaultQualityProfileId": 2, "defaultMetadataProfileId": 3}]"""
        ).asJsonArray

        val parsed = LidarrJson.parseDefaults(folders)!!

        assertEquals("/music/", parsed.rootFolderPath)
        assertEquals(2, parsed.qualityProfileId)
        assertEquals(3, parsed.metadataProfileId)
        assertNull(LidarrJson.parseDefaults(JsonArray()))
    }

    @Test
    fun albumRequest_monitorsOnlyThatAlbum() {
        val album = LidarrJson.parseSearch(searchResponse).albums.single()

        val body = LidarrJson.albumRequest(album, defaults)

        assertTrue(body["monitored"].asBoolean)
        assertTrue(body.getAsJsonObject("addOptions")["searchForNewAlbum"].asBoolean)
        val artist = body.getAsJsonObject("artist")
        assertEquals("/music/", artist["rootFolderPath"].asString)
        assertEquals(2, artist["qualityProfileId"].asInt)
        assertEquals(3, artist["metadataProfileId"].asInt)
        val addOptions = artist.getAsJsonObject("addOptions")
        assertEquals("none", addOptions["monitor"].asString)
        assertEquals("r1", addOptions.getAsJsonArray("albumsToMonitor")[0].asString)
        assertFalse(addOptions["searchForMissingAlbums"].asBoolean)
        assertFalse("the lookup result must stay untouched", album.json.getAsJsonObject("artist").has("addOptions"))
    }

    @Test
    fun discographyRequest_monitorsEverything() {
        val artist = LidarrJson.parseSearch(searchResponse).artists.single()

        val body = LidarrJson.discographyRequest(artist, defaults)

        assertEquals("all", body["monitorNewItems"].asString)
        assertEquals("all", body.getAsJsonObject("addOptions")["monitor"].asString)
        assertTrue(body.getAsJsonObject("addOptions")["searchForMissingAlbums"].asBoolean)
        assertEquals("/music/", body["rootFolderPath"].asString)
    }

    @Test
    fun commands_haveLidarrNames() {
        assertEquals("AlbumSearch", LidarrJson.albumSearchCommand(listOf(4))["name"].asString)
        val artistSearch = LidarrJson.artistSearchCommand(7)
        assertEquals("ArtistSearch", artistSearch["name"].asString)
        assertEquals(7, artistSearch["artistId"].asInt)
        assertEquals(2, LidarrJson.monitorRequest(listOf(1, 2)).getAsJsonArray("albumIds").size())
    }

    @Test
    fun errorMessage_readsValidationErrors() {
        assertEquals(
            "This artist has already been added",
            LidarrJson.errorMessage("""[{"propertyName": "Path", "errorMessage": "This artist has already been added"}]""")
        )
        assertEquals("plain text", LidarrJson.errorMessage("plain text"))
        assertNull(LidarrJson.errorMessage(""))
    }

    @Test
    fun filter_hidesWhatTheServerHas() {
        val result = LidarrJson.parseSearch(searchResponse)

        assertTrue(LidarrFilter.albums(result.albums, listOf("discovery" to "DAFT PUNK")).isEmpty())
        assertEquals(1, LidarrFilter.albums(result.albums, listOf("Homework" to "Daft Punk")).size)
        assertTrue(LidarrFilter.artists(result.artists, listOf("Daft-Punk")).isEmpty())
    }

    @Test
    fun filterKey_ignoresAccentsCaseAndPunctuation() {
        assertEquals(LidarrFilter.key("Béyoncé!"), LidarrFilter.key("beyonce"))
        assertEquals("", LidarrFilter.key(null))
    }

    @Test
    fun baseUrl_addsSchemeAndSlash() {
        assertEquals("http://192.168.1.10:8686/", LidarrClient.baseUrl("192.168.1.10:8686").toString())
        assertEquals("https://music.example/lidarr/", LidarrClient.baseUrl(" https://music.example/lidarr ").toString())
        assertNull(LidarrClient.baseUrl(""))
    }

}
