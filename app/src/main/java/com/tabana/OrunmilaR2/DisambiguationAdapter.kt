package com.tabana.OrunmilaR2

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.tabana.OrunmilaR2.model.Podcast

class DisambiguationAdapter(
    private val onPodcastSelected: (Podcast) -> Unit
) : ListAdapter<Podcast, DisambiguationAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_disambiguation, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position))

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val ivArt: ImageView = view.findViewById(R.id.ivPodcastArt)
        private val tvName: TextView = view.findViewById(R.id.tvPodcastName)
        private val tvDesc: TextView = view.findViewById(R.id.tvDescription)

        fun bind(podcast: Podcast) {
            tvName.text = podcast.name
            tvDesc.text = podcast.description?.take(120) ?: ""

            Glide.with(itemView.context)
                .load(podcast.imageUrl)
                .placeholder(R.drawable.ic_launcher_foreground)
                .centerCrop()
                .into(ivArt)

            itemView.setOnClickListener { onPodcastSelected(podcast) }
        }
    }

    private class DiffCallback : DiffUtil.ItemCallback<Podcast>() {
        override fun areItemsTheSame(old: Podcast, new: Podcast) = old.uuid == new.uuid
        override fun areContentsTheSame(old: Podcast, new: Podcast) = old == new
    }
}
