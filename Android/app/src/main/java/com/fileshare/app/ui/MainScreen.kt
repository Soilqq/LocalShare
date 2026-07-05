package com.fileshare.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fileshare.app.data.Strings
import com.fileshare.app.model.DeviceInfo

enum class Screen { HOME, DEVICE_LIST, SETTINGS }

data class IncomingUiState(
    val senderName: String,
    val itemsCount: Int,
    val sizeText: String
)

data class ProgressUiState(
    val label: String,
    val percent: Float, // 0..100
    val visible: Boolean
)

@Composable
fun MainScreen(
    devices: List<DeviceInfo>,
    onRefreshRequested: () -> Unit,
    onSendClicked: () -> Unit,
    onDeviceSelected: (DeviceInfo) -> Unit,
    onSettingsClicked: () -> Unit,
    incoming: IncomingUiState?,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    progress: ProgressUiState,
    screen: Screen,
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopBar(
                screen = screen,
                onBack = onBack,
                onSettingsClicked = onSettingsClicked
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (screen) {
                Screen.HOME -> HomeContent(onSendClicked = onSendClicked)
                Screen.DEVICE_LIST -> DeviceListContent(devices = devices, onDeviceSelected = onDeviceSelected)
                Screen.SETTINGS -> {} // rendered as a separate screen outside this composable
            }

            if (progress.visible) {
                ProgressCard(progress, Modifier.align(Alignment.TopCenter))
            }

            SlideUpNotification(
                incoming = incoming,
                onAccept = onAccept,
                onDecline = onDecline,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun TopBar(screen: Screen, onBack: () -> Unit, onSettingsClicked: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (screen == Screen.DEVICE_LIST) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = Strings.get("back"), tint = MaterialTheme.colorScheme.onBackground)
            }
            Text(
                Strings.get("chooseDevice"),
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.width(48.dp))
        } else {
            Text(
                Strings.get("appTitle"),
                fontSize = 18.sp(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSettingsClicked) {
                Icon(Icons.Default.Settings, contentDescription = Strings.get("settings"), tint = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

// small helper so we don't need a separate import for sp() everywhere
private fun Int.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

@Composable
private fun HomeContent(onSendClicked: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Button(
            onClick = onSendClicked,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 20.dp)
        ) {
            Icon(Icons.Default.Send, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(10.dp))
            Text(Strings.get("sendFile"), fontSize = 17.sp(), fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}

@Composable
private fun DeviceListContent(devices: List<DeviceInfo>, onDeviceSelected: (DeviceInfo) -> Unit) {
    if (devices.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                Strings.get("searchingDevices"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        items(devices) { device ->
            DeviceCard(device, onClick = { onDeviceSelected(device) })
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DeviceCard(device: DeviceInfo, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                // Device-type icon: generic desktop computer for Windows, generic phone for Android
                if (device.platform == "windows") {
                    Icon(
                        Icons.Default.Computer,
                        contentDescription = Strings.get("platformWindows"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        Icons.Default.PhoneAndroid,
                        contentDescription = Strings.get("platformAndroid"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(device.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    if (device.platform == "windows") Strings.get("platformWindows") else Strings.get("platformAndroid"),
                    fontSize = 12.sp(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProgressCard(state: ProgressUiState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .padding(16.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(state.label, fontSize = 13.sp(), color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (state.percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SlideUpNotification(
    incoming: IncomingUiState?,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val offsetY by animateDpAsState(
        targetValue = if (incoming != null) 0.dp else 260.dp,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "notif_offset"
    )

    if (incoming != null || offsetY < 260.dp) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .offset(y = offsetY),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    incoming?.let { Strings.get("wantsToSend", it.senderName) } ?: "",
                    fontSize = 16.sp(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    incoming?.let { "${it.itemsCount} · ${it.sizeText}" } ?: "",
                    fontSize = 13.sp(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Row {
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier.weight(1f)
                    ) { Text(Strings.get("decline")) }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) { Text(Strings.get("accept"), color = Color.White, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
