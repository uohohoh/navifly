package com.seonghu.carlauncher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MusicPlayActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pkgs = listOf(
            "app.revanced.android.apps.youtube.music",
            "com.google.android.apps.youtube.music"
        )
        var launchIntent: Intent? = null
        var targetPkg: String? = null
        for (p in pkgs) {
            val i = packageManager.getLaunchIntentForPackage(p)
            if (i != null) {
                launchIntent = i
                targetPkg = p
                break
            }
        }
        if (launchIntent == null || targetPkg == null) {
            Toast.makeText(this, "유튜브 뮤직 앱을 찾을 수 없어", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        startActivity(launchIntent)

        // Send targeted media PLAY key after YT Music initializes
        handler.postDelayed({ sendPlayKey(targetPkg) }, 900L)
        handler.postDelayed({
            sendPlayKey(targetPkg)
            finish()
        }, 1800L)
    }

    private fun sendPlayKey(targetPkg: String) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))

        val mbDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setPackage(targetPkg)
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        }
        val mbUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setPackage(targetPkg)
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        }
        sendBroadcast(mbDown)
        sendBroadcast(mbUp)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}
