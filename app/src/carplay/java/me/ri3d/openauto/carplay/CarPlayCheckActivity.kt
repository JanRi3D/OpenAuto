package me.ri3d.openauto.carplay

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.media.SoftwareOpusEncoder
import java.security.SecureRandom
import me.ri3d.openauto.LocalizedActivity
import me.ri3d.openauto.R
import me.ri3d.openauto.ui.IconView
import me.ri3d.openauto.ui.ScenePage

/** Local compatibility check. It never opens a phone connection or reports iPhone acceptance. */
class CarPlayCheckActivity : LocalizedActivity() {
    private class Result(val good: Boolean, val text: String)

    private lateinit var page: ScenePage
    private val results = mutableListOf<Result>() // main thread
    private var finished = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        page = ScenePage.create(this)
        start()
    }

    override fun followsSize() = true

    private fun render() {
        val good = results.all { it.good }
        if (!page.begin(results.size, finished)) return
        page.header(getText(R.string.cp_check)) { finish() }
        page.button(-1, R.string.setup_close) { finish() }
        page.heroInMiddle(true)
        page.hero(null, getText(if (!finished) R.string.cp_check_run else if (good) R.string.cp_check_good else R.string.cp_check_bad), null)
        page.rise(if (finished && good) ScenePage.HIGH / 2f else ScenePage.LOW)
        when {
            !finished -> page.waiting(getText(R.string.trial_playing), null)
            good -> page.main(IconView.CHECK, getText(R.string.setup_done), null) { finish() }
            else -> page.main(IconView.RETRY, getText(R.string.setup_retry), null) { start() }
        }
        page.heading(getText(R.string.cp_check_parts))
        for (result in results) page.check(result.good, result.text)
        page.space()
        if (finished) page.note(getText(R.string.cp_check_local))
    }

    private fun start() {
        results.clear()
        finished = false
        render()
        Thread({
            Log.i("CarPlayCheck", "Platform API ${Build.VERSION.SDK_INT}")
            if (Build.VERSION.SDK_INT < 21) checkPart(R.string.cp_part_library) {
                System.loadLibrary("carplayusb")
            }
            if (!CarPlayIdentityStore(this).provisioned()) result(false, getString(R.string.cp_check_skip))
            else checkPart(R.string.cp_part_identity) {
                val signer=CarPlayIdentityStore(this).accessory()
                check(signer.protocolMajor()==3)
                check(signer.signChallenge(ByteArray(32).also{SecureRandom().nextBytes(it)}).size==64)
                val peer=AirPlayCrypto.x25519Generate()
                val response=MfiSapAuthSetup.handle(byteArrayOf(1)+peer.publicKey,signer)
                check(response!=null && response.size>104)
            }
            checkPart(R.string.cp_part_crypto) {
                val key=ByteArray(32).also{SecureRandom().nextBytes(it)}
                val message="OpenAuto CarPlay".toByteArray()
                val sealed=AirPlayCrypto.chachaSeal(key,ByteArray(12),message)
                check(AirPlayCrypto.chachaOpen(key,ByteArray(12),sealed).contentEquals(message))
                val pair=AirPlayCrypto.ed25519Generate();val signature=AirPlayCrypto.ed25519Sign(pair.privateKey,message)
                check(AirPlayCrypto.ed25519Verify(pair.publicKey,message,signature))
                val saved=CarPlayIdentityStore(this).airPlay();check(saved.privateKey.size==32 && saved.publicKey.size==32)
            }
            checkPart(R.string.cp_part_messages) {
                val wire=BplistCodec.encode(linkedMapOf("name" to "OpenAuto","ok" to true))
                check((BplistCodec.decode(wire) as Map<*,*>)["ok"]==true)
                val cipher=ControlCipher(ByteArray(32),ByteArray(32))
                check(cipher.decrypt(cipher.encrypt(byteArrayOf(1,2,3))).data.contentEquals(byteArrayOf(1,2,3)))
            }
            checkPart(R.string.cp_part_mic) {
                val opus=SoftwareOpusEncoder(32000)
                try {check(opus.available);check(opus.encode(ByteArray(1920)).isNotEmpty())}finally{opus.close()}
            }
            checkPart(R.string.cp_part_usb) {
                Log.i("CarPlayCheck", CarPlayTlsCheck.run())
            }
            runOnUiThread { finished = true; render() }
        }, "carplay-local-check").start()
    }

    private fun checkPart(name: Int, block: () -> Unit) {
        val text = getString(name)
        try {
            block()
            result(true, text)
        } catch (error: Throwable) {
            result(false, "$text (${error.javaClass.simpleName})")
            Log.e("CarPlayCheck", "Local compatibility check failed: $text", error)
        }
    }

    private fun result(good: Boolean, text: String) {
        Log.i("CarPlayCheck", (if (good) "PASS   " else "FAIL   ") + text)
        runOnUiThread { results.add(Result(good, text)); render() }
    }
}
