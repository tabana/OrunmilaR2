package com.tabana.OrunmilaR2.model

data class Episode(
    val uuid: String,
    val name: String,
    val description: String?,
    val audioUrl: String?,
    val duration: Int?,       // seconds
    val datePublished: Long?, // epoch seconds
    val podcastUuid: String
)
