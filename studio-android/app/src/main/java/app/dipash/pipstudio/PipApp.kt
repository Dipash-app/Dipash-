package app.dipash.pipstudio

import android.app.Application

class PipApp : Application() {
    lateinit var studio: Studio; private set

    override fun onCreate() {
        super.onCreate()
        studio = Studio(this)
    }
}
