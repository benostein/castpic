package com.castpic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.castpic.R
import com.castpic.gallery.MediaThumb
import com.castpic.gallery.Photo

private val TopBarHeight = 64.dp

@Composable
fun GalleryScreen(
    entries: GalleryEntries,
    albums: List<Pair<String, Int>>,
    selectedAlbum: String?,
    onSelectAlbum: (String?) -> Unit,
    access: MediaAccess,
    onRequestAccess: () -> Unit,
    castState: Int,
    castingTo: String?,
    castingPhoto: Photo?,
    hiddenPhotoId: Long?,
    gridState: LazyGridState,
    onOpen: (photoId: Long) -> Unit,
    onOpenCasting: () -> Unit,
) {
    val castingPhotoId = castingPhoto?.id
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            access == MediaAccess.None -> EmptyState(
                text = "CastPic needs access to your photos and videos to show them here and on your TV.",
                action = "Allow access",
                onAction = onRequestAccess,
            )
            entries.loaded && entries.entries.isEmpty() -> EmptyState(text = "No photos here yet")
            else -> {
                val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                // Nothing until the first query lands, then the grid fades in rather than popping.
                val gridAlpha by animateFloatAsState(if (entries.loaded) 1f else 0f, tween(180), label = "gridIn")
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 88.dp),
                    contentPadding = PaddingValues(
                        top = status + TopBarHeight,
                        bottom = nav + CastBarSpace,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = gridAlpha },
                ) {
                    if (access == MediaAccess.Partial) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "partial") {
                            TextButton(onClick = onRequestAccess, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text("Showing items you picked. Change selection")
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
                                onClick = { onOpen(entry.photo.id) },
                            )
                        }
                    }
                }
                val leadingItems = if (access == MediaAccess.Partial) 1 else 0
                FastScroller(
                    gridState = gridState,
                    itemCount = entries.entries.size,
                    labelAt = { gridIndex ->
                        val list = entries.entries
                        list.getOrNull((gridIndex - leadingItems).coerceIn(0, (list.size - 1).coerceAtLeast(0)))?.label.orEmpty()
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = status + TopBarHeight + 8.dp, bottom = nav + CastBarSpace + 8.dp),
                )
            }
        }

        TopBar(albums, selectedAlbum, onSelectAlbum)

        CastBar(
            castState = castState,
            deviceName = castingTo,
            photo = castingPhoto,
            onOpenPhoto = onOpenCasting,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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
        var about by remember { mutableStateOf(false) }
        IconButton(onClick = { about = true }, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = "About CastPic", tint = Color.White)
        }
        if (about) AboutSheet(onDismiss = { about = false })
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
    onClick: () -> Unit,
) {
    val thumb = remember(photo.id) { MediaThumb(photo.id, photo.uri) }
    Box(
        Modifier
            .aspectRatio(1f)
            .background(Color(0xFF1A1A1A))
            .clickable(onClick = onClick),
    ) {
        // Kept composed while hidden (just invisible) so it reappears on the exact frame the
        // closing animation lands, without a blank frame while the image reloads.
        AsyncImage(
            model = thumb,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (hidden) 0f else 1f },
        )
        if (!hidden) {
            if (photo.isVideo) VideoBadge(photo.durationMs, Modifier.align(Alignment.BottomEnd))
            if (onTv) {
                Box(Modifier.fillMaxSize().border(3.dp, Accent))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .background(Accent, CircleShape),
                ) {
                    Icon(painterResource(R.drawable.ic_cast), contentDescription = "On TV", tint = OnAccent, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun VideoBadge(durationMs: Long, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(start = 2.dp, end = 5.dp, top = 1.dp, bottom = 1.dp),
    ) {
        Icon(painterResource(R.drawable.ic_play), contentDescription = "Video", tint = Color.White, modifier = Modifier.size(14.dp))
        Text(formatDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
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
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                modifier = Modifier.padding(top = 24.dp),
            ) { Text(action) }
        }
    }
}
