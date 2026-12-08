package com.echotype.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.echotype.app.audio.AudioDecoder
import com.echotype.app.net.LlmCleanup
import com.echotype.app.net.ModelDownloader
import com.echotype.app.service.DictationService
import com.echotype.app.service.OverlayService
import com.echotype.app.service.TypeAccessibilityService
import com.echotype.app.srt.Cue
import com.echotype.app.srt.Srt
import com.echotype.app.whisper.FileTranscriber
import com.echotype.app.whisper.WhisperHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // dictate
    private lateinit var mic: ImageView
    private lateinit var micCap: TextView
    private lateinit var tx: TextView
    private lateinit var timer: TextView
    private lateinit var heroState: TextView
    private lateinit var heroWords: TextView

    // files
    private lateinit var jobName: TextView
    private lateinit var jobStatus: TextView
    private lateinit var jobBar: ProgressBar
    private lateinit var btnTranscribe: TextView

    // editor
    private lateinit var wordList: RecyclerView
    private lateinit var srtName: TextView
    private lateinit var srtMeta: TextView
    private lateinit var adapter: WordAdapter
    private val cues = ArrayList<Cue>()
    private var currentSrt: File? = null
    private var pendingExport: String = ""

    // settings
    private lateinit var modelSub: TextView
    private lateinit var modelBar: ProgressBar
    private lateinit var modelTag: TextView
    private lateinit var btnModel: TextView

    private var pickedUri: Uri? = null
    private var pickedName: String = ""
    private var downloading = false
    private var recording = false
    private var seconds = 0

    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (recording) {
                seconds++
                timer.text = String.format("%02d:%02d", seconds / 60, seconds % 60)
                ticker.postDelayed(this, 1000)
            }
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            when (intent?.action) {
                DictationService.EVT_STATE -> {
                    recording = intent.getBooleanExtra(DictationService.EXTRA_RECORDING, false)
                    val status = intent.getStringExtra(DictationService.EXTRA_STATUS) ?: ""
                    setRecordingUi(recording, status)
                }
                DictationService.EVT_TEXT -> {
                    val text = intent.getStringExtra(DictationService.EXTRA_TEXT) ?: ""
                    if (text.isNotBlank()) tx.text = text
                }
            }
        }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startDictation() else toast("Microphone permission is required")
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedName = displayName(uri)
            jobName.text = pickedName
            jobStatus.text = "Ready to transcribe"
            jobBar.progress = 0
        }
    }

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && pendingExport.isNotEmpty()) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(pendingExport.toByteArray()) }
                toast("Saved")
            } catch (t: Throwable) {
                toast("Could not save: ${t.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        wireNav()
        wireDictate()
        wireFiles()
        wireEditor()
        wireSettings()

        showPage("dictate")
        updatePermBanner()
        updateModelUi()
        loadKeys()
        loadSwitches()
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this, stateReceiver,
            IntentFilter().apply {
                addAction(DictationService.EVT_STATE)
                addAction(DictationService.EVT_TEXT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        try { unregisterReceiver(stateReceiver) } catch (t: Throwable) { }
        super.onStop()
    }

    override fun onPause() {
        prefs.groqKey = findViewById<EditText>(R.id.etGroq).text.toString()
        prefs.openRouterKey = findViewById<EditText>(R.id.etOpenRouter).text.toString()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        updatePermBanner()
        updatePermRows()
        heroWords.text = if (prefs.modelReady()) "model ready · ${prefs.threads} threads"
        else "model not downloaded"
    }

    override fun onDestroy() {
        scope.cancel()
        ticker.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------- navigation ----------------

    private fun wireNav() {
        findViewById<View>(R.id.navDictate).setOnClickListener { showPage("dictate") }
        findViewById<View>(R.id.navFiles).setOnClickListener { showPage("files") }
        findViewById<View>(R.id.navEditor).setOnClickListener { showPage("editor") }
        findViewById<View>(R.id.navSettings).setOnClickListener { showPage("settings") }
        findViewById<View>(R.id.btnGear).setOnClickListener { showPage("settings") }
    }

    private fun showPage(page: String) {
        val pages = mapOf(
            "dictate" to R.id.pageDictate,
            "files" to R.id.pageFiles,
            "editor" to R.id.pageEditor,
            "settings" to R.id.pageSettings
        )
        pages.forEach { (k, id) -> findViewById<View>(id).visibility = if (k == page) View.VISIBLE else View.GONE }

        val titles = mapOf(
            "dictate" to Pair("Voice Typing", "Whisper large-v3-turbo · on-device"),
            "files" to Pair("Audio → SRT", "Word-by-word, fully on-device"),
            "editor" to Pair("SRT Editor", "Edit every word and its timing"),
            "settings" to Pair("Settings", "Model, keys, performance")
        )
        val t = titles[page] ?: titles["dictate"]!!
        findViewById<TextView>(R.id.hTitle).text = t.first
        findViewById<TextView>(R.id.hSub).text = t.second

        val navIds = mapOf("dictate" to R.id.lbDictate, "files" to R.id.lbFiles, "editor" to R.id.lbEditor, "settings" to R.id.lbSettings)
        navIds.forEach { (k, id) ->
            findViewById<TextView>(id).setTextColor(
                ContextCompat.getColor(this, if (k == page) R.color.ink else R.color.dim)
            )
        }
    }

    // ---------------- dictate ----------------

    private fun wireDictate() {
        mic = findViewById(R.id.mic)
        micCap = findViewById(R.id.micCap)
        tx = findViewById(R.id.tx)
        timer = findViewById(R.id.timer)
        heroState = findViewById(R.id.heroState)
        heroWords = findViewById(R.id.heroWords)

        mic.setOnClickListener {
            if (recording) {
                DictationService.start(this, DictationService.ACTION_STOP)
            } else {
                if (!prefs.modelReady()) {
                    toast("Download the model in Settings first")
                    showPage("settings")
                    return@setOnClickListener
                }
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    startDictation()
                }
            }
        }

        findViewById<TextView>(R.id.chipAuto).setOnClickListener { setLanguage("auto") }
        findViewById<TextView>(R.id.chipEn).setOnClickListener { setLanguage("en") }
        findViewById<TextView>(R.id.chipHi).setOnClickListener { setLanguage("hi") }
        findViewById<TextView>(R.id.permFix).setOnClickListener { showPage("settings") }

        val swOverlay = findViewById<SwitchCompat>(R.id.swOverlay)
        swOverlay.setOnCheckedChangeListener { _, checked ->
            prefs.overlayOn = checked
            if (checked) {
                if (!Settings.canDrawOverlays(this)) {
                    toast("Allow 'Display over other apps' first")
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                    swOverlay.isChecked = false
                    prefs.overlayOn = false
                } else {
                    OverlayService.start(this)
                }
            } else {
                stopService(Intent(this, OverlayService::class.java))
            }
        }

        findViewById<SwitchCompat>(R.id.swPunct).setOnCheckedChangeListener { _, checked ->
            prefs.autoPunct = checked
        }
    }

    private fun startDictation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        seconds = 0
        timer.text = "00:00"
        tx.text = "Listening…"
        DictationService.start(this, DictationService.ACTION_START)
    }

    private fun setRecordingUi(rec: Boolean, status: String) {
        recording = rec
        mic.setImageResource(R.drawable.ic_mic)
        mic.setBackgroundResource(if (rec) R.drawable.bg_mic_rec else R.drawable.bg_mic)
        micCap.text = if (rec) "Tap to stop · typing into the app you were in" else "Tap to dictate"
        heroState.text = if (rec) "●  LISTENING" else "●  READY"
        if (status.isNotBlank()) micCap.text = status
        if (rec) {
            ticker.removeCallbacks(tick)
            ticker.post(tick)
        } else {
            ticker.removeCallbacks(tick)
        }
    }

    private fun setLanguage(lang: String) {
        prefs.language = lang
        val on = R.drawable.bg_pill_on
        val off = R.drawable.bg_pill
        val onColor = ContextCompat.getColor(this, R.color.ink)
        val offColor = ContextCompat.getColor(this, R.color.muted)
        findViewById<TextView>(R.id.chipAuto).apply {
            setBackgroundResource(if (lang == "auto") on else off)
            setTextColor(if (lang == "auto") onColor else offColor)
        }
        findViewById<TextView>(R.id.chipEn).apply {
            setBackgroundResource(if (lang == "en") on else off)
            setTextColor(if (lang == "en") onColor else offColor)
        }
        findViewById<TextView>(R.id.chipHi).apply {
            setBackgroundResource(if (lang == "hi") on else off)
            setTextColor(if (lang == "hi") onColor else offColor)
        }
        heroWords.text = if (prefs.modelReady()) "model ready · ${prefs.threads} threads" else "model not downloaded"
    }

    // ---------------- files ----------------

    private fun wireFiles() {
        jobName = findViewById(R.id.jobName)
        jobStatus = findViewById(R.id.jobStatus)
        jobBar = findViewById(R.id.jobBar)
        btnTranscribe = findViewById(R.id.btnTranscribe)

        findViewById<View>(R.id.dropZone).setOnClickListener { pickAudio.launch(arrayOf("audio/*", "video/*")) }
        btnTranscribe.setOnClickListener { transcribePicked() }
        findViewById<View>(R.id.btnOpenEditor).setOnClickListener { showPage("editor") }

        findViewById<TextView>(R.id.fmtWordSrt).setOnClickListener { toast("Word-level SRT is the only format this build writes") }
        findViewById<TextView>(R.id.fmtWordVtt).setOnClickListener { toast("VTT export is on the roadmap") }
        findViewById<TextView>(R.id.fmtTxt).setOnClickListener { toast("Plain text export is on the roadmap") }
    }

    private fun transcribePicked() {
        val uri = pickedUri
        if (uri == null) {
            toast("Pick an audio file first")
            pickAudio.launch(arrayOf("audio/*", "video/*"))
            return
        }
        if (!prefs.modelReady()) {
            toast("Download the model in Settings first")
            showPage("settings")
            return
        }
        btnTranscribe.isEnabled = false
        scope.launch {
            try {
                jobStatus.text = "Decoding audio…"
                jobBar.progress = 2
                val pcm = File(cacheDir, "job.pcm")
                val decoded = withContext(Dispatchers.IO) {
                    AudioDecoder.decodeToPcm16k(this@MainActivity, uri, pcm) { p ->
                        runOnUiThread { jobBar.progress = (p * 0.3f).toInt() }
                    }
                }
                jobStatus.text = "Loading model…"
                jobBar.progress = 32
                val engine = withContext(Dispatchers.IO) {
                    WhisperHolder.get(this@MainActivity, prefs.threads)
                }
                jobStatus.text = "Transcribing ${decoded.durationMs / 1000}s of audio…"
                val result = withContext(Dispatchers.IO) {
                    FileTranscriber.transcribeFile(engine, pcm, prefs.language, prefs.translate) { p, info ->
                        runOnUiThread {
                            jobBar.progress = 32 + (p * 0.68f).toInt()
                            jobStatus.text = "Transcribing… $info"
                        }
                    }
                }
                val words = result.second
                if (words.isEmpty()) {
                    jobStatus.text = "No speech recognised in that file"
                    btnTranscribe.isEnabled = true
                    return@launch
                }
                val built = Srt.fromWords(words)
                cues.clear()
                cues.addAll(built)
                val outDir = File(filesDir, "srt")
                outDir.mkdirs()
                val base = pickedName.substringBeforeLast('.').ifBlank { "transcript" }
                val out = File(outDir, "$base.srt")
                out.writeText(Srt.toSrt(cues))
                currentSrt = out
                jobBar.progress = 100
                jobStatus.text = "Done · ${cues.size} word cues · language ${result.first}"
                srtName.text = out.name
                srtMeta.text = "${cues.size} cues · word-by-word"
                adapter.notifyDataSetChanged()
                btnTranscribe.isEnabled = true
                showPage("editor")
            } catch (t: Throwable) {
                jobStatus.text = "Failed: ${t.message ?: "unknown error"}"
                jobBar.progress = 0
                btnTranscribe.isEnabled = true
            }
        }
    }

    private fun displayName(uri: Uri): String {
        var name = "audio"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
            }
        } catch (t: Throwable) { }
        return name
    }

    // ---------------- editor ----------------

    private fun wireEditor() {
        wordList = findViewById(R.id.wordList)
        srtName = findViewById(R.id.srtName)
        srtMeta = findViewById(R.id.srtMeta)

        adapter = WordAdapter(cues)
        wordList.layoutManager = LinearLayoutManager(this)
        wordList.adapter = adapter

        findViewById<View>(R.id.btnSaveSrt).setOnClickListener { saveSrtInPlace() }
        findViewById<View>(R.id.btnExportSrt).setOnClickListener { exportSrt() }
        findViewById<View>(R.id.btnCleanup).setOnClickListener { cleanupWithLlm() }

        findViewById<View>(R.id.btnMerge).setOnClickListener {
            val i = adapter.selected
            if (i <= 0) return@setOnClickListener toast("Select a word row first")
            val prev = cues[i - 1]
            val cur = cues[i]
            prev.text = (prev.text + " " + cur.text).trim()
            prev.endMs = cur.endMs
            cues.removeAt(i)
            adapter.selected = i - 1
            adapter.notifyDataSetChanged()
        }

        findViewById<View>(R.id.btnSplit).setOnClickListener {
            val i = adapter.selected
            if (i < 0) return@setOnClickListener toast("Select a word row first")
            val c = cues[i]
            val mid = c.startMs + (c.endMs - c.startMs) / 2
            val text = c.text
            val cut = adapter.cursorInSelectedText()
            if (cut in 1 until text.length) {
                val a = Cue(c.startMs, mid, text.substring(0, cut).trim())
                val b = Cue(mid, c.endMs, text.substring(cut).trim())
                cues[i] = a
                cues.add(i + 1, b)
            } else {
                val a = Cue(c.startMs, mid, text)
                val b = Cue(mid, c.endMs, text)
                cues[i] = a
                cues.add(i + 1, b)
            }
            adapter.notifyDataSetChanged()
        }

        findViewById<View>(R.id.btnShiftDown).setOnClickListener { shift(-80) }
        findViewById<View>(R.id.btnShiftUp).setOnClickListener { shift(80) }
    }

    private fun shift(deltaMs: Long) {
        val i = adapter.selected
        if (i < 0) return toast("Select a word row first")
        for (k in i until cues.size) {
            cues[k].startMs = (cues[k].startMs + deltaMs).coerceAtLeast(0)
            cues[k].endMs = (cues[k].endMs + deltaMs).coerceAtLeast(10)
        }
        adapter.notifyDataSetChanged()
        toast(if (deltaMs > 0) "Shifted +80 ms from here" else "Shifted −80 ms from here")
    }

    private fun saveSrtInPlace() {
        val f = currentSrt
        if (f == null) return toast("Nothing to save yet")
        try {
            f.writeText(Srt.toSrt(cues))
            toast("Saved ${f.name}")
        } catch (t: Throwable) {
            toast("Save failed: ${t.message}")
        }
    }

    private fun exportSrt() {
        if (cues.isEmpty()) return toast("Nothing to export yet")
        pendingExport = Srt.toSrt(cues)
        val name = currentSrt?.name ?: "echotype.srt"
        createDoc.launch(name)
    }

    private fun cleanupWithLlm() {
        if (cues.isEmpty()) return toast("Nothing to clean up yet")
        if (prefs.groqKey.isBlank() && prefs.openRouterKey.isBlank()) {
            return toast("Add a Groq or OpenRouter key in Settings")
        }
        toast("Cleaning up with your key…")
        scope.launch {
            val cleaned = LlmCleanup.cleanupCues(prefs, cues)
            if (cleaned == null) {
                toast("Cleanup failed — check the key and the connection")
            } else {
                for (i in cues.indices) {
                    cues[i].text = cleaned[i].text
                }
                adapter.notifyDataSetChanged()
                toast("Cleaned up ${cues.size} words")
            }
        }
    }

    // ---------------- settings ----------------

    private fun wireSettings() {
        modelSub = findViewById(R.id.modelSub)
        modelBar = findViewById(R.id.modelBar)
        modelTag = findViewById(R.id.modelTag)
        btnModel = findViewById(R.id.btnModel)

        btnModel.setOnClickListener { downloadModel() }

        findViewById<EditText>(R.id.etGroq).setOnFocusChangeListener { v, has ->
            if (!has) prefs.groqKey = (v as EditText).text.toString()
        }
        findViewById<EditText>(R.id.etOpenRouter).setOnFocusChangeListener { v, has ->
            if (!has) prefs.openRouterKey = (v as EditText).text.toString()
        }

        findViewById<View>(R.id.btnTestGroq).setOnClickListener {
            val key = findViewById<EditText>(R.id.etGroq).text.toString().trim()
            if (key.isEmpty()) return@setOnClickListener toast("Paste a Groq key first")
            prefs.groqKey = key
            toast("Testing Groq…")
            scope.launch {
                val r = LlmCleanup.testKey("https://api.groq.com/openai/v1", key)
                toast("Groq: $r")
            }
        }

        findViewById<View>(R.id.btnTestOpenRouter).setOnClickListener {
            val key = findViewById<EditText>(R.id.etOpenRouter).text.toString().trim()
            if (key.isEmpty()) return@setOnClickListener toast("Paste an OpenRouter key first")
            prefs.openRouterKey = key
            toast("Testing OpenRouter…")
            scope.launch {
                val r = LlmCleanup.testKey("https://openrouter.ai/api/v1", key)
                toast("OpenRouter: $r")
            }
        }

        findViewById<SwitchCompat>(R.id.swLowRam).setOnCheckedChangeListener { _, checked ->
            prefs.lowRam = checked
            findViewById<TextView>(R.id.lowRamSub).text =
                if (checked) "4 threads · best for 4 GB phones" else "6 threads · faster on bigger phones"
            heroWords.text = if (prefs.modelReady()) "model ready · ${prefs.threads} threads" else "model not downloaded"
        }

        findViewById<SwitchCompat>(R.id.swTranslate).setOnCheckedChangeListener { _, checked ->
            prefs.translate = checked
        }

        findViewById<View>(R.id.permMic).setOnClickListener {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        findViewById<View>(R.id.permNotif).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else toast("Notifications are granted at install on this Android version")
        }
        findViewById<View>(R.id.permOverlay).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        findViewById<View>(R.id.permAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<TextView>(R.id.buildStamp).text =
            "EchoType 0.1.0 · build ${BuildConfig.BUILD_STAMP}"
    }

    private fun loadKeys() {
        findViewById<EditText>(R.id.etGroq).setText(prefs.groqKey)
        findViewById<EditText>(R.id.etOpenRouter).setText(prefs.openRouterKey)
    }

    private fun loadSwitches() {
        findViewById<SwitchCompat>(R.id.swLowRam).isChecked = prefs.lowRam
        findViewById<SwitchCompat>(R.id.swTranslate).isChecked = prefs.translate
        findViewById<SwitchCompat>(R.id.swPunct).isChecked = prefs.autoPunct
        findViewById<SwitchCompat>(R.id.swOverlay).isChecked = prefs.overlayOn
        findViewById<TextView>(R.id.lowRamSub).text =
            if (prefs.lowRam) "4 threads · best for 4 GB phones" else "6 threads · faster on bigger phones"
    }

    private fun updateModelUi() {
        val ready = prefs.modelReady()
        modelTag.text = if (ready) "READY" else "NONE"
        modelTag.setTextColor(ContextCompat.getColor(this, if (ready) R.color.green else R.color.muted))
        btnModel.text = if (ready) "Re-download model (547 MB)" else "Download model (547 MB)"
        if (!downloading) {
            val mb = if (ready) prefs.modelFile().length() / 1_000_000 else 0
            modelSub.text = if (ready) "q5_0 · $mb MB · on this device" else "q5_0 · 547 MB · not downloaded"
            modelBar.progress = if (ready) 100 else 0
        }
    }

    private fun downloadModel() {
        if (downloading) return toast("Already downloading")
        downloading = true
        btnModel.isEnabled = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ModelDownloader.download(prefs.modelFile()) { pct, bytes ->
                        runOnUiThread {
                            modelBar.progress = pct
                            modelTag.text = "$pct%"
                            modelSub.text = "Downloading ${bytes / 1_000_000} MB of 547 MB"
                        }
                    }
                }
                downloading = false
                btnModel.isEnabled = true
                updateModelUi()
                toast("Model ready")
            } catch (t: Throwable) {
                downloading = false
                btnModel.isEnabled = true
                modelSub.text = "Download failed: ${t.message}"
                toast("Download failed: ${t.message}")
            }
        }
    }

    private fun updatePermBanner() {
        val missing = ArrayList<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) missing.add("microphone")
        if (!Settings.canDrawOverlays(this)) missing.add("overlay")
        if (TypeAccessibilityService.instance == null) missing.add("accessibility")

        val banner = findViewById<View>(R.id.permBanner)
        val text = findViewById<TextView>(R.id.permText)
        if (missing.isEmpty()) {
            banner.visibility = View.GONE
        } else {
            banner.visibility = View.VISIBLE
            text.text = "${missing.size} permission(s) missing — ${missing.joinToString(", ")}"
        }
    }

    private fun updatePermRows() {
        mark(findViewById(R.id.permMic), ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        mark(findViewById(R.id.permNotif), notifOk)
        mark(findViewById(R.id.permOverlay), Settings.canDrawOverlays(this))
        mark(findViewById(R.id.permAccess), TypeAccessibilityService.instance != null)
    }

    private fun mark(v: TextView, ok: Boolean) {
        v.text = if (ok) "Granted" else "Grant"
        v.setTextColor(ContextCompat.getColor(this, if (ok) R.color.green else R.color.ink))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
