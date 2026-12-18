package com.castpic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.castpic.gallery.Photo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface GridEntry {
    data class Header(val title: String) : GridEntry
    data class Item(val index: Int, val photo: Photo) : GridEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    photos: List<Photo>,
    loaded: Boolean,
    albums: List<Pair<String, Int>>,
    selectedAlbum: String?,
    onSelectAlbum: (String?) -> Unit,
    access: MediaAccess,
    onRequestAccess: () -> Unit,
    castingTo: String?,
    onOpen: (index: Int) -> Unit,
) {
    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                title = {
                    AlbumPicker(albums, selectedAlbum, onSelectAlbum)
                },
                actions = { CastButton() },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (castingTo != null) {
                Text(
                    "Casting to $castingTo. Tap a photo to show it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            when {
                access == MediaAccess.None -> PermissionPrompt(onRequestAccess)
                loaded && photos.isEmpty() -> CentredMessage("No photos found")
                else -> {
                    if (access == MediaAccess.Partial) {
                        TextButton(onClick = onRequestAccess, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text("Showing selected photos only. Change")
                        }
                    }
                    PhotoGrid(photos, onOpen)
                }
            }
        }
    }
}

@Composable
private fun AlbumPicker(albums: List<Pair<String, Int>>, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(selected ?: "All photos", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose album", tint = Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All photos") }, onClick = { onSelect(null); open = false })
            albums.forEach { (name, count) ->
                DropdownMenuItem(text = { Text("$name ($count)") }, onClick = { onSelect(name); open = false })
            }
        }
    }
}

@Composable
private fun PhotoGrid(photos: List<Photo>, onOpen: (Int) -> Unit) {
    val entries = remember(photos) {
        val format = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        buildList {
            var lastTitle: String? = null
            photos.forEachIndexed { index, photo ->
                val title = format.format(Date(photo.takenAtMillis))
                if (title != lastTitle) {
                    add(GridEntry.Header(title))
                    lastTitle = title
                }
                add(GridEntry.Item(index, photo))
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 96.dp),
        contentPadding = PaddingValues(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(
            entries,
            key = { e -> if (e is GridEntry.Item) e.photo.id else "h:" + (e as GridEntry.Header).title },
            span = { e -> if (e is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
        ) { entry ->
            when (entry) {
                is GridEntry.Header -> Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
                )
                is GridEntry.Item -> AsyncImage(
                    model = entry.photo.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(Color(0xFF222222))
                        .clickable { onOpen(entry.index) },
                )
            }
        }
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "CastPic needs access to your photos to show them here and on your TV.",
            textAlign = TextAlign.Center,
            color = Color.White,
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 16.dp)) { Text("Allow access") }
    }
}

@Composable
private fun CentredMessage(text: String) {
    Box(Modifier.fillMaxWidth().fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Color.Gray)
    }
}
