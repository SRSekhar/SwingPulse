package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.local.AppPreferences
import com.example.security.SecureVault
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun LockScreen(
    preferences: AppPreferences,
    failedAttempts: Int,
    lockoutRemainingSec: Int,
    onSetupPin: (String) -> Unit,
    onVerifyPin: (String) -> Boolean,
    onBiometricSuccess: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val isSetupMode = !preferences.hasPinConfigured
    val biometricStatus = remember(context) { SecureVault.checkBiometricAvailability(context) }
    val canUseBiometric = !isSetupMode && preferences.biometricEnabled &&
        biometricStatus is SecureVault.BiometricAvailability.Available && activity != null

    var pinInput by remember { mutableStateOf("") }
    var firstSetupPin by remember { mutableStateOf("") }
    var confirmPhase by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val targetLen = if (isSetupMode) 4 else preferences.pinLength.coerceIn(4, 6)

    // Auto-launch fingerprint prompt once on cold open when biometric is configured
    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric && activity != null) {
            SecureVault.launchBiometricPrompt(
                activity = activity,
                onSuccess = onBiometricSuccess,
                onError = { errorMsg = it }
            )
        }
    }

    fun handleDigit(d: String) {
        if (lockoutRemainingSec > 0 || pinInput.length >= targetLen) return
        errorMsg = null
        pinInput += d
        if (pinInput.length == targetLen) {
            if (isSetupMode) {
                if (!confirmPhase) {
                    firstSetupPin = pinInput
                    pinInput = ""
                    confirmPhase = true
                } else {
                    if (pinInput == firstSetupPin) {
                        onSetupPin(pinInput)
                    } else {
                        errorMsg = "PINs didn't match. Please try again."
                        firstSetupPin = ""
                        pinInput = ""
                        confirmPhase = false
                    }
                }
            } else {
                val ok = onVerifyPin(pinInput)
                if (!ok) {
                    errorMsg = if (failedAttempts + 1 >= 5) {
                        "Too many attempts. Locked briefly."
                    } else {
                        "Incorrect PIN. Try again or use fingerprint."
                    }
                    pinInput = ""
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        Image(
            painter = painterResource(R.drawable.hero_market_pulse_1797675759645),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.32f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ObsidianBg.copy(alpha = 0.72f), ObsidianBg.copy(alpha = 0.96f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .widthIn(max = 420.dp)
                .align(Alignment.Center)
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Branding header with subtle emerald vault halo
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(EmeraldPrimary.copy(alpha = 0.28f), Color.Transparent)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.55f)),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSetupMode) Icons.Rounded.Shield else Icons.Rounded.Lock,
                                contentDescription = "SwingPulse Security Vault",
                                tint = EmeraldBright,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "SwingPulse",
                    style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-0.6).sp),
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isSetupMode && !confirmPhase -> "Create a 4-digit vault PIN"
                        isSetupMode && confirmPhase -> "Confirm your 4-digit PIN"
                        lockoutRemainingSec > 0 -> "Locked for ${lockoutRemainingSec}s"
                        else -> "Unlock with Fingerprint or PIN"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (lockoutRemainingSec > 0) CrimsonRisk else TextSecondary,
                    textAlign = TextAlign.Center
                )
                if (!isSetupMode && preferences.biometricEnabled &&
                    biometricStatus !is SecureVault.BiometricAvailability.Available
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (biometricStatus is SecureVault.BiometricAvailability.NoneEnrolled)
                            "No fingerprint enrolled on this device — use your PIN."
                        else "Biometric sensor unavailable — use your PIN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyanSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // PIN dots & error
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    repeat(targetLen) { index ->
                        val filled = index < pinInput.length
                        val dotColor by animateColorAsState(
                            targetValue = when {
                                !errorMsg.isNullOrBlank() && pinInput.isEmpty() -> CrimsonRisk.copy(alpha = 0.65f)
                                filled -> EmeraldPrimary
                                else -> SurfaceElevated
                            },
                            label = "pin_dot"
                        )
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                    if (!errorMsg.isNullOrBlank()) {
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonRisk,
                            textAlign = TextAlign.Center
                        )
                    } else if (isSetupMode) {
                        Text(
                            text = "Stored with salted PBKDF2-SHA256 + Keystore AES-GCM",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            // Keypad
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { digit ->
                            KeypadButton(
                                label = digit,
                                onClick = { handleDigit(digit) },
                                modifier = Modifier.testTag("pin_key_$digit")
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Fingerprint slot
                    Surface(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .testTag("fingerprint_unlock_button")
                            .clickable(enabled = canUseBiometric) {
                                if (activity != null) {
                                    errorMsg = null
                                    SecureVault.launchBiometricPrompt(
                                        activity = activity,
                                        onSuccess = onBiometricSuccess,
                                        onError = { errorMsg = it }
                                    )
                                }
                            },
                        shape = CircleShape,
                        color = if (canUseBiometric) EmeraldPrimary.copy(alpha = 0.16f) else Color.Transparent,
                        border = if (canUseBiometric) BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)) else null
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = "Unlock with Fingerprint",
                                tint = if (canUseBiometric) EmeraldBright else TextMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    KeypadButton(
                        label = "0",
                        onClick = { handleDigit("0") },
                        modifier = Modifier.testTag("pin_key_0")
                    )

                    // Backspace
                    Surface(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .testTag("pin_key_backspace")
                            .clickable {
                                if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                                errorMsg = null
                            },
                        shape = CircleShape,
                        color = Color.Transparent
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Delete digit",
                                tint = TextSecondary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }

            // Security footer pill
            Surface(
                shape = RoundedCornerShape(50.dp),
                color = SurfaceCard.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (canUseBiometric) "Biometric Ready • AES-GCM Vault" else "PIN Vault • Hardware Keystore",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .size(68.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = SurfaceCard.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MonoNumberStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
                color = TextPrimary
            )
        }
    }
}
