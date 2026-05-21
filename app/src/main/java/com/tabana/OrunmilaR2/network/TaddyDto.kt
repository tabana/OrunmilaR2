package com.tabana.OrunmilaR2.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class GraphQlRequest(
    val query: String,
    val variables: JsonObject
)

@Serializable
data class GraphQlResponse<T>(
    val data: T? = null,
    val errors: List<GraphQlError>? = null
)

@Serializable
data class GraphQlError(
    val message: String
)

// ── Search ──────────────────────────────────────────────────────────────────

@Serializable
data class SearchData(
    val searchForTerm: SearchResult? = null
)

@Serializable
data class SearchResult(
    val searchId: String? = null,
    val podcastSeries: List<PodcastSeriesDto> = emptyList()
)

// ── Podcast series ───────────────────────────────────────────────────────────

@Serializable
data class GetPodcastData(
    val getPodcastSeries: PodcastSeriesDto? = null
)

@Serializable
data class PodcastSeriesDto(
    val uuid: String,
    val name: String? = null,
    val imageUrl: String? = null,
    val description: String? = null,
    val rssUrl: String? = null,
    val itunesId: Int? = null,
    val episodes: List<EpisodeDto>? = null
)

// ── Episode ──────────────────────────────────────────────────────────────────

@Serializable
data class EpisodeDto(
    val uuid: String,
    val name: String? = null,
    val description: String? = null,
    val audioUrl: String? = null,
    val duration: Int? = null,
    val datePublished: Long? = null
)
