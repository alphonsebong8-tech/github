package app.podcasts

import android.app.Application
import app.podcasts.data.Covers
import app.podcasts.data.Library
import app.podcasts.data.Prefs
import app.podcasts.isolate.Transfers

class PodcastsApp : Application() {
    lateinit var library: Library
        private set
    lateinit var covers: Covers
        private set
    lateinit var prefs: Prefs
        private set
    lateinit var transfers: Transfers
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        library = Library(this)
        covers = Covers(this, library)
        transfers = Transfers(this, library)
    }
}
