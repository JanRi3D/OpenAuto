package me.ri3d.openauto.carplay

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import me.ri3d.openauto.BluetoothScreen
import me.ri3d.openauto.ConnectionManager
import me.ri3d.openauto.LocalizedActivity
import me.ri3d.openauto.Perms
import me.ri3d.openauto.R
import me.ri3d.openauto.SettingsActivity
import me.ri3d.openauto.carplay.media.TouchContacts
import me.ri3d.openauto.settings.PairedPhones
import me.ri3d.openauto.settings.Prefs
import me.ri3d.openauto.settings.Rows
import me.ri3d.openauto.ui.BackGesture
import me.ri3d.openauto.ui.Dialogs
import me.ri3d.openauto.ui.Fonts
import me.ri3d.openauto.ui.IconView
import me.ri3d.openauto.ui.Insets
import me.ri3d.openauto.ui.ScenePage
import me.ri3d.openauto.ui.Skin

/** The guide covers the actual projection surface until the first decoded frame. */
class CarPlayActivity : LocalizedActivity(), CarPlayManager.Listener {
    companion object {
        private const val WIRED_PHONE = "wired_phone"
        private const val WIRELESS = "wireless"
        private const val VPN_CONSENT = 1002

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
    private lateinit var page: ScenePage
    private lateinit var corner: View
    private val surfaceView get() = output.view
    private var started = false
    private val contacts = TouchContacts()
    private var contentWidth = 1
    private var contentHeight = 1
    private var pendingWireless = false
    private var wiredPhone: String? = null

    // The Wi-Fi page and what has been entered on it. The password is never stored.
    private var wireless = false
    private var phone: String? = null
    private var hotspot = false
    private var network = ""
    private var networkField: EditText? = null
    private var passwordField: EditText? = null
    private var progress: TextView? = null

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
        page = findViewById(R.id.page)
        page.setSkin(Skin.NIGHT)
        Insets.fit(page)
        corner = findViewById(R.id.quick_corner)
        (corner as FrameLayout).addView(Dialogs.handle(this, IconView.CLOSE, R.string.cp_stop) { leave() })
        if (savedInstanceState == null) wiredPhone = intent.getStringExtra(WIRED_PHONE)
        wireless = savedInstanceState?.getBoolean(WIRELESS) ?: false
        phone = manager.settings.getString("phone", null)
        hotspot = manager.settings.getBoolean("hotspot", false)
        network = currentNetwork()
        BackGesture.register(this) { back() }
    }

    override fun followsSize() = !manager.busy && !manager.projecting && wiredPhone == null

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(WIRELESS, wireless)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wiredPhone = intent.getStringExtra(WIRED_PHONE)
    }

    override fun onResume() {
        super.onResume()
        page.forget() // a phone may have been paired, or the certificate added
        onCarPlayChanged()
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

    // ---- pages ---------------------------------------------------------------------------------

    override fun onCarPlayChanged() {
        page.visibility = if (manager.projecting) View.GONE else View.VISIBLE
        corner.visibility = if (manager.projecting) View.VISIBLE else View.GONE
        if (!manager.projecting) when {
            manager.busy -> connecting()
            wireless -> wirelessPage()
            else -> guide()
        }
        layoutVideo()
    }

    private fun connecting() {
        if (page.begin("connecting")) {
            page.header(getText(R.string.cp_title)) { back() }
            page.heroInMiddle(true)
            page.hero(null, getText(R.string.cp_connecting), null)
            page.rise(ScenePage.HIGH / 3f)
            page.waiting(getText(R.string.cp_unlocked), null)
            page.heading(getText(R.string.cp_log))
            progress = page.note("")
            page.space()
            page.small(R.string.cp_stop) { manager.stop() }
        }
        progress?.text = manager.logLines().takeLast(6).joinToString("\n")
    }

    private fun guide() {
        val ready = CarPlayIdentityStore(this).provisioned()
        val last = if (manager.logLines().isEmpty()) null else manager.status
        if (!page.begin("guide", ready, last)) return
        page.header(getText(R.string.cp_title)) { back() }
        page.button(-1, R.string.settings) { settings() }
        page.button(-1, R.string.setup_close) { finish() }
        page.heroInMiddle(true)
        page.hero(null, getText(R.string.cp_guide), last)
        page.rise(ScenePage.LOW)
        if (!ready) {
            page.main(-1, getText(R.string.guide_iphone_main), null) { settings() }
            page.text(getText(R.string.cp_no_identity))
            return
        }
        page.main(IconView.USB, getText(R.string.home_cable), getText(R.string.cp_usb_note)) { requestConnection(false) }
        page.heading(getText(R.string.cp_other))
        page.option(IconView.WIFI, getText(R.string.wireless), getText(R.string.cp_wifi_note)) { requestConnection(true) }
        page.option(IconView.TOUCH, getText(R.string.cp_play), getText(R.string.cp_without)) {
            startActivity(Intent(this, CarPlayPlaybackActivity::class.java))
        }
        page.option(IconView.ACTIVITY, getText(R.string.cp_check), getText(R.string.cp_without)) {
            startActivity(Intent(this, CarPlayCheckActivity::class.java))
        }
    }

    private fun wirelessPage() {
        val paired = PairedPhones(this)
        val addresses = paired.addresses()
        if (phone !in addresses) phone = null
        if (!page.begin("wireless", phone, hotspot, paired.names())) return
        page.header(getText(R.string.cp_wifi_title)) { back() }
        page.rise(ScenePage.LOW)
        if (addresses.isEmpty()) {
            page.heroInMiddle(true)
            page.hero(null, getText(R.string.guide_pair), null)
            page.main(IconView.BLUETOOTH, getText(R.string.guide_pair_open), null) { BluetoothScreen.SETTINGS.open(this) }
            page.button(-1, R.string.setup_close) { finish() }
            page.text(getText(R.string.cp_bluetooth))
            return
        }
        val gap = resources.getDimensionPixelSize(R.dimen.scene_gap)
        val phones = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        phones.addView(page.label(getText(R.string.cp_which), Fonts.SEMIBOLD, R.dimen.scene_title, page.skin().fg))
        for (address in addresses) {
            phones.addView(page.choice(IconView.PHONE, paired.label(address), getString(R.string.cp_ends, address.takeLast(5)),
                address == phone) { keep(); phone = address; wirelessPage() },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap })
        }
        page.hero(null, null, null)
        page.over(phones)
        page.main(IconView.WIFI, getText(R.string.connect), null) { connectWireless() }
        page.compact()
        page.add(Rows.toggle(this, getText(R.string.cp_hotspot), getText(R.string.cp_hotspot_note), hotspot, null) {
            keep()
            hotspot = it == 1
            page.post { wirelessPage() }
        }, -2, 0f)
        // Android 8+ chooses its own local hotspot name and password.
        if (hotspot && Build.VERSION.SDK_INT >= 26) {
            networkField = null
            passwordField = null
        } else {
            networkField = page.field(getText(R.string.cp_ssid), network)
            passwordField = page.field(getText(R.string.cp_password), "").apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                typeface = Fonts.get(this@CarPlayActivity, Fonts.MEDIUM)
                isSaveEnabled = false
            }
            if (!hotspot) page.note(getText(R.string.cp_network))
        }
        page.space()
        page.small(R.string.cp_pair_more) { keep(); BluetoothScreen.SETTINGS.open(this) }
    }

    /** Typed text survives rebuilding the page. */
    private fun keep() {
        networkField?.let { network = it.text.toString() }
    }

    @Suppress("DEPRECATION")
    private fun currentNetwork(): String {
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager
        val name = runCatching { wifi?.connectionInfo?.ssid?.trim('"') }.getOrNull()
        return name?.takeUnless { it == "<unknown ssid>" } ?: "OpenAuto"
    }

    private fun settings() {
        startActivity(Intent(this, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_CATEGORY, SettingsActivity.CARPLAY))
    }

    private fun back() {
        if (wireless && !manager.busy) {
            wireless = false
            onCarPlayChanged()
        } else {
            manager.stop()
            finish()
        }
    }

    /** The button over the picture. CarPlay may keep running while the dashboard is open. */
    private fun leave() {
        Dialogs.box(this, R.string.cp_title)
            .button(R.string.cp_stop, Dialogs.PLAIN) { manager.stop(); finish() }
            .button(R.string.to_dashboard, Dialogs.SAFE) { finish() }
            .show()
    }

    // ---- connecting ----------------------------------------------------------------------------

    private fun requestConnection(wireless: Boolean) {
        if (manager.busy) return
        if (!CarPlayIdentityStore(this).provisioned()) {
            settings()
            return
        }
        pendingWireless = wireless
        when {
            wireless && !Perms.hasBluetooth(this) -> Perms.requestBluetooth(this)
            Prefs(this).mic() && !Perms.hasMic(this) -> Perms.requestMic(this)
            else -> permitted()
        }
    }

    private fun permitted() {
        wireless = pendingWireless
        if (wireless) onCarPlayChanged() else connectWired()
    }

    private fun connectWireless() {
        val address = phone
        if (address == null) {
            Dialogs.info(this, getString(R.string.cp_wifi_title), getString(R.string.cp_pick_first))
            return
        }
        if (hotspot && !Perms.hasHotspot(this)) {
            Perms.requestHotspot(this)
            return
        }
        keep()
        try {
            manager.startWireless(network, passwordField?.text?.toString().orEmpty(), address, hotspot, stage.width, stage.height)
            manager.settings.edit().putString("phone", address).putBoolean("hotspot", hotspot).apply()
            passwordField?.text?.clear()
            wireless = false // after a failure the guide says what went wrong
        } catch (e: IllegalArgumentException) {
            Dialogs.info(this, getString(R.string.cp_wifi_title), e.message)
        }
    }

    private fun connectWired() {
        try {
            val consent = VpnService.prepare(this)
            if (consent == null) manager.startWired(stage.width, stage.height)
            else startActivityForResult(consent, VPN_CONSENT)
        } catch (_: RuntimeException) {
            Dialogs.info(this, getString(R.string.home_cable), getString(R.string.cp_vpn))
        }
    }

    @Deprecated("Platform callback retained for API 16")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VPN_CONSENT && resultCode == RESULT_OK) manager.startWired(stage.width, stage.height)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == Perms.REQ_BT && Perms.hasBluetooth(this)) requestConnection(true)
        // Voice input is optional. Playback still works if the user declines.
        if (code == Perms.REQ_MIC) permitted()
    }

    override fun onStart() {
        super.onStart()
        started = true
        manager.addListener(this)
        output.surface?.let { manager.setSurface(it) }
    }

    override fun onStop() {
        started = false
        keep()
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
    override fun onBackPressed() = back()
}
