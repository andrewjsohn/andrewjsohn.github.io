package com.andrewjsohn.giveawayauditor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import com.andrewjsohn.giveawayauditor.ui.AppTheme
import com.andrewjsohn.giveawayauditor.ui.MainScreen
import java.io.File

/** Things the screens ask the Android side to do (browser, files, clipboard, sharing). */
interface Platform {
    fun openUrl(url: String)
    fun copy(label: String, text: String)
    fun shareText(text: String)
    fun saveAuditZip()
    fun shareAuditZip()
    fun pickImportFile(onText: (name: String, text: String) -> Unit)
}

class MainActivity : ComponentActivity(), Platform {
    private val vm: GiveawayViewModel by viewModels()
    private var importCallback: ((String, String) -> Unit)? = null

    // The ZIP bytes live in the ViewModel, so a rotation while the picker is open doesn't lose them.
    private val createZip = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val bytes = vm.pendingZip
        vm.pendingZip = null
        if (uri == null) return@registerForActivityResult
        if (bytes == null) {
            runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
            toast("Couldn't save: the app was restarted. Tap Save ZIP again.")
            return@registerForActivityResult
        }
        runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }
            .onSuccess { toast("Audit bundle saved.") }
            .onFailure { toast("Couldn't save: ${it.message}") }
    }

    private val openText = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val cb = importCallback
        importCallback = null
        if (uri != null && cb != null) {
            runCatching {
                val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                cb(name, text)
            }.onFailure { toast("Couldn't read the file: ${it.message}") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only a fresh launch carries a new OAuth redirect; a restored or relaunched-from-recents one is stale.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) handleIntent(intent)
        setContent { AppTheme { MainScreen(vm, this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "giveawayauditor" && data.host == "oauth") {
            vm.handleRedirect(data)
            setIntent(Intent(this, MainActivity::class.java))
        }
    }

    override fun openUrl(url: String) {
        runCatching { CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url)) }
            .recoverCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast("No browser found.") }
    }

    override fun copy(label: String, text: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        toast("Copied.")
    }

    override fun shareText(text: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    override fun saveAuditZip() {
        vm.buildAuditZip { createZip.launch(vm.auditFileName()) }
    }

    override fun shareAuditZip() {
        vm.buildAuditZip { bytes ->
            vm.pendingZip = null
            runCatching {
                val dir = File(cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val f = File(dir, vm.auditFileName())
                f.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
                val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(send, "Share audit bundle"))
            }.onFailure { toast("Export failed: ${it.message}") }
        }
    }

    override fun pickImportFile(onText: (name: String, text: String) -> Unit) {
        importCallback = onText
        openText.launch(arrayOf("text/*", "application/csv", "application/octet-stream"))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
