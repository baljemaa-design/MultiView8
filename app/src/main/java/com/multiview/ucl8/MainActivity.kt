package com.multiview.ucl8

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.net.URL

data class ChannelItem(val name: String, val url: String)

class MainActivity : AppCompatActivity() {
    private val players = mutableListOf<ExoPlayer>()
    private lateinit var playerViews: List<PlayerView>
    private lateinit var gridContainer: GridLayout
    private lateinit var fullScreenContainer: FrameLayout
    private lateinit var fullScreenPlayerView: PlayerView
    private lateinit var topControls: LinearLayout
    private lateinit var btnQuality: Button
    private var activeIndex = -1
    private var channelList = mutableListOf<ChannelItem>()
    private val defaultUrls = List(8) { "https://mux.dev" }

    private val pickM3uFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try {
                val content = contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() } ?: ""
                parseAndSaveM3u(content)
            } catch (e: Exception) {
                Toast.makeText(this, "خطأ: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        gridContainer = findViewById(R.id.gridContainer)
        fullScreenContainer = findViewById(R.id.fullScreenContainer)
        fullScreenPlayerView = findViewById(R.id.fullScreenPlayerView)
        topControls = findViewById(R.id.topControls)
        btnQuality = findViewById(R.id.btnQuality)
        playerViews = listOf(findViewById(R.id.pv1), findViewById(R.id.pv2), findViewById(R.id.pv3), findViewById(R.id.pv4), findViewById(R.id.pv5), findViewById(R.id.pv6), findViewById(R.id.pv7), findViewById(R.id.pv8))
        loadSavedM3u()
        initPlayers()
        findViewById<Button>(R.id.btnBackGrid).setOnClickListener { exitFullScreen() }
        findViewById<Button>(R.id.btnEditUrls).setOnClickListener { showUrlEditorDialog() }
        findViewById<Button>(R.id.btnM3uManager).setOnClickListener { showM3uMenuDialog() }
        btnQuality.setOnClickListener { showQualityDialog() }
    }

    private fun getSavedUrls(): List<String> {
        val prefs = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE)
        return (0..7).map { prefs.getString("url_$it", defaultUrls[it]) ?: defaultUrls[it] }
    }

    private fun saveSingleUrl(index: Int, url: String) {
        getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit().putString("url_$index", url).apply()
    }

    private fun initPlayers() {
        players.forEach { it.release() }
        players.clear()
        val urls = getSavedUrls()
        for (i in 0..7) {
            val player = ExoPlayer.Builder(this).build()
            setQuality(player, 640, 360)
            player.volume = if (i == 0) 1f else 0f
            if (urls[i].isNotBlank()) {
                player.setMediaItem(MediaItem.fromUri(urls[i].trim()))
                player.prepare()
                player.play()
            }
            playerViews[i].player = player
            playerViews[i].useController = false
            playerViews[i].setOnClickListener { enterFullScreen(i) }
            playerViews[i].setOnLongClickListener {
                if (channelList.isNotEmpty()) showChannelPickerForScreen(i) else showM3uMenuDialog()
                true
            }
            players.add(player)
        }
    }

    private fun showM3uMenuDialog() {
        val options = arrayOf("1. اختيار قناة (${channelList.size} قناة)", "2. رابط M3U مباشر", "3. ملف M3U من الهاتف")
        AlertDialog.Builder(this).setTitle("إدارة قائمة M3U").setItems(options) { _, w ->
            when (w) {
                0 -> if (channelList.isEmpty()) Toast.makeText(this, "القائمة فارغة!", Toast.LENGTH_SHORT).show() else showScreenSelectorDialog()
                1 -> showM3uUrlInputDialog()
                2 -> pickM3uFile.launch("*/*")
            }
        }.show()
    }

    private fun showM3uUrlInputDialog() {
        val input = EditText(this).apply { hint = "رابط M3U" }
        AlertDialog.Builder(this).setTitle("إدخال رابط M3U").setView(input).setPositiveButton("تحميل") { _, _ ->
            val u = input.text.toString().trim()
            if (u.isNotEmpty()) {
                Toast.makeText(this, "جاري التحميل...", Toast.LENGTH_SHORT).show()
                Thread {
                    try {
                        val txt = URL(u).readText()
                        runOnUiThread { parseAndSaveM3u(txt) }
                    } catch (e: Exception) {
                        runOnUiThread { Toast.makeText(this, "فشل: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }.start()
            }
        }.setNegativeButton("إلغاء", null).show()
    }

    private fun parseAndSaveM3u(content: String) {
        val parsed = mutableListOf<ChannelItem>()
        var name = "قناة"
        for (line in content.lines()) {
            val t = line.trim()
            if (t.startsWith("#EXTINF:", true)) {
                val idx = t.lastIndexOf(',')
                if (idx != -1 && idx < t.length - 1) name = t.substring(idx + 1).trim()
            } else if (t.startsWith("http", true)) {
                parsed.add(ChannelItem(name, t))
                name = "قناة"
            }
        }
        if (parsed.isNotEmpty()) {
            channelList = parsed
            getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit().putString("saved_m3u_raw", content).apply()
            Toast.makeText(this, "تم حفظ ${parsed.size} قناة", Toast.LENGTH_LONG).show()
            showScreenSelectorDialog()
        } else Toast.makeText(this, "لا توجد قنوات صالحة", Toast.LENGTH_LONG).show()
    }

    private fun loadSavedM3u() {
        val raw = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).getString("saved_m3u_raw", "") ?: ""
        if (raw.isNotEmpty()) {
            var name = "قناة"
            for (line in raw.lines()) {
                val t = line.trim()
                if (t.startsWith("#EXTINF:", true)) {
                    val idx = t.lastIndexOf(',')
                    if (idx != -1 && idx < t.length - 1) name = t.substring(idx + 1).trim()
                } else if (t.startsWith("http", true)) channelList.add(ChannelItem(name, t))
            }
        }
    }

    private fun showScreenSelectorDialog() {
        AlertDialog.Builder(this).setTitle("اختر الشاشة").setItems(Array(8) { "الشاشة ${it + 1}" }) { _, idx -> showChannelPickerForScreen(idx) }.show()
    }

    private fun showChannelPickerForScreen(screenIndex: Int) {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
        val search = EditText(this).apply { hint = "🔍 بحث..." }
        val list = ListView(this)
        layout.addView(search); layout.addView(list)
        var filtered = channelList.toList()
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, filtered.map { it.name })
        val dialog = AlertDialog.Builder(this).setTitle("الشاشة ${screenIndex + 1}").setView(layout).setNegativeButton("إغلاق", null).create()
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                filtered = if (q.isEmpty()) channelList else channelList.filter { it.name.contains(q, true) }
                list.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_list_item_1, filtered.map { it.name })
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        list.setOnItemClickListener { _, _, pos, _ ->
            val sel = filtered[pos]
            saveSingleUrl(screenIndex, sel.url)
            players[screenIndex].apply { setMediaItem(MediaItem.fromUri(sel.url)); prepare(); play() }
            Toast.makeText(this, sel.name, Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun enterFullScreen(index: Int) {
        activeIndex = index
        gridContainer.visibility = View.GONE
        topControls.visibility = View.GONE
        fullScreenContainer.visibility = View.VISIBLE
        playerViews[index].player = null
        fullScreenPlayerView.player = players[index]
        setQuality(players[index], 1920, 1080)
        btnQuality.text = "الدقة: 1080p"
        players.forEachIndexed { i, p -> p.volume = if (i == index) 1f else 0f }
    }

    private fun exitFullScreen() {
        if (activeIndex != -1) {
            val p = players[activeIndex]
            fullScreenPlayerView.player = null
            playerViews[activeIndex].player = p
            setQuality(p, 640, 360)
            fullScreenContainer.visibility = View.GONE
            gridContainer.visibility = View.VISIBLE
            topControls.visibility = View.VISIBLE
            activeIndex = -1
        }
    }

    private fun showQualityDialog() {
        if (activeIndex == -1) return
        val opts = arrayOf("1080p", "720p", "480p", "360p")
        AlertDialog.Builder(this).setTitle("الدقة").setItems(opts) { _, w ->
            val p = players[activeIndex]
            when (w) {
                0 -> { setQuality(p, 1920, 1080); btnQuality.text = "الدقة: 1080p" }
