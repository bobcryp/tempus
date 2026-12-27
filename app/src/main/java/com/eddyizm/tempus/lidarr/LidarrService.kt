package com.eddyizm.tempus.lidarr

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The part of Lidarr's v1 API used to look up music and ask Lidarr for it. Lookup results are
 * kept as raw JSON because they are posted back to Lidarr as they are, with a few fields set.
 */
interface LidarrService {
    @GET("api/v1/system/status")
    fun status(): Call<JsonObject>

    @GET("api/v1/search")
    fun search(@Query("term") term: String): Call<JsonArray>

    @GET("api/v1/rootfolder")
    fun rootFolders(): Call<JsonArray>

    @GET("api/v1/artist")
    fun artistByForeignId(@Query("mbId") foreignArtistId: String): Call<JsonArray>

    @GET("api/v1/album")
    fun albumByForeignId(@Query("foreignAlbumId") foreignAlbumId: String): Call<JsonArray>

    @GET("api/v1/album")
    fun albumsOfArtist(@Query("artistId") artistId: Int): Call<JsonArray>

    @POST("api/v1/album")
    fun addAlbum(@Body album: JsonObject): Call<JsonObject>

    @POST("api/v1/artist")
    fun addArtist(@Body artist: JsonObject): Call<JsonObject>

    @PUT("api/v1/artist/{id}")
    fun updateArtist(@Path("id") id: Int, @Body artist: JsonObject): Call<JsonObject>

    @PUT("api/v1/album/monitor")
    fun monitorAlbums(@Body body: JsonObject): Call<ResponseBody>

    @POST("api/v1/command")
    fun command(@Body body: JsonObject): Call<JsonObject>
}
