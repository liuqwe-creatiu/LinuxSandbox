package com.linuxsandbox.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.linuxsandbox.app.ui.InstallScreen
import com.linuxsandbox.app.ui.MainViewModel
import com.linuxsandbox.app.ui.PermissionScreen
import com.linuxsandbox.app.ui.TerminalScreen
import com.linuxsandbox.app.ui.UiState

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private val storageReady = mutableStateOf(false)

    private val legacyPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshStorage() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshStorage()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val ready by storageReady
                val state by vm.state.collectAsState()
                if (!ready) {
                    PermissionScreen(onGrant = ::requestStorage, onSkip = {
                        prefs().edit().putBoolean(KEY_SKIPPED, true).apply()
                        refreshStorage()
                    })
                } else {
                    LaunchedEffect(Unit) { vm.begin() }
                    val session = vm.session
                    if (state is UiState.Ready && session != null) {
                        TerminalScreen(session = session, onReinstall = vm::reinstall)
                    } else {
                        InstallScreen(
                            state = state,
                            onResume = vm::install,
                            onPause = vm::pause,
                            onCleanRestart = vm::cleanAndRestart,
                            onRecheckStorage = vm::recheckStorage,
                            onOpenStorageSettings = ::openStorageSettings,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStorage()
    }

    private fun openStorageSettings() {
        try {
            startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun prefs() = getSharedPreferences("settings", MODE_PRIVATE)

    private fun hasStorage(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    private fun refreshStorage() {
        storageReady.value = hasStorage() || prefs().getBoolean(KEY_SKIPPED, false)
    }

    private fun requestStorage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermission.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            )
        }
    }

    companion object {
        private const val KEY_SKIPPED = "storage_skipped"
    }
}
