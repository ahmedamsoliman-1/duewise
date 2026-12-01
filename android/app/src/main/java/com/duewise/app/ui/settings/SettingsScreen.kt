package com.duewise.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duewise.app.BuildConfig
import com.duewise.app.data.model.WorkspaceOptions
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme
import com.duewise.app.ui.theme.ThemePreference

@Composable
fun SettingsScreen(state: AppUiState, viewModel: AppViewModel, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ScreenHeader("Settings", "Appearance, workspace defaults, notifications, and account.", eyebrow = "More", onBack = onBack) }
        item {
            SettingsSection("Appearance", "Choose how Duewise looks on this device.", Icons.Rounded.DarkMode) {
                ThemePreference.entries.forEach { preference ->
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clickable { viewModel.setTheme(preference) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = state.theme == preference,
                            onClick = { viewModel.setTheme(preference) },
                            colors = RadioButtonDefaults.colors(selectedColor = DuewiseTheme.colors.brandStrong),
                        )
                        Icon(themeIcon(preference), null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(22.dp))
                        Text(preference.label, modifier = Modifier.padding(start = 10.dp), color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        item { SectionHeading("Workspace option lists", "Used across native and web dropdowns") }
        items(optionGroups(state.options), key = { it.key }) { group ->
            OptionGroupEditor(group = group, busy = state.saving, viewModel = viewModel)
        }
        item {
            SettingsSection("Notifications", "Server-backed preferences shared with the web app.", Icons.Rounded.Notifications) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily digest", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
                        Text("Receive the scheduled Duewise digest.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                    }
                    Switch(
                        checked = state.notifications.dailyDigestEnabled,
                        onCheckedChange = viewModel::setDailyDigest,
                        enabled = !state.saving && BuildConfig.FIREBASE_ENABLED,
                        colors = SwitchDefaults.colors(checkedThumbColor = DuewiseTheme.colors.onAccent, checkedTrackColor = DuewiseTheme.colors.brandStrong),
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Browser push", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
                        Text(if (state.notifications.browserPushEnabled) "Enabled on the web" else "Not enabled", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                    }
                    Switch(checked = state.notifications.browserPushEnabled, onCheckedChange = null, enabled = false)
                }
                Text(
                    "Native Android push is not available in this release because the current backend token pipeline supports browser tokens only. The digest preference above is live and saves to the same backend as the web app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DuewiseTheme.colors.muted,
                )
            }
        }
        item {
            SettingsSection("Backend & build", "What this installed app is connected to.", Icons.Rounded.CloudDone) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (BuildConfig.FIREBASE_ENABLED) "Live Firebase account" else "Seeded preview", style = MaterialTheme.typography.titleSmall, color = DuewiseTheme.colors.ink)
                        Text(BuildConfig.API_BASE_URL, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    EnvironmentBadge()
                }
                if (!BuildConfig.FIREBASE_ENABLED) {
                    Text("Preview mode uses clearly labelled seed records and is read-only. Add a real google-services.json to enable authentication and live API behavior.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.warning)
                }
                DetailRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                DetailRow("Build", if (BuildConfig.DEBUG) "Debug" else "Release")
            }
        }
        item {
            DuewiseCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Logout, null, tint = DuewiseTheme.colors.danger, modifier = Modifier.size(28.dp))
                    Text("Sign out on this device", style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink)
                    Text("Clears the Firebase session and the persistent MFA device cookie. Your Duewise data stays in your account.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                    OutlinedButton(
                        onClick = viewModel::signOut,
                        enabled = !state.authBusy && BuildConfig.FIREBASE_ENABLED,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DuewiseTheme.colors.danger),
                    ) { Text(if (state.authBusy) "Signing out…" else "Sign out & clear local session") }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Info, null, tint = DuewiseTheme.colors.muted, modifier = Modifier.size(20.dp))
                Text("Duewise for Android · Life admin, beautifully under control.", color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, subtitle: String, icon: ImageVector, content: @Composable () -> Unit) {
    DuewiseCard {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(23.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink)
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
            content()
        }
    }
}

private data class OptionGroup(val key: String, val title: String, val values: List<String>)

private fun optionGroups(options: WorkspaceOptions) = listOf(
    OptionGroup("taskCategories", "Task categories", options.taskCategories),
    OptionGroup("documentTypes", "Document types", options.documentTypes),
    OptionGroup("subscriptionCategories", "Subscription categories", options.subscriptionCategories),
    OptionGroup("inventoryCategories", "Inventory categories", options.inventoryCategories),
)

@Composable
private fun OptionGroupEditor(group: OptionGroup, busy: Boolean, viewModel: AppViewModel) {
    var input by rememberSaveable(group.key) { mutableStateOf("") }
    DuewiseCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(21.dp))
                Text(group.title, modifier = Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium, color = DuewiseTheme.colors.ink)
                StatusPill(group.values.size.toString(), PillTone.NEUTRAL)
            }
            group.values.forEach { option ->
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(option, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.ink)
                    IconButton(
                        onClick = { viewModel.updateOptions(group.key, remove = option) },
                        enabled = !busy && group.values.size > 1,
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Rounded.RemoveCircleOutline, "Remove $option", tint = DuewiseTheme.colors.danger, modifier = Modifier.size(20.dp)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(60) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    placeholder = { Text("New option") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = duewiseTextFieldColors(),
                )
                IconButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            viewModel.updateOptions(group.key, add = input)
                            input = ""
                        }
                    },
                    enabled = !busy && input.isNotBlank(),
                    modifier = Modifier.size(48.dp).background(DuewiseTheme.colors.brandSoft, RoundedCornerShape(14.dp)),
                ) { Icon(Icons.Rounded.Add, "Add ${group.title} option", tint = DuewiseTheme.colors.brandStrong) }
            }
        }
    }
}

private fun themeIcon(preference: ThemePreference) = when (preference) {
    ThemePreference.SYSTEM -> Icons.Rounded.SettingsBrightness
    ThemePreference.LIGHT -> Icons.Rounded.LightMode
    ThemePreference.DARK -> Icons.Rounded.DarkMode
}
