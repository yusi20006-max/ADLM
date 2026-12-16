package com.yousef.dlmanager.ui.components

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.yousef.dlmanager.ui.theme.C

@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Glows()
        content()
    }
}

@Composable
private fun Glows() {
    val t = rememberInfiniteTransition(label = "glow")
    val drift by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift"
    )
    val modern = Build.VERSION.SDK_INT >= 31
    Canvas(Modifier.fillMaxSize().then(if (modern) Modifier.blur(90.dp) else Modifier)) {
        val w = size.width
        val h = size.height
        fun glow(color: Color, center: Offset, r: Float) {
            if (modern) {
                drawCircle(color.copy(alpha = 0.32f), r * 0.6f, center)
            } else {
                drawCircle(
                    Brush.radialGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent), center, r),
                    r, center
                )
            }
        }
        glow(C.Violet, Offset(w * (0.85f - 0.15f * drift), h * 0.10f), w * 0.75f)
        glow(C.Cyan, Offset(w * (0.10f + 0.20f * drift), h * 0.55f), w * 0.70f)
        glow(C.Violet, Offset(w * 0.80f, h * (0.95f - 0.10f * drift)), w * 0.65f)
    }
}

fun Modifier.glass(
    shape: Shape = RoundedCornerShape(20.dp),
    fill: Float = 0.05f,
    selected: Boolean = false
): Modifier = this
    .clip(shape)
    .background(Color.White.copy(alpha = fill))
    .border(
        1.dp,
        if (selected) SolidColor(C.Cyan)
        else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))),
        shape
    )

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    fill: Float = 0.05f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.glass(shape, fill), content = content)
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = C.Cyan,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun GlassChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val tint = if (selected) C.Cyan else C.TextLo
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) C.Cyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (selected) C.Cyan.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = C.Cyan,
    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
    focusedLabelColor = C.Cyan,
    unfocusedLabelColor = C.TextLo,
    cursorColor = C.Cyan,
    focusedContainerColor = Color.White.copy(alpha = 0.04f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
)
