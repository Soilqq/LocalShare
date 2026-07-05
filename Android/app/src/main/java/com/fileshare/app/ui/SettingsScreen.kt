package com.fileshare.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.fileshare.app.data.Strings

// Settings are edited locally on this screen and only written to disk when the
// user presses "Save" — nothing is persisted just from typing or moving a slider.
@Composable
fun SettingsScreen(
    initialDeviceName: String,
    initialTheme: String, // "Light" | "Dark" | "System"
    initialLanguage: String, // "en" | "ru"
    downloadFolderLabel: String,
    initialParallelStreams: Int,
    onChooseFolder: () -> Unit,
    onSave: (deviceName: String, theme: String, language: String, parallelStreams: Int) -> Unit,
    onBack: () -> Unit
) {
    var deviceName by remember { mutableStateOf(initialDeviceName) }
    var theme by remember { mutableStateOf(initialTheme) }
    var language by remember { mutableStateOf(initialLanguage) }
    var parallelStreams by remember { mutableStateOf(initialParallelStreams) }
    var savedMessage by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = Strings.get("back"))
                }
                Text(
                    Strings.get("settings"),
                    fontWeight = FontWeight.Bold,
                    fontSize = TextUnit(20f, TextUnitType.Sp)
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(Strings.get("deviceName"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it; savedMessage = "" },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
            Text(Strings.get("theme"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row {
                listOf(
                    "Light" to Strings.get("themeLight"),
                    "Dark" to Strings.get("themeDark"),
                    "System" to Strings.get("themeSystem")
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = theme == value,
                        onClick = { theme = value; savedMessage = "" },
                        label = { Text(label) },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(Strings.get("language"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row {
                listOf(Strings.ENGLISH to "English", Strings.RUSSIAN to "Русский").forEach { (value, label) ->
                    FilterChip(
                        selected = language == value,
                        onClick = { language = value; savedMessage = "" },
                        label = { Text(label) },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(Strings.get("downloadFolder"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(downloadFolderLabel, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 8.dp))
            OutlinedButton(onClick = onChooseFolder) { Text(Strings.get("chooseFolder")) }

            Spacer(Modifier.height(24.dp))
            Text("${Strings.get("parallelStreams")}: $parallelStreams", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = parallelStreams.toFloat(),
                onValueChange = { parallelStreams = it.toInt(); savedMessage = "" },
                valueRange = 1f..8f,
                steps = 6
            )

            Spacer(Modifier.height(32.dp))
            Button(
                onClick = {
                    onSave(deviceName, theme, language, parallelStreams)
                    savedMessage = Strings.get("savedConfirmation")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(Strings.get("save"))
            }

            if (savedMessage.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    savedMessage,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }

            Spacer(Modifier.height(40.dp))
        }
    }
}
