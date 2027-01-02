package app.secure.browser

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference

/** The browser remains the player. This service has no URLs, cookies or second audio source. */
class PlaybackService : Service() {
    companion object {
        private const val CHANNEL="playback"
        private const val NOTICE=12
        private var target=WeakReference<Page>(null)

        fun keep(context:BrowserActivity,page:Page):Boolean {
            if(!context.normal || !context.background || context.current!==page || !page.audible)return false
            if(target.get()===page)return true
            target=WeakReference(page)
            return runCatching {
                context.startForegroundService(Intent(context,PlaybackService::class.java))!=null
            }.getOrDefault(false).also { if(!it)target.clear() }
        }
        fun release(context:Context,page:Page) {
            if(target.get()!==page)return
            target.clear()
            context.stopService(Intent(context,PlaybackService::class.java))
        }
    }
    private lateinit var session:MediaSession
    private val output=object:BroadcastReceiver(){
        override fun onReceive(c:Context,i:Intent) {
            if(i.action==AudioManager.ACTION_AUDIO_BECOMING_NOISY)pause()
        }
    }
    private fun pause() {
        target.get()?.pauseMedia()
        target.clear()
        stopSelf()
    }
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"Background playback",NotificationManager.IMPORTANCE_LOW))
        session=MediaSession(this,"Secure browser").apply {
            setCallback(object:MediaSession.Callback(){
                override fun onPause()=pause()
                override fun onStop()=pause()
            })
            setPlaybackState(PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY_PAUSE)
                .setState(PlaybackState.STATE_PLAYING,PlaybackState.PLAYBACK_POSITION_UNKNOWN,1f).build())
            isActive=true
        }
        ContextCompat.registerReceiver(this,output,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int {
        val open=PendingIntent.getActivity(this,NOTICE,Intent(this,MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,NOTICE,Intent(this,PlaybackService::class.java).setAction("pause"),
            PendingIntent.FLAG_IMMUTABLE)
        val notice=Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Secure").setContentText("Playing in background")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,
                android.R.drawable.ic_media_pause),"Pause",stop).build())
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0))
            .build()
        startForeground(NOTICE,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if(i?.action=="pause")pause()
        else if(target.get()?.audible!=true)stopSelf(id)
        return START_NOT_STICKY
    }
    override fun onTaskRemoved(rootIntent:Intent?) { pause() }
    override fun onDestroy() {
        unregisterReceiver(output)
        session.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
