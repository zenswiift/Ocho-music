// BrowseScreen.kt

package com.ocho.ochomusic.ui.screens

 import androidx.compose.foundation.ExperimentalFoundationApi
 import androidx.compose.foundation.combinedClickable
 import androidx.compose.foundation.layout.asPaddingValues
 import androidx.compose.foundation.lazy.grid.GridCells
 import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
 import androidx.compose.foundation.lazy.grid.items
 import androidx.compose.material3.ExperimentalMaterial3Api
 import androidx.compose.material3.Icon
 import androidx.compose.material3.Text
 import androidx.compose.material3.TopAppBar
 import androidx.compose.material3.TopAppBarScrollBehavior
 import androidx.compose.runtime.Composable
 import androidx.compose.runtime.collectAsState
 import androidx.compose.runtime.getValue
 import androidx.compose.runtime.remember
 import androidx.compose.runtime.rememberCoroutineScope
 import androidx.compose.ui.Modifier
 import androidx.compose.ui.res.painterResource
 import androidx.compose.ui.unit.dp
 import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
 import androidx.navigation.NavController
import com.ocho.ochomusic.module.catalog.AlbumItem
import com.ocho.ochomusic.module.catalog.ArtistItem
import com.ocho.ochomusic.module.catalog.PlaylistItem
 import com.ocho.ochomusic.LocalPlayerAwareWindowInsets
 import com.ocho.ochomusic.LocalPlayerConnection
 import com.ocho.ochomusic.R
 import com.ocho.ochomusic.constants.GridItemSize
 import com.ocho.ochomusic.constants.GridItemsSizeKey
 import com.ocho.ochomusic.constants.GridThumbnailHeight
 import com.ocho.ochomusic.ui.component.IconButton
 import com.ocho.ochomusic.ui.component.LocalMenuState
 import com.ocho.ochomusic.ui.component.YouTubeGridItem
 import com.ocho.ochomusic.ui.component.shimmer.GridItemPlaceHolder
 import com.ocho.ochomusic.ui.component.shimmer.ShimmerHost
 import com.ocho.ochomusic.ui.menu.YouTubeAlbumMenu
 import com.ocho.ochomusic.ui.menu.YouTubeArtistMenu
 import com.ocho.ochomusic.ui.menu.YouTubePlaylistMenu
 import com.ocho.ochomusic.ui.utils.backToMain
 import com.ocho.ochomusic.utils.rememberEnumPreference
 import com.ocho.ochomusic.viewmodels.BrowseViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
 @Composable
 fun BrowseScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    browseId: String?,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
     val menuState = LocalMenuState.current
     val playerConnection = LocalPlayerConnection.current ?: return
     val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

     val title by viewModel.title.collectAsState()
     val items by viewModel.items.collectAsState()

     val coroutineScope = rememberCoroutineScope()
     val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

     val distinctItems = remember(items) { items?.distinctBy { it.id } }

     LazyVerticalGrid(
         columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
         contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
     ) {
         distinctItems?.let { items ->
             items(
                 items = items,
                 key = { it.id },
                 contentType = { it::class }
             ) { item ->
                 YouTubeGridItem(
                     item = item,
                     fillMaxWidth = true,
                     coroutineScope = coroutineScope,
                     modifier = Modifier
                         .combinedClickable(
                             onClick = {
                                 when (item) {
                                     is AlbumItem -> navController.navigate("album/${item.id}")
                                     is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
                                     is ArtistItem -> navController.navigate("artist/${item.id}")
                                     else -> {

                                     }
                                 }
                             },
                             onLongClick = {
                                 menuState.show {
                                     when (item) {
                                         is AlbumItem ->
                                             YouTubeAlbumMenu(
                                                 albumItem = item,
                                                 navController = navController,
                                                 onDismiss = menuState::dismiss
                                             )

                                         is PlaylistItem -> {
                                             YouTubePlaylistMenu(
                                                 playlist = item,
                                                 coroutineScope = coroutineScope,
                                                 onDismiss = menuState::dismiss,
                                                 onImportedPlaylist = { playlistId ->
                                                     navController.navigate("local_playlist/$playlistId")
                                                 }
                                             )
                                         }

                                         is ArtistItem -> {
                                             YouTubeArtistMenu(
                                                 artist = item,
                                                 onDismiss = menuState::dismiss
                                             )
                                         }

                                         else -> {

                                         }
                                     }
                                 }
                             }
                         )
                 )
             }

             if (items.isEmpty()) {
                 items(8) {
                     ShimmerHost {
                         GridItemPlaceHolder(fillMaxWidth = true)
                     }
                 }
             }
         }
     }

     if (!com.ocho.ochomusic.ui.theme.LookTheme.hideTopBar) {
     TopAppBar(
         title = { Text(title ?: "") },
         navigationIcon = {
             IconButton(
                 onClick = navController::navigateUp,
                 onLongClick = navController::backToMain
             ) {
                 Icon(
                     painterResource(R.drawable.arrow_back_ios),
                     contentDescription = null
                 )
             }
         }
     )
     }
 }
