package cz.musicsquare

import android.app.Application

class MusicSquareApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        L10n.context = this
        container = AppContainer(this)
    }
}
