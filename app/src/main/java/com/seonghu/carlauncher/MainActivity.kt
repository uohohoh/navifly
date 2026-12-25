package com.seonghu.carlauncher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvMemInfo: TextView
    private lateinit var tvStorageInfo: TextView
    private lateinit var tvBoostResult: TextView
    private lateinit var tvSelectedNavi: TextView
    private lateinit var tvExtraDelay: TextView
    private lateinit var cbRequireWifi: CheckBox
    private lateinit var cbWakeMusic: CheckBox
    private lateinit var cbBootAuto: CheckBox

    private val prefs by lazy { getSharedPreferences("m300s_helper_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMemInfo = findViewById(R.id.tvMemInfo)
        tvStorageInfo = findViewById(R.id.tvStorageInfo)
        tvBoostResult = findViewById(R.id.tvBoostResult)
        tvSelectedNavi = findViewById(R.id.tvSelectedNavi)
        tvExtraDelay = findViewById(R.id.tvExtraDelay)
        cbRequireWifi = findViewById(R.id.cbRequireWifi)
        cbWakeMusic = findViewById(R.id.cbWakeMusic)
        cbBootAuto = findViewById(R.id.cbBootAuto)

        cbRequireWifi.isChecked = prefs.getBoolean("require_wifi", true)
        cbWakeMusic.isChecked = prefs.getBoolean("wake_music", true)
        cbBootAuto.isChecked = prefs.getBoolean("boot_auto_run", false)

        cbRequireWifi.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("require_wifi", checked).apply()
        }
        cbWakeMusic.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("wake_music", checked).apply()
        }
        if (cbBootAuto.isChecked) syncSleepService(true)

        cbBootAuto.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("boot_auto_run", checked).apply()
            syncSleepService(checked)
            if (checked && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "부팅·슬립 자동실행을 위해 '다른 앱 위에 표시' 권한을 켜줘!", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        findViewById<View>(R.id.btnBoostRam).setOnClickListener { boostRam() }
        findViewById<View>(R.id.btnDevSettings).setOnClickListener {
            openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_SETTINGS)
        }
        findViewById<View>(R.id.btnStorageSettings).setOnClickListener {
            openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, Settings.ACTION_SETTINGS)
        }
        findViewById<View>(R.id.btnMusicTest).setOnClickListener {
            startActivity(Intent(this, MusicPlayActivity::class.java))
        }

        findViewById<View>(R.id.btnPickNaver).setOnClickListener { setNavi("navermap") }
        findViewById<View>(R.id.btnPickTmap).setOnClickListener { setNavi("tmap") }
        findViewById<View>(R.id.btnPickKakaoMap).setOnClickListener { setNavi("kakaomap") }
        findViewById<View>(R.id.btnPickKakaoNavi).setOnClickListener { setNavi("kakaonavi") }

        findViewById<View>(R.id.btnDelay0).setOnClickListener { setDelay(0) }
        findViewById<View>(R.id.btnDelay2).setOnClickListener { setDelay(2) }
        findViewById<View>(R.id.btnDelay5).setOnClickListener { setDelay(5) }

        findViewById<View>(R.id.btnTestWait).setOnClickListener {
            startActivity(Intent(this, NaviWaitActivity::class.java))
        }

        refreshStats()
        refreshNaviLabels()
    }

    override fun onResume() {
        super.onResume()
        refreshStats()
    }


    private fun syncSleepService(enable: Boolean) {
        val svc = Intent(this, SleepWatchService::class.java)
        try {
            if (enable) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    startForegroundService(svc)
                } else {
                    startService(svc)
                }
            } else {
                stopService(svc)
            }
        } catch (_: Exception) {
        }
    }

    private fun refreshStats() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availMb = mi.availMem / (1024 * 1024)
        val totalMb = mi.totalMem / (1024 * 1024)
        tvMemInfo.text = String.format(Locale.KOREA, "가용 RAM: %,d MB / %,d MB", availMb, totalMb)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
        tvStorageInfo.text = String.format(Locale.KOREA, "저장공간 여유: %.1f GB / %.1f GB", freeGb, totalGb)
    }

    private fun boostRam() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val before = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
        val protected = setOf(
            packageName,
            "com.nhn.android.nmap",
            "com.skt.tmap.ku",
            "net.daum.android.map",
            "com.locnall.KimGiSa",
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "com.google.android.apps.youtube.music",
            "app.revanced.android.apps.youtube.music"
        )
        var killed = 0
        val apps = packageManager.getInstalledApplications(0)
        for (app in apps) {
            if (app.packageName !in protected && !app.packageName.contains("dudu", ignoreCase = true)) {
                try {
                    am.killBackgroundProcesses(app.packageName)
                    killed++
                } catch (_: Exception) {
                }
            }
        }
        val after = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
        val freedMb = ((after - before) / (1024 * 1024)).coerceAtLeast(0L)
        refreshStats()
        tvBoostResult.text = "정리 완료! (${killed}개 앱 스캔 · +${freedMb}MB 확보)"
        Toast.makeText(this, "RAM 정리 완료 (+${freedMb}MB)", Toast.LENGTH_SHORT).show()
    }

    private fun openSettings(action: String, fallback: String) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun setNavi(key: String) {
        prefs.edit().putString("default_navi", key).apply()
        refreshNaviLabels()
    }

    private fun setDelay(sec: Int) {
        prefs.edit().putInt("extra_delay_sec", sec).apply()
        refreshNaviLabels()
    }

    private fun refreshNaviLabels() {
        val key = prefs.getString("default_navi", "navermap") ?: "navermap"
        val name = when (key) {
            "tmap" -> "티맵"
            "kakaomap" -> "카카오맵"
            "kakaonavi" -> "카카오내비"
            else -> "네이버지도"
        }
        val sec = prefs.getInt("extra_delay_sec", 2)
        tvSelectedNavi.text = "실행할 내비: $name"
        tvExtraDelay.text = "연결 확인 후 추가 대기: ${sec}초"
    }
}
