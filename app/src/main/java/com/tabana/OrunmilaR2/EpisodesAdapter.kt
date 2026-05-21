package com.tabana.OrunmilaR2

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.tabana.OrunmilaR2.model.Episode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EpisodesAdapter(
    private val onEpisodeClick: (Episode, Int) -> Unit
) : ListAdapter<EpisodesAdapter.Item, RecyclerView.ViewHolder>(DiffCallback()) {

    sealed class Item {
        data class Header(val podcastName: String, val episodeCount: Int) : Item()
        data class EpisodeItem(val episode: Episode, val listIndex: Int) : Item()
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_EPISODE = 1
    }

    // ── ListAdapter overrides ─────────────────────────────────────────────────

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is Item.Header -> TYPE_HEADER
        is Item.EpisodeItem -> TYPE_EPISODE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(
                inflater.inflate(R.layout.item_episode_header, parent, false)
            )
            else -> EpisodeViewHolder(
                inflater.inflate(R.layout.item_episode, parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is Item.Header -> (holder as HeaderViewHolder).bind(item)
            is Item.EpisodeItem -> (holder as EpisodeViewHolder).bind(item)
        }
    }

    // ── Public helpers ────────────────────────────────────────────────────────

    fun submitEpisodes(podcastName: String, episodes: List<Episode>) {
        val items = ArrayList<Item>(episodes.size + 1)
        items += Item.Header(podcastName, episodes.size)
        episodes.forEachIndexed { idx, ep -> items += Item.EpisodeItem(ep, idx) }
        submitList(items)
    }

    fun highlightPlaying(episodeIndex: Int) {
        // Find the corresponding EpisodeItem position and notify; header is at position 0
        val adapterPosition = episodeIndex + 1
        if (adapterPosition < itemCount) notifyItemChanged(adapterPosition, PAYLOAD_HIGHLIGHT)
    }

    // ── ViewHolders ───────────────────────────────────────────────────────────

    inner class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName: TextView = view.findViewById(R.id.tvPodcastName)
        private val tvCount: TextView = view.findViewById(R.id.tvEpisodeCount)

        fun bind(item: Item.Header) {
            tvName.text = item.podcastName
            tvCount.text = itemView.context.getString(R.string.episode_count, item.episodeCount)
        }
    }

    inner class EpisodeViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvTitle: TextView = view.findViewById(R.id.tvEpisodeTitle)
        private val tvDuration: TextView = view.findViewById(R.id.tvDuration)
        private val tvDate: TextView = view.findViewById(R.id.tvDate)

        fun bind(item: Item.EpisodeItem) {
            val ep = item.episode
            tvTitle.text = ep.name
            tvDuration.text = ep.duration?.let { formatDuration(it) } ?: ""
            tvDate.text = ep.datePublished?.let { formatDate(it) } ?: ""
            itemView.setOnClickListener { onEpisodeClick(ep, item.listIndex) }
        }

        private fun formatDuration(seconds: Int): String {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }

        private fun formatDate(epochSeconds: Long): String =
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                .format(Date(epochSeconds * 1000L))
    }

    // ── DiffUtil ──────────────────────────────────────────────────────────────

    private class DiffCallback : DiffUtil.ItemCallback<Item>() {
        override fun areItemsTheSame(old: Item, new: Item): Boolean = when {
            old is Item.Header && new is Item.Header -> true
            old is Item.EpisodeItem && new is Item.EpisodeItem -> old.episode.uuid == new.episode.uuid
            else -> false
        }

        override fun areContentsTheSame(old: Item, new: Item): Boolean = old == new
    }

    companion object {
        private val PAYLOAD_HIGHLIGHT = Any()
    }
}
