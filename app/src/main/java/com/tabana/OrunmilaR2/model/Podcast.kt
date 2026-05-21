package com.tabana.OrunmilaR2.model

data class Podcast(
    val uuid: String,
    val name: String,
    val imageUrl: String?,
    val description: String?,
    val rssUrl: String?,
    val itunesId: Int?
)
