package com.seonghu.carlauncher

import android.app.ActivityOptions
import android.app.AlertDialog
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
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var tvClock: TextView
    private lateinit var tvNetStatus: TextView
    private lateinit var tvNetBanner: TextView
    private lateinit var btnLaunchNaviNow: Button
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
        tvNetStatus = findViewById(R.id.tvNetStatus)
        tvNetBanner = findViewById(R.id.tvNetBanner)
        btnLaunchNaviNow = findViewById(R.id.btnLaunchNaviNow)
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

        findViewById<Button>(R.id.btnYouTube).setOnClickListener { launchYouTube(adjacent = false) }
        findViewById<Button>(R.id.btnSplitBoth).setOnClickListener { launchBothSplit() }

        findViewById<Button>(R.id.btnNaverMap).setOnClickListener {
            prefs.edit().putString("default_navi", "navermap").apply()
            launchNaviByKey("navermap", waitIfOffline = false)
        }
        findViewById<Button>(R.id.btnTmap).setOnClickListener {
            prefs.edit().putString("default_navi", "tmap").apply()
            launchNaviByKey("tmap", waitIfOffline = false)
        }
        findViewById<Button>(R.id.btnKakaoMap).setOnClickListener {
            prefs.edit().putString("default_navi", "kakaomap").apply()
            launchNaviByKey("kakaomap", waitIfOffline = false)
        }
        btnLaunchNaviNow.setOnClickListener {
            val key = prefs.getString("default_navi", "navermap") ?: "navermap"
            launchNaviByKey(key, waitIfOffline = !netReady)
        }

        val openYtMusic = {
            launchFirstInstalled(
                listOf(
                    "com.google.android.apps.youtube.music",
                    "app.revanced.android.apps.youtube.music"
                ),
                "유튜브 뮤직"
            )
        }
        findViewById<Button>(R.id.btnYtMusic).setOnClickListener { openYtMusic() }
        findViewById<Button>(R.id.btnPrev).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        findViewById<Button>(R.id.btnPlayPause).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        findViewById<Button>(R.id.btnNext).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }

        // Bottom Dock Controls
        findViewById<Button>(R.id.dockBack).setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        findViewById<Button>(R.id.dockHome).setOnClickListener {
            Toast.makeText(this, "홈 화면이야", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.dockApps).setOnClickListener { showAllAppsDialog() }
        findViewById<Button>(R.id.dockPlay).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        findViewById<Button>(R.id.dockNaver).setOnClickListener {
            val key = prefs.getString("default_navi", "navermap") ?: "navermap"
            launchNaviByKey(key, waitIfOffline = false)
        }
        findViewById<Button>(R.id.dockYouTube).setOnClickListener { launchYouTube(adjacent = false) }
        findViewById<Button>(R.id.dockYtMusic).setOnClickListener { openYtMusic() }
        findViewById<Button>(R.id.dockChrome).setOnClickListener {
            launchFirstInstalled(listOf("com.android.chrome"), "크롬")
        }
        findViewById<Button>(R.id.dockSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        mainHandler.post(clockRunnable)
        startNetworkWatcher()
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
                    if (ok) {
                        tvNetStatus.text = "🟢"
                        tvNetBanner.text = "🟢 인터넷 연결됨"
                        tvNetBanner.setTextColor(0xFF34D399.toInt())
                        btnLaunchNaviNow.text = "🧭 $defName 실행 (연결됨)"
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
                        tvNetStatus.text = "🟡"
                        tvNetBanner.text = "🟡 인터넷 연결 대기 중... (${elapsed}s)"
                        tvNetBanner.setTextColor(0xFFFBBF24.toInt())
                        btnLaunchNaviNow.text = "🧭 $defName 대기 중 (누르면 바로 실행)"
                    }
                }
                Thread.sleep(if (ok) 4000L else 600L)
            }
        }
    }

    private fun isInternetReachable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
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

    private fun showAllAppsDialog() {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.KOREA) }
        val names = apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("전체 앱")
            .setItems(names) { _, which ->
                val pkg = apps[which].activityInfo.packageName
                packageManager.getLaunchIntentForPackage(pkg)?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(it)
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }
}
