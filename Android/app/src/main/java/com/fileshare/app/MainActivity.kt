package com.fileshare.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import com.fileshare.app.data.SettingsRepository
import com.fileshare.app.data.Strings
import com.fileshare.app.model.DeviceInfo
import com.fileshare.app.model.TransferItem
import com.fileshare.app.net.IncomingOffer
import com.fileshare.app.net.TransferClient
import com.fileshare.app.net.TransferForegroundService
import com.fileshare.app.ui.*
import com.fileshare.app.ui.theme.FileShareTheme
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var settings: SettingsRepository
    private var service: TransferForegroundService? = null
    private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as TransferForegroundService.LocalBinder).getService()
            bound = true
            attachServiceCallbacks()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            bound = false
            service = null
        }
    }

    // UI state, lives in the Activity and is passed down into Compose
    private var screenState by mutableStateOf(Screen.HOME)
    private var devicesState by mutableStateOf(listOf<DeviceInfo>())
    private var incomingState by mutableStateOf<IncomingUiState?>(null)
    private var progressState by mutableStateOf(ProgressUiState("", 0f, false))
    private var pendingOffer: IncomingOffer? = null

    private var themeState by mutableStateOf("System")
    private var languageState by mutableStateOf(Strings.ENGLISH)
    private var deviceNameState by mutableStateOf("")
    private var downloadFolderLabel by mutableStateOf("")
    private var parallelState by mutableStateOf(3)

    private var pendingSendTargetDevice: DeviceInfo? = null
    private var showSendChoiceDialog by mutableStateOf(false)

    // File/folder pickers (Storage Access Framework)
    private val pickFilesLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) startSending(uris, null)
    }
    private val pickFolderToSendLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startSending(emptyList(), uri)
        }
    }
    private val pickDownloadFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            settings.downloadTreeUri = uri.toString()
            settings.downloadPlainPath = null // a manual SAF pick always takes precedence
            downloadFolderLabel = uri.path ?: uri.toString()
        }
    }
    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Android 8.0-9 only: a single legacy storage permission lets us write straight
    // to the public Downloads folder, no SAF picker needed at all.
    private val legacyStoragePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setupLegacyDownloadsFolder()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)

        themeState = settings.theme
        languageState = settings.language
        Strings.lang = languageState
        deviceNameState = settings.deviceName
        parallelState = settings.parallelStreams
        downloadFolderLabel = settings.downloadPlainPath
            ?: settings.downloadTreeUri?.let { Uri.parse(it).path ?: it }
            ?: Strings.get("notSelected")

        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        // Files can't be received until a download folder is chosen — set one up
        // automatically on first launch instead of leaving the user stuck.
        setupFirstRunDownloadFolderIfNeeded()

        startForegroundService(Intent(this, TransferForegroundService::class.java))
        bindService(Intent(this, TransferForegroundService::class.java), connection, Context.BIND_AUTO_CREATE)

        setContent {
            FileShareTheme(themeMode = themeState) {
                Surface {
                    if (screenState == Screen.SETTINGS) {
                        SettingsScreen(
                            initialDeviceName = deviceNameState,
                            initialTheme = themeState,
                            initialLanguage = languageState,
                            downloadFolderLabel = downloadFolderLabel,
                            initialParallelStreams = parallelState,
                            onChooseFolder = { pickDownloadFolderLauncher.launch(null) },
                            onSave = { newName, newTheme, newLanguage, newParallel ->
                                deviceNameState = newName
                                themeState = newTheme
                                languageState = newLanguage
                                parallelState = newParallel

                                settings.deviceName = newName
                                settings.theme = newTheme
                                settings.language = newLanguage
                                settings.parallelStreams = newParallel

                                Strings.lang = newLanguage
                                service?.discovery?.updateSelfName(newName)
                            },
                            onBack = { screenState = Screen.HOME }
                        )
                    } else {
                        MainScreen(
                            devices = devicesState,
                            onRefreshRequested = { refreshDevices() },
                            onSendClicked = { screenState = Screen.DEVICE_LIST; refreshDevices() },
                            onDeviceSelected = { device ->
                                pendingSendTargetDevice = device
                                showSendChoiceDialog = true
                            },
                            onSettingsClicked = { screenState = Screen.SETTINGS },
                            incoming = incomingState,
                            onAccept = { respondToOffer(true) },
                            onDecline = { respondToOffer(false) },
                            progress = progressState,
                            screen = screenState,
                            onBack = { screenState = Screen.HOME }
                        )

                        if (showSendChoiceDialog) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showSendChoiceDialog = false },
                                title = { androidx.compose.material3.Text(Strings.get("whatToSend")) },
                                text = { },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(onClick = {
                                        showSendChoiceDialog = false
                                        pickFilesLauncher.launch(arrayOf("*/*"))
                                    }) { androidx.compose.material3.Text(Strings.get("file")) }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = {
                                        showSendChoiceDialog = false
                                        pickFolderToSendLauncher.launch(null)
                                    }) { androidx.compose.material3.Text(Strings.get("folder")) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun attachServiceCallbacks() {
        val svc = service ?: return
        svc.discovery.onChanged = { runOnUiThread { refreshDevices() } }

        svc.transferServer.downloadTreeUriProvider = {
            settings.downloadTreeUri?.let { Uri.parse(it) }
        }
        svc.transferServer.downloadPlainPathProvider = { settings.downloadPlainPath }
        svc.transferServer.parallelStreamsProvider = { settings.parallelStreams }

        svc.transferServer.onIncomingOffer = { offer ->
            pendingOffer = offer
            runOnUiThread {
                incomingState = IncomingUiState(
                    senderName = offer.header.senderName,
                    itemsCount = offer.header.items.size,
                    sizeText = formatSize(offer.header.totalSize)
                )
            }
        }
        svc.transferServer.onProgress = { p ->
            runOnUiThread {
                val pct = if (p.totalBytes > 0) (100.0 * p.bytesDone / p.totalBytes).toFloat() else 0f
                progressState = ProgressUiState(
                    label = if (p.completed) Strings.get("savedDone") else Strings.get("receivingPct", pct.toInt()),
                    percent = pct,
                    visible = true
                )
                if (p.completed) hideProgressDelayed()
            }
        }
        svc.transferServer.onError = { _, message ->
            runOnUiThread {
                progressState = ProgressUiState(Strings.get("error", message), 0f, true)
                hideProgressDelayed()
            }
        }
        svc.transferServer.onNoDestinationConfigured = {
            runOnUiThread {
                progressState = ProgressUiState(Strings.get("noDownloadFolderConfigured"), 0f, true)
                hideProgressDelayed()
            }
        }
        refreshDevices()
    }

    private fun refreshDevices() {
        devicesState = service?.discovery?.devices?.values?.sortedBy { it.name } ?: emptyList()
    }

    private fun respondToOffer(accept: Boolean) {
        pendingOffer?.respond?.invoke(accept)
        pendingOffer = null
        incomingState = null
        if (accept) progressState = ProgressUiState(Strings.get("receivingFiles"), 0f, true)
    }

    private fun startSending(fileUris: List<Uri>, folderUri: Uri?) {
        val device = pendingSendTargetDevice ?: return
        screenState = Screen.HOME
        progressState = ProgressUiState(Strings.get("sendingTo", device.name), 0f, true)

        val items: List<TransferItem> = TransferClient.buildItemList(this, fileUris, folderUri)
        if (items.isEmpty()) {
            progressState = ProgressUiState(Strings.get("nothingToSend"), 0f, true)
            hideProgressDelayed()
            return
        }

        lifecycleScope.launch {
            TransferClient.send(
                context = this@MainActivity,
                receiverIp = device.ipAddress,
                receiverPort = device.port,
                senderName = deviceNameState,
                items = items,
                parallel = parallelState
            ) { state ->
                runOnUiThread {
                    when {
                        state.error != null -> {
                            progressState = ProgressUiState(Strings.get("error", state.error), 0f, true)
                            hideProgressDelayed()
                        }
                        state.declined -> {
                            progressState = ProgressUiState(Strings.get("declinedByReceiver"), 0f, true)
                            hideProgressDelayed()
                        }
                        state.completed -> {
                            progressState = ProgressUiState(Strings.get("done"), 100f, true)
                            hideProgressDelayed()
                        }
                        else -> {
                            val pct = if (state.totalBytes > 0) (100.0 * state.bytesSent / state.totalBytes).toFloat() else 0f
                            progressState = ProgressUiState(Strings.get("sendingToPct", device.name, pct.toInt()), pct, true)
                        }
                    }
                }
            }
        }
    }

    private fun hideProgressDelayed() {
        progressState.let {
            android.os.Handler(mainLooper).postDelayed({
                progressState = progressState.copy(visible = false)
            }, 2500)
        }
    }

    private fun formatSize(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB")
        var size = bytes.toDouble()
        var i = 0
        while (size >= 1024 && i < units.size - 1) { size /= 1024; i++ }
        return "%.1f %s".format(size, units[i])
    }

    // Files can't be received until *some* download folder is configured. Rather than
    // leaving new users stuck with a silently-failing receive, we try to set the
    // standard Downloads folder as the default automatically on first launch.
    private fun setupFirstRunDownloadFolderIfNeeded() {
        if (settings.downloadTreeUri != null || settings.downloadPlainPath != null) return // already configured

        if (Build.VERSION.SDK_INT < 29) {
            // Android 8.0-9: scoped storage doesn't apply yet — a single legacy
            // permission prompt is enough, no folder picker needed at all.
            legacyStoragePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            // Android 10+: scoped storage makes SAF mandatory — we can't grant
            // access without at least one user tap, but we can pre-navigate the
            // system picker straight to Downloads so the user only has to tap
            // "Use this folder" once, instead of hunting for it themselves.
            pickDownloadFolderLauncher.launch(buildDownloadsInitialUri())
        }
    }

    private fun setupLegacyDownloadsFolder() {
        try {
            @Suppress("DEPRECATION")
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            settings.downloadPlainPath = dir.absolutePath
            downloadFolderLabel = dir.absolutePath
        } catch (_: Exception) {
            // Leave it unset — the user can still pick a folder manually from Settings.
        }
    }

    private fun buildDownloadsInitialUri(): Uri = android.provider.DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:Download"
    )

    // Closing the app (back/swipe away from recents) fully stops the background
    // service — discovery broadcast and the file-receive listener both shut down,
    // instead of silently running forever after the window is closed.
    override fun onDestroy() {
        if (bound) {
            unbindService(connection)
            bound = false
        }
        if (isFinishing) {
            stopService(Intent(this, TransferForegroundService::class.java))
        }
        super.onDestroy()
    }
}
