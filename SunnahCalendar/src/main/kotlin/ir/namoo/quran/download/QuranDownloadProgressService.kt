package ir.namoo.quran.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

class QuranDownloadProgressService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        fun stop(context: Context) {
            context.stopService(Intent(context, QuranDownloadProgressService::class.java))
        }
    }
}

