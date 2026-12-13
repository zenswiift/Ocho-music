// YouTubeBrowseViewModel.kt

package com.ocho.ochomusic.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.module.catalog.BrowseResult
import com.ocho.ochomusic.constants.HideExplicitKey
import com.ocho.ochomusic.constants.HideVideoSongsKey
import com.ocho.ochomusic.constants.HideYoutubeShortsKey
import com.ocho.ochomusic.utils.dataStore
import com.ocho.ochomusic.utils.get
import com.ocho.ochomusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeBrowseViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val browseId = savedStateHandle.get<String>("browseId")
    private val params = savedStateHandle.get<String>("params")

    val result = MutableStateFlow<BrowseResult?>(null)

    init {
        viewModelScope.launch {
            val id = browseId?.takeIf { it.isNotBlank() }
            if (id == null) {
                result.value = BrowseResult(title = null, items = emptyList())
                return@launch
            }
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
            CatalogBackend
                .browse(id, params)
                .onSuccess {
                    result.value = it
                        .filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs)
                        .filterYoutubeShorts(hideYoutubeShorts)
                }.onFailure {
                    reportException(it)
                    result.value = BrowseResult(title = null, items = emptyList())
                }
        }
    }
}
