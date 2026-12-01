package io.github.lingchen561.metronome.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.lingchen561.metronome.MainActivity
import io.github.lingchen561.metronome.R
import io.github.lingchen561.metronome.audio.MetronomeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 节拍器前台服务。
 *
 * 它自己不打拍，只干三件事：
 *   1. 向系统申请"前台服务"身份 —— 这样锁屏、切到别的 App、清后台都不会被干掉；
 *   2. 挂一条常驻通知 —— 显示当前 BPM，并提供"停止"按钮；
 *   3. 生命周期管理 —— 服务销毁时把音频引擎一起停掉，不留后台漏音。
 *
 * 音频本身由 [MetronomeEngine] 在独立线程里跑，UI 与服务都只是它的外壳。
 */
class MetronomeService : Service() {

    companion object {
        /** 通知栏"停止"按钮触发这个 action */
        const val ACTION_STOP = "io.github.lingchen561.metronome.action.STOP"

        private const val CHANNEL_ID = "metronome_playback"
        private const val NOTIFICATION_ID = 1001
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()
        // Android 8+ 要求 startForeground 必须在服务创建后 5 秒内调用
        goForeground(MetronomeEngine.state.value.bpm)

        // 真正启动发声
        MetronomeEngine.start(this)

        // 引擎停下（用户点停止 / 来电打断）→ 服务跟着退出
        scope.launch {
            MetronomeEngine.state
                .map { it.playing }
                .distinctUntilChanged()
                .collect { playing -> if (!playing) stopSelf() }
        }

        // BPM 变化时刷新通知文案（只在数值真的变了才刷，避免每拍都发通知）
        scope.launch {
            MetronomeEngine.state
                .map { it.bpm }
                .distinctUntilChanged()
                .collect { bpm ->
                    if (MetronomeEngine.state.value.playing) {
                        notificationManager()?.notify(NOTIFICATION_ID, buildNotification(bpm))
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MetronomeEngine.stop()
            stopSelf()
        }
        // START_NOT_STICKY：被系统杀掉后不要自动重启（重启也不会接着打拍，没意义）
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        MetronomeEngine.stop()
        scope.cancel()
        super.onDestroy()
    }

    // ==================== 通知 ====================

    private fun goForeground(bpm: Int) {
        val notification = buildNotification(bpm)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ 必须声明前台服务类型，否则系统会直接抛异常
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(bpm: Int): Notification {
        // 点通知主体 → 回 App
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 点"停止" → 回到本服务并带上 ACTION_STOP
        val stopAction = PendingIntent.getService(
            this,
            1,
            Intent(this, MetronomeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_metronome)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text, bpm))
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.action_stop), stopAction)
            .setOngoing(true)              // 不可滑动清除
            .setOnlyAlertOnce(true)        // 更新时不再响铃/震动
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = notificationManager() ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW // LOW：不出声、不弹横幅，只安静地待在那
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun notificationManager(): NotificationManager? =
        getSystemService(NotificationManager::class.java)
}
