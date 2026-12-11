package com.example.ui.screens

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R

private val LockGradientTopLeft = Color(0xFF0A3FBF)
private val LockGradientCenter = Color(0xFF04135E)
private val LockGradientBottom = Color(0xFF010A33)
private val LockRadialGlowColor = Color(0xFF3B82F6)
private val LockAccentCyan = Color(0xFF78DCFF)
private val LockSubtitleIce = Color(0xFFC8E1FF)

object DeviceAuthSupport {

    const val PROMPT_TITLE = "Unlock Incognito"
    const val PROMPT_SUBTITLE = "Use your fingerprint, face or screen lock"
    const val MESSAGE_DEVICE_LOCK_REQUIRED =
        "Set a screen lock (PIN, pattern, password or fingerprint) in your phone settings to use this."

    fun canAuthenticateWithDeviceLock(context: Context): Boolean {
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isDeviceSecure = runCatching { keyguardManager?.isDeviceSecure == true }.getOrDefault(false)
        val biometricManager = BiometricManager.from(context)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val status = runCatching { biometricManager.canAuthenticate(authenticators) }
                .getOrDefault(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
            status == BiometricManager.BIOMETRIC_SUCCESS || isDeviceSecure
        } else {
            val bioStatus = runCatching {
                biometricManager.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }.getOrDefault(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
            isDeviceSecure || bioStatus == BiometricManager.BIOMETRIC_SUCCESS
        }
    }

    fun launchIncognitoAuthPrompt(
        activity: FragmentActivity,
        confirmCredentialLauncher: ActivityResultLauncher<Intent>,
        onStartSystemPrompt: () -> Unit,
        onSuccess: () -> Unit,
        onFailureOrCancel: () -> Unit
    ) {
        if (!canAuthenticateWithDeviceLock(activity)) {
            onSuccess()
            return
        }
        onStartSystemPrompt()
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                val isCredentialUnavailable =
                    errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                        errorCode == BiometricPrompt.ERROR_HW_UNAVAILABLE ||
                        errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT ||
                        errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL
                if (isCredentialUnavailable &&
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
                    tryLaunchConfirmDeviceCredential(activity, confirmCredentialLauncher, onStartSystemPrompt)
                ) {
                    return
                }
                if (isCredentialUnavailable && !canAuthenticateWithDeviceLock(activity)) {
                    onSuccess()
                    return
                }
                onFailureOrCancel()
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = buildPromptInfo()

        val started = runCatching {
            prompt.authenticate(promptInfo)
        }.isSuccess

        if (!started) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
                tryLaunchConfirmDeviceCredential(activity, confirmCredentialLauncher, onStartSystemPrompt)
            ) {
                return
            }
            onFailureOrCancel()
        }
    }

    @Suppress("DEPRECATION")
    private fun buildPromptInfo(): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(PROMPT_TITLE)
            .setSubtitle(PROMPT_SUBTITLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            builder.setDeviceCredentialAllowed(true)
        }
        return builder.build()
    }

    @Suppress("DEPRECATION")
    private fun tryLaunchConfirmDeviceCredential(
        activity: FragmentActivity,
        confirmCredentialLauncher: ActivityResultLauncher<Intent>,
        onStartSystemPrompt: () -> Unit
    ): Boolean {
        val keyguardManager = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        if (!keyguardManager.isDeviceSecure) return false
        val intent = runCatching {
            keyguardManager.createConfirmDeviceCredentialIntent(PROMPT_TITLE, PROMPT_SUBTITLE)
        }.getOrNull() ?: return false

        onStartSystemPrompt()
        return runCatching {
            confirmCredentialLauncher.launch(intent)
        }.isSuccess
    }
}

@Composable
fun IncognitoLockOverlay(
    onUnlockClick: () -> Unit,
    onUseNormalTabsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalContext.current.resources
    val logoBitmap = remember(resources) {
        ImageBitmap.imageResource(resources, R.drawable.ujan_logo_hd)
    }
    val logoPainter = remember(logoBitmap) {
        BitmapPainter(image = logoBitmap, filterQuality = FilterQuality.High)
    }
    val logoAspectRatio = remember(logoBitmap) {
        if (logoBitmap.height > 0) logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
        else 1f
    }
    val blockClicksInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = blockClicksInteraction,
                indication = null,
                onClick = {}
            )
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to LockGradientTopLeft,
                            0.48f to LockGradientCenter,
                            1.0f to LockGradientBottom
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.55f, size.height)
                    )
                )
            }
            .testTag("incognito_lock_overlay")
    ) {
        val logoWidth = min(maxWidth * 0.44f, maxHeight * 0.24f).coerceIn(120.dp, 200.dp)
        val glowSize = logoWidth * 1.65f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(glowSize)) {
                    val radius = size.minDimension / 2f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to LockRadialGlowColor.copy(alpha = 0.34f),
                                0.45f to LockRadialGlowColor.copy(alpha = 0.16f),
                                1.0f to Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius
                    )
                }

                Image(
                    painter = logoPainter,
                    contentDescription = "Ujan Browser Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(logoWidth)
                        .aspectRatio(logoAspectRatio)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Surface(
                shape = RoundedCornerShape(50),
                color = LockAccentCyan.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, LockAccentCyan.copy(alpha = 0.32f))
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Incognito locked",
                    tint = LockAccentCyan,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Incognito tabs are locked",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 23.sp
                ),
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = DeviceAuthSupport.PROMPT_SUBTITLE,
                style = MaterialTheme.typography.bodyMedium,
                color = LockSubtitleIce.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onUnlockClick,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LockAccentCyan,
                        contentColor = Color(0xFF010A33)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("incognito_lock_unlock_button")
                ) {
                    Text(
                        text = "Unlock",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    )
                }

                OutlinedButton(
                    onClick = onUseNormalTabsClick,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, LockSubtitleIce.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("incognito_lock_use_normal_button")
                ) {
                    Text(
                        text = "Use normal tabs",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    )
                }
            }
        }
    }
}
