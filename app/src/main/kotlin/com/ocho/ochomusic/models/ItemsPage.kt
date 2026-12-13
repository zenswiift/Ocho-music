// ItemsPage.kt

package com.ocho.ochomusic.models

import com.ocho.ochomusic.module.catalog.CatalogItem

data class ItemsPage(
    val items: List<CatalogItem>,
    val continuation: String?,
)
