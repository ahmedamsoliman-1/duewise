package com.duewise.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duewise.app.ui.navigation.DuewiseNavigation
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme
import com.duewise.app.ui.theme.shouldUseDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Duewise shows private documents; block screenshots and recents previews.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        handleAuthIntent(intent)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val dark = shouldUseDarkTheme(state.theme, isSystemInDarkTheme())
            val systemBars = WindowInsetsControllerCompat(window, window.decorView)
            SideEffect {
                systemBars.isAppearanceLightStatusBars = !dark
                systemBars.isAppearanceLightNavigationBars = !dark
            }
            DuewiseTheme(state.theme) {
                DuewiseNavigation(state = state, viewModel = viewModel, onExport = ::shareExport)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val expected = Uri.parse(BuildConfig.RAQIB_REDIRECT_URI)
        val registered = data.scheme == expected.scheme &&
            data.host == expected.host &&
            (data.path ?: "") == (expected.path ?: "")
        val custom = data.scheme == "duewise" && data.host == "auth" && data.path == "/callback"
        if (registered || custom) viewModel.handleAuthRedirect(data)
    }

    private fun shareExport() {
        viewModel.export { payload ->
            lifecycleScope.launch {
                val file = runCatching {
                    withContext(Dispatchers.IO) {
                        val directory = File(cacheDir, "exports").apply { mkdirs() }
                        directory.listFiles()?.forEach(File::delete)
                        File(directory, "duewise-export-${LocalDate.now()}.json").apply {
                            writeText(payload, Charsets.UTF_8)
                        }
                    }
                }.getOrElse {
                    Toast.makeText(this@MainActivity, "Couldn't prepare the export. No data was shared.", Toast.LENGTH_LONG).show()
                    return@launch
                }
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Duewise data export")
                    clipData = ClipData.newUri(contentResolver, "Duewise JSON export", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(Intent.createChooser(share, "Share Duewise export"))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this@MainActivity, "No app is available to share the export.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
