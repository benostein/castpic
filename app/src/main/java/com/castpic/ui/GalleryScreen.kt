package com.castpic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.castpic.R
import com.castpic.gallery.Photo

private val TopBarHeight = 64.dp
private val PillHeight = 64.dp

/** Coil memory-cache key for grid thumbnails, reused as the placeholder when opening a photo. */
fun thumbKey(photoId: Long) = "thumb:$photoId"

@Composable
fun GalleryScreen(
    entries: GalleryEntries,
    loaded: Boolean,
    albums: List<Pair<String, Int>>,
    selectedAlbum: String?,
    onSelectAlbum: (String?) -> Unit,
    access: MediaAccess,
    onRequestAccess: () -> Unit,
    castingTo: String?,
    castingPhoto: Photo?,
    hiddenPhotoId: Long?,
    gridState: LazyGridState,
    cellBounds: MutableMap<Long, Rect>,
    onOpen: (photoIndex: Int) -> Unit,
    onOpenCasting: () -> Unit,
    onStopCasting: () -> Unit,
) {
    val castingPhotoId = castingPhoto?.id
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            access == MediaAccess.None -> EmptyState(
                text = "CastPic needs access to your photos to show them here and on your TV.",
                action = "Allow access",
                onAction = onRequestAccess,
            )
            loaded && entries.entries.isEmpty() -> EmptyState(text = "No photos here yet")
            else -> {
                val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 88.dp),
                    contentPadding = PaddingValues(
                        top = status + TopBarHeight,
                        bottom = nav + if (castingTo != null) PillHeight + 24.dp else 8.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (access == MediaAccess.Partial) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "partial") {
                            TextButton(onClick = onRequestAccess, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text("Showing photos you picked. Change selection")
                            }
                        }
                    }
                    items(
                        entries.entries,
                        key = { e -> if (e is GridEntry.Item) e.photo.id else "h:" + e.label },
                        span = { e -> if (e is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                        contentType = { e -> e::class },
                    ) { entry ->
                        when (entry) {
                            is GridEntry.Header -> MonthHeader(entry.label)
                            is GridEntry.Item -> PhotoCell(
                                photo = entry.photo,
                                hidden = entry.photo.id == hiddenPhotoId,
                                onTv = entry.photo.id == castingPhotoId,
                                cellBounds = cellBounds,
                                onClick = { onOpen(entry.photoIndex) },
                            )
                        }
                    }
                }
                FastScroller(
                    gridState = gridState,
                    entries = entries.entries,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = status + TopBarHeight + 8.dp, bottom = nav + if (castingTo != null) PillHeight + 32.dp else 16.dp),
                )
            }
        }

        TopBar(albums, selectedAlbum, onSelectAlbum)

        AnimatedVisibility(
            visible = castingTo != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            NowCastingPill(
                deviceName = castingTo.orEmpty(),
                photo = castingPhoto,
                onClick = onOpenCasting,
                onStop = onStopCasting,
            )
        }
    }
}

@Composable
private fun TopBar(albums: List<Pair<String, Int>>, selected: String?, onSelect: (String?) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Black, 0.7f to Color.Black.copy(alpha = 0.85f), 1f to Color.Transparent))
            .statusBarsPadding()
            .height(TopBarHeight),
    ) {
        AlbumPicker(albums, selected, onSelect, Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        CastButton(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(48.dp))
    }
}

@Composable
private fun AlbumPicker(albums: List<Pair<String, Int>>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { open = true }
                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(
                selected ?: "Photos",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose album", tint = Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All photos") }, onClick = { onSelect(null); open = false })
            albums.forEach { (name, count) ->
                DropdownMenuItem(
                    text = {
                        Row {
                            Text(name, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.size(12.dp))
                            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = { onSelect(name); open = false },
                )
            }
        }
    }
}

@Composable
private fun MonthHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
    )
}

@Composable
private fun PhotoCell(
    photo: Photo,
    hidden: Boolean,
    onTv: Boolean,
    cellBounds: MutableMap<Long, Rect>,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val request = remember(photo.id) {
        ImageRequest.Builder(context).data(photo.uri).memoryCacheKey(thumbKey(photo.id)).build()
    }
    Box(
        Modifier
            .aspectRatio(1f)
            .background(Color(0xFF1A1A1A))
            .onGloballyPositioned { cellBounds[photo.id] = Rect(it.positionInRoot(), it.size.toSize()) }
            .clickable(onClick = onClick),
    ) {
        if (!hidden) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (onTv) {
                Box(Modifier.fillMaxSize().border(3.dp, Coral))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .background(Coral, CircleShape),
                ) {
                    Icon(painterResource(R.drawable.ic_cast), contentDescription = "On TV", tint = Cream, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun NowCastingPill(deviceName: String, photo: Photo?, onClick: () -> Unit, onStop: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 8.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .height(PillHeight),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(enabled = photo != null, onClick = onClick).padding(start = 10.dp, end = 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Coral),
            ) {
                if (photo != null) {
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(painterResource(R.drawable.ic_cast), contentDescription = null, tint = Cream, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(deviceName, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (photo != null) "Showing on TV" else "Connected. Open a photo to show it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onStop) {
                Icon(Icons.Filled.Close, contentDescription = "Stop casting", tint = Color.White)
            }
        }
    }
}

@Composable
private fun EmptyState(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(88.dp))
        Text(
            "CastPic",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (action != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Cream),
                modifier = Modifier.padding(top = 24.dp),
            ) { Text(action) }
        }
    }
}
