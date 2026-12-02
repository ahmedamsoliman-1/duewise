package com.duewise.app.ui.auth

import android.util.Patterns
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duewise.app.ui.components.*
import com.duewise.app.ui.state.AppUiState
import com.duewise.app.ui.state.AppViewModel
import com.duewise.app.ui.theme.DuewiseTheme

@Composable
fun SignedOutScreen(state: AppUiState, viewModel: AppViewModel) {
    val context = LocalContext.current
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
                    AuthForm(state = state, viewModel = viewModel, onGoogle = { viewModel.signInGoogle(context) })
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
            Text("Deadlines, documents, recurring costs and the moments that make a life — held in one calm, private workspace.", color = Color(0xFFC9BEB0), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = 520.dp))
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
private fun AuthForm(state: AppUiState, viewModel: AppViewModel, onGoogle: () -> Unit) {
    var signUp by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val c = DuewiseTheme.colors

    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Column {
            Eyebrow(if (signUp) "A calmer future starts here" else "Welcome back")
            Spacer(Modifier.height(4.dp))
            Text(if (signUp) "Create your workspace" else "Sign in to Duewise", style = MaterialTheme.typography.headlineLarge, color = c.ink)
            Spacer(Modifier.height(5.dp))
            Text(if (signUp) "One account across web and Android." else "Your deadlines and documents, right where you left them.", color = c.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (signUp) {
            OutlinedTextField(
                value = name, onValueChange = { name = it; localError = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("Display name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), colors = duewiseTextFieldColors(), shape = RoundedCornerShape(14.dp),
            )
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it; localError = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("Email address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), colors = duewiseTextFieldColors(), shape = RoundedCornerShape(14.dp),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it; localError = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }, modifier = Modifier.size(48.dp)) {
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = if (visible) "Hide password" else "Show password")
                }
            },
            colors = duewiseTextFieldColors(), shape = RoundedCornerShape(14.dp),
        )
        localError?.let { InlineMessage(it) }
        PrimaryButton(
            text = if (signUp) "Create account" else "Sign in",
            icon = Icons.Rounded.Login,
            loading = state.authBusy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val cleanEmail = email.trim()
                localError = when {
                    signUp && name.trim().isEmpty() -> "Enter your display name."
                    !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches() -> "Enter a valid email address."
                    password.length < 6 -> "Password must be at least 6 characters."
                    else -> null
                }
                if (localError == null) {
                    if (signUp) viewModel.signUpEmail(name, email, password) else viewModel.signInEmail(email, password)
                }
            },
        )
        if (viewModel.googleSupported) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f).height(1.dp).background(c.line))
                Text("  OR  ", color = c.muted, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.weight(1f).height(1.dp).background(c.line))
            }
            OutlinedButton(
                onClick = onGoogle,
                enabled = !state.authBusy,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("G", fontWeight = FontWeight.ExtraBold, color = c.brandStrong); Spacer(Modifier.size(10.dp)); Text("Continue with Google", color = c.ink) }
        }
        TextButton(
            onClick = { signUp = !signUp; localError = null },
            enabled = !state.authBusy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(if (signUp) "Already have an account? Sign in" else "New to Duewise? Create an account", color = c.brandStrong, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun MfaStatusErrorScreen(state: AppUiState, viewModel: AppViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DuewiseMark(showEnvironment = true)
        Spacer(Modifier.height(30.dp))
        DuewiseCard(Modifier.widthIn(max = 450.dp).fillMaxWidth()) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("We couldn't verify your security status", style = MaterialTheme.typography.headlineMedium, color = DuewiseTheme.colors.ink, textAlign = TextAlign.Center)
                Text(
                    "Your workspace stays locked until this check succeeds. Check your connection and try again; you do not need to enter a code yet.",
                    color = DuewiseTheme.colors.muted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                PrimaryButton(
                    text = "Try security check again", icon = Icons.Rounded.Security, loading = state.sessionChecking,
                    enabled = !state.sessionChecking, modifier = Modifier.fillMaxWidth(), onClick = viewModel::openSession,
                )
                TextButton(onClick = viewModel::signOut, enabled = !state.sessionChecking, modifier = Modifier.height(48.dp)) {
                    Text("Cancel and use another account", color = DuewiseTheme.colors.muted)
                }
            }
        }
    }
}

@Composable
fun MfaScreen(state: AppUiState, viewModel: AppViewModel) {
    val c = DuewiseTheme.colors
    var code by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DuewiseMark(showEnvironment = true)
        Spacer(Modifier.height(30.dp))
        DuewiseCard(Modifier.widthIn(max = 450.dp).fillMaxWidth()) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(64.dp).background(c.brandSoft, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Security, null, tint = c.brandStrong, modifier = Modifier.size(30.dp))
                }
                Text("One more security check", style = MaterialTheme.typography.headlineMedium, color = c.ink, textAlign = TextAlign.Center)
                Text("Enter the 6-digit code from your authenticator app to unlock your workspace.", color = c.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6); localError = null; viewModel.clearAuthError() },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Authenticator code") },
                    placeholder = { Text("000000") },
                    singleLine = true,
                    isError = localError != null || state.authError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = duewiseTextFieldColors(), shape = RoundedCornerShape(14.dp),
                )
                Text(
                    "Stay signed in on this device. A successful code trusts it for 30 days at a time while you keep using Duewise.",
                    color = c.muted,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                (localError ?: state.authError)?.let { InlineMessage(it) }
                PrimaryButton(
                    text = "Verify and continue", icon = Icons.Rounded.Lock, loading = state.authBusy,
                    enabled = code.length == 6, modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (code.length == 6) viewModel.verifyMfa(code)
                        else localError = "Enter all 6 digits."
                    },
                )
                TextButton(onClick = viewModel::signOut, enabled = !state.authBusy, modifier = Modifier.height(48.dp)) {
                    Text("Cancel and use another account", color = c.muted)
                }
            }
        }
    }
}
