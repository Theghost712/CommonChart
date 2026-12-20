package com.example.commonground.calls

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.commonground.MainActivity
import com.example.commonground.R
import com.example.commonground.core.AppVisibility
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val TAG = "CallBackground"

/**
 * Follows the call state and does what a phone call needs outside the call screen:
 * - rings and vibrates while a one-to-one call is incoming,
 * - shows an incoming-call notification (full screen when allowed) while the app isn't on screen,
 * - keeps an ongoing call (one-to-one or group) in a foreground service, so Android keeps the
 *   microphone and camera on when the user switches apps.
 */
object CallSync {
    private var started = false
    private var serviceRunning = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        CallNotifications.ensureChannels(app)
        scope.launch {
            combine(CallManager.state, GroupCallManager.state, AppVisibility.visible) { one, group, visible ->
                Triple(one, group, visible)
            }.collect { (one, group, visible) ->
                apply(app, one, group, visible)
            }
        }
    }

    private fun apply(
        context: Context,
        one: CallManager.CallState,
        group: GroupCallManager.State,
        visible: Boolean
    ) {
        val incoming = one.phase == CallManager.Phase.INCOMING
        if (incoming) Ringer.start(context) else Ringer.stop(context)

        if (incoming && !visible) {
            CallNotifications.showIncoming(context, one.peerName, one.call?.kind == "video")
        } else {
            CallNotifications.cancelIncoming(context)
        }

        val oneActive = one.phase == CallManager.Phase.OUTGOING ||
            one.phase == CallManager.Phase.CONNECTING ||
            one.phase == CallManager.Phase.IN_CALL
        val groupActive = group.phase == GroupCallManager.Phase.IN_CALL
        if ((oneActive || groupActive) && !serviceRunning) {
            serviceRunning = true
            val intent = Intent(context, CallService::class.java)
                .putExtra(CallService.EXTRA_VIDEO, oneActive && one.video)
                .putExtra(CallService.EXTRA_GROUP, !oneActive && groupActive)
                .putExtra(CallService.EXTRA_TITLE, if (oneActive) one.peerName else "")
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Android refused a background start; the call still works while the app is open.
                Log.w(TAG, "Could not start the call service", e)
                serviceRunning = false
            }
        } else if (!oneActive && !groupActive && serviceRunning) {
            serviceRunning = false
            context.stopService(Intent(context, CallService::class.java))
        }
    }
}

/** Plays the phone's ringtone and vibrates, following the ringer mode (silent, vibrate or normal). */
object Ringer {
    private var ringtone: Ringtone? = null
    private var vibrating = false

    fun start(context: Context) {
        if (ringtone != null || vibrating) return
        val mode = context.getSystemService(AudioManager::class.java)?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            try {
                val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                    play()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Ringtone unavailable", e)
                ringtone = null
            }
        }
        if (mode != AudioManager.RINGER_MODE_SILENT) {
            val vibrator = vibrator(context)
            if (vibrator != null && vibrator.hasVibrator()) {
                val pattern = longArrayOf(0L, 800L, 800L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
                vibrating = true
            }
        }
    }

    fun stop(context: Context) {
        ringtone?.stop()
        ringtone = null
        if (vibrating) {
            vibrator(context)?.cancel()
            vibrating = false
        }
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
}

/** Notifications for calls: incoming (with Answer and Decline) and ongoing (with Hang up). */
object CallNotifications {
    private const val CHANNEL_INCOMING = "calls_incoming"
    private const val CHANNEL_ONGOING = "calls_ongoing"
    private const val INCOMING_ID = 7_001
    const val ONGOING_ID = 7_002

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            context.getString(R.string.call_channel_incoming),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            // The ringtone and vibration are played by [Ringer], so the channel itself stays quiet.
            setSound(null, null)
            enableVibration(false)
        }
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            context.getString(R.string.call_channel_ongoing),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(incoming)
        manager.createNotificationChannel(ongoing)
    }

    private fun openApp(context: Context, requestCode: Int): PendingIntent {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, CallActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun showIncoming(context: Context, name: String, video: Boolean) {
        val open = openApp(context, 1)
        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(name.ifBlank { context.getString(R.string.app_name) })
            .setContentText(if (video) t(R.string.incoming_video_call) else t(R.string.incoming_voice_call))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, t(R.string.decline), action(context, CallActionReceiver.ACTION_DECLINE, 2))
            .addAction(0, t(R.string.accept), open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(INCOMING_ID, notification)
        } catch (e: SecurityException) {
            // Notifications are off; the call still rings while the app is open.
        }
    }

    fun cancelIncoming(context: Context) {
        NotificationManagerCompat.from(context).cancel(INCOMING_ID)
    }

    fun ongoing(context: Context, title: String, group: Boolean): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(
                title.ifBlank { if (group) t(R.string.ongoing_group_call) else t(R.string.ongoing_call) }
            )
            .setContentText(t(R.string.call_tap_to_return))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(openApp(context, 3))
            .addAction(0, t(R.string.hang_up), action(context, CallActionReceiver.ACTION_HANG_UP, 4))
            .build()
}

/** Keeps an ongoing call running while the user is in another app. Started and stopped by [CallSync]. */
class CallService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val group = intent?.getBooleanExtra(EXTRA_GROUP, false) == true
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        CallNotifications.ensureChannels(this)
        val notification = CallNotifications.ongoing(this, title, group)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (video) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                startForeground(CallNotifications.ONGOING_ID, notification, type)
            } else {
                startForeground(CallNotifications.ONGOING_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Foreground start refused", e)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_VIDEO = "video"
        const val EXTRA_GROUP = "group"
        const val EXTRA_TITLE = "title"
    }
}

/** Decline and Hang up buttons on call notifications. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DECLINE -> CallManager.decline()
            ACTION_HANG_UP -> {
                if (CallManager.isBusy()) CallManager.hangUp()
                if (GroupCallManager.isBusy()) GroupCallManager.hangUp()
            }
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.example.commonground.CALL_DECLINE"
        const val ACTION_HANG_UP = "com.example.commonground.CALL_HANG_UP"
    }
}
