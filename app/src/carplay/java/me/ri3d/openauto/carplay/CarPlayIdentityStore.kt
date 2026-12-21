package me.ri3d.openauto.carplay

import android.content.Context
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import com.shilapi.xcertplay.airplay.PairingStore
import com.shilapi.xcertplay.mfi.MfiAuthenticator
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator
import org.bouncycastle.util.encoders.Base64
import java.io.File
import java.io.IOException

/** Accessory credentials and AirPlay pairing keys are deliberately separate stores. */
class CarPlayIdentityStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("carplay-pairings", Context.MODE_PRIVATE)
    private companion object {
        // Connection setup and Receiver check create separate stores on separate threads.
        val identityLock = Any()
    }

    // Only the accessory integrator provisions this directory. The APK has no CarPlay identity.
    private val directory get() = File(context.filesDir, "carplay-identity")

    fun provisioned(): Boolean =
        File(directory, LocalMfiAuthenticator.KEY_FILE).isFile &&
        File(directory, LocalMfiAuthenticator.CERTIFICATE_FILE).isFile

    fun accessory(): MfiAuthenticator {
        val local = try {
            LocalMfiAuthenticator.load(directory)
        } catch (_: LocalMfiAuthenticator.IdentityException) {
            throw IOException("CarPlay accessory identity missing or invalid")
        }
        return object : MfiAuthenticator {
            override fun protocolMajor() = local.protocolMajor()
            override fun readCertificate(maximumOutputLength: Int) = local.readCertificate(maximumOutputLength)
            override fun signChallenge(challenge: ByteArray) = local.signDigest(challenge)
        }
    }

    fun airPlay(): AirPlayIdentity {
        return synchronized(identityLock) {
        val secret=prefs.getString("private",null)
        val public=prefs.getString("public",null)
        val id=prefs.getString("id",null)
        if(secret!=null && public!=null && id!=null) {
            try {
                val s=Base64.decode(secret);val p=Base64.decode(public)
                if(s.size==32 && p.size==32 && id.isNotEmpty() &&
                    org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters(s,0).generatePublicKey().encoded.contentEquals(p)) return@synchronized AirPlayIdentity(s,p,id)
            } catch(_:RuntimeException) { }
            // Regeneration is explicit to a corrupted local pairing identity, not accessory credentials.
            prefs.edit().clear().commit()
        }
        val generated=AirPlayIdentity.generate()
        check(prefs.edit().putString("private",Base64.toBase64String(generated.privateKey))
            .putString("public",Base64.toBase64String(generated.publicKey)).putString("id",generated.pairingId).commit())
        generated
        }
    }

    fun pairings(): PairingStore {
        val store=PairingStore { id,key ->
            require(id.length<=256 && key.size==32) { "Invalid pairing identity" }
            val name="controller."+Base64.toBase64String(id.toByteArray(Charsets.UTF_8))
            synchronized(this) {
                val keys=prefs.all.keys.filter { it.startsWith("controller.") }
                require(keys.size<32 || prefs.contains(name)) { "Too many paired controllers" }
                check(prefs.edit().putString(name,Base64.toBase64String(key)).commit())
            }
        }
        val entries=prefs.all.entries.filter {it.key.startsWith("controller.")}.take(32)
        entries.forEach { entry ->
            try {
                val id=String(Base64.decode(entry.key.substringAfter("controller.")),Charsets.UTF_8)
                val key=Base64.decode(entry.value as String)
                if(id.length<=256 && key.size==32) store.save(id,key)
            } catch(_:Exception) { prefs.edit().remove(entry.key).apply() }
        }
        return store
    }
}
