package com.multiview.ucl8

import android.app.AlertDialog
import android.content.Context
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

    private val pickM3uFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try { parseAndSaveM3u(contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() } ?: "") }
            catch (e: Exception) { Toast.makeText(this, "خطأ: ${e.message}", Toast.LENGTH_LONG).show() }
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

    private fun setQuality(p: ExoPlayer, w: Int, h: Int) {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setMaxVideoSize(w, h).build()
    }

    private fun getSavedUrls(): List<String> {
        val prefs = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE)
        return (0..7).map { prefs.getString("url_$it", "https://mux.dev") ?: "" }
    }

    private fun saveSingleUrl(i: Int, url: String) {
        getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit().putString("url_$i", url).apply()
    }

    private fun initPlayers() {
        players.forEach { it.release() }; players.clear()
        val urls = getSavedUrls()
        for (i in 0..7) {
            val p = ExoPlayer.Builder(this).build()
            setQuality(p, 640, 360)
            p.volume = if (i == 0) 1f else 0f
            if (urls[i].isNotBlank()) { p.setMediaItem(MediaItem.fromUri(urls[i].trim())); p.prepare(); p.play() }
            playerViews[i].apply { player = p; useController = false; setOnClickListener { enterFullScreen(i) }; setOnLongClickListener { if (channelList.isNotEmpty()) showChannelPicker(i) else showM3uMenuDialog(); true } }
            players.add(p)
        }
    }

    private fun showM3uMenuDialog() {
        AlertDialog.Builder(this).setTitle("قائمة M3U").setItems(arrayOf("1. اختيار قناة (${channelList.size})", "2. رابط M3U", "3. ملف M3U")) { _, w ->
            when (w) {
                0 -> if (channelList.isEmpty()) Toast.makeText(this, "القائمة فارغة", Toast.LENGTH_SHORT).show() else AlertDialog.Builder(this).setTitle("اختر الشاشة").setItems(Array(8) { "الشاشة ${it + 1}" }) { _, idx -> showChannelPicker(idx) }.show()
                1 -> { val inp = EditText(this).apply { hint = "رابط M3U" }; AlertDialog.Builder(this).setTitle("رابط M3U").setView(inp).setPositiveButton("تحميل") { _, _ -> Thread { try { val t = URL(inp.text.toString().trim()).readText(); runOnUiThread { parseAndSaveM3u(t) } } catch (e: Exception) { runOnUiThread { Toast.makeText(this, "فشل", Toast.LENGTH_SHORT).show() } } }.start() }.show() }
                2 -> pickM3uFile.launch("*/*")
            }
        }.show()
    }

    private fun parseAndSaveM3u(content: String) {
        val parsed = mutableListOf<ChannelItem>(); var name = "قناة"
        for (line in content.lines()) {
            val t = line.trim()
            if (t.startsWith("#EXTINF:", true)) { val idx = t.lastIndexOf(','); if (idx != -1 && idx < t.length - 1) name = t.substring(idx + 1).trim() }
            else if (t.startsWith("http", true)) { parsed.add(ChannelItem(name, t)); name = "قناة" }
        }
        if (parsed.isNotEmpty()) { channelList = parsed; getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit().putString("saved_m3u_raw", content).apply(); Toast.makeText(this, "تم حفظ ${parsed.size} قناة", Toast.LENGTH_SHORT).show() }
    }

    private fun loadSavedM3u() {
        val raw = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).getString("saved_m3u_raw", "") ?: ""
        var name = "قناة"
        for (line in raw.lines()) {
            val t = line.trim()
            if (t.startsWith("#EXTINF:", true)) { val idx = t.lastIndexOf(','); if (idx != -1 && idx < t.length - 1) name = t.substring(idx + 1).trim() }
            else if (t.startsWith("http", true)) channelList.add(ChannelItem(name, t))
        }
    }

    private fun showChannelPicker(idx: Int) {
        val lay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
        val s = EditText(this).apply { hint = "🔍 بحث..." }; val lv = ListView(this); lay.addView(s); lay.addView(lv)
        var fil = channelList.toList(); lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, fil.map { it.name })
        val d = AlertDialog.Builder(this).setTitle("الشاشة ${idx + 1}").setView(lay).create()
        s.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable?) { val q = e.toString().trim(); fil = if (q.isEmpty()) channelList else channelList.filter { it.name.contains(q, true) }; lv.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_list_item_1, fil.map { it.name }) }
            override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
        })
        lv.setOnItemClickListener { _, _, pos, _ -> val sel = fil[pos]; saveSingleUrl(idx, sel.url); players[idx].apply { setMediaItem(MediaItem.fromUri(sel.url)); prepare(); play() }; d.dismiss() }
        d.show()
    }

    private fun enterFullScreen(i: Int) {
        activeIndex = i; gridContainer.visibility = View.GONE; topControls.visibility = View.GONE; fullScreenContainer.visibility = View.VISIBLE
        playerViews[i].player = null; fullScreenPlayerView.player = players[i]; setQuality(players[i], 1920, 1080); btnQuality.text = "1080p"
        players.forEachIndexed { idx, p -> p.volume = if (idx == i) 1f else 0f }
    }

    private fun exitFullScreen() {
        if (activeIndex != -1) { val p = players[activeIndex]; fullScreenPlayerView.player = null; playerViews[activeIndex].player = p; setQuality(p, 640, 360); fullScreenContainer.visibility = View.GONE; gridContainer.visibility = View.VISIBLE; topControls.visibility = View.VISIBLE; activeIndex = -1 }
    }

    private fun showQualityDialog() {
        if (activeIndex == -1) return
        AlertDialog.Builder(this).setTitle("الدقة").setItems(arrayOf("1080p", "720p", "480p", "360p")) { _, w ->
            val p = players[activeIndex]
            when (w) { 0 -> { setQuality(p, 1920, 1080); btnQuality.text = "1080p" }; 1 -> { setQuality(p, 1280, 720); btnQuality.text = "720p" }; 2 -> { setQuality(p, 854, 480); btnQuality.text = "480p" }; 3 -> { setQuality(p, 640, 360); btnQuality.text = "360p" } }
        }.show()
    }

    private fun showUrlEditorDialog() {
        val sc = ScrollView(this); val lay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        val cur = getSavedUrls(); val inp = (0..7).map { i -> EditText(this).apply { hint = "رابط ${i + 1}"; setText(cur[i]); lay.addView(this) } }; sc.addView(lay)
        AlertDialog.Builder(this).setTitle("تعديل الروابط").setView(sc).setPositiveButton("حفظ") { _, _ -> inp.forEachIndexed { i, e -> saveSingleUrl(i, e.text.toString()) }; initPlayers() }.show()
    }

    override fun onDestroy() { super.onDestroy(); players.forEach { it.release() } }
}
