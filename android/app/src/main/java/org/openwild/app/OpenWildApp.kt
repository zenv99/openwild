package org.openwild.app

import android.app.Application
import org.openwild.app.data.ReviewStore
import org.openwild.app.ml.Embedder
import org.openwild.app.pack.PackManager
import org.openwild.app.ui.StartupArt

class OpenWildApp : Application() {
    val embedder: Embedder? by lazy { Embedder.loadOrNull(this) }
    val packs: PackManager by lazy { PackManager(this) }
    val reviews: ReviewStore by lazy { ReviewStore(this) }

    override fun onCreate() {
        super.onCreate()
        // Decode the opening artwork while the first frame is being prepared, not on the main thread.
        Thread({ runCatching { StartupArt.preload(this) } }, "openwild-art").apply { priority = Thread.NORM_PRIORITY + 1 }.start()
    }
}
