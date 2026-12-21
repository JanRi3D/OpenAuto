package me.ri3d.openauto.carplay

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.net.Uri
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*
import me.ri3d.openauto.ConnectionManager
import me.ri3d.openauto.LocalizedActivity
import me.ri3d.openauto.Perms
import me.ri3d.openauto.R
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator
import me.ri3d.openauto.carplay.media.TouchContacts
import me.ri3d.openauto.settings.Prefs
import me.ri3d.openauto.ui.BarlowText
import me.ri3d.openauto.ui.BackGesture
import me.ri3d.openauto.ui.Dialogs
import me.ri3d.openauto.ui.Fonts
import me.ri3d.openauto.ui.Insets

/** The setup panel overlays the actual projection surface until the first decoded frame. */
class CarPlayActivity : LocalizedActivity(), CarPlayManager.Listener {
    companion object {
        private const val WIRED_PHONE = "wired_phone"
        private const val CERTIFICATE_URI = "certificate_uri"
        private const val PICK_CERTIFICATE = 1003
        private const val PICK_KEY = 1004

        /** A tap on CarPlay opens setup. A recognised USB phone goes straight to the wired flow. */
        @JvmStatic fun open(from: Activity, wiredPhone: UsbDevice?): Boolean {
            val androidAuto = ConnectionManager.get(from)
            if (androidAuto.isBusy) {
                Dialogs.info(from, from.getString(R.string.cp_title), from.getString(R.string.cp_aa_busy))
                return false
            }
            androidAuto.clearError()
            val intent = Intent(from, CarPlayActivity::class.java)
            if (wiredPhone != null) intent.putExtra(WIRED_PHONE, wiredPhone.deviceName)
            from.startActivity(intent)
            return true
        }
    }

    private lateinit var manager: CarPlayManager
    private lateinit var stage: FrameLayout
    private lateinit var output: ReceiverSurface
    private val surfaceView get() = output.view
    private var started = false
    private lateinit var setup: ScrollView
    private lateinit var status: TextView
    private lateinit var importRow: View
    private lateinit var modes: View
    private lateinit var disconnect: View
    private val idleControls = mutableListOf<View>()
    private val contacts = TouchContacts()
    private var contentWidth = 1
    private var contentHeight = 1
    private var pendingWireless = false
    private var wiredPhone: String? = null
    private var certificateUri: Uri? = null
    private var importing = false
    private var importResult = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = CarPlayManager.get(this)
        setContentView(R.layout.activity_projection)
        if (Prefs(this).keepScreenOn()) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Insets.systemBars(window)
        stage = findViewById(R.id.stage)
        output = ReceiverSurface(this) { surface ->
            if (surface == null) manager.touch(contacts.release())
            if (started) manager.setSurface(surface)
        }
        stage.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))
        surfaceView.setOnTouchListener { _, event -> onTouch(event) }
        stage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutVideo() }
        findViewById<View>(R.id.close).setOnClickListener { manager.stop(); finish() }
        findViewById<View>(R.id.status).visibility = View.GONE
        buildSetup()
        certificateUri = savedInstanceState?.getString(CERTIFICATE_URI)?.let(Uri::parse)
        if (savedInstanceState == null) wiredPhone = intent.getStringExtra(WIRED_PHONE)
        BackGesture.register(this) { manager.stop(); finish() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Android may recreate the activity while the second file picker is open.
        certificateUri?.let { outState.putString(CERTIFICATE_URI, it.toString()) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wiredPhone = intent.getStringExtra(WIRED_PHONE)
    }

    override fun onResume() {
        super.onResume()
        // Wait for the stage dimensions and consume the attachment only once, including
        // when Android returns from microphone permission or VPN consent.
        if (wiredPhone != null) stage.post {
            val name = wiredPhone ?: return@post
            if (!started || isFinishing) return@post
            wiredPhone = null
            if (!manager.busy && ConnectionManager.get(this).findCarPlayCandidate()?.deviceName == name &&
                CarPlayIdentityStore(this).provisioned()) {
                requestConnection(wireless = false)
            }
        }
    }

    private fun buildSetup() {
        setup = ScrollView(this).apply {
            setBackgroundResource(R.drawable.bg_launcher)
            isFillViewport = true
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }
        setup.addView(box)
        fun add(view: View, top: Int = 0) {
            val width = minOf(resources.displayMetrics.widthPixels - dp(36), dp(710))
            box.addView(view, LinearLayout.LayoutParams(width, -2).apply { topMargin = dp(top) })
        }
        fun label(id: Int, size: Float, color: Int = R.color.fg) = BarlowText(this).apply {
            setText(id)
            textSize = size
            setFont(if (size >= 18f) Fonts.SEMIBOLD else Fonts.MEDIUM)
            setTextColor(resources.getColor(color))
        }
        fun row() = LinearLayout(this).also { add(it, 9) }
        fun action(parent: LinearLayout, title: Int, accent: Boolean = false,
                   idleOnly: Boolean = true, run: () -> Unit): View {
            val button = label(title, 17f, if (accent) R.color.on_accent else R.color.fg)
            button.gravity = Gravity.CENTER
            button.isFocusable = true
            button.setBackgroundResource(if (accent) R.drawable.bg_tile_accent else R.drawable.bg_tile)
            button.setOnClickListener { run() }
            parent.addView(button, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                if (parent.childCount > 0) leftMargin = dp(10)
            })
            if (idleOnly) idleControls.add(button)
            return button
        }

        add(label(R.string.cp_title, 28f))
        status = label(R.string.cp_no_identity, 16f, R.color.muted)
        status.maxLines = 3
        add(status, 3)
        importRow = row().also {
            action(it, R.string.cp_import_identity, accent = true) { promptForIdentityFile() }
        }
        modes = row().also {
            action(it, R.string.cp_usb) { requestConnection(false) }
            action(it, R.string.wireless) { requestConnection(true) }
        }
        add(label(R.string.cp_testing, 20f), 18)
        add(label(R.string.cp_trial_hint, 15f, R.color.muted), 2)
        val local = row()
        action(local, R.string.cp_play) {
            startActivity(Intent(this, CarPlayPlaybackActivity::class.java))
        }
        action(local, R.string.cp_check) {
            startActivity(Intent(this, CarPlayCheckActivity::class.java))
        }
        val controls = row()
        action(controls, R.string.cp_log, idleOnly = false) {
            val log = manager.logLines().joinToString("\n").ifBlank { getString(R.string.cp_empty) }
            Dialogs.info(this, getString(R.string.cp_log), log)
        }
        disconnect = action(controls, R.string.cp_stop, idleOnly = false) { manager.stop() }
        stage.addView(setup, FrameLayout.LayoutParams(-1, -1))
        Insets.fit(setup)
    }

    private fun promptForIdentityFile(certificate: Uri? = null) {
        if (manager.busy || importing || isFinishing) return
        val first = certificate == null
        Dialogs.builder(this, if (first) R.string.cp_certificate_title else R.string.cp_key_title)
            .setMessage(if (first) R.string.cp_certificate_hint else R.string.cp_key_hint)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(if (first) R.string.cp_pick_certificate else R.string.cp_pick_key) { _, _ ->
                val picker = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*" // File managers often report both files as opaque binary data.
                    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }
                certificateUri = certificate
                try {
                    startActivityForResult(picker, if (first) PICK_CERTIFICATE else PICK_KEY)
                } catch (_: ActivityNotFoundException) {
                    certificateUri = null
                    showImportResult(R.string.cp_no_picker)
                } catch (_: SecurityException) {
                    certificateUri = null
                    showImportResult(R.string.cp_import_read_error)
                }
            }.show()
    }

    private fun identityFileSelected(requestCode: Int, resultCode: Int, data: Intent?) {
        val certificate = certificateUri
        certificateUri = null
        if (resultCode != RESULT_OK || manager.busy || importing || isFinishing) return
        val uri = data?.data
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrEmpty()) {
            showImportResult(R.string.cp_import_read_error)
        } else if (requestCode == PICK_CERTIFICATE) {
            promptForIdentityFile(uri)
        } else if (certificate == null || certificate == uri) {
            showImportResult(R.string.cp_import_invalid)
        } else {
            importIdentity(certificate, uri)
        }
    }

    private fun importIdentity(certificate: Uri, key: Uri) {
        importing = true
        onCarPlayChanged()
        val store = CarPlayIdentityStore(applicationContext)
        Thread({
            val result = try {
                store.importIdentity(certificate, key)
                R.string.cp_import_success
            } catch (e: LocalMfiAuthenticator.IdentityException) {
                when (e.reason) {
                    LocalMfiAuthenticator.Reason.MISMATCHED -> R.string.cp_import_mismatch
                    LocalMfiAuthenticator.Reason.LENGTH -> R.string.cp_import_size
                    else -> R.string.cp_import_invalid
                }
            } catch (_: Exception) {
                // Provider errors can contain private paths or file contents.
                R.string.cp_import_read_error
            }
            runOnUiThread {
                importing = false
                showImportResult(result)
            }
        }, "carplay-identity-import").start()
    }

    private fun showImportResult(message: Int) {
        importResult = message
        if (!started || isFinishing) return
        importResult = 0
        onCarPlayChanged()
        Dialogs.info(this, getString(R.string.cp_import_identity), getString(message))
    }

    private fun requestConnection(wireless: Boolean) {
        if (manager.busy || importing) return
        if (!CarPlayIdentityStore(this).provisioned()) {
            promptForIdentityFile()
            return
        }
        pendingWireless = wireless
        when {
            wireless && !Perms.hasBluetooth(this) -> Perms.requestBluetooth(this)
            Prefs(this).mic() && !Perms.hasMic(this) -> Perms.requestMic(this)
            wireless -> wirelessOptions()
            else -> connectWired()
        }
    }

    @SuppressLint("MissingPermission") // requestConnection checks the paired device permission first.
    @Suppress("DEPRECATION")
    private fun wirelessOptions() {
        val devices = runCatching {
            BluetoothAdapter.getDefaultAdapter()?.bondedDevices.orEmpty().sortedBy { it.name ?: it.address }
        }.getOrDefault(emptyList())
        if (devices.isEmpty()) {
            Dialogs.info(this, getString(R.string.wireless), getString(R.string.cp_bluetooth))
            return
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(10))
        }
        val saved = manager.settings.getString("phone", null)
        val phones = Spinner(this).apply {
            adapter = ArrayAdapter(this@CarPlayActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(getString(R.string.cp_select_phone)) +
                    devices.map { (it.name ?: "Bluetooth") + " · " + it.address.takeLast(5) })
            setSelection(devices.indexOfFirst { it.address == saved } + 1)
        }
        val hotspot = CheckBox(this).apply {
            setText(R.string.cp_hotspot)
            isChecked = manager.settings.getBoolean("hotspot", false)
        }
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager
        val current = runCatching { wifi?.connectionInfo?.ssid?.trim('"') }.getOrNull()
        val ssid = EditText(this).apply {
            setHint(R.string.cp_ssid)
            isSingleLine = true
            setText(current?.takeUnless { it == "<unknown ssid>" } ?: "OpenAuto")
        }
        val password = EditText(this).apply {
            setHint(R.string.cp_password)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false
        }
        fun networkFields() {
            val show = !hotspot.isChecked || Build.VERSION.SDK_INT < 26
            ssid.visibility = if (show) View.VISIBLE else View.GONE
            password.visibility = ssid.visibility
        }
        hotspot.setOnCheckedChangeListener { _, _ -> networkFields() }
        networkFields()
        for (v in listOf(phones, hotspot, ssid, password)) form.addView(v)
        form.addView(BarlowText(this).apply { setText(R.string.cp_network) })
        val dialog = Dialogs.builder(this, R.string.wireless)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.connect, null).show()
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val phone = devices.getOrNull(phones.selectedItemPosition - 1)
            if (phone == null) {
                phones.performClick()
                return@setOnClickListener
            }
            if (hotspot.isChecked && !Perms.hasHotspot(this)) {
                Perms.requestHotspot(this)
                return@setOnClickListener
            }
            try {
                manager.startWireless(ssid.text.toString(), password.text.toString(), phone.address,
                    hotspot.isChecked, stage.width, stage.height)
                manager.settings.edit().putString("phone", phone.address).putBoolean("hotspot", hotspot.isChecked).apply()
                password.text.clear()
                dialog.dismiss()
            } catch (e: IllegalArgumentException) {
                Dialogs.info(this, getString(R.string.wireless), e.message)
            }
        }
    }

    private fun connectWired() {
        try {
            val consent = VpnService.prepare(this)
            if (consent == null) manager.startWired(stage.width, stage.height)
            else startActivityForResult(consent, 1002)
        } catch (_: RuntimeException) {
            Dialogs.info(this, getString(R.string.cp_usb), getString(R.string.cp_vpn))
        }
    }

    @Deprecated("Platform callback retained for API 16")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            1002 -> if (resultCode == RESULT_OK) manager.startWired(stage.width, stage.height)
            PICK_CERTIFICATE, PICK_KEY -> identityFileSelected(requestCode, resultCode, data)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == Perms.REQ_BT && Perms.hasBluetooth(this)) requestConnection(true)
        if (code == Perms.REQ_MIC) {
            // Voice input is optional. Playback still works if the user declines.
            if (pendingWireless) wirelessOptions() else connectWired()
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        manager.addListener(this)
        if (importResult != 0) showImportResult(importResult)
        output.surface?.let { manager.setSurface(it) }
    }

    override fun onStop() {
        started = false
        manager.touch(contacts.release())
        manager.setSurface(null)
        manager.removeListener(this)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && ::manager.isInitialized) manager.touch(contacts.release())
        if (hasFocus) Insets.systemBars(window)
    }

    override fun onCarPlayChanged() {
        val needsIdentity = !manager.busy && !CarPlayIdentityStore(this).provisioned()
        importRow.visibility = if (needsIdentity) View.VISIBLE else View.GONE
        modes.visibility = if (needsIdentity) View.GONE else View.VISIBLE
        status.text = when {
            importing -> getString(R.string.cp_importing)
            needsIdentity -> getString(R.string.cp_no_identity)
            manager.logLines().isEmpty() -> getString(R.string.cp_setup)
            else -> manager.status
        }
        setup.visibility = if (manager.projecting) View.GONE else View.VISIBLE
        val idle = !manager.busy && !importing
        idleControls.forEach { it.isEnabled = idle; it.alpha = if (idle) 1f else .45f }
        disconnect.visibility = if (manager.busy) View.VISIBLE else View.GONE
        layoutVideo()
    }

    private fun layoutVideo() {
        if(stage.width<=0 || stage.height<=0)return
        val ratio=manager.displayWidth.toDouble()/manager.displayHeight
        contentWidth=stage.width;contentHeight=(contentWidth/ratio).toInt()
        if(contentHeight>stage.height){contentHeight=stage.height;contentWidth=(contentHeight*ratio).toInt()}
        contentWidth=contentWidth.coerceAtLeast(1);contentHeight=contentHeight.coerceAtLeast(1)
        val p=surfaceView.layoutParams as FrameLayout.LayoutParams
        if(p.width!=contentWidth || p.height!=contentHeight){p.width=contentWidth;p.height=contentHeight;p.gravity=Gravity.CENTER;surfaceView.layoutParams=p}
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun onTouch(event:MotionEvent):Boolean {
        if(!manager.projecting)return true
        if(event.actionMasked==MotionEvent.ACTION_CANCEL){manager.touch(contacts.release());return true}
        val excluded=if(event.actionMasked==MotionEvent.ACTION_UP || event.actionMasked==MotionEvent.ACTION_POINTER_UP)event.actionIndex else -1
        val points=(0 until event.pointerCount).filter{it!=excluded}.map{TouchContacts.Point(event.getPointerId(it),event.getX(it).toDouble(),event.getY(it).toDouble())}
        manager.touch(contacts.update(points,0.0,0.0,contentWidth.toDouble(),contentHeight.toDouble()));return true
    }
    @Deprecated("Platform callback retained for API 16")
    @SuppressLint("GestureBackNavigation") // API33+ gesture callback registered separately; older radios use Back.
    override fun onBackPressed(){manager.stop();super.onBackPressed()}
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
}
