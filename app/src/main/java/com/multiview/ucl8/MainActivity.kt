package com.multiview.ucl8

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class MainActivity : AppCompatActivity() {

    private val players = mutableListOf<ExoPlayer>()
    private lateinit var playerViews: List<PlayerView>
    private lateinit var gridContainer: GridLayout
    private lateinit var fullScreenContainer: FrameLayout
    private lateinit var fullScreenPlayerView: PlayerView
    private lateinit var btnEditUrls: Button
    private lateinit var btnQuality: Button
    private var activeIndex = -1

    // روابط تجريبية افتراضية يمكنك تعديلها من داخل التطبيق مباشرة
    private val defaultUrls = listOf(
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev",
        "https://mux.dev"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        gridContainer = findViewById(R.id.gridContainer)
        fullScreenContainer = findViewById(R.id.fullScreenContainer)
        fullScreenPlayerView = findViewById(R.id.fullScreenPlayerView)
        btnEditUrls = findViewById(R.id.btnEditUrls)
        btnQuality = findViewById(R.id.btnQuality)

        playerViews = listOf(
            findViewById(R.id.pv1), findViewById(R.id.pv2),
            findViewById(R.id.pv3), findViewById(R.id.pv4),
            findViewById(R.id.pv5), findViewById(R.id.pv6),
            findViewById(R.id.pv7), findViewById(R.id.pv8)
        )

        initPlayers()

        findViewById<Button>(R.id.btnBackGrid).setOnClickListener { exitFullScreen() }
        btnEditUrls.setOnClickListener { showUrlEditorDialog() }
        btnQuality.setOnClickListener { showQualityDialog() }
    }

    private fun getSavedUrls(): List<String> {
        val prefs = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE)
        return (0..7).map { prefs.getString("url_$it", defaultUrls[it]) ?: defaultUrls[it] }
    }

    private fun initPlayers() {
        players.forEach { it.release() }
        players.clear()
        val urls = getSavedUrls()

        for (i in 0..7) {
            val player = ExoPlayer.Builder(this).build()
            setQuality(player, 640, 360) // دقة منخفضة للشاشات الصغيرة لتجنب التقطيع
            player.volume = if (i == 0) 1f else 0f

            if (urls[i].isNotBlank()) {
                player.setMediaItem(MediaItem.fromUri(urls[i].trim()))
                player.prepare()
                player.play()
            }

            playerViews[i].player = player
            playerViews[i].useController = false
            playerViews[i].setOnClickListener { enterFullScreen(i) }
            players.add(player)
        }
    }

    private fun enterFullScreen(index: Int) {
        activeIndex = index
        gridContainer.visibility = View.GONE
        btnEditUrls.visibility = View.GONE
        fullScreenContainer.visibility = View.VISIBLE

        playerViews[index].player = null
        fullScreenPlayerView.player = players[index]
        setQuality(players[index], 1920, 1080) // رفع الجودة تلقائياً عند التكبير
        btnQuality.text = "الدقة: 1080p"

        players.forEachIndexed { i, p -> p.volume = if (i == index) 1f else 0f }
    }

    private fun exitFullScreen() {
        if (activeIndex != -1) {
            val player = players[activeIndex]
            fullScreenPlayerView.player = null
            playerViews[activeIndex].player = player
            setQuality(player, 640, 360) // إعادة خفض الجودة عند التصغير

            fullScreenContainer.visibility = View.GONE
            gridContainer.visibility = View.VISIBLE
            btnEditUrls.visibility = View.VISIBLE
            activeIndex = -1
        }
    }

    private fun showQualityDialog() {
        if (activeIndex == -1) return
        val options = arrayOf("1080p (عالية)", "720p (متوسطة)", "480p (منخفضة)", "360p (توفير البيانات)")
        AlertDialog.Builder(this)
            .setTitle("اختر دقة البث")
            .setItems(options) { _, which ->
                val player = players[activeIndex]
                when (which) {
                    0 -> { setQuality(player, 1920, 1080); btnQuality.text = "الدقة: 1080p" }
                    1 -> { setQuality(player, 1280, 720); btnQuality.text = "الدقة: 720p" }
                    2 -> { setQuality(player, 854, 480); btnQuality.text = "الدقة: 480p" }
                    3 -> { setQuality(player, 640, 360); btnQuality.text = "الدقة: 360p" }
                }
            }.show()
    }

    private fun showUrlEditorDialog() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        val currentUrls = getSavedUrls()
        val inputs = (0..7).map { i ->
            EditText(this).apply {
                hint = "رابط الشاشة ${i + 1} (m3u8)"
                setText(currentUrls[i])
                layout.addView(this)
            }
        }
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("تعديل روابط المباريات الـ 8")
            .setView(scroll)
            .setPositiveButton("حفظ وتشغيل") { _, _ ->
                val prefs = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit()
                inputs.forEachIndexed { i, edit -> prefs.putString("url_$i", edit.text.toString()) }
                prefs.apply()
                initPlayers()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun setQuality(player: ExoPlayer, w: Int, h: Int) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon().setMaxVideoSize(w, h).build()
    }

    override fun onDestroy() {
        super.onDestroy()
        players.forEach { it.release() }
    }
}
