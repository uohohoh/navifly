package com.seonghu.carlauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.SystemClock

class SleepWatchService : Service() {

    private var screenOffElapsedMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffElapsedMs = SystemClock.elapsedRealtime()
                }
                Intent.ACTION_SCREEN_ON -> {
                    val prefs = getSharedPreferences("m300s_helper_prefs", Context.MODE_PRIVATE)
                    if (!prefs.getBoolean("boot_auto_run", false)) return
                    val offDuration = if (screenOffElapsedMs > 0L) {
                        SystemClock.elapsedRealtime() - screenOffElapsedMs
                    } else {
                        0L
                    }
                    // Trigger only when waking from actual sleep (>= 15 seconds off)
                    if (offDuration >= 15_000L) {
                        screenOffElapsedMs = 0L
                        val i = Intent(context, NaviWaitActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            startActivity(i)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNotif()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotif() {
        val channelId = "m300s_sleep_watch"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(channelId, "M300S 슬립 감지", NotificationManager.IMPORTANCE_MIN)
            nm.createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("M300S 도우미 대기 중")
            .setContentText("슬립 복귀 시 네비·뮤직 자동 실행")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(1001, notif)
    }
}
