// SimilarRecommendation.kt

package com.ocho.ochomusic.models

import com.ocho.ochomusic.module.catalog.CatalogItem
import com.ocho.ochomusic.db.entities.LocalItem

data class SimilarRecommendation(
    val title: LocalItem,
    val items: List<CatalogItem>,
)
