package com.altomedia.altomagic

import android.Manifest
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.audio.AudioSettings
import com.altomedia.altomagic.audio.AudioService
import com.altomedia.altomagic.audio.IrStore
import com.altomedia.altomagic.model.FootDef
import com.altomedia.altomagic.model.FootKind
import com.altomedia.altomagic.model.ModulePresetStore
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.ApkUpdater
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.AboutSheet
import com.altomedia.altomagic.ui.AppActions
import com.altomedia.altomagic.ui.CalibrationSheet
import com.altomedia.altomagic.ui.LegalSheet
import com.altomedia.altomagic.ui.LegalText
import com.altomedia.altomagic.ui.IrState
import com.altomedia.altomagic.ui.ModuleSheet
import com.altomedia.altomagic.ui.OtaSheet
import com.altomedia.altomagic.ui.HeadsetSheet
import com.altomedia.altomagic.ui.PanelView
import com.altomedia.altomagic.ui.PedalPickerSheet
import com.altomedia.altomagic.ui.PedalDocSheet
import com.altomedia.altomagic.ui.SettingsSheet
import com.altomedia.altomagic.ui.SplashView
import com.altomedia.altomagic.ui.TunerView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), PanelView.Listener, TunerView.Listener {

    private lateinit var root: FrameLayout
    private lateinit var panel: PanelView
    private lateinit var splash: SplashView
    private lateinit var repo: PresetRepository
    private lateinit var audioSettings: AudioSettings
    private lateinit var prefs: SharedPreferences

    private var preset: Preset = Preset.blank()
    private var engineSuspended = false
    private var bank = 1
    private var slot = 0
    private var lcdPage = 0
    private var activeScene = -1
    private val ctrlOn = BooleanArray(4)
    /** What the CTRL switches found before they took a pedal over, so OFF restores it. */
    private var ctrlDelayBackup: Pair<Boolean, Float>? = null
    private var ctrlChorusBackup: Pair<Boolean, Float>? = null
    private var ctrlPreampTypeBackup = -1
    private var toastView: Toast? = null
    private val tapTimes = ArrayDeque<Long>()
    private var a4 = 440f
    private var tuner: TunerView? = null
    private var started = false
    /** Preset drives the chain; manual mode (FX switches) turns it off so both never run. */
    private var presetActive = false
    private var updateManager: UpdateManager? = null
    private var pendingOta: UpdateManager.UpdateInfo? = null
    private var otaSheet: OtaSheet? = null
    private var headsetSheet: HeadsetSheet? = null
    /** Last jack state the platform reported; `getDevices` backs it up for USB audio. */
    private var jackPresent = false

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { writePatchFile(it) }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { readPatchFile(it) }
    }

    /** A cabinet impulse the player picked; decoded, cached, then handed to the engine. */
    private val irLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { installCabIr(it) }
    }

    private val headsetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getIntExtra("state", 0) ?: 0
            // The broadcast only covers the 3,5 mm jack. A USB-C adapter still carries the
            // signal, so an unplugged phone jack with a live USB endpoint stays powered.
            if (state == 0 && AudioEngine.headsetPresent(this@MainActivity)) {
                jackPresent = true
                return
            }
            onJackChanged(plugged = state == 1 || AudioEngine.headsetPresent(this@MainActivity))
        }
    }

    /**
     * The broadcast is not delivered by every ROM and never covers USB audio, so the device
     * list is watched as well: the jack decides what the panel may do, and it has to be
     * right within a frame of the cable moving.
     */
    private val audioDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshJack()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshJack()
    }

    private fun refreshJack() = onJackChanged(plugged = AudioEngine.headsetPresent(this), announce = false)

    /** Test hook: the device callback cannot be fired from a JVM test. */
    @VisibleForTesting
    internal fun refreshJackForTest() = refreshJack()

    /**
     * The jack is the unit's only input and output, so it decides what the panel may do.
     * Plugging in is permission to switch on - never the switch itself, because a stream
     * that starts by itself is exactly what the owner asked not to happen. Pulling the
     * cable while the chain runs drops the unit to standby and leaves the panel in place.
     */
    private fun onJackChanged(plugged: Boolean, announce: Boolean = true) {
        val was = jackPresent
        jackPresent = plugged
        // The glass names the state, so a powered-down unit never looks stuck.
        panel.standbyHint = if (plugged) {
            "TEKAN POWER UNTUK MENYALAKAN"
        } else {
            "COLOK HEADSET TRRS, LALU TEKAN POWER"
        }
        if (plugged) {
            dismissHeadsetPrompt()
            Trail.line("jack masuk")
            if (announce && !was) toast("JACK TRRS TERDETEKSI · TEKAN POWER UNTUK MENYALAKAN")
            return
        }
        Trail.line("jack lepas")
        if (!panel.powered && !started && !AudioEngine.running) {
            if (announce && was) toast("JACK LEPAS · COLOK KEMBALI UNTUK MENYALAKAN")
            return
        }
        closeTuner()
        AudioEngine.setTunerActive(false)
        AudioEngine.stop()
        started = false
        panel.powered = false
        toast("JACK LEPAS · UNIT STANDBY")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        Trail.start(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enterImmersive()

        prefs = getSharedPreferences("altomagic", Context.MODE_PRIVATE)
        audioSettings = AudioSettings.from(this)
        repo = PresetRepository(this)
        a4 = prefs.getFloat("a4", 440f)

        root = FrameLayout(this)
        panel = PanelView(this)
        splash = SplashView(this)
        panel.visibility = View.GONE

        val match = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        root.addView(panel, match)
        root.addView(splash, FrameLayout.LayoutParams(match))
        setContentView(root)

        panel.listener = this
        splash.onPowerOn = { startEngine() }
        CrashLog.take(this)?.let { trace -> runCatching { showCrashReport(trace) } }

        AudioEngine.setHumNotch(prefs.getBoolean("hum", true), prefs.getFloat("humFreq", 50f))
        AudioEngine.setCrosstalk(prefs.getBoolean("crosstalk", false))

        registerReceiver(headsetReceiver, IntentFilter(Intent.ACTION_HEADSET_PLUG))
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { audio.registerAudioDeviceCallback(audioDevices, null) }
            .onFailure { CrashLog.record(this, "audio devices", it) }
        jackPresent = AudioEngine.headsetPresent(this)
        panel.standbyHint = if (jackPresent) {
            "TEKAN POWER UNTUK MENYALAKAN"
        } else {
            "COLOK HEADSET TRRS, LALU TEKAN POWER"
        }
        updateManager = otaManagerFactory?.invoke(this) ?: UpdateManager(this)

        loadPreset(1, 0, quiet = true)
        scheduleOtaCheck()
        Trail.line("siap · bank=${bank} slot=${slot + 1}")
    }

    /**
     * A dialog shown before the system has attached the window throws BadTokenException on
     * a device - a JVM test never sees it - and that used to close the app. Whatever goes
     * wrong here is recorded and the app keeps running.
     */
    private fun showSheet(sheet: Dialog) {
        Trail.line("buka ${sheet.javaClass.simpleName}")
        runCatching { sheet.show() }
            .onFailure { CrashLog.record(this, sheet.javaClass.simpleName, it) }
    }

    private fun showCrashReport(trace: String) {
        val pad = (14 * resources.displayMetrics.density).toInt()
        val trail = Trail.previous(this)?.takeLast(4000)
        val body = android.widget.TextView(this).apply {
            text = if (trail.isNullOrBlank()) trace else trace + "\n\n--- jejak terakhir ---\n" + trail
            setTextIsSelectable(true)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 9f
            setPadding(pad, pad, pad, pad)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(body) }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Laporan · tertulis oleh ${producingVersion(trace)} · terpasang v${BuildConfig.VERSION_NAME}")
            .setMessage("Kirimkan teks ini supaya kesalahannya bisa diperbaiki.")
            .setView(scroll)
            .setPositiveButton("TUTUP") { _, _ -> Trail.dropPrevious(this) }
            .show()
        Trail.line("laporan ditampilkan")
    }

    /** The report names the build that wrote it, which is not always the installed one. */
    private fun producingVersion(trace: String): String {
        Regex("""·\s*(\d+\.\d+\.\d+)\s*\((\d+)\)""").find(trace)?.let { return "v" + it.groupValues[1] }
        Regex("""ALTOMAGIC\s+(\d+\.\d+\.\d+)""").find(trace)?.let { return "v" + it.groupValues[1] }
        return "v?"
    }

    /**
     * OTA runs on its own: first pass shortly after launch, then on every resume
     * (throttled to six hours and once per advertised version inside the manager).
     */
    private fun scheduleOtaCheck() {
        root.postDelayed({ runOtaCheck(force = false) }, 1200)
    }

    private fun runOtaCheck(force: Boolean) {
        updateManager?.checkAutomatically(force) { info -> runOnUiThread { showOta(info, quiet = !force) } }
    }

    override fun onResume() {
        super.onResume()
        Trail.line("resume")
        // Coming back from "install unknown apps": finish the install we queued.
        if (ApkUpdater.hasPending()) ApkUpdater.installPending(this)
        pendingOta?.let { info ->
            pendingOta = null
            root.postDelayed({ showOta(info, quiet = true) }, 400)
        }
        root.postDelayed({ runOtaCheck(force = false) }, 600)
    }

    override fun onStart() {
        super.onStart()
        refreshJack()
        if (!engineSuspended) return
        engineSuspended = false
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        launchEngine(wantInput = granted, quiet = true)
        Trail.line("engine dilanjutkan di depan layar")
    }

    override fun onStop() {
        super.onStop()
        Trail.line("stop")
        CrashLog.sessionBackgrounded(this)
        // Holding the microphone without a foreground service is what invites the system
        // to end the process, so the streams are closed as soon as the screen goes away.
        if (started && !prefs.getBoolean("backgroundAudio", false)) {
            started = false
            engineSuspended = true
            AudioEngine.setTunerActive(false)
            AudioEngine.stop()
            Trail.line("engine dihentikan saat masuk latar belakang")
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val pressure = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
        if (pressure) {
            Trail.line("memori ditekan sistem, level $level")
            Trail.sample()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(headsetReceiver) }
        runCatching {
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(audioDevices)
        }
        if (isFinishing) {
            CrashLog.sessionEnded(this)
            AudioEngine.setTunerActive(false)
            AudioEngine.release()
            AudioService.stop(this)
        }
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    // ------------------------------------------------------------------ engine

    private fun startEngine() {
        if (started) return
        if (!headsetReady()) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        launchEngine(wantInput = true)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        launchEngine(wantInput = granted)
        if (!granted) toast("MIC DITOLAK · DEMO MODE AKTIF (TAP LCD UNTUK PLUCK)")
    }

    private fun launchEngine(wantInput: Boolean, quiet: Boolean = false) {
        started = true
        Trail.line("power on · input=$wantInput")
        // A native library that will not load must read as "engine failed", not as a
        // crash: the panel still has to answer the POWER key.
        val ok = runCatching { AudioEngine.start(this, wantInput, audioSettings) }
            .onFailure { CrashLog.record(this, "engine start", it) }
            .getOrDefault(false)
        Trail.line("engine ok=$ok sr=${AudioEngine.sampleRate} in=${AudioEngine.hasInput} xruns=${AudioEngine.xruns}")
        applyGainStaging()
        if (!ok) {
            started = false
            if (AudioEngine.failure == "HEADSET") {
                // The jack emptied between the check and the stream open: land in the same
                // standby state as a POWER press without a headset.
                showHeadsetPrompt()
            } else {
                toast("ENGINE GAGAL DIBUKA · COBA LAGI")
            }
            return
        }
        panel.powered = true
        panel.presetActive = presetActive
        panel.visibility = View.VISIBLE
        splash.visibility = View.GONE
        AudioEngine.applyPreset(preset)
        // The native chain is rebuilt with the streams, so a stored impulse has to be
        // handed over again on every start; without this the cab silently reverts.
        if (IrStore.apply(AudioEngine, this)) Trail.line("cab ir loaded")
        if (prefs.getBoolean("backgroundAudio", false)) AudioService.start(this)
        if (quiet) return
        val route = AudioEngine.outputWarning
        toast(
            when {
                !AudioEngine.hasInput -> "DEMO MODE · TAP LCD UNTUK PLUCK GITAR SINTETIS"
                route != null -> "INPUT AKTIF · %d ms · %s".format(
                    AudioEngine.roundTripMs.roundToInt(),
                    route,
                )
                else -> "INPUT AKTIF · %.1f kHz · %d ms".format(
                    AudioEngine.sampleRate / 1000f,
                    AudioEngine.roundTripMs.roundToInt(),
                )
            },
        )
    }

    // ------------------------------------------------------------------ presets

    private fun loadPreset(newBank: Int, newSlot: Int, quiet: Boolean = false) {
        bank = newBank.coerceIn(1, Modules.BANK_COUNT)
        slot = newSlot.coerceIn(0, Modules.SLOTS.size - 1)
        preset = repo.preset(bank, slot).copy()
        activeScene = -1
        ctrlOn.fill(false)
        ctrlDelayBackup = null
        ctrlChorusBackup = null
        ctrlPreampTypeBackup = -1
        panel.preset = preset
        panel.bank = bank
        panel.slot = slot
        panel.activeScene = activeScene
        panel.ctrlOn = ctrlOn
        panel.bankNames = repo.bank(bank).map { it.name }
        presetActive = true
        panel.presetActive = true
        AudioEngine.applyPreset(preset)
        applyGainStaging()
        if (!quiet) toast("PRESET ${preset.slotLabel} · ${preset.name}")
    }

    /**
     * Walks the whole library one preset at a time: the arrows cross bank borders, so
     * every one of the [Modules.BANK_COUNT] banks x [Modules.SLOTS] slots is reachable
     * without leaving the display. BANK DOWN / BANK UP still jump a bank at a time.
     */
    private fun stepPreset(delta: Int) {
        val perBank = Modules.SLOTS.size
        val total = Modules.BANK_COUNT * perBank
        val current = (bank - 1) * perBank + slot
        val next = ((current + delta) % total + total) % total
        loadPreset(next / perBank + 1, next % perBank)
    }

    /** Preset OFF: the preset stops driving the chain and every FX block goes dark. */
    private fun presetOff() {
        presetActive = false
        panel.presetActive = false
        Modules.FX_MODULES.forEach { module ->
            preset.setOn(module.id, false)
            AudioEngine.setEnabled(Modules.ALL.indexOf(module), preset.isOn(module.id))
        }
        panel.preset = preset
        toast("PRESET OFF · MANUAL MODE")
    }

    /** Switches one pedal by hand, from the console or a switch: the preset lets go first. */
    @VisibleForTesting
    internal fun setModuleEnabled(moduleId: String, enabled: Boolean) {
        val manual = releasePresetAndReport()
        val index = Modules.indexOf(moduleId)
        val effective = Modules.isAlwaysOn(moduleId) || enabled
        preset.setOn(moduleId, effective)
        panel.preset = preset
        AudioEngine.setEnabled(index, effective)
        toast("${Modules.byId(moduleId).title} ${if (effective) "ON" else "OFF"}" + manual)
    }

    @VisibleForTesting
    internal fun isModuleOn(moduleId: String): Boolean = preset.isOn(moduleId)

    /** The app output volume, as the panel keys and the SETING page leave it. */
    @VisibleForTesting
    internal fun outputVolume(): Float = audioSettings.outputVolume

    internal fun inputGainDb(): Float = audioSettings.inputGainDb

    @VisibleForTesting
    internal fun isPresetActive(): Boolean = presetActive

    @VisibleForTesting
    internal fun currentPresetLabel(): String = preset.slotLabel

    /**
     * Hands the board back to the player. Every manual pedal action calls this first, so
     * a preset and a hand-switched pedal can never both be in charge at the same time:
     * the PRESET button goes red, the LCD leaves the preset name, and the sound is left
     * exactly as the player set it.
     */
    private fun releasePreset() {
        if (!presetActive) return
        presetActive = false
        panel.presetActive = false
        panel.preset = preset
    }

    // ------------------------------------------------------------ panel events

    override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
        val module = Modules.ALL[moduleIndex]
        preset.setValue(module.id, paramIndex, value)
        AudioEngine.setParam(moduleIndex, paramIndex, value)
    }

    override fun onParamCommit(moduleIndex: Int, paramIndex: Int) {
        haptic(4)
        // MASTER VOL is app-wide: store it when the drag ends, so the panel keys, the
        // knob and the SETING page cannot drift apart on the next preset load.
        val module = Modules.ALL[moduleIndex]
        if (module.id == "global" && paramIndex == 1) {
            audioSettings.outputVolume = preset.value("global", 1)
        }
    }

    override fun onFoot(foot: FootDef) {
        haptic(10)
        when (foot.kind) {
            FootKind.BANK_DOWN -> loadPreset(bank - 1, slot)
            FootKind.BANK_UP -> loadPreset(bank + 1, slot)
            FootKind.TUNER -> toggleTuner()
            FootKind.TAP -> tapTempo()
            FootKind.SCENE -> {
                activeScene = if (activeScene == foot.index) -1 else foot.index
                if (activeScene >= 0) preset.applyScene(activeScene)
                panel.activeScene = activeScene
                panel.preset = preset
                AudioEngine.applyPreset(preset)
                toast(if (activeScene >= 0) "SCENE ${activeScene + 1} · ${preset.name}" else "SCENE OFF")
            }
            FootKind.CTRL -> toggleCtrl(foot.index)
            FootKind.FX -> {
                val module = Modules.byId(foot.moduleId!!)
                if (Modules.isAlwaysOn(module.id)) {
                    toast("${module.title} SELALU AKTIF · PENGHILANG NOISE")
                    return
                }
                // Touching an FX switch hands control to the player: the preset lets go
                // first, so a preset and a manual switch can never both be in charge.
                releasePreset()
                val index = Modules.ALL.indexOf(module)
                val on = !preset.isOn(module.id)
                preset.setOn(module.id, on)
                panel.preset = preset
                AudioEngine.setEnabled(index, on)
                toast("${module.title} ${if (on) "ON" else "OFF"} · MANUAL")
            }
            FootKind.PRESET -> loadPreset(bank, foot.index)
            FootKind.PRESET_PREV -> stepPreset(-1)
            FootKind.PRESET_NEXT -> stepPreset(1)
            FootKind.PRESET_OFF -> presetOff()
        }
    }

    override fun onNav(action: String) {
        haptic(6)
        when (action) {
            "menu" -> showSettings()
            "power" -> togglePower()
            // No key sends this any more; SETING's PILIH PEDAL row does.
            "pedals" -> showPedalPicker()

            "presetPrev" -> stepPreset(-1)
            "presetNext" -> stepPreset(1)
            "presetOff" -> presetOff()

            "tuner" -> toggleTuner()

        }
    }

    /**
     * The two faders of the left block own the global block's gain staging: param 0 is the
     * input gain in dB, param 1 the output volume in percent. They are written to the
     * settings, the preset and the DSP in one place, so a preset change and a restart both
     * keep them; `applyGainStaging` is what pushes them back into the chain on every load.
     */
    override fun onFader(param: Int, value: Float) {
        val globalIndex = Modules.indexOf("global")
        when (param) {
            0 -> {
                val db = value.coerceIn(AudioSettings.MIN_GAIN, AudioSettings.MAX_GAIN)
                audioSettings.inputGainDb = db
                preset.setValue("global", 0, db)
                AudioEngine.setParam(globalIndex, 0, db)
            }
            1 -> {
                val percent = value.coerceIn(0f, 100f)
                audioSettings.outputVolume = percent
                preset.setValue("global", 1, percent)
                AudioEngine.setParam(globalIndex, 1, percent)
            }
            else -> return
        }
        panel.preset = preset
    }

    override fun onFaderCommit() {
        haptic(3)
    }

    /** "PILIH PEDAL": the whole board in one list, each row opens its console. */
    private fun showPedalPicker() {
        PedalPickerSheet(this, preset) { moduleId -> onSettings(moduleId) }.let { showSheet(it) }
    }

    override fun onType(moduleId: String, typeIndex: Int) {
        val manual = releasePresetAndReport()
        preset.setType(moduleId, typeIndex)
        panel.preset = preset
        AudioEngine.setType(moduleId, typeIndex)
        haptic(5)
        toast("${Modules.byId(moduleId).title} · ${preset.typeName(moduleId)}" + manual)
    }

    /** True when this action dropped a running preset, for the "· MANUAL" suffix. */
    private fun releasePresetAndReport(): String {
        val was = presetActive
        releasePreset()
        return if (was) " · MANUAL" else ""
    }

    override fun onSettings(moduleId: String) {
        haptic(6)
        val module = Modules.byId(moduleId)
        val sheet = ModuleSheet(
            this,
            module,
            preset,
            object : ModuleSheet.Callback {
            override fun onParam(moduleId: String, paramIndex: Int, value: Float) {
                val index = Modules.indexOf(moduleId)
                preset.setValue(moduleId, paramIndex, value)
                panel.preset = preset
                AudioEngine.setParam(index, paramIndex, value)
            }

            override fun onParamCommit(moduleId: String, paramIndex: Int) {
                haptic(3)
            }

            override fun onType(moduleId: String, typeIndex: Int) {
                // The unqualified name resolves to this override, which recursed until the
                // stack ran out every time a type chip was tapped in the popup.
                this@MainActivity.onType(moduleId, typeIndex)
            }

            override fun onToggle(moduleId: String, enabled: Boolean) {
                setModuleEnabled(moduleId, enabled)
            }

            override fun onLoadIr(moduleId: String) {
                // A WAV is not always declared as audio: some file managers report
                // application/octet-stream, so both are offered to the picker.
                runCatching { irLauncher.launch(arrayOf("audio/*", "application/octet-stream")) }
                    .onFailure { toast("TIDAK ADA PEMILIH BERKAS") }
            }

            override fun onClearIr(moduleId: String) {
                IrStore.clear(this@MainActivity)
                AudioEngine.clearCabIr()
                AudioEngine.setCabIrEnabled(false)
                toast("IR KABINET DIHAPUS · MODEL SPEAKER KEMBALI")
                reopenConsole(moduleId)
            }

            override fun onToggleIr(moduleId: String, on: Boolean) {
                IrStore.setEnabled(this@MainActivity, on)
                AudioEngine.setCabIrEnabled(on)
                toast(if (on) "IR KABINET AKTIF" else "IR MATI · MODEL SPEAKER DIPAKAI")
                reopenConsole(moduleId)
            }
            },
            IrState(
                name = IrStore.fileName(this),
                on = IrStore.fileName(this) != null && IrStore.enabled(this),
            ),
        )
        sheet.show()
    }

    /** Rebuilds the console so the IR card shows the state that was just written. */
    private fun reopenConsole(moduleId: String) {
        if (!isFinishing) onSettings(moduleId)
    }

    private fun installCabIr(uri: android.net.Uri) {
        val name = runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()
        val ir = try {
            IrStore.install(this, uri, name)
        } catch (e: IrStore.Failure) {
            toast("WAV DITOLAK · ${e.message?.uppercase()}")
            return
        } catch (e: Exception) {
            toast("WAV DITOLAK · BERKAS TIDAK TERBACA")
            return
        }
        val ok = AudioEngine.setCabIr(ir.samples, ir.sampleRate.toFloat())
        AudioEngine.setCabIrEnabled(ok)
        val ms = (ir.samples.size * 1000 / ir.sampleRate)
        toast(
            if (ok) "IR ${ir.name.take(22).uppercase()} · ${ms} MS · AKTIF"
            else "IR TERSIMPAN · MESIN BELUM MENYALA",
        )
        if (panel.preset != null) reopenConsole("cab")
    }

    /**
     * A footswitch held down on a pedal that is on opens that pedal's mixer. The pedal must
     * already be active: holding a bypassed switch does nothing, per the interaction spec.
     */
    override fun onFootHold(foot: FootDef) {
        val moduleId = foot.moduleId ?: return
        if (foot.kind != FootKind.FX) return
        if (!preset.isOn(moduleId)) return
        haptic(14)
        onSettings(moduleId)
    }

    override fun onLcdTap() {
        if (AudioEngine.isDemoMode()) {
            AudioEngine.pluck(listOf(82.41f, 110f, 146.83f, 196f, 246.94f, 329.63f).random())
            return
        }
        lcdPage = (lcdPage + 1) % 4
        panel.lcdPage = lcdPage
    }

    private fun toggleCtrl(index: Int) {
        ctrlOn[index] = !ctrlOn[index]
        panel.ctrlOn = ctrlOn
        val on = ctrlOn[index]
        // A CTRL switch drives a pedal by hand, so the preset lets go first: the board
        // and the engine both follow the switch, and PRESET turns red.
        val manual = releasePresetAndReport()
        when (index) {
            0 -> {
                val driveIndex = Modules.ALL.indexOfFirst { it.id == "drive" }
                val gain = preset.value("drive", 0)
                val next = if (on) (gain + 22f).coerceAtMost(100f) else (gain - 22f).coerceAtLeast(0f)
                preset.setValue("drive", 0, next)
                AudioEngine.setParam(driveIndex, 0, next)
            }
            1 -> {
                // The switch owns the delay while it is on: enabling it in the engine but
                // not in the preset left the pedal dark on the board while you could hear
                // it, and toggling it off never put the patch back.
                val delayIndex = Modules.indexOf("delay")
                if (on) {
                    ctrlDelayBackup = preset.isOn("delay") to preset.value("delay", 1)
                    preset.setOn("delay", true)
                    preset.setValue("delay", 1, 92f)
                } else {
                    val (wasOn, feedback) = ctrlDelayBackup ?: (false to preset.value("delay", 1))
                    preset.setOn("delay", wasOn)
                    preset.setValue("delay", 1, feedback)
                }
                AudioEngine.setEnabled(delayIndex, preset.isOn("delay"))
                AudioEngine.setParam(delayIndex, 1, preset.value("delay", 1))
            }
            2 -> {
                val chorusIndex = Modules.indexOf("chorus")
                val mixIndex = Modules.byId("chorus").mixIndex
                if (on) {
                    ctrlChorusBackup = preset.isOn("chorus") to preset.value("chorus", mixIndex)
                    preset.setOn("chorus", true)
                    preset.setValue("chorus", mixIndex, 85f)
                } else {
                    val (wasOn, mix) = ctrlChorusBackup ?: (false to preset.value("chorus", mixIndex))
                    preset.setOn("chorus", wasOn)
                    preset.setValue("chorus", mixIndex, mix)
                }
                AudioEngine.setEnabled(chorusIndex, preset.isOn("chorus"))
                AudioEngine.setParam(chorusIndex, mixIndex, preset.value("chorus", mixIndex))
            }
            3 -> {
                val preamp = Modules.byId("preamp")
                val count = preamp.types?.size ?: 3
                if (on) {
                    ctrlPreampTypeBackup = preset.type("preamp")
                    preset.setType("preamp", (ctrlPreampTypeBackup + 1) % count)
                } else {
                    preset.setType("preamp", ctrlPreampTypeBackup.coerceAtLeast(0) % count)
                }
                AudioEngine.setType("preamp", preset.type("preamp"))
            }
        }
        panel.preset = preset
        toast("${PanelView.CTRL_LABELS[index]} ${if (on) "ON" else "OFF"}" + manual)
    }

    private fun tapTempo() {
        val now = System.currentTimeMillis()
        tapTimes.addLast(now)
        while (tapTimes.size > 4) tapTimes.removeFirst()
        if (tapTimes.size >= 2) {
            val intervals = tapTimes.zipWithNext { a, b -> b - a }
            val avg = intervals.average().toFloat()
            if (avg > 150f) {
                preset.tempo = (60000f / avg).coerceIn(40f, 300f)
                AudioEngine.setTempo(preset.tempo)
                panel.preset = preset
            }
        }
        toast("TAP TEMPO · %.0f BPM".format(preset.tempo))
    }

    /**
     * The POWER key on the panel: the unit switches off in place - the panel stays on
     * screen and goes dark, the engine closes - and the same key switches it back on.
     * Nothing here drops the player back to the splash screen.
     */
    private fun togglePower() {
        if (panel.powered) {
            closeTuner()
            AudioEngine.setTunerActive(false)
            AudioEngine.stop()
            started = false
            panel.powered = false
            Trail.line("power off dari panel")
            toast("POWER OFF · TEKAN POWER UNTUK MENYALAKAN")
            return
        }
        if (!headsetReady()) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        Trail.line("power on dari panel")
        launchEngine(wantInput = granted)
    }

    /**
     * POWER only switches on with the jack filled. Without it the panel stays on screen in
     * standby and the prompt explains what is missing, so the press never looks ignored and
     * no stream is opened on the loudspeaker.
     */
    private fun headsetReady(): Boolean {
        if (jackPresent || AudioEngine.headsetPresent(this)) return true
        showHeadsetPrompt()
        return false
    }

    private fun showHeadsetPrompt(attempt: Int = 0) {
        panel.standbyHint = "COLOK HEADSET TRRS, LALU TEKAN POWER"
        panel.powered = false
        panel.visibility = View.VISIBLE
        splash.visibility = View.GONE
        panel.invalidate()
        if (headsetSheet?.isShowing == true) return
        if (!canShowDialog()) {
            if (attempt < FOCUS_RETRIES) {
                root.postDelayed({ showHeadsetPrompt(attempt + 1) }, FOCUS_RETRY_DELAY_MS)
            }
            return
        }
        Trail.line("popup headset · jack kosong")
        headsetSheet = HeadsetSheet(this).also { sheet ->
            sheet.setOnDismissListener { if (headsetSheet === sheet) headsetSheet = null }
            showSheet(sheet)
        }
    }

    private fun dismissHeadsetPrompt() {
        val sheet = headsetSheet ?: return
        headsetSheet = null
        runCatching { if (sheet.isShowing) sheet.dismiss() }
    }

    private fun savePreset() {
        repo.saveUser(preset)
        panel.bankNames = repo.bank(bank).map { it.name }
        toast("PRESET ${preset.slotLabel} DISIMPAN")
    }

    // ------------------------------------------------------------------ tuner

    private fun toggleTuner() {
        if (tuner != null) closeTuner() else showTuner()
    }

    private fun showTuner() {
        if (tuner != null) return
        val view = TunerView(this)
        view.a4 = a4
        view.listener = this
        tuner = view
        root.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        AudioEngine.setTunerActive(true)
        AudioEngine.setMute(true)
    }

    private fun closeTuner() {
        val view = tuner ?: return
        root.removeView(view)
        tuner = null
        AudioEngine.setTunerActive(false)
        AudioEngine.setMute(false)
    }

    override fun onClose() = closeTuner()

    override fun onReferenceChanged(a4: Float) {
        this.a4 = a4
        prefs.edit().putFloat("a4", a4).apply()
        tuner?.a4 = a4
    }

    // ---------------------------------------------------------------- overlays

    private fun showSettings() {
        SettingsSheet(this, prefs, audioSettings, object : SettingsSheet.Callback {
            override fun onConnect() {
                if (AudioEngine.running) {
                    AudioEngine.stop()
                    started = false
                    toast("AUDIO TERPUTUS")
                } else {
                    launchEngine(wantInput = true)
                    toast(if (AudioEngine.running) "AUDIO TERHUBUNG" else "GAGAL MENGHUBUNGKAN AUDIO")
                }
            }

            override fun onRescanDevices() {
                AudioEngine.refreshDevices(this@MainActivity)
                toast("PERANGKAT DIPERIKSA · ${AudioEngine.outputName}")
            }

            override fun onHum(mode: AudioSettings.HumMode, depth: Float) {
                audioSettings.humMode = mode
                audioSettings.notchDepth = depth
                AudioEngine.setHumNotch(
                    audioSettings.humEnabled(),
                    audioSettings.resolvedHumHz(),
                    audioSettings.notchDepth / 100f,
                )
                prefs.edit()
                    .putBoolean("hum", audioSettings.humEnabled())
                    .putFloat("humFreq", audioSettings.resolvedHumHz())
                    .apply()
            }

            override fun onRumble(enabled: Boolean) {
                audioSettings.rumbleFilter = enabled
                AudioEngine.setRumbleFilter(enabled)
            }

            override fun onNoiseMode(mode: Int) {
                audioSettings.noiseMode = mode
                AudioEngine.setNoiseMode(mode)
            }

            override fun onWindMode(mode: Int) {
                audioSettings.windMode = mode
                AudioEngine.setWindMode(mode)
            }

            override fun onLimiter(enabled: Boolean) {
                audioSettings.outputLimiter = enabled
                AudioEngine.setLimiter(enabled)
            }

            override fun onRouting(
                input: AudioSettings.Route,
                output: AudioSettings.Route,
                sampleRate: Int,
                buffer: AudioSettings.Buffer,
            ) {
                audioSettings.inputRoute = input
                audioSettings.outputRoute = output
                audioSettings.sampleRate = sampleRate
                audioSettings.buffer = buffer
                if (AudioEngine.running) {
                    AudioEngine.stop()
                    launchEngine(wantInput = true)
                }
                toast("ROUTING %s · %s · %s".format(input.label, output.label, buffer.label))
            }

            override fun onCrosstalk(enabled: Boolean) {
                AudioEngine.setCrosstalk(enabled)
                prefs.edit().putBoolean("crosstalk", enabled).apply()
            }

            override fun onBackgroundAudio(enabled: Boolean) {
                prefs.edit().putBoolean("backgroundAudio", enabled).apply()
                if (enabled) AudioService.start(this@MainActivity) else AudioService.stop(this@MainActivity)
            }

            override fun onSavePreset() = savePreset()

            override fun onPickPedal() = showPedalPicker()

            override fun onClearPresets() {
                val removed = repo.clearUserPresets()
                val pedals = ModulePresetStore(this@MainActivity).clearAll()
                toast("$removed PRESET & $pedals SLOT PEDAL DIHAPUS · PRESET PABRIK UTUH")
            }

            override fun onCalibration() {
                CalibrationSheet(this@MainActivity, object : CalibrationSheet.Callback {
                    override fun onApply(gateThreshold: Float, inputTrim: Float, crosstalk: Boolean) {
                        preset.setValue("gate", 0, gateThreshold)
                        preset.setValue("global", 0, inputTrim)
                        AudioEngine.setParam(Modules.ALL.indexOfFirst { it.id == "gate" }, 0, gateThreshold)
                        AudioEngine.setParam(Modules.ALL.indexOfFirst { it.id == "global" }, 0, inputTrim)
                        AudioEngine.setCrosstalk(crosstalk)
                        prefs.edit().putBoolean("crosstalk", crosstalk).apply()
                        audioSettings.inputGainDb = inputTrim
                        panel.preset = preset
                        toast("KALIBRASI DITERAPKAN · GATE %.0f dB".format(gateThreshold))
                    }
                }).show()
            }

            override fun onPedalDoc() {
                showSheet(PedalDocSheet(this@MainActivity).dialog { })
            }

            override fun onCheckUpdates() {
                toast("MEMERIKSA UPDATE…")
                runOtaCheck(force = true)
            }

            override fun onExportPresets() {
                exportLauncher.launch("altomagic-${System.currentTimeMillis()}.altopatch")
            }

            override fun onImportPresets() {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }

            override fun onAbout() {
                AboutSheet(this@MainActivity).let { showSheet(it) }
            }

            override fun onPrivacy() {
                LegalSheet(this@MainActivity, "Privacy policy", LegalText.PRIVACY).let { showSheet(it) }
            }

            override fun onDisclaimer() {
                LegalSheet(this@MainActivity, "Disclaimer", LegalText.DISCLAIMER).let { showSheet(it) }
            }

            override fun onContact() {
                AppActions.contactDeveloper(this@MainActivity)
            }

            override fun onRate() {
                AppActions.rateOnPlayStore(this@MainActivity)
            }

            override fun onVersion() {
                AppActions.copyBuildInfo(this@MainActivity)
            }
        }).show()
    }

    /** Input gain and output volume live in the global block; the settings own them. */
    private fun applyGainStaging() {
        val globalIndex = Modules.ALL.indexOfFirst { it.id == "global" }
        if (globalIndex < 0) return
        preset.setValue("global", 0, audioSettings.inputGainDb)
        preset.setValue("global", 1, audioSettings.outputVolume)
        AudioEngine.setParam(globalIndex, 0, audioSettings.inputGainDb)
        AudioEngine.setParam(globalIndex, 1, audioSettings.outputVolume)
        panel.preset = preset
    }

    private fun writePatchFile(uri: Uri) {
        var exported = 0
        runCatching {
            // One pass over the library: the old code rebuilt every preset a second
            // time just to count them.
            val library = repo.all()
            exported = library.size
            val presets = JSONArray()
            library.forEach { presets.put(it.toJson()) }
            val root = JSONObject().apply {
                put("format", "altopatch")
                put("version", 1)
                put("presets", presets)
            }
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(root.toString(2).toByteArray())
            }
        }.onSuccess {
            toast("PRESET DIEKSPOR · $exported PATCH")
        }.onFailure {
            toast("EKSPOR GAGAL · ${it.message}")
        }
    }

    private fun readPatchFile(uri: Uri) {
        runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("file kosong")
            val trimmed = raw.trim()
            val array = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONObject(trimmed).optJSONArray("presets") ?: JSONArray()
            }
            var imported = 0
            for (i in 0 until array.length()) {
                val preset = Preset.fromJson(array.getJSONObject(i))
                repo.saveUser(preset)
                imported++
            }
            loadPreset(bank, slot, quiet = true)
            toast("$imported PRESET DIIMPOR")
        }.onFailure {
            toast("IMPOR GAGAL · ${it.message}")
        }
    }

    private fun showOta(info: UpdateManager.UpdateInfo?, quiet: Boolean = false, attempt: Int = 0) {
        Trail.line("ota tawaran=${info?.versionName ?: "-"} quiet=$quiet attempt=$attempt")
        if (info == null) {
            if (!quiet) toast("SISTEM SUDAH TERBARU · v${BuildConfig.VERSION_NAME}")
            return
        }
        if (isFinishing || isDestroyed) return
        // A dialog cannot be attached while the activity is not resumed/attached
        // (launch, rotation, a system overlay). Retry a few times, then park it
        // for the next resume.
        if (!canShowDialog()) {
            pendingOta = info
            if (attempt < FOCUS_RETRIES) {
                root.postDelayed({ showOta(info, quiet, attempt + 1) }, FOCUS_RETRY_DELAY_MS)
            }
            return
        }
        pendingOta = null
        Trail.line("ota tampil v${info.versionName}")
        if (!isShowingOta()) {
            otaSheet = OtaSheet(this, info, updateManager) {
                // A content pack just landed in the preset bank: pick up the new names
                // without restarting the app.
                repo = PresetRepository(this)
                loadPreset(bank, slot, quiet = true)
            }.also { showSheet(it) }
        }
    }

    private fun isShowingOta(): Boolean = otaSheet?.isShowing == true

    private fun canShowDialog(): Boolean =
        !isFinishing && !isDestroyed &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            window?.decorView?.isAttachedToWindow == true

    // ------------------------------------------------------------------ utils

    /** One reusable toast: holding a preset arrow fires a dozen messages a second. */
    private fun toast(message: String) {
        toastView?.cancel()
        toastView = Toast.makeText(this, message, Toast.LENGTH_SHORT).also { it.show() }
    }

    private fun haptic(ms: Long) {
        if (!prefs.getBoolean("haptics", true)) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(ms)
        }
    }

    companion object {
        private const val REQ_MIC = 101

        /** One press of a volume key: 5 % is fine enough and five presses cross the range. */

        /** Test seam: lets a Robolectric launch simulate an older installed build. */
        @Volatile
        var otaManagerFactory: ((android.content.Context) -> UpdateManager)? = null
        private const val FOCUS_RETRIES = 6
        private const val FOCUS_RETRY_DELAY_MS = 400L
    }
}
