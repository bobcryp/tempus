package com.eddyizm.tempus.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.eddyizm.tempus.R
import com.eddyizm.tempus.glide.CustomGlideRequest
import com.eddyizm.tempus.lidarr.LidarrAlbum
import com.eddyizm.tempus.lidarr.LidarrArtist
import com.eddyizm.tempus.lidarr.LidarrClient

/** Artists and albums Lidarr can fetch but the server does not have yet. */
class LidarrResultAdapter(private val listener: Listener) :
    RecyclerView.Adapter<LidarrResultAdapter.ViewHolder>() {

    interface Listener {
        fun onLidarrArtistClick(artist: LidarrArtist)
        fun onLidarrAlbumClick(album: LidarrAlbum)
    }

    private var items: List<Any> = emptyList()
    private val requested = mutableSetOf<String>()

    fun setItems(artists: List<LidarrArtist>, albums: List<LidarrAlbum>) {
        items = artists + albums
        notifyDataSetChanged()
    }

    /** Marks an item once Lidarr accepted it, so the same tap is not sent twice by mistake. */
    fun markRequested(foreignId: String) {
        requested.add(foreignId)
        val index = items.indexOfFirst { foreignId(it) == foreignId }
        if (index >= 0) notifyItemChanged(index)
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_lidarr_result, parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val context = holder.itemView.context
        val item = items[position]
        val coverPath: String?
        val placeholder: Int
        when (item) {
            is LidarrArtist -> {
                holder.title.text = item.name
                holder.subtitle.text = context.getString(R.string.lidarr_item_artist)
                coverPath = item.coverPath()
                placeholder = R.drawable.ic_placeholder_artist
                holder.itemView.setOnClickListener { listener.onLidarrArtistClick(item) }
            }
            is LidarrAlbum -> {
                holder.title.text = item.title
                holder.subtitle.text = listOf(item.artistName, item.year)
                    .filter { it.isNotEmpty() }
                    .joinToString(context.getString(R.string.label_dot_separator).let { " $it " })
                coverPath = item.coverPath()
                placeholder = R.drawable.ic_placeholder_album
                holder.itemView.setOnClickListener { listener.onLidarrAlbumClick(item) }
            }
            else -> return
        }

        val isRequested = foreignId(item) in requested
        holder.badge.setImageResource(if (isRequested) R.drawable.ic_check_circle else R.drawable.ic_download)
        if (isRequested) holder.subtitle.text = context.getString(R.string.lidarr_requested_badge)

        Glide.with(context)
            .load(LidarrClient.coverUrl(coverPath))
            .placeholder(placeholder)
            .error(placeholder)
            .transform(CenterCrop(), RoundedCorners(CustomGlideRequest.CORNER_RADIUS))
            .into(holder.cover)
    }

    private fun foreignId(item: Any): String? = when (item) {
        is LidarrArtist -> item.foreignArtistId
        is LidarrAlbum -> item.foreignAlbumId
        else -> null
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.lidarr_cover_image_view)
        val badge: ImageView = view.findViewById(R.id.lidarr_download_icon)
        val title: TextView = view.findViewById(R.id.lidarr_title_label)
        val subtitle: TextView = view.findViewById(R.id.lidarr_subtitle_label)
    }
}
