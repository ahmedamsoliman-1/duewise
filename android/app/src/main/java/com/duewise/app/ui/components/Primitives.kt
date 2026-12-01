package com.duewise.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.duewise.app.BuildConfig
import com.duewise.app.R
import com.duewise.app.ui.theme.DuewiseTheme

@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val colors = DuewiseTheme.colors
    Canvas(modifier.fillMaxSize()) {
        drawRect(colors.background)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.brand.copy(alpha = if (colors.dark) 0.09f else 0.13f), Color.Transparent),
                center = Offset(size.width * 0.08f, -size.height * 0.02f),
                radius = size.width * 0.85f,
            ),
            center = Offset(size.width * 0.08f, -size.height * 0.02f),
            radius = size.width * 0.85f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.flame.copy(alpha = if (colors.dark) 0.035f else 0.05f), Color.Transparent),
                center = Offset(size.width, size.height * 0.58f),
                radius = size.width * 0.72f,
            ),
            center = Offset(size.width, size.height * 0.58f),
            radius = size.width * 0.72f,
        )
    }
}

@Composable
fun LogoBadge(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 44.dp) {
    val colors = DuewiseTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(colors.brandGradient),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun DuewiseMark(modifier: Modifier = Modifier, light: Boolean = false, showEnvironment: Boolean = false) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        LogoBadge(size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            "duewise",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = if (light) Color.White else DuewiseTheme.colors.ink,
        )
        if (showEnvironment) {
            Spacer(Modifier.width(8.dp))
            EnvironmentBadge(subtle = true)
        }
    }
}

@Composable
fun EnvironmentBadge(subtle: Boolean = false, modifier: Modifier = Modifier) {
    val live = BuildConfig.FIREBASE_ENABLED
    val colors = DuewiseTheme.colors
    val background = when {
        subtle -> Color.Transparent
        live -> colors.successSoft
        else -> colors.warningSoft
    }
    val foreground = if (live && !subtle) colors.success else if (subtle) colors.muted else colors.warning
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = if (subtle) 4.dp else 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (!subtle) Icon(Icons.Rounded.CloudDone, null, tint = foreground, modifier = Modifier.size(13.dp))
        Text(if (live) "Live" else "Seeded preview", color = foreground, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun DuewiseCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = DuewiseTheme.colors.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DuewiseTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Card(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, colors.line),
        elevation = CardDefaults.cardElevation(defaultElevation = if (colors.dark) 0.dp else 1.dp),
        content = content,
    )
}

@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = DuewiseTheme.colors
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(Modifier.background(colors.heroGradient)) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(colors.brand.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(size.width * 0.85f, 0f),
                        radius = size.width * 0.75f,
                    ),
                    center = Offset(size.width * 0.85f, 0f),
                    radius = size.width * 0.75f,
                )
            }
            Column(Modifier.padding(22.dp), content = content)
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = DuewiseTheme.colors.ink)
            }
        }
        Column(Modifier.weight(1f)) {
            if (eyebrow != null) Eyebrow(eyebrow)
            Text(title, style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
            }
        }
        action?.invoke()
    }
}

@Composable
fun Eyebrow(text: String, color: Color = DuewiseTheme.colors.brandStrong, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = modifier)
}

@Composable
fun SectionHeading(title: String, subtitle: String? = null, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted)
        }
        action?.invoke()
    }
}

enum class PillTone { BRAND, SUCCESS, WARNING, DANGER, NEUTRAL, DARK }

@Composable
fun StatusPill(text: String, tone: PillTone = PillTone.NEUTRAL, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = DuewiseTheme.colors
    val (background, foreground) = when (tone) {
        PillTone.BRAND -> c.brandSoft to c.brandStrong
        PillTone.SUCCESS -> c.successSoft to c.success
        PillTone.WARNING -> c.warningSoft to c.warning
        PillTone.DANGER -> c.dangerSoft to c.danger
        PillTone.NEUTRAL -> c.panel to c.muted
        PillTone.DARK -> c.onyx to Color.White
    }
    Row(
        modifier = modifier.clip(CircleShape).background(background).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = foreground, modifier = Modifier.size(13.dp))
        Text(text, color = foreground, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun toneForStatus(status: String): PillTone = when (status.lowercase()) {
    "completed", "active" -> PillTone.SUCCESS
    "overdue", "cancelled", "critical" -> PillTone.DANGER
    "due soon", "high", "paused" -> PillTone.WARNING
    "landmark", "medium" -> PillTone.BRAND
    else -> PillTone.NEUTRAL
}

@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            { IconButton(onClick = { onValueChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") } }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = duewiseTextFieldColors(),
    )
}

@Composable
fun duewiseTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = DuewiseTheme.colors.ink,
    unfocusedTextColor = DuewiseTheme.colors.ink,
    focusedContainerColor = DuewiseTheme.colors.surface,
    unfocusedContainerColor = DuewiseTheme.colors.surface,
    focusedBorderColor = DuewiseTheme.colors.brand,
    unfocusedBorderColor = DuewiseTheme.colors.line,
    focusedLabelColor = DuewiseTheme.colors.brandStrong,
    unfocusedLabelColor = DuewiseTheme.colors.muted,
    focusedPlaceholderColor = DuewiseTheme.colors.muted,
    unfocusedPlaceholderColor = DuewiseTheme.colors.muted,
    cursorColor = DuewiseTheme.colors.brand,
    focusedLeadingIconColor = DuewiseTheme.colors.brandStrong,
    unfocusedLeadingIconColor = DuewiseTheme.colors.muted,
    focusedTrailingIconColor = DuewiseTheme.colors.brandStrong,
    unfocusedTrailingIconColor = DuewiseTheme.colors.muted,
)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = DuewiseTheme.colors.brandStrong, contentColor = DuewiseTheme.colors.onAccent),
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = DuewiseTheme.colors.onAccent)
        else if (icon != null) Icon(icon, null, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DuewiseTheme.colors.line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DuewiseTheme.colors.ink),
    ) {
        if (icon != null) Icon(icon, null, modifier = Modifier.size(18.dp))
        if (icon != null) Spacer(Modifier.width(7.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LoadingState(label: String = "Opening your workspace…", modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = DuewiseTheme.colors.brand)
        Spacer(Modifier.height(16.dp))
        Text(label, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Inbox, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(DuewiseTheme.colors.brandSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = DuewiseTheme.colors.brandStrong, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = DuewiseTheme.colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(7.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = DuewiseTheme.colors.muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 430.dp))
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

@Composable
fun InlineMessage(text: String, error: Boolean = true, modifier: Modifier = Modifier) {
    val c = DuewiseTheme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (error) c.dangerSoft else c.successSoft).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (error) Icons.Rounded.WarningAmber else Icons.Rounded.CloudDone, null, tint = if (error) c.danger else c.success, modifier = Modifier.size(19.dp))
        Text(text, color = if (error) c.danger else c.success, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, confirmLabel: String = "Delete", busy: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = DuewiseTheme.colors.surface,
        title = { Text(title, color = DuewiseTheme.colors.ink) },
        text = { Text(body, color = DuewiseTheme.colors.muted) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = DuewiseTheme.colors.danger, contentColor = Color.White),
            ) { Text(if (busy) "Working…" else confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel", color = DuewiseTheme.colors.muted) } },
    )
}

@Composable
fun DetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Text(label, color = DuewiseTheme.colors.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(94.dp))
        Text(value, color = DuewiseTheme.colors.ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun StoredImage(
    storagePath: String?,
    signedUrls: Map<String, String>,
    onRequestUrl: (String) -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val path = storagePath.orEmpty()
    val url = signedUrls[path]
    LaunchedEffect(path) {
        if (path.isNotBlank() && url == null) onRequestUrl(path)
    }
    Box(modifier.background(DuewiseTheme.colors.panel), contentAlignment = Alignment.Center) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = contentDescription, modifier = Modifier.fillMaxSize(), contentScale = contentScale)
        } else if (path.isNotBlank()) {
            CircularProgressIndicator(Modifier.size(24.dp), color = DuewiseTheme.colors.brand, strokeWidth = 2.dp)
        }
    }
}
