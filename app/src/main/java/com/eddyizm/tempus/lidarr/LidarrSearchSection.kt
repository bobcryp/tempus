package com.eddyizm.tempus.lidarr

import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.eddyizm.tempus.R
import com.eddyizm.tempus.subsonic.models.SearchResult3
import com.eddyizm.tempus.ui.adapter.LidarrResultAdapter
import com.eddyizm.tempus.util.Preferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The "not in your library yet" row of the search page. Lidarr and the server are asked in
 * parallel; whichever answers last triggers the render, so what the server has is always hidden.
 */
class LidarrSearchSection(
    private val fragment: Fragment,
    private val sector: View,
    recyclerView: RecyclerView,
    private val emptyView: View,
) : LidarrResultAdapter.Listener {

    private val adapter = LidarrResultAdapter(this)
    private var query: String? = null
    private var found: LidarrSearchResult? = null
    private var library: SearchResult3? = null

    init {
        recyclerView.layoutManager = LinearLayoutManager(fragment.requireContext(), LinearLayoutManager.HORIZONTAL, false)
        recyclerView.adapter = adapter
    }

    fun search(term: String) {
        query = term
        found = null
        library = null
        render()
        if (!Preferences.isLidarrEnabled() || !LidarrClient.isConfigured()) return

        LidarrRepository.search(term) { result, _ ->
            // A failed search only hides the row: the user asked the server, not Lidarr.
            if (query != term || fragment.view == null) return@search
            found = result
            render()
        }
    }

    fun setLibrary(result: SearchResult3?) {
        library = result
        render()
    }

    private fun render() {
        val result = found
        if (result == null) {
            sector.visibility = View.GONE
            return
        }
        val owned = library
        val artists = LidarrFilter.artists(result.artists, owned?.artists.orEmpty().map { it.name })
            .take(MAX_ARTISTS)
        val albums = LidarrFilter.albums(result.albums, owned?.albums.orEmpty().map { it.name to it.artist })
            .take(MAX_ALBUMS)
        adapter.setItems(artists, albums)
        val visible = artists.isNotEmpty() || albums.isNotEmpty()
        sector.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) emptyView.visibility = View.GONE
    }

    override fun onLidarrAlbumClick(album: LidarrAlbum) {
        if (!Preferences.isLidarrConfirmRequest()) {
            requestAlbum(album)
            return
        }
        val dontAsk = dontAskCheckBox()
        val builder = MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.lidarr_dialog_title)
            .setMessage(fragment.getString(R.string.lidarr_dialog_album_message, album.title, album.artistName))
            .setView(wrap(dontAsk))
            .setPositiveButton(R.string.lidarr_dialog_album) { _, _ ->
                saveDontAsk(dontAsk)
                requestAlbum(album)
            }
            .setNegativeButton(android.R.string.cancel, null)
        album.artist?.let { artist ->
            builder.setNeutralButton(R.string.lidarr_dialog_discography) { _, _ ->
                saveDontAsk(dontAsk)
                requestDiscography(artist)
            }
        }
        builder.show()
    }

    override fun onLidarrArtistClick(artist: LidarrArtist) {
        if (!Preferences.isLidarrConfirmRequest()) {
            requestDiscography(artist)
            return
        }
        val dontAsk = dontAskCheckBox()
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.lidarr_dialog_title)
            .setMessage(fragment.getString(R.string.lidarr_dialog_artist_message, artist.name))
            .setView(wrap(dontAsk))
            .setPositiveButton(R.string.lidarr_dialog_discography) { _, _ ->
                saveDontAsk(dontAsk)
                requestDiscography(artist)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun requestAlbum(album: LidarrAlbum) {
        LidarrRepository.requestAlbum(album) { outcome, error ->
            report(outcome, error, album.title)
            if (outcome != null) adapter.markRequested(album.foreignAlbumId)
        }
    }

    private fun requestDiscography(artist: LidarrArtist) {
        LidarrRepository.requestDiscography(artist) { outcome, error ->
            report(outcome, error, artist.name)
            if (outcome != null) adapter.markRequested(artist.foreignArtistId)
        }
    }

    private fun report(outcome: LidarrOutcome?, error: LidarrException?, title: String) {
        val context = fragment.context ?: return
        val message = when {
            error != null -> LidarrMessages.error(context, error)
            outcome != null -> LidarrMessages.outcome(context, outcome, title)
            else -> return
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun dontAskCheckBox() = CheckBox(fragment.requireContext()).apply {
        setText(R.string.lidarr_dialog_dont_ask)
    }

    private fun wrap(view: View): View = FrameLayout(fragment.requireContext()).apply {
        val padding = (20 * resources.displayMetrics.density).toInt()
        setPadding(padding, 0, padding, 0)
        addView(view)
    }

    private fun saveDontAsk(checkBox: CheckBox) {
        if (checkBox.isChecked) Preferences.setLidarrConfirmRequest(false)
    }

    private companion object {
        const val MAX_ARTISTS = 10
        const val MAX_ALBUMS = 15
    }
}
