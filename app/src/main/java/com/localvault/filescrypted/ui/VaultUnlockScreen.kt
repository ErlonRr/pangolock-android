package com.localvault.filescrypted.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun VaultUnlockScreen(
    isBusy: Boolean,
    errorMessage: String?,
    canUseBiometric: Boolean,
    autoPromptBiometric: Boolean,
    onUnlockPassword: (String) -> Unit,
    onUnlockBiometric: () -> Unit
) {
    val passwordState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    var promptedOnce by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { passwordState.clearSecure() }
    }

    LaunchedEffect(canUseBiometric, autoPromptBiometric) {
        if (canUseBiometric && autoPromptBiometric && !promptedOnce) {
            promptedOnce = true
            onUnlockBiometric()
        }
    }

    val submitPassword = {
        val current = passwordState.text.toString()
        if (!isBusy && current.isNotEmpty()) {
            passwordState.clearSecure()
            onUnlockPassword(current)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.Background)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(VaultColors.HeroGradient)
                .border(1.5.dp, VaultColors.Primary.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (canUseBiometric) Icons.Outlined.Fingerprint else Icons.Outlined.Lock,
                contentDescription = null,
                tint = VaultColors.Primary,
                modifier = Modifier.size(42.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "Encrypted Files",
            style = MaterialTheme.typography.headlineMedium,
            color = VaultColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (canUseBiometric) {
                "Usa l'impronta digitale o la Master Password."
            } else {
                "Inserisci la Master Password per sbloccare il caveau."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))

        if (canUseBiometric) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(VaultColors.AccentGradient)
                    .clickable(enabled = !isBusy, onClick = onUnlockBiometric),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    tint = VaultColors.OnPrimary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Sblocca con impronta / volto",
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultColors.OnPrimary
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = VaultColors.Border)
                Text(
                    text = "oppure password",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = VaultColors.Border)
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        OutlinedSecureTextField(
            state = passwordState,
            label = { Text("Master Password") },
            enabled = !isBusy,
            textObfuscationMode = if (showPassword) {
                TextObfuscationMode.Visible
            } else {
                TextObfuscationMode.RevealLastTyped
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            onKeyboardAction = { submitPassword() },
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showPassword) "Nascondi password" else "Mostra password",
                        tint = VaultColors.TextSecondary
                    )
                }
            },
            colors = vaultTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.Danger,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (canUseBiometric) {
            OutlinedButton(
                onClick = submitPassword,
                enabled = !isBusy && passwordState.text.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = VaultColors.Primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text("Sblocca con password", color = VaultColors.TextPrimary)
                }
            }
        } else {
            Button(
                onClick = submitPassword,
                enabled = !isBusy && passwordState.text.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VaultColors.Primary,
                    contentColor = VaultColors.OnPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = VaultColors.OnPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Sblocco in corso…")
                } else {
                    Text("Sblocca", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
