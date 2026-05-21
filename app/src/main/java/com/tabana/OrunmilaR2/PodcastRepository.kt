package com.tabana.OrunmilaR2

import android.util.Log
import com.tabana.OrunmilaR2.model.Episode
import com.tabana.OrunmilaR2.model.Podcast
import com.tabana.OrunmilaR2.network.GetPodcastData
import com.tabana.OrunmilaR2.network.GraphQlRequest
import com.tabana.OrunmilaR2.network.GraphQlResponse
import com.tabana.OrunmilaR2.network.SearchData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToString
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object PodcastRepository {

    private const val TAG = "OrunmilaR2_DEBUG"
    private const val API_URL = "https://api.taddy.org"

    // Extract to local.properties before any production release
    private const val X_USER_ID = "YOUR_USER_ID"
    private const val X_API_KEY = "YOUR_API_KEY"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    // ── Public API ────────────────────────────────────────────────────────────

    suspend fun searchPodcasts(term: String): Result<List<Podcast>> = withContext(Dispatchers.IO) {
        val query = """
            query SearchPodcasts(${'$'}term: String!) {
              searchForTerm(term: ${'$'}term, filterForTypes: [PODCASTSERIES]) {
                searchId
                podcastSeries {
                  uuid
                  name
                  imageUrl
                  description
                  rssUrl
                  itunesId
                }
              }
            }
        """.trimIndent()

        val variables = buildJsonObject { put("term", term) }
        executeQuery<SearchData>(query, variables).map { data ->
            data.searchForTerm?.podcastSeries?.map { dto ->
                Podcast(
                    uuid = dto.uuid,
                    name = dto.name ?: "",
                    imageUrl = dto.imageUrl,
                    description = dto.description,
                    rssUrl = dto.rssUrl,
                    itunesId = dto.itunesId
                )
            } ?: emptyList()
        }
    }

    suspend fun getPodcastWithEpisodes(podcastUuid: String): Result<Pair<Podcast, List<Episode>>> =
        withContext(Dispatchers.IO) {
            val query = """
                query GetPodcastSeries(${'$'}uuid: String!) {
                  getPodcastSeries(uuid: ${'$'}uuid) {
                    uuid
                    name
                    imageUrl
                    description
                    rssUrl
                    itunesId
                    episodes {
                      uuid
                      name
                      description
                      audioUrl
                      duration
                      datePublished
                    }
                  }
                }
            """.trimIndent()

            val variables = buildJsonObject { put("uuid", podcastUuid) }
            executeQuery<GetPodcastData>(query, variables).mapCatching { data ->
                val dto = data.getPodcastSeries
                    ?: error("Podcast not found: $podcastUuid")

                val podcast = Podcast(
                    uuid = dto.uuid,
                    name = dto.name ?: "",
                    imageUrl = dto.imageUrl,
                    description = dto.description,
                    rssUrl = dto.rssUrl,
                    itunesId = dto.itunesId
                )
                val episodes = dto.episodes?.map { ep ->
                    Episode(
                        uuid = ep.uuid,
                        name = ep.name ?: "",
                        description = ep.description,
                        audioUrl = ep.audioUrl,
                        duration = ep.duration,
                        datePublished = ep.datePublished,
                        podcastUuid = dto.uuid
                    )
                } ?: emptyList()

                Pair(podcast, episodes)
            }
        }

    // ── Internal ──────────────────────────────────────────────────────────────

    private inline fun <reified T> executeQuery(
        query: String,
        variables: JsonObject
    ): Result<T> = runCatching {
        val bodyString = json.encodeToString(GraphQlRequest(query, variables))
        val request = Request.Builder()
            .url(API_URL)
            .addHeader("X-USER-ID", X_USER_ID)
            .addHeader("X-API-KEY", X_API_KEY)
            .post(bodyString.toRequestBody(JSON_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}: ${response.message}" }
            val body = response.body?.string() ?: error("Empty response body")
            Log.d(TAG, "API response (${T::class.simpleName}): ${body.take(400)}")

            val parsed = json.decodeFromString<GraphQlResponse<T>>(body)
            if (!parsed.errors.isNullOrEmpty()) {
                error("GraphQL errors: ${parsed.errors.joinToString { it.message }}")
            }
            parsed.data ?: error("Null data field in response")
        }
    }.onFailure { Log.e(TAG, "API call failed", it) }
}
