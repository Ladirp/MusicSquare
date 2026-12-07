package cz.musicsquare

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import cz.musicsquare.ui.art.AlbumArtFetcher

class MusicSquareApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        L10n.context = this
        container = AppContainer(this)
    }

    /** Coil s vlastním načítáním obalů alb (viz AlbumArtFetcher). */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(AlbumArtFetcher.Factory()) }
            .crossfade(true)
            .build()
}
