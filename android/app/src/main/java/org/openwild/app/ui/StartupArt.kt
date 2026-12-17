package org.openwild.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openwild.app.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Opening and home artwork, decoded off the main thread and kept for the life of the process.
 * The opening uses a smaller copy of the forest artwork plus a pre-blurred backdrop, so the first
 * screen does not decode the full image twice or blur it on the GPU while starting.
 */
object StartupArt {
    private val cache = ConcurrentHashMap<Int, ImageBitmap>()

    fun decodeIfReady(@DrawableRes id: Int): ImageBitmap? = cache[id]

    fun decode(context: Context, @DrawableRes id: Int): ImageBitmap? = cache[id] ?: runCatching {
        BitmapFactory.decodeResource(context.applicationContext.resources, id)?.asImageBitmap()
    }.getOrNull()?.also { cache[id] = it }

    /** Called from a background thread at process start. */
    fun preload(context: Context) {
        decode(context, R.drawable.landing_forest_blur)
        decode(context, R.drawable.landing_forest_splash)
    }
}

/** The artwork if it is decoded already, otherwise null while it loads in the background. */
@Composable
fun rememberArt(@DrawableRes id: Int): ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val art by produceState(StartupArt.decodeIfReady(id), id) {
        if (value == null) value = withContext(Dispatchers.IO) { StartupArt.decode(context, id) }
    }
    return art
}
