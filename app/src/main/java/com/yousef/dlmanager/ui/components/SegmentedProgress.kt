package com.yousef.dlmanager.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun SegmentedProgressBar(
    lengths: List<Long>,
    done: List<Long>,
    color: Color,
    modifier: Modifier = Modifier.fillMaxWidth().height(8.dp)
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val len = if (lengths.isEmpty()) listOf(1L) else lengths
    val dn = if (lengths.isEmpty()) listOf(0L) else done
    Canvas(modifier) {
        val total = len.sum().coerceAtLeast(1L).toFloat()
        val gap = 3.dp.toPx()
        val h = size.height
        val usable = size.width - gap * (len.size - 1)
        withTransform({
            if (rtl) scale(-1f, 1f, Offset(size.width / 2f, h / 2f))
        }) {
            var x = 0f
            len.forEachIndexed { i, l ->
                val w = usable * (l.toFloat() / total)
                val r = CornerRadius(minOf(h / 2f, w / 2f))
                drawRoundRect(Color.White.copy(alpha = 0.08f), Offset(x, 0f), Size(w, h), r)
                val frac = (dn.getOrElse(i) { 0L }.toFloat() / l.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                if (frac > 0f) drawRoundRect(color, Offset(x, 0f), Size(w * frac, h), r)
                x += w + gap
            }
        }
    }
}
