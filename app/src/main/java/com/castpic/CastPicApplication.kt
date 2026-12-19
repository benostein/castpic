package com.castpic

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import com.castpic.gallery.MediaThumbFetcher
import com.castpic.gallery.MediaThumbKeyer

class CastPicApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(MediaThumbKeyer())
                add(MediaThumbFetcher.Factory())
                // Lets videos' still frames load like photos (viewer poster, open/close flight).
                add(VideoFrameDecoder.Factory())
            }
            // Thumbnails are ~0.6MB each as bitmaps; a big cache keeps several screens of the
            // grid warm. Full-size viewer images skip writing to it (see ViewerScreen).
            .memoryCache { MemoryCache.Builder().maxSizePercent(context as Context, 0.4).build() }
            .build()
}
