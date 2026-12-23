package me.ri3d.openauto.carplay

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import me.ri3d.openauto.R
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticator

/** Picks the two accessory files on the CarPlay page, checks that they belong together and keeps a private copy. */
class IdentityImport(private val host: Activity, state: Bundle?, private val changed: Runnable) {
    private companion object {
        const val CERTIFICATE_URI = "certificate_uri"
        const val PICK_CERTIFICATE = 1003
        const val PICK_KEY = 1004
    }

    // Android may recreate the activity while the second file picker is open.
    private var certificate: Uri? = state?.getString(CERTIFICATE_URI)?.let(Uri::parse)
    private var running = false
    private var message = 0

    fun running() = running
    /** What went wrong, or that the files are being checked. 0 if there is nothing to say. */
    fun message() = message
    fun certificateChosen() = certificate != null

    fun save(state: Bundle) {
        certificate?.let { state.putString(CERTIFICATE_URI, it.toString()) }
    }

    /** Opens the file picker for the certificate, then for the key. */
    fun pick() {
        if (running) return
        val picker = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*" // File managers often report both files as opaque binary data.
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
        try {
            host.startActivityForResult(picker, if (certificate == null) PICK_CERTIFICATE else PICK_KEY)
        } catch (_: ActivityNotFoundException) {
            show(R.string.cp_no_picker)
        } catch (_: SecurityException) {
            show(R.string.cp_import_read_error)
        }
    }

    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != PICK_CERTIFICATE && requestCode != PICK_KEY) return
        if (resultCode != Activity.RESULT_OK || running) return
        val uri = data?.data
        val first = certificate
        when {
            uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrEmpty() ->
                show(R.string.cp_import_read_error)
            requestCode == PICK_CERTIFICATE -> {
                certificate = uri
                show(0)
            }
            first == null || first == uri -> show(R.string.cp_import_invalid)
            else -> install(first, uri)
        }
    }

    private fun install(first: Uri, key: Uri) {
        running = true
        show(R.string.cp_importing)
        val store = CarPlayIdentityStore(host.applicationContext)
        Thread({
            val result = try {
                store.importIdentity(first, key)
                0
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
            host.runOnUiThread {
                running = false
                certificate = null // after a mistake, start again with the first file
                show(result)
            }
        }, "carplay-identity-import").start()
    }

    private fun show(next: Int) {
        message = next
        if (!host.isFinishing) changed.run()
    }
}
