package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import com.example.R

private val PromptGradientTopLeft = Color(0xFF0A3FBF)
private val PromptGradientCenter = Color(0xFF04135E)
private val PromptGradientBottom = Color(0xFF010A33)
private val PromptRadialGlowColor = Color(0xFF3B82F6)
private val PromptAccentCyan = Color(0xFF78DCFF)
private val PromptBodyIce = Color(0xFFC8E1FF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefaultBrowserPromptSheet(
    onSetAsDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resources = LocalContext.current.resources
    val logoBitmap = remember(resources) {
        ImageBitmap.imageResource(resources, R.drawable.ujan_logo_hd)
    }
    val logoPainter = remember(logoBitmap) {
        BitmapPainter(image = logoBitmap, filterQuality = FilterQuality.High)
    }
    val logoAspectRatio = remember(logoBitmap) {
        if (logoBitmap.height > 0) logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
        else 1043f / 798f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = PromptGradientBottom,
        scrimColor = Color.Black.copy(alpha = 0.56f),
        modifier = Modifier.testTag("default_browser_prompt_sheet")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to PromptGradientTopLeft,
                                0.48f to PromptGradientCenter,
                                1.0f to PromptGradientBottom
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width * 0.55f, size.height)
                        )
                    )
                }
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.28f))
                )

                Spacer(modifier = Modifier.height(16.dp))

                Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(144.dp)) {
                        val radius = size.minDimension / 2f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to PromptRadialGlowColor.copy(alpha = 0.36f),
                                    0.48f to PromptRadialGlowColor.copy(alpha = 0.16f),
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
                            .width(104.dp)
                            .aspectRatio(logoAspectRatio)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Make Ujan your default browser",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Links you tap in other apps will open here, fast and private.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                    color = PromptBodyIce.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = onSetAsDefault,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PromptAccentCyan,
                            contentColor = Color(0xFF010A33)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .testTag("default_browser_set_button")
                    ) {
                        Text(
                            text = "Set as default",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = PromptBodyIce
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("default_browser_not_now_button")
                    ) {
                        Text(
                            text = "Not now",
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
}
