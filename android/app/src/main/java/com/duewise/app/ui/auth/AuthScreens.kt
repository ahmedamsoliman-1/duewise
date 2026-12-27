package com.duewise.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duewise.app.ui.components.DuewiseCard
import com.duewise.app.ui.components.DuewiseMark
import com.duewise.app.ui.components.Eyebrow
import com.duewise.app.ui.components.InlineMessage
import com.duewise.app.ui.components.PrimaryButton
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme

@Composable
fun SignedOutScreen(state: AppUiState, viewModel: AppViewModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                AuthHero(Modifier.weight(1f).fillMaxSize().padding(28.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = if (wide) 48.dp else 22.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 450.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (!wide) {
                        DuewiseMark(showEnvironment = true)
                        Spacer(Modifier.height(16.dp))
                    }
                    AuthForm(state = state, viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun AuthHero(modifier: Modifier = Modifier) {
    val colors = DuewiseTheme.colors
    Box(modifier.background(colors.heroGradient, RoundedCornerShape(28.dp)).padding(48.dp)) {
        DuewiseMark(light = true, modifier = Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Life admin,\nbeautifully under control.", color = Color.White, style = MaterialTheme.typography.displayLarge)
            Text(
                "Deadlines, documents, recurring costs and the moments that make a life — held in one calm, private workspace.",
                color = Color(0xFFC9BEB0),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.widthIn(max = 520.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                listOf("Deadline aware", "Private by design", "Made for real life").forEach {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = colors.flame, modifier = Modifier.size(17.dp))
                        Text(it, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthForm(state: AppUiState, viewModel: AppViewModel) {
    val c = DuewiseTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Column {
            Eyebrow("Welcome to Duewise")
            Spacer(Modifier.height(4.dp))
            Text("Sign in with raqib", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Spacer(Modifier.height(5.dp))
            Text(
                "One account for every aamsdn.space app. Raqib handles your password, Google, MFA and devices — Duewise never sees them.",
                color = c.muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        state.error?.let { InlineMessage(it) }

        PrimaryButton(
            text = if (state.authBusy) "Opening raqib…" else "Continue with raqib",
            icon = Icons.Rounded.Login,
            loading = state.authBusy,
            enabled = !state.authBusy,
            modifier = Modifier.fillMaxWidth(),
            onClick = viewModel::signIn,
        )

        DuewiseCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, null, tint = c.brandStrong, modifier = Modifier.size(18.dp))
                    Text("Secure browser sign-in", style = MaterialTheme.typography.titleSmall, color = c.ink)
                }
                Text(
                    "Your browser opens auth.aamsdn.space. After you sign in, Android returns here automatically. If it does not, open Duewise again from the browser prompt.",
                    color = c.muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Text(
            "New here? Ask the owner for an invitation, or request Duewise access from raqib.",
            color = c.muted,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun SessionCheckErrorScreen(state: AppUiState, viewModel: AppViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DuewiseMark(showEnvironment = true)
        Spacer(Modifier.height(30.dp))
        DuewiseCard(Modifier.widthIn(max = 450.dp).fillMaxWidth()) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "We couldn't open your workspace",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DuewiseTheme.colors.ink,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Your data stays locked until this check succeeds. Check your connection and try again; you do not need to sign in again.",
                    color = DuewiseTheme.colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                PrimaryButton(
                    text = "Try again",
                    icon = Icons.Rounded.Security,
                    loading = state.sessionChecking,
                    enabled = !state.sessionChecking,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::openSession,
                )
                TextButton(onClick = viewModel::signOut, enabled = !state.sessionChecking, modifier = Modifier.height(48.dp)) {
                    Text("Sign out", color = DuewiseTheme.colors.muted)
                }
            }
        }
    }
}
