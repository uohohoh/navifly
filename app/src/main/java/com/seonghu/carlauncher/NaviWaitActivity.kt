package com.seonghu.carlauncher

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class NaviWaitActivity : AppCompatActivity() {

    private lateinit var tvWaitTitle: TextView
    private lateinit var tvWaitSub: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioPool = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("m300s_helper_prefs", Context.MODE_PRIVATE) }
    private var launched = false
    private val startMs = SystemClock.elapsedRealtime()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_navi_wait)

        tvWaitTitle = findViewById(R.id.tvWaitTitle)
        tvWaitSub = findViewById(R.id.tvWaitSub)

        findViewById<View>(R.id.btnForceNavi).setOnClickListener { launchNow() }
        findViewById<View>(R.id.btnCancelWait).setOnClickListener {
            launched = true
            finish()
        }

        waitForInternet()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        ioPool.shutdownNow()
    }

    private fun waitForInternet() {
        val needWifi = prefs.getBoolean("require_wifi", true)
        ioPool.execute {
            while (!isFinishing && !isDestroyed && !launched) {
                val ok = isInternetReachable(needWifi)
                val elapsed = (SystemClock.elapsedRealtime() - startMs) / 1000
                if (ok) {
                    val extraSec = prefs.getInt("extra_delay_sec", 2)
                    mainHandler.post {
                        tvWaitTitle.text = if (needWifi) "와이파이 연결 확인됨!" else "인터넷 연결 확인됨!"
                        tvWaitSub.text = if (extraSec > 0) "${extraSec}초 뒤 내비를 실행합니다..." else "내비를 실행합니다..."
                    }
                    if (extraSec > 0) Thread.sleep(extraSec * 1000L)
                    mainHandler.post { launchNow() }
                    return@execute
                }
                mainHandler.post {
                    tvWaitSub.text = if (needWifi) {
                        "폰 핫스팟(Wi-Fi) 연결 대기 중... (${elapsed}s)"
                    } else {
                        "인터넷 연결 대기 중... (${elapsed}s)"
                    }
                }
                if (elapsed >= 45) {
                    mainHandler.post {
                        tvWaitTitle.text = "연결 대기 시간 초과"
                        tvWaitSub.text = "현재 상태로 내비를 실행합니다."
                        launchNow()
                    }
                    return@execute
                }
                Thread.sleep(700L)
            }
        }
    }

    private fun isInternetReachable(needWifi: Boolean): Boolean {
        if (needWifi) {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return false
        }
        return try {
            val conn = (URL("https://connectivitycheck.gstatic.com/generate_204").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 900
                useCaches = false
                instanceFollowRedirects = false
                requestMethod = "GET"
            }
            val code = conn.responseCode
            conn.disconnect()
            code == 204
        } catch (_: Exception) {
            false
        }
    }

    private fun wakeYtMusicIfEnabled() {
        if (!prefs.getBoolean("wake_music", true)) return
        val pkgs = listOf(
            "app.revanced.android.apps.youtube.music",
            "com.google.android.apps.youtube.music"
        )
        for (p in pkgs) {
            if (packageManager.getLaunchIntentForPackage(p) != null) {
                val playSearch = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(p)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    putExtra(SearchManager.QUERY, "")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                try {
                    startActivity(playSearch)
                } catch (_: Exception) {
                }
                return
            }
        }
    }

    private fun launchNow() {
        if (launched) return
        launched = true
        wakeYtMusicIfEnabled()

        val key = prefs.getString("default_navi", "navermap") ?: "navermap"
        val (pkgs, label) = when (key) {
            "tmap" -> listOf("com.skt.tmap.ku", "com.skt.tmap.ku.tmap") to "티맵"
            "kakaomap" -> listOf("net.daum.android.map") to "카카오맵"
            "kakaonavi" -> listOf("com.locnall.KimGiSa") to "카카오내비"
            else -> listOf("com.nhn.android.nmap") to "네이버지도"
        }
        var intent: Intent? = null
        for (p in pkgs) {
            intent = packageManager.getLaunchIntentForPackage(p)
            if (intent != null) break
        }
        if (intent == null) {
            Toast.makeText(this, "$label 앱을 찾을 수 없어", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mainHandler.postDelayed({
            try {
                startActivity(intent)
            } catch (_: Exception) {
            }
            finish()
        }, if (prefs.getBoolean("wake_music", true)) 700L else 0L)
    }
}
