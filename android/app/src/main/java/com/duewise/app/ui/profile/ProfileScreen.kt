package com.duewise.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.duewise.app.data.auth.Session
import com.duewise.app.data.model.ResourceKind
import com.duewise.app.domain.friendlyDate
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.theme.DuewiseTheme

@Composable
fun ProfileScreen(state: AppUiState, onBack: () -> Unit, onNavigate: (String) -> Unit, onExport: () -> Unit) {
    val session = state.session as? Session.SignedIn
    val name = (state.profile?.displayName ?: session?.user?.displayName).orEmpty().ifBlank { "Duewise member" }
    val email = (state.profile?.email ?: session?.user?.email).orEmpty()
    val photo = state.profile?.photoURL ?: session?.user?.photoUrl
    val joined = state.profile?.createdAt?.take(10)?.let(::friendlyDate) ?: "Not available"
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ScreenHeader("Profile", "Your account and workspace at a glance.", eyebrow = "More", onBack = onBack) }
        item {
            DuewiseCard {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    if (!photo.isNullOrBlank()) {
                        AsyncImage(
                            model = photo, contentDescription = "$name profile photo",
                            modifier = Modifier.size(88.dp).clip(CircleShape).background(DuewiseTheme.colors.panel), contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(Modifier.size(88.dp).clip(CircleShape).background(DuewiseTheme.colors.brandGradient), contentAlignment = Alignment.Center) {
                            Text(initials(name), style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.onAccent, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Text(name, style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink)
                    Text(email, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (state.profile?.emailVerified == true) StatusPill("Email verified", PillTone.SUCCESS, icon = Icons.Rounded.VerifiedUser)
                        if (state.profile?.mfaEnabled == true) StatusPill("MFA enabled", PillTone.BRAND, icon = Icons.Rounded.VerifiedUser)
                    }
                    DetailRow("Member since", joined)
                }
            }
        }
        item { SectionHeading("Workspace contents", "Live counts from your current account") }
        item {
            val counts = listOf(
                Triple(ResourceKind.TASKS, "Tasks", state.count(ResourceKind.TASKS)),
                Triple(ResourceKind.DOCUMENTS, "Documents", state.count(ResourceKind.DOCUMENTS)),
                Triple(ResourceKind.SUBSCRIPTIONS, "Subscriptions", state.count(ResourceKind.SUBSCRIPTIONS)),
                Triple(ResourceKind.INVENTORY, "Inventory", state.count(ResourceKind.INVENTORY)),
                Triple(ResourceKind.FAMILY, "Family", state.count(ResourceKind.FAMILY)),
                Triple(ResourceKind.LIFE_EVENTS, "Life events", state.count(ResourceKind.LIFE_EVENTS)),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                counts.chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { (kind, label, count) ->
                            DuewiseCard(onClick = { onNavigate(kind.navRoute) }, modifier = Modifier.weight(1f)) {
                                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(resourceIcon(kind), null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(22.dp))
                                    Column {
                                        Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink)
                                        Text(label, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            DuewiseCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Download, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(28.dp))
                    Text("Take your data with you", style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink)
                    Text("Export tasks, documents, subscriptions, inventory, family, and life events as a portable JSON file. The file is written to private app cache and shared only when you choose a destination.", color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
                    PrimaryButton(
                        text = if (state.exporting) "Preparing export…" else "Export & share JSON",
                        loading = state.exporting,
                        enabled = !state.exporting,
                        icon = Icons.Rounded.Download,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onExport,
                    )
                }
            }
        }
        item {
            DuewiseCard(containerColor = DuewiseTheme.colors.panel) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.PrivacyTip, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Private by design", style = MaterialTheme.typography.titleMedium, color = DuewiseTheme.colors.ink)
                        Text("Requests use your Firebase account token. Files open through short-lived signed URLs. Duewise does not add analytics or HTTP request logging to this Android client.", style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
                    }
                }
            }
        }
    }
}

private fun initials(name: String): String = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "D" }

private fun resourceIcon(kind: ResourceKind) = when (kind) {
    ResourceKind.TASKS -> Icons.Rounded.TaskAlt
    ResourceKind.DOCUMENTS -> Icons.Rounded.Description
    ResourceKind.SUBSCRIPTIONS -> Icons.Rounded.Subscriptions
    ResourceKind.INVENTORY -> Icons.Rounded.Inventory2
    ResourceKind.FAMILY -> Icons.Rounded.FamilyRestroom
    ResourceKind.LIFE_EVENTS -> Icons.Rounded.WorkspacePremium
    ResourceKind.STREAM -> Icons.Rounded.Person
}
