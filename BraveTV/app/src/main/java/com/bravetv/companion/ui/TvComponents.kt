package com.bravetv.companion.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object TvPalette {
    val Background = Color(0xFF0F111A)
    val Surface = Color(0xFF181C2A)
    val SurfaceElevated = Color(0xFF22283C)
    val BraveOrange = Color(0xFFFB542B)
    val BraveOrangeDark = Color(0xFFD43A16)
    val SuccessGreen = Color(0xFF2ECC71)
    val WarningAmber = Color(0xFFF39C12)
    val ErrorRed = Color(0xFFE74C3C)
    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFA6B0C6)
    val SubtleBorder = Color(0xFF2D354E)
}

@Composable
fun TvFocusableButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    containerColor: Color = if (primary) TvPalette.BraveOrange else TvPalette.SurfaceElevated,
    contentColor: Color = TvPalette.TextPrimary,
    cornerRadius: Dp = 14.dp,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.04f else 1.0f,
        label = "tvBtnScale"
    )

    val bg = when {
        !enabled -> containerColor.copy(alpha = 0.4f)
        isFocused && primary -> TvPalette.BraveOrange
        isFocused -> Color(0xFF2F3854)
        else -> containerColor
    }
    val border = when {
        isFocused -> BorderStroke(2.5.dp, Color.White)
        primary -> BorderStroke(1.dp, TvPalette.BraveOrange.copy(alpha = 0.7f))
        else -> BorderStroke(1.dp, TvPalette.SubtleBorder)
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(cornerRadius),
        color = bg,
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.5f),
        border = border,
        shadowElevation = if (isFocused) 10.dp else 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun TvFocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    containerColor: Color = TvPalette.Surface,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.03f else 1.0f,
        label = "tvCardScale"
    )

    val border = when {
        isFocused -> BorderStroke(2.5.dp, TvPalette.BraveOrange)
        selected -> BorderStroke(1.5.dp, TvPalette.BraveOrange.copy(alpha = 0.8f))
        else -> BorderStroke(1.dp, TvPalette.SubtleBorder)
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (isFocused) TvPalette.SurfaceElevated else containerColor,
        border = border,
        shadowElevation = if (isFocused) 8.dp else 1.dp
    ) {
        content()
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(color.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
