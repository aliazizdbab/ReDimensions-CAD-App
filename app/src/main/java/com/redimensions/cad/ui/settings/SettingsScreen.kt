package com.redimensions.cad.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.redimensions.cad.BuildConfig
import com.redimensions.cad.data.SettingsStore
import com.redimensions.cad.model.AppLanguage
import com.redimensions.cad.model.ImperialFormat
import com.redimensions.cad.model.MeasurementUnit
import com.redimensions.cad.ui.components.UpdateAvailableDialog
import com.redimensions.cad.util.AppStrings
import com.redimensions.cad.util.GitHubUpdateManager
import com.redimensions.cad.util.UpdateCheckResult
import com.redimensions.cad.util.UpdateInfo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsStore: SettingsStore,
    onBack: () -> Unit
) {
    val settings by settingsStore.settings.collectAsState()
    val strings = remember(settings.language) { AppStrings(settings.language) }
    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var foundUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    foundUpdate?.let { info ->
        UpdateAvailableDialog(
            strings = strings,
            info = info,
            onDismiss = { foundUpdate = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settings, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Language
            Text(strings.languageLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = settings.language == AppLanguage.ARABIC,
                    onClick = { settingsStore.update { it.copy(language = AppLanguage.ARABIC) } },
                    label = { Text("العربية (RTL)") }
                )
                FilterChip(
                    selected = settings.language == AppLanguage.ENGLISH,
                    onClick = { settingsStore.update { it.copy(language = AppLanguage.ENGLISH) } },
                    label = { Text("English (LTR)") }
                )
            }

            HorizontalDivider()

            // Dark Theme
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.themeLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Switch(
                    checked = settings.darkTheme,
                    onCheckedChange = { v -> settingsStore.update { it.copy(darkTheme = v) } }
                )
            }

            HorizontalDivider()

            // Display Unit
            Text(strings.displayUnitLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MeasurementUnit.entries.forEach { u ->
                    FilterChip(
                        selected = settings.displayUnit == u,
                        onClick = { settingsStore.update { it.copy(displayUnit = u) } },
                        label = { Text(u.symbol) }
                    )
                }
            }

            // Decimal Precision (0..4)
            Text(
                "${strings.decimalPrecision}: ${settings.decimalPlaces}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..4).forEach { dec ->
                    FilterChip(
                        selected = settings.decimalPlaces == dec,
                        onClick = { settingsStore.update { it.copy(decimalPlaces = dec) } },
                        label = { Text(dec.toString()) }
                    )
                }
            }

            // Imperial Format
            Text(strings.imperialFormatLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val imperialLabels = listOf(
                ImperialFormat.DECIMAL to "Decimal",
                ImperialFormat.FRACTION_16 to "1/16\"",
                ImperialFormat.FRACTION_32 to "1/32\"",
                ImperialFormat.FRACTION_64 to "1/64\"",
                ImperialFormat.FEET_INCHES_16 to "ft-in (1/16\")",
                ImperialFormat.FEET_INCHES_32 to "ft-in (1/32\")",
                ImperialFormat.FEET_INCHES_64 to "ft-in (1/64\")"
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                imperialLabels.forEach { (fmt, lbl) ->
                    FilterChip(
                        selected = settings.imperialFormat == fmt,
                        onClick = { settingsStore.update { it.copy(imperialFormat = fmt) } },
                        label = { Text(lbl) }
                    )
                }
            }

            HorizontalDivider()

            // Snap Radius
            Text(
                "${strings.snapRadiusLabel}: ${settings.snapRadiusDp.toInt()} dp",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = settings.snapRadiusDp,
                onValueChange = { v -> settingsStore.update { it.copy(snapRadiusDp = v) } },
                valueRange = 12f..48f
            )

            // Dimension Text & Line Size
            Text(
                "${strings.annotationScaleLabel}: ${(settings.annotationScale * 100).toInt()}%",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = settings.annotationScale,
                onValueChange = { v -> settingsStore.update { it.copy(annotationScale = v) } },
                valueRange = 0.7f..2.5f
            )

            // Floating Loupe
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.loupeEnableLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Switch(
                    checked = settings.loupeEnabled,
                    onCheckedChange = { v -> settingsStore.update { it.copy(loupeEnabled = v) } }
                )
            }

            HorizontalDivider()

            // GitHub Auto-Updates
            Text(strings.updatesSection, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "${strings.currentVersion}: v${BuildConfig.VERSION_NAME} (${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                enabled = !checkingUpdate,
                onClick = {
                    scope.launch {
                        checkingUpdate = true
                        updateStatus = strings.checkingUpdates
                        when (val res = GitHubUpdateManager.checkForUpdate()) {
                            is UpdateCheckResult.Available -> {
                                updateStatus = null
                                foundUpdate = res.info
                            }
                            UpdateCheckResult.UpToDate -> {
                                updateStatus = strings.upToDate
                            }
                            is UpdateCheckResult.Error -> {
                                updateStatus = res.message
                            }
                        }
                        checkingUpdate = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null)
                Text("  ${strings.checkUpdates}")
            }
            updateStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
