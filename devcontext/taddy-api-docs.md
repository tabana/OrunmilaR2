# Taddy GraphQL API Reference

Base URL: `https://api.taddy.org`  
Auth headers: `X-USER-ID` and `X-API-KEY` (see [taddy.org](https://taddy.org) for credentials)

All requests are `POST` with a JSON body:
```json
{ "query": "...", "variables": { ... } }
```

---

## Search

### `searchForTerm`

Search across the Taddy catalogue.

```graphql
query SearchPodcasts($term: String!) {
  searchForTerm(term: $term, filterForTypes: [PODCASTSERIES]) {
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
```

Variables: `{ "term": "hardcore history" }`

`filterForTypes` accepts: `PODCASTSERIES`, `PODCASTEPISODE`, `SERIES` (audiobook), etc.

---

## Podcast Series

### `getPodcastSeries`

Fetch a podcast and its episodes by UUID.

```graphql
query GetPodcastSeries($uuid: String!) {
  getPodcastSeries(uuid: $uuid) {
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
```

Variables: `{ "uuid": "<podcast-uuid>" }`

Episode fields:
| Field | Type | Notes |
|---|---|---|
| `uuid` | String | Stable identifier |
| `name` | String | Episode title |
| `description` | String | HTML or plain text |
| `audioUrl` | String | Direct MP3/AAC stream URL |
| `duration` | Int | Seconds |
| `datePublished` | Long | Unix epoch seconds |

---

## Pagination

Taddy supports cursor-based pagination on `episodes`:

```graphql
episodes(page: 1, limitPerPage: 20) { ... }
```

Default `limitPerPage` is 10. Max is 20.

---

## Error shape

```json
{
  "data": null,
  "errors": [{ "message": "Unauthorized" }]
}
```

HTTP 200 is returned even for GraphQL errors; check `errors` array first.
