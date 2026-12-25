package com.seonghu.carlauncher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var tvClock: TextView
    private lateinit var tvNetBanner: TextView
    private lateinit var tvNaviBtn: TextView
    private lateinit var tvNaviSub: TextView
    private lateinit var ivYtIcon: ImageView
    private lateinit var ivNaviIcon: ImageView
    private lateinit var ivYtMusicIcon: ImageView
    private lateinit var cbAutoNavi: CheckBox
    private lateinit var cbAutoYt: CheckBox

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioPool = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("car_launcher_prefs", Context.MODE_PRIVATE) }

    private var netReady = false
    private var autoLaunchedThisSession = false
    private var checkingNet = false
    private val startMs = SystemClock.elapsedRealtime()

    private val clockRunnable = object : Runnable {
        override fun run() {
            tvClock.text = SimpleDateFormat("HH:mm", Locale.KOREA).format(Date())
            mainHandler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvClock = findViewById(R.id.tvClock)
        tvNetBanner = findViewById(R.id.tvNetBanner)
        tvNaviBtn = findViewById(R.id.tvNaviBtn)
        tvNaviSub = findViewById(R.id.tvNaviSub)
        ivYtIcon = findViewById(R.id.ivYtIcon)
        ivNaviIcon = findViewById(R.id.ivNaviIcon)
        ivYtMusicIcon = findViewById(R.id.ivYtMusicIcon)
        cbAutoNavi = findViewById(R.id.cbAutoNavi)
        cbAutoYt = findViewById(R.id.cbAutoYt)

        cbAutoNavi.isChecked = prefs.getBoolean("auto_navi", true)
        cbAutoYt.isChecked = prefs.getBoolean("auto_yt", false)

        cbAutoNavi.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("auto_navi", checked).apply()
        }
        cbAutoYt.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("auto_yt", checked).apply()
        }

        findViewById<View>(R.id.btnYouTube).setOnClickListener { launchYouTube(adjacent = false) }
        findViewById<View>(R.id.btnSplitBoth).setOnClickListener { launchBothSplit() }

        findViewById<View>(R.id.btnNaverMap).setOnClickListener {
            selectDefaultNavi("navermap")
            launchNaviByKey("navermap", waitIfOffline = false)
        }
        findViewById<View>(R.id.btnTmap).setOnClickListener {
            selectDefaultNavi("tmap")
            launchNaviByKey("tmap", waitIfOffline = false)
        }
        findViewById<View>(R.id.btnKakaoMap).setOnClickListener {
            selectDefaultNavi("kakaomap")
            launchNaviByKey("kakaomap", waitIfOffline = false)
        }
        findViewById<View>(R.id.btnLaunchNaviNow).setOnClickListener {
            val key = prefs.getString("default_navi", "navermap") ?: "navermap"
            launchNaviByKey(key, waitIfOffline = !netReady)
        }

        val openYtMusic = {
            launchFirstInstalled(
                listOf("app.revanced.android.apps.youtube.music", "com.google.android.apps.youtube.music"),
                "유튜브 뮤직"
            )
        }
        findViewById<View>(R.id.btnYtMusic).setOnClickListener { openYtMusic() }
        findViewById<View>(R.id.btnPrev).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        findViewById<View>(R.id.btnPlayPause).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        findViewById<View>(R.id.btnNext).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }

        loadAppIcons()
        mainHandler.post(clockRunnable)
        startNetworkWatcher()
    }

    private fun selectDefaultNavi(key: String) {
        prefs.edit().putString("default_navi", key).apply()
        loadAppIcons()
    }

    private fun loadAppIcons() {
        setIconFromPkgs(ivYtIcon, listOf("app.revanced.android.youtube", "com.google.android.youtube"))
        val defKey = prefs.getString("default_navi", "navermap") ?: "navermap"
        setIconFromPkgs(ivNaviIcon, naviPackages(defKey))
        setIconFromPkgs(
            ivYtMusicIcon,
            listOf("app.revanced.android.apps.youtube.music", "com.google.android.apps.youtube.music")
        )
    }

    private fun setIconFromPkgs(view: ImageView, pkgs: List<String>) {
        for (p in pkgs) {
            try {
                val d = packageManager.getApplicationIcon(p)
                view.setImageDrawable(d)
                return
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        ioPool.shutdownNow()
    }

    private fun startNetworkWatcher() {
        if (checkingNet) return
        checkingNet = true
        ioPool.execute {
            while (!isFinishing && !isDestroyed) {
                val ok = isInternetReachable()
                mainHandler.post {
                    netReady = ok
                    val defKey = prefs.getString("default_navi", "navermap") ?: "navermap"
                    val defName = naviDisplayName(defKey)
                    tvNaviBtn.text = "$defName 실행"
                    if (ok) {
                        tvNetBanner.text = "● 인터넷 연결됨"
                        tvNetBanner.setTextColor(0xFF34D399.toInt())
                        tvNaviSub.text = "연결 확인됨 · 바로 실행 가능"
                        if (!autoLaunchedThisSession && cbAutoNavi.isChecked) {
                            autoLaunchedThisSession = true
                            if (cbAutoYt.isChecked) {
                                launchBothSplit()
                            } else {
                                launchNaviByKey(defKey, waitIfOffline = false)
                            }
                        }
                    } else {
                        val elapsed = (SystemClock.elapsedRealtime() - startMs) / 1000
                        tvNetBanner.text = "● 인터넷 연결 대기 (${elapsed}s)"
                        tvNetBanner.setTextColor(0xFFFBBF24.toInt())
                        tvNaviSub.text = "연결 대기 중 (누르면 바로 실행)"
                    }
                }
                Thread.sleep(if (ok) 4000L else 600L)
            }
        }
    }

    private fun isInternetReachable(): Boolean {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                return true
            }
        } catch (_: Exception) {
        }
        try {
            val conn = (URL("https://connectivitycheck.gstatic.com/generate_204").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 900
                useCaches = false
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..399) return true
        } catch (_: Exception) {
        }
        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("1.1.1.1", 53), 700)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun naviDisplayName(key: String): String = when (key) {
        "tmap" -> "티맵"
        "kakaomap" -> "카카오맵"
        else -> "네이버지도"
    }

    private fun naviPackages(key: String): List<String> = when (key) {
        "tmap" -> listOf("com.skt.tmap.ku", "com.skt.tmap.ku.tmap")
        "kakaomap" -> listOf("net.daum.android.map")
        else -> listOf("com.nhn.android.nmap")
    }

    private fun launchNaviByKey(key: String, waitIfOffline: Boolean) {
        if (waitIfOffline && !netReady) {
            Toast.makeText(this, "인터넷 연결되면 바로 실행할게!", Toast.LENGTH_SHORT).show()
            cbAutoNavi.isChecked = true
            autoLaunchedThisSession = false
            return
        }
        launchFirstInstalled(naviPackages(key), naviDisplayName(key))
    }

    private fun launchYouTube(adjacent: Boolean) {
        val pkgs = listOf("app.revanced.android.youtube", "com.google.android.youtube")
        val intent = findLaunchIntent(pkgs)
        if (intent == null) {
            Toast.makeText(this, "유튜브 앱을 찾을 수 없어", Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (adjacent) {
            intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        }
        val opts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                val dm = resources.displayMetrics
                val w = (dm.widthPixels * 60) / 100
                val h = (w * 9) / 16
                val top = ((dm.heightPixels - h) / 2).coerceAtLeast(0)
                ActivityOptions.makeBasic().setLaunchBounds(Rect(0, top, w, top + h)).toBundle()
            } catch (_: Exception) {
                null
            }
        } else null
        startActivity(intent, opts)
    }

    private fun launchBothSplit() {
        val defKey = prefs.getString("default_navi", "navermap") ?: "navermap"
        launchFirstInstalled(naviPackages(defKey), naviDisplayName(defKey))
        mainHandler.postDelayed({ launchYouTube(adjacent = true) }, 450L)
    }

    private fun findLaunchIntent(pkgs: List<String>): Intent? {
        for (p in pkgs) {
            val i = packageManager.getLaunchIntentForPackage(p)
            if (i != null) return i
        }
        return null
    }

    private fun launchFirstInstalled(pkgs: List<String>, label: String) {
        val intent = findLaunchIntent(pkgs)
        if (intent == null) {
            Toast.makeText(this, "$label 앱이 설치되어 있지 않아", Toast.LENGTH_SHORT).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun sendMediaKey(keyCode: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
