package app.dipash.pipstudio.render

import android.app.Service
import android.content.Intent
import android.os.IBinder

class RenderService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
