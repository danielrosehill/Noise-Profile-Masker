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
    private lateinit var bars: BarsView
    private lateinit var presetChips: LinearLayout
    private lateinit var profileChips: LinearLayout
    private lateinit var profileRow: View
    private lateinit var mixName: TextView
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var mixStatus: TextView
    private lateinit var progress: ProgressBar
    private lateinit var recordBtn: Button
    private lateinit var playBtn: Button
    private lateinit var noiseBox: CheckBox
    private lateinit var noiseVol: SeekBar
    private lateinit var saveBtn: Button
    private lateinit var deleteBtn: Button
    private lateinit var exportNoiseBtn: Button
    private lateinit var durations: RadioGroup
    private lateinit var recordings: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private val pages = HashMap<String, View>()
    private var tab = TAB_MIX

    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private var sel = DEFAULT
    private var gains = Bands.fit(Presets.byId("brown")!!.gains)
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
        window.navigationBarColor = NAV
        setContentView(build())
        select(prefs.getString("sel", DEFAULT)!!)
        show(TAB_MIX)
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

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (tab != TAB_MIX) show(TAB_MIX) else super.onBackPressed()
    }

    // ---- UI: three pages behind a bottom tab bar that is always visible ----

    private fun build(): View {
        pages[TAB_MIX] = page(buildMix())
        pages[TAB_PROFILE] = page(buildProfile())
        pages[TAB_ABOUT] = page(buildAbout())
        content = FrameLayout(this)
        for (v in pages.values) content.addView(v)
        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(NAV)
            for (t in listOf(TAB_MIX, TAB_PROFILE, TAB_ABOUT)) addView(TextView(this@MainActivity).apply {
                tag = t; text = t; textSize = 15f; gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                setOnClickListener { show(t) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(nav, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun page(col: LinearLayout) = ScrollView(this).apply {
        col.setPadding(dp(16), dp(16), dp(16), dp(24))
        addView(col)
    }

    private fun show(t: String) {
        tab = t
        for ((k, v) in pages) v.visibility = if (k == t) View.VISIBLE else View.GONE
        for (i in 0 until nav.childCount) (nav.getChildAt(i) as TextView).apply {
            val on = tag == t
            setTextColor(if (on) AMBER else DIM)
            typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        if (t == TAB_PROFILE) buildRecordings()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun buildMix(): LinearLayout {
        val col = column()
        mixName = label("", 20f, bold = true)
        col.addView(mixName)
        info = label("", 13f, dim = true).apply { setPadding(0, dp(4), 0, dp(10)) }
        col.addView(info)
        bars = BarsView(this).apply {
            onCommit = { applyGains(Bands.fit(gains)) }
        }
        col.addView(bars, LinearLayout.LayoutParams(-1, dp(240)))
        col.addView(label("Tap or drag across the bars to raise or lower each band. 0 is the loudest band; push one " +
            "above it and the rest drop relative to it. Only the shape matters: loudness is the volume slider.",
            12f, dim = true).apply { setPadding(0, dp(6), 0, 0) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Reset") { reset() }, weight())
        saveBtn = button("Save") { save() }
        row.addView(saveBtn, weight())
        row.addView(button("Save as…") { saveAs() }, weight())
        deleteBtn = button("Delete") { confirmDelete() }
        row.addView(deleteBtn, weight())
        col.addView(row)

        col.addView(heading("Start from"))
        col.addView(label("Picking one replaces the bars above with its curve. They don't combine: pick the " +
            "closest, then adjust.", 12f, dim = true))
        presetChips = chipRow()
        col.addView(scroller(presetChips))
        profileRow = label("Your profiles", 13f).apply { setPadding(0, dp(10), 0, 0) }
        col.addView(profileRow)
        profileChips = chipRow()
        col.addView(scroller(profileChips))

        col.addView(heading("Listen"))
        playBtn = button("Play") { togglePlay() }
        col.addView(playBtn)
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

        col.addView(heading("Export"))
        col.addView(label("WAV files go to Music/${Exporter.FOLDER}. The masking track is a seamless ~22 s loop: " +
            "set your player to repeat.", 12f, dim = true))
        col.addView(button("Save masking track (WAV)") { exportMasker() })
        exportNoiseBtn = button("Save noise recording (WAV)") { exportNoise() }
        col.addView(exportNoiseBtn)
        mixStatus = label("", 13f, dim = true)
        col.addView(mixStatus)
        return col
    }

    private fun buildProfile(): LinearLayout {
        val col = column()
        col.addView(label("Profile a noise", 20f, bold = true))
        col.addView(label("Put the phone where the noise bothers you and keep quiet while it listens. Playback " +
            "stops while recording. The app measures the noise's spectrum, suggests a mix shaped to it and opens it " +
            "in Mix.", 13f, dim = true).apply { setPadding(0, dp(4), 0, dp(8)) })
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
        col.addView(heading("Your recordings"))
        recordings = column()
        col.addView(recordings)
        return col
    }

    private fun buildRecordings() {
        recordings.removeAllViews()
        val list = Profiles.all(this).filter { it.noise != null }
        if (list.isEmpty()) recordings.addView(label("None yet.", 13f, dim = true))
        for (p in list) recordings.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(label(p.name, 15f))
            addView(label(DATE.format(Date(p.created)) + " · loudest at " +
                Masking.loudest(p.noise!!).joinToString(", ") { Bands.label(it) + " Hz" }, 12f, dim = true))
            setOnClickListener { select("profile:${p.id}"); show(TAB_MIX) }
        })
    }

    private fun buildAbout(): LinearLayout {
        val col = column()
        col.addView(label("About", 20f, bold = true))
        col.addView(heading("What the bars are"))
        col.addView(para("A masking noise is random noise with a chosen amount of power at each frequency. The bars " +
            "are that amount, one per third of an octave from 20 Hz to 16 kHz. The mix is one curve: whatever the " +
            "bars show is exactly what plays."))
        col.addView(heading("Noise colours are just shapes"))
        col.addView(para("White, pink and brown noise are not different kinds of sound, only different fixed " +
            "slopes of that curve: white is flat, pink falls 3 dB per octave, brown 6 dB. In this app they are " +
            "starting points, like the measured presets. Picking one replaces the bars; nothing stacks. To get " +
            "\"brown, but with more around 100 Hz\", pick Brown and raise the bars around 100 Hz."))
        col.addView(heading("Measured presets"))
        col.addView(para("Construction, Bar bass and Construction + bar were measured by the app's author through " +
            "a shut window (November 2026). Windows block high frequencies well and low ones badly, so what leaks " +
            "in is low: construction at 31-63 Hz, bar music at 50-160 Hz. Each preset puts the most masking " +
            "power there. Your own recordings are a better fit for your room."))
        col.addView(heading("Profiling"))
        col.addView(para("The phone records 10-30 s, measures the spectrum on the same bands, and suggests a mix: " +
            "more power at and just below the loudest noise bands (masking spreads upward in frequency), over a " +
            "quiet broadband bed so it sounds like noise rather than a hum. Phone microphones are uncalibrated and " +
            "most hear little below 50-100 Hz, so the measured shape is a guide, not a measurement. Test it: in " +
            "Mix, play the masking noise together with the recorded noise and adjust until the noise disappears."))
        col.addView(heading("Privacy"))
        col.addView(para("No network access, no accounts. Recordings and mixes stay on the phone."))
        col.addView(para("Source and details: github.com/danielrosehill/Noise-Profile-Masker"))
        return col
    }

    private fun para(t: String) = label(t, 14f, dim = true).apply { setLineSpacing(0f, 1.15f) }

    private fun chipRow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }

    private fun scroller(v: View) = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(v) }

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
        presetChips.removeAllViews()
        for (c in Presets.ALL) presetChips.addView(chip(c.name, sel == "preset:${c.id}") { select("preset:${c.id}") })
        profileChips.removeAllViews()
        val mine = Profiles.all(this)
        for (p in mine) profileChips.addView(chip(p.name, sel == "profile:${p.id}") { select("profile:${p.id}") })
        profileRow.visibility = if (mine.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---- selection and editing ----

    private fun select(key: String) {
        val p = if (key.startsWith("profile:")) Profiles.load(this, key.removePrefix("profile:")) else null
        if (key.startsWith("profile:") && p == null) return select(DEFAULT)
        val c = if (p == null) Presets.byId(key.substringAfter(':')) ?: return select(DEFAULT) else null
        val k = p?.let { "profile:${it.id}" } ?: "preset:${c!!.id}"
        // On launch, restore unsaved edits to the last selection; otherwise load the selection's own mix.
        val saved = prefs.getString("gains", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.toFloatArray()
        val restore = firstSelect && k == prefs.getString("sel", null) && saved != null && saved.size == Bands.N
        firstSelect = false
        sel = k; profile = p
        gains = Bands.fit(if (restore) saved!! else (p?.gains ?: c!!.gains))
        prefs.edit().putString("sel", k).putString("gains", gains.joinToString(",")).apply()
        mixName.text = p?.name ?: c!!.name
        info.text = p?.let { describe(it) } ?: c!!.blurb
        bars.gains = gains
        bars.noise = p?.noise
        bars.invalidate()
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
                .append(" (red line). Reset returns to the suggested mix.")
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
        Bands.fit(g).copyInto(gains)
        prefs.edit().putString("gains", gains.joinToString(",")).apply()
        bars.invalidate(); scheduleRegen(0)
    }

    private fun reset() {
        val p = profile
        applyGains(p?.suggested ?: p?.gains ?: Presets.byId(sel.substringAfter(':'))!!.gains)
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
            .setPositiveButton("Delete") { _, _ -> Profiles.delete(this, p.id); select(DEFAULT) }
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
                        main.post {
                            status.text = "Saved ${p.name}."
                            select("profile:${p.id}"); show(TAB_MIX)
                        }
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

    private fun currentName() = profile?.name ?: Presets.byId(sel.substringAfter(':'))?.name ?: "noise"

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
        mixStatus.text = "Rendering masking track…"
        work.execute {
            val r = runCatching {
                val buf = Engine.masker.takeIf { maskerGains?.contentEquals(g) == true } ?: Synth.make(g)
                Exporter.save(this, name) { Wav.write(it, buf, Synth.SR, 2) }
            }
            main.post { mixStatus.text = r.fold({ "Saved Music/${Exporter.FOLDER}/$name" }, { "Export failed: ${it.message}" }) }
        }
    }

    private fun exportNoise() {
        val p = profile ?: return
        val f = Profiles.sample(this, p.id)
        val name = "${fileBase()}-noise.wav"
        work.execute {
            val r = runCatching { Exporter.save(this, name) { os -> f.inputStream().use { it.copyTo(os) } } }
            main.post { mixStatus.text = r.fold({ "Saved Music/${Exporter.FOLDER}/$name" }, { "Export failed: ${it.message}" }) }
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
        val NAV = Color.parseColor("#1C1F24")
        const val TAB_MIX = "Mix"
        const val TAB_PROFILE = "Profile"
        const val TAB_ABOUT = "About"
        const val DEFAULT = "preset:brown"
        val DATE = SimpleDateFormat("d MMM yyyy HH:mm", Locale.US)
    }
}
