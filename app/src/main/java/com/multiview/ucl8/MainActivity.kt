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

    // اختيار ملف M3U من ذاكرة الهاتف
    private val pickM3uFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try {
                val content = contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() } ?: ""
                parseAndSaveM3u(content)
            } catch (e: Exception) {
                Toast.makeText(this, "تعذر قراءة الملف: ${e.message}", Toast.LENGTH_LONG).show()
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

        playerViews = listOf(
            findViewById(R.id.pv1), findViewById(R.id.pv2),
            findViewById(R.id.pv3), findViewById(R.id.pv4),
            findViewById(R.id.pv5), findViewById(R.id.pv6),
            findViewById(R.id.pv7), findViewById(R.id.pv8)
        )

        loadSavedM3u()
        initPlayers()

        findViewById<Button>(R.id.btnBackGrid).setOnClickListener { exitFullScreen() }
        findViewById<Button>(R.id.btnEditUrls).setOnClickListener { showUrlEditorDialog() }
        findViewById<Button>(R.id.btnM3uManager).setOnClickListener { showM3uMenuDialog() }
        btnQuality.setOnClickListener { showQualityDialog() }
    }

    private fun getSavedUrls(): MutableList<String> {
        val prefs = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE)
        return (0..7).map { prefs.getString("url_$it", defaultUrls[it]) ?: defaultUrls[it] }.toMutableList()
    }

    private fun saveSingleUrl(index: Int, url: String) {
        getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit()
            .putString("url_$index", url).apply()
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
            // الضغط المطول على أي شاشة يفتح قائمة القنوات لتعيين قناة لها مباشرة
            playerViews[i].setOnLongClickListener {
                if (channelList.isNotEmpty()) showChannelPickerForScreen(i)
                else showM3uMenuDialog()
                true
            }
            players.add(player)
        }
    }

    private fun showM3uMenuDialog() {
        val options = arrayOf(
            "1. اختيار قناة من القائمة المحفوظة (${channelList.size} قناة)",
            "2. تحميل قائمة من رابط M3U مباشر",
            "3. استيراد ملف M3U من ذاكرة الهاتف"
        )
        AlertDialog.Builder(this)
            .setTitle("إدارة قائمة قنوات M3U")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (channelList.isEmpty()) {
                            Toast.makeText(this, "القائمة فارغة! قم بتحميل رابط أو ملف M3U أولاً", Toast.LENGTH_SHORT).show()
                        } else {
                            showScreenSelectorDialog()
                        }
                    }
                    1 -> showM3uUrlInputDialog()
                    2 -> pickM3uFile.launch("*/*")
                }
            }.show()
    }

    private fun showM3uUrlInputDialog() {
        val input = EditText(this).apply { hint = "ضع رابط M3U هنا (http://...)" }
        AlertDialog.Builder(this)
            .setTitle("إدخال رابط M3U")
            .setView(input)
            .setPositiveButton("تحميل القنوات") { _, _ ->
                val urlStr = input.text.toString().trim()
                if (urlStr.isNotEmpty()) {
                    Toast.makeText(this, "جاري تحميل القائمة...", Toast.LENGTH_SHORT).show()
                    Thread {
                        try {
                            val text = URL(urlStr).readText()
                            runOnUiThread { parseAndSaveM3u(text) }
                        } catch (e: Exception) {
                            runOnUiThread { Toast.makeText(this, "فشل التحميل: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }.start()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun parseAndSaveM3u(content: String) {
        val parsed = mutableListOf<ChannelItem>()
        val lines = content.lines()
        var currentName = "قناة بدون اسم"

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                val commaIdx = trimmed.lastIndexOf(',')
                if (commaIdx != -1 && commaIdx < trimmed.length - 1) {
                    currentName = trimmed.substring(commaIdx + 1).trim()
                }
            } else if (trimmed.startsWith("http", ignoreCase = true)) {
                parsed.add(ChannelItem(currentName, trimmed))
                currentName = "قناة بدون اسم"
            }
        }

        if (parsed.isNotEmpty()) {
            channelList = parsed
            getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).edit()
                .putString("saved_m3u_raw", content).apply()
            Toast.makeText(this, "تم تحميل ${parsed.size} قناة بنجاح!", Toast.LENGTH_LONG).show()
            showScreenSelectorDialog()
        } else {
            Toast.makeText(this, "لم يتم العثور على قنوات صالحة في الملف", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadSavedM3u() {
        val raw = getSharedPreferences("StreamPrefs", Context.MODE_PRIVATE).getString("saved_m3u_raw", "") ?: ""
        if (raw.isNotEmpty()) {
            val lines = raw.lines()
            var currentName = "قناة"
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                    val commaIdx = trimmed.lastIndexOf(',')
                    if (commaIdx != -1 && commaIdx < trimmed.length - 1) currentName = trimmed.substring(commaIdx + 1).trim()
                } else if (trimmed.startsWith("http", ignoreCase = true)) {
                    channelList.add(ChannelItem(currentName, trimmed))
                }
            }
        }
    }

    private fun showScreenSelectorDialog() {
        val screens = Array(8) { "الشاشة رقم ${it + 1}" }
        AlertDialog.Builder(this)
            .setTitle("اختر الشاشة التي تريد تغيير قناتها")
            .setItems(screens) { _, screenIdx ->
                showChannelPickerForScreen(screenIdx)
            }.show()
    }

    private fun showChannelPickerForScreen(screenIndex: Int) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 16)
        }
        val searchBox = EditText(this).apply { hint = "🔍 ابحث عن اسم القناة (مثل: beIN)..." }
        val listView = ListView(this)
        layout.addView(searchBox)
        layout.addView(listView)

        var filtered = channelList.toList()
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, filtered.map { it.name })
        listView.adapter = adapter

        val dialog = AlertDialog.Builder(this)
            .setTitle("اختر قناة للشاشة ${screenIndex + 1}")
            .setView(layout)
            .setNegativeButton("إغلاق", null)
            .create()

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                filtered = if (q.isEmpty()) channelList else channelList.filter { it.name.contains(q, ignoreCase = true) }
                listView.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_list_item_1, filtered.map { it.name })
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        listView.setOnItemClickListener { _, _, pos, _ ->
            val selected = filtered[pos]
