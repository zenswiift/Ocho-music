// ArtistListRecommendation.kt

package com.ocho.ochomusic.models

import com.ocho.ochomusic.module.catalog.CatalogItem

data class ArtistGroup(
    val artistName: String,
    val artistId: String?,
    val artistThumbnailUrl: String?,
    val items: List<CatalogItem>,
)
