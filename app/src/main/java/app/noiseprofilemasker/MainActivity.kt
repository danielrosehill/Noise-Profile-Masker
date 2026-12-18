package app.noiseprofilemasker

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var spectrum: SpectrumView
    private lateinit var chips: LinearLayout
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var recordBtn: Button
    private lateinit var playBtn: Button
    private lateinit var noiseBox: CheckBox
    private lateinit var noiseVol: SeekBar
    private lateinit var saveBtn: Button
    private lateinit var deleteBtn: Button
    private lateinit var exportNoiseBtn: Button
    private lateinit var durations: RadioGroup

    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var sel = "colour:pink"
    private var gains = Colours.byId("pink")!!.gains.copyOf()
    private var profile: Profile? = null
    private var synthGen = 0
    private var maskerGains: FloatArray? = null
    @Volatile private var recording = false
    private val regen = Runnable { regenerate() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = refreshPlay()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun seconds() = when (durations.checkedRadioButtonId) { 10 -> 10; 30 -> 30; else -> 20 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("npm", MODE_PRIVATE)
        Engine.maskerVol = prefs.getFloat("maskerVol", 0.5f)
        Engine.noiseVol = prefs.getFloat("noiseVol", 0.5f)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        setContentView(build())
        select(prefs.getString("sel", "colour:pink")!!)
    }

    override fun onStart() {
        super.onStart()
        val f = IntentFilter(PlaybackService.ACTION_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, RECEIVER_NOT_EXPORTED) else registerReceiver(receiver, f)
        refreshPlay()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    // ---- UI ----

    private fun build(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        col.addView(label("Noise Profile Masker", 22f, bold = true))
        col.addView(label("Profile a noise, get a masking mix shaped to it, fine-tune it, keep it.", 13f, dim = true))

        col.addView(heading("1  Profile the noise"))
        col.addView(label("Put the phone where the noise bothers you and keep quiet while it listens. " +
            "Playback stops while recording.", 13f, dim = true))
        durations = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            for (s in intArrayOf(10, 20, 30)) addView(RadioButton(this@MainActivity).apply {
                id = s; text = "$s s"; setTextColor(FG)
            })
            check(prefs.getInt("seconds", 20))
            setOnCheckedChangeListener { _, id -> prefs.edit().putInt("seconds", id).apply(); if (!recording) recordBtn.text = "Record ${seconds()} s" }
        }
        col.addView(durations)
        recordBtn = button("Record ${seconds()} s") { if (recording) recording = false else startRecording() }
        col.addView(recordBtn)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        col.addView(progress)
        status = label("", 13f, dim = true)
        col.addView(status)

        col.addView(heading("2  Shape the mix"))
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        info = label("", 13f, dim = true).apply { setPadding(0, dp(8), 0, dp(8)) }
        col.addView(info)
        spectrum = SpectrumView(this).apply {
            onEdit = { }
            onCommit = { prefs.edit().putString("gains", gains.joinToString(",")).apply(); scheduleRegen(150) }
        }
        col.addView(spectrum, LinearLayout.LayoutParams(-1, dp(260)))
        col.addView(label("Drag the amber points (dB per Hz, 1/3-octave bands). Red bars: the profiled noise.", 12f, dim = true))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Reset") { reset() }, weight())
        saveBtn = button("Save") { save() }
        row.addView(saveBtn, weight())
        row.addView(button("Save as…") { saveAs() }, weight())
        deleteBtn = button("Delete") { confirmDelete() }
        row.addView(deleteBtn, weight())
        col.addView(row)

        col.addView(heading("3  Listen"))
        val maskerBox = CheckBox(this).apply {
            text = "Masking noise"; setTextColor(FG); isChecked = true
            setOnCheckedChangeListener { _, c -> Engine.maskerOn = c }
        }
        Engine.maskerOn = true
        col.addView(maskerBox)
        col.addView(slider(Engine.maskerVol) { Engine.maskerVol = it; prefs.edit().putFloat("maskerVol", it).apply() })
        noiseBox = CheckBox(this).apply {
            text = "Recorded noise (to test whether the mix covers it)"; setTextColor(FG); isChecked = false
            setOnCheckedChangeListener { _, c -> Engine.noiseOn = c }
        }
        Engine.noiseOn = false
        col.addView(noiseBox)
        noiseVol = slider(Engine.noiseVol) { Engine.noiseVol = it; prefs.edit().putFloat("noiseVol", it).apply() }
        col.addView(noiseVol)
        playBtn = button("Play") { togglePlay() }
        col.addView(playBtn)

        col.addView(heading("4  Export"))
        col.addView(label("WAV files go to Music/${Exporter.FOLDER}. The masking track is a seamless ~22 s loop: " +
            "set your player to repeat.", 13f, dim = true))
        col.addView(button("Save masking track (WAV)") { exportMasker() })
        exportNoiseBtn = button("Save noise recording (WAV)") { exportNoise() }
        col.addView(exportNoiseBtn)

        col.addView(heading("Noise colours"))
        col.addView(label("The colours are fixed slopes of the same thing this app lets you draw: how much power " +
            "goes into each frequency. White is flat per Hz; pink falls 3 dB per octave; brown 6 dB; blue and " +
            "violet rise. A colour is just one preset curve. A profile mix is a curve fitted to your noise, " +
            "usually close to brown or pink with extra power where the noise is loudest.", 13f, dim = true))

        return ScrollView(this).apply { setBackgroundColor(BG); addView(col) }
    }

    private fun weight() = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) }

    private fun label(t: String, size: Float, bold: Boolean = false, dim: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(if (dim) DIM else FG)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun heading(t: String) = label(t, 16f, bold = true).apply { setPadding(0, dp(22), 0, dp(6)); setTextColor(AMBER) }

    private fun button(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { f() }
    }

    private fun slider(v: Float, f: (Float) -> Unit) = SeekBar(this).apply {
        max = 100; progress = (v * 100).toInt()
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) f(p / 100f) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun chip(t: String, selected: Boolean, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 14f
        setTextColor(if (selected) BG else FG)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(if (selected) AMBER else 0xFF2A2E35.toInt())
        }
        setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
    }

    private fun buildChips() {
        chips.removeAllViews()
        for (c in Colours.ALL) chips.addView(chip(c.name, sel == "colour:${c.id}") { select("colour:${c.id}") })
        for (p in Profiles.all(this)) chips.addView(chip(p.name, sel == "profile:${p.id}") { select("profile:${p.id}") })
    }

    // ---- selection and editing ----

    private fun select(key: String) {
        val p = if (key.startsWith("profile:")) Profiles.load(this, key.removePrefix("profile:")) else null
        if (key.startsWith("profile:") && p == null) return select("colour:pink")
        val c = if (p == null) Colours.byId(key.removePrefix("colour:")) ?: return select("colour:pink") else null
        // On launch, restore unsaved edits to the last selection; otherwise load the selection's own mix.
        val saved = prefs.getString("gains", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.toFloatArray()
        val restore = firstSelect && key == prefs.getString("sel", null) && saved != null && saved.size == Bands.N
        firstSelect = false
        sel = key; profile = p
        gains = if (restore) saved!! else (p?.gains ?: c!!.gains).copyOf()
        prefs.edit().putString("sel", key).putString("gains", gains.joinToString(",")).apply()
        info.text = p?.let { describe(it) } ?: c!!.blurb
        spectrum.gains = gains
        spectrum.noise = p?.noise?.let { n -> val m = n.max(); FloatArray(n.size) { n[it] - m } }
        spectrum.invalidate()
        Engine.noise = null
        if (p != null) work.execute {
            val f = Profiles.sample(this, p.id)
            val s = if (f.exists()) Wav.levelled(Wav.read(f)) else null
            main.post { if (profile?.id == p.id) { Engine.noise = s; refreshButtons() } }
        }
        buildChips(); refreshButtons(); scheduleRegen(0)
    }

    private var firstSelect = true

    private fun describe(p: Profile): String {
        val sb = StringBuilder()
        if (p.noise != null) {
            sb.append("Recorded ").append(DATE.format(Date(p.created)))
            p.seconds?.let { sb.append(", $it s") }
            p.source?.let { sb.append(", mic source: $it") }
            p.rmsDbfs?.let { sb.append(String.format(Locale.US, ", level %.0f dBFS (uncalibrated)", it)) }
            sb.append(". Most energy at ")
                .append(Masking.loudest(p.noise).joinToString(", ") { Bands.label(it) + " Hz" })
                .append(". Reset returns to the suggested mix.")
        } else sb.append("Saved mix, ").append(DATE.format(Date(p.created))).append('.')
        return sb.toString()
    }

    private fun refreshButtons() {
        val p = profile
        deleteBtn.isEnabled = p != null
        saveBtn.isEnabled = p != null
        val hasNoise = p != null && Profiles.sample(this, p.id).exists()
        noiseBox.isEnabled = hasNoise
        noiseVol.isEnabled = hasNoise
        exportNoiseBtn.isEnabled = hasNoise
        if (!hasNoise) noiseBox.isChecked = false
    }

    private fun applyGains(g: FloatArray) {
        g.copyInto(gains)
        prefs.edit().putString("gains", gains.joinToString(",")).apply()
        spectrum.invalidate(); scheduleRegen(0)
    }

    private fun reset() {
        val p = profile
        applyGains(p?.suggested ?: p?.gains ?: Colours.byId(sel.removePrefix("colour:"))!!.gains)
    }

    private fun save() {
        val p = profile ?: return saveAs()
        p.gains = gains.copyOf()
        Profiles.save(this, p)
        toast("Saved ${p.name}")
    }

    private fun saveAs() {
        val src = profile
        askName(src?.let { "${it.name} (2)" } ?: "My mix") { name ->
            val p = Profile(Profiles.newId(), name, System.currentTimeMillis(), src?.seconds, src?.source,
                src?.rmsDbfs, src?.noise, src?.suggested, gains.copyOf())
            Profiles.save(this, p)
            src?.let { s -> Profiles.sample(this, s.id).takeIf { it.exists() }?.copyTo(Profiles.sample(this, p.id), true) }
            select("profile:${p.id}")
        }
    }

    private fun confirmDelete() {
        val p = profile ?: return
        AlertDialog.Builder(this)
            .setTitle("Delete ${p.name}?")
            .setMessage("Removes the mix and its noise recording. Exported WAVs are not touched.")
            .setPositiveButton("Delete") { _, _ -> Profiles.delete(this, p.id); select("colour:pink") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askName(default: String, cancellable: Boolean = true, onDiscard: (() -> Unit)? = null, f: (String) -> Unit) {
        val e = EditText(this).apply { setText(default); selectAll() }
        val b = AlertDialog.Builder(this)
            .setTitle("Name")
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) })
            .setPositiveButton("Save") { _, _ -> f(e.text.toString().trim().ifEmpty { default }) }
            .setCancelable(cancellable)
        if (onDiscard != null) b.setNegativeButton("Discard") { _, _ -> onDiscard() } else b.setNegativeButton("Cancel", null)
        b.show()
    }

    private fun scheduleRegen(delay: Long) {
        main.removeCallbacks(regen)
        main.postDelayed(regen, delay)
    }

    private fun regenerate() {
        val g = gains.copyOf()
        if (maskerGains?.contentEquals(g) == true) return
        val gen = ++synthGen
        work.execute {
            val buf = Synth.make(g)
            main.post { if (gen == synthGen) { Engine.setMasker(buf); maskerGains = g } }
        }
    }

    // ---- recording ----

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC); return
        }
        if (Engine.playing) startService(Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_STOP))
        val secs = seconds()
        recording = true
        recordBtn.text = "Cancel"
        progress.progress = 0
        status.text = "Listening…"
        Thread {
            Thread.sleep(400) // let playback stop before the mic opens
            val res = runCatching {
                Recorder.record(this, secs, { frac, db ->
                    main.post {
                        progress.progress = (frac * 1000).toInt()
                        status.text = String.format(Locale.US, "Listening… %.0f s left · level %.0f dBFS", secs * (1 - frac), db)
                    }
                }, { !recording })
            }
            main.post {
                recording = false
                recordBtn.text = "Record ${seconds()} s"
                res.onFailure { status.text = "Recording failed: ${it.message}" }
                res.onSuccess { r -> if (r == null) { status.text = "Cancelled." } else analyse(r, secs) }
            }
        }.start()
    }

    private fun analyse(r: Recorder.Result, secs: Int) {
        status.text = "Analysing…"
        work.execute {
            val a = Analyzer.analyse(r.pcm, Synth.SR)
            val sug = Masking.suggest(a.density)
            main.post {
                status.text = "Profiled. Name it to keep it."
                askName("Noise " + DATE.format(Date()), cancellable = false, onDiscard = { status.text = "Discarded." }) { name ->
                    val p = Profile(Profiles.newId(), name, System.currentTimeMillis(), secs, r.source, a.rmsDbfs,
                        a.density, sug, sug.copyOf())
                    work.execute {
                        Profiles.save(this, p)
                        Wav.write(Profiles.sample(this, p.id), r.pcm, Synth.SR, 1)
                        main.post { status.text = "Saved ${p.name}. Suggested mix loaded below."; select("profile:${p.id}") }
                    }
                }
            }
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        if (code == REQ_MIC) {
            if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
            else status.text = "Microphone permission is needed to profile noise."
        }
    }

    // ---- playback ----

    private fun currentName() = profile?.name ?: Colours.byId(sel.removePrefix("colour:"))?.name ?: "noise"

    private fun togglePlay() {
        if (Engine.playing) {
            startService(Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_STOP))
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            startForegroundService(Intent(this, PlaybackService::class.java).putExtra("name", currentName()))
        }
        main.postDelayed({ refreshPlay() }, 200)
    }

    private fun refreshPlay() {
        if (::playBtn.isInitialized) playBtn.text = if (Engine.playing) "Stop" else "Play"
    }

    // ---- export ----

    private fun fileBase() = currentName().replace(Regex("[^A-Za-z0-9 ._-]"), "_").trim()

    private fun exportMasker() {
        val g = gains.copyOf()
        val name = "${fileBase()}-masking.wav"
        status.text = "Rendering masking track…"
        work.execute {
            val r = runCatching {
                val buf = Engine.masker.takeIf { maskerGains?.contentEquals(g) == true } ?: Synth.make(g)
                Exporter.save(this, name) { Wav.write(it, buf, Synth.SR, 2) }
            }
            main.post { status.text = r.fold({ "Saved Music/${Exporter.FOLDER}/$name" }, { "Export failed: ${it.message}" }) }
        }
    }

    private fun exportNoise() {
        val p = profile ?: return
        val f = Profiles.sample(this, p.id)
        val name = "${fileBase()}-noise.wav"
        work.execute {
            val r = runCatching { Exporter.save(this, name) { os -> f.inputStream().use { it.copyTo(os) } } }
            main.post { status.text = r.fold({ "Saved Music/${Exporter.FOLDER}/$name" }, { "Export failed: ${it.message}" }) }
        }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    companion object {
        const val REQ_MIC = 1
        const val REQ_NOTIF = 2
        val BG = Color.parseColor("#14161A")
        val FG = Color.parseColor("#E8E8EA")
        val DIM = Color.parseColor("#9AA0A8")
        val AMBER = Color.parseColor("#E0A040")
        val DATE = SimpleDateFormat("d MMM yyyy HH:mm", Locale.US)
    }
}
