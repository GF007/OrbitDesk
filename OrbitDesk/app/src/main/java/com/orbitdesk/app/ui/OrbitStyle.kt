package com.orbitdesk.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text as SpatialText
import com.pico.spatial.ui.design.TextFieldDefaults

internal val Brand = Color(0xFF0969DF)
internal val Paper = Color(0xFFF4F6FA)
internal val TitleInk = Color(0xFF151D2A)
internal val NoteInk = Color(0xFF536072)
internal val Rule = Color(0x230D1F39)
internal val Risk = Color(0xFFB42032)
internal val Night = Color(0xFF11151C)
internal val Panel = Color(0xFC242931)
internal val Ink = Color(0xFFF8FAFF)
internal val SecondaryInk = Color(0xFFC2C9D5)
internal val SurfaceFill = Color(0x1FFFFFFF)
internal val OrbitBlue = Color(0xFF94CCFF)
internal val Active = Color(0xFF67DFB4)
internal val Warm = Color(0xFFFFB1AB)
internal val LocalSession = staticCompositionLocalOf { false }

@Composable
internal fun Text(
    text: String, modifier: Modifier = Modifier, style: TextStyle = PicoTheme.typography.bodyLarge,
    color: Color = if (LocalSession.current) Ink else TitleInk, maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    SpatialText(text, modifier = modifier, color = color, style = style, maxLines = maxLines, overflow = overflow)
}

@Composable
internal fun labelStyle(size: Int = 17, bold: Boolean = false) =
    PicoTheme.typography.bodyLarge.copy(fontSize = size.sp, lineHeight = (size + 8).sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)

@Composable
internal fun Glyph(icon: Int, tint: Color, size: Dp = 22.dp) {
    Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

@Composable
internal fun Badge(icon: Int, tint: Color = Brand, size: Dp = 60.dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = .11f), RoundedCornerShape(size * .30f)),
        contentAlignment = Alignment.Center) { Glyph(icon, tint, size * .54f) }
}

@Composable
internal fun orbitFieldColors(dark: Boolean = LocalSession.current) = TextFieldDefaults.textFieldColors(
    textColor = if (dark) Ink else TitleInk,
    backgroundColor = if (dark) Color(0xFF333A44) else Color(0xEEFFFFFF),
    focusedColor = if (dark) Color(0xFF3A4350) else Color.White,
    placeholderColor = if (dark) SecondaryInk else NoteInk,
    errorColor = if (dark) Warm else Risk
)

@Composable
internal fun Action(
    label: String, modifier: Modifier = Modifier, primary: Boolean = false,
    compact: Boolean = false, quiet: Boolean = false, enabled: Boolean = true,
    icon: Int? = null, trailing: Int? = null, destructive: Boolean = false,
    dark: Boolean = LocalSession.current, onClick: () -> Unit
) {
    val foreground = when {
        !enabled -> if (dark) SecondaryInk else NoteInk
        primary -> Color.White
        destructive -> if (dark) Warm else Risk
        dark -> if (quiet) SecondaryInk else Ink
        quiet -> NoteInk
        else -> TitleInk
    }
    val background = when {
        quiet -> Color.Transparent
        destructive -> foreground.copy(alpha = .1f)
        primary -> Brand
        dark -> SurfaceFill
        else -> Color(0xFFE7ECF6)
    }
    val events = remember { MutableInteractionSource() }
    val hovering by events.collectIsHoveredAsState()
    val focused by events.collectIsFocusedAsState()
    val pressed by events.collectIsPressedAsState()
    val shape = RoundedCornerShape(if (primary || quiet) 32.dp else if (compact) 15.dp else 18.dp)
    val bg by animateColorAsState(when {
        !enabled -> if (dark) Color(0x12FFFFFF) else Color(0x10000000)
        pressed -> lerp(background, if (primary) Color.Black else foreground, .16f)
        hovering || focused -> lerp(background, if (primary) Color.White else foreground, .09f)
        else -> background
    }, tween(100), label = "action tint")
    Button(onClick = onClick, interactionSource = events,
        modifier = modifier.height(if (compact) 48.dp else 56.dp).then(
            if (focused) Modifier.border(2.dp, if (dark || primary) OrbitBlue else Brand, shape) else Modifier),
        enabled = enabled, shape = shape,
        size = if (compact) ButtonDefaults.Small else ButtonDefaults.Regular,
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = foreground),
        contentPadding = PaddingValues(horizontal = if (compact) 14.dp else 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (icon != null) Glyph(icon, foreground, 21.dp)
            Text(label, color = foreground, style = labelStyle(if (compact) 16 else 18, !quiet),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) Glyph(trailing, foreground, 20.dp)
        }
    }
}

internal fun Modifier.orbitPanel(radius: Dp = 28.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return shadow(18.dp, shape, clip = false)
        .background(Brush.linearGradient(listOf(Color(0xFC303741), Panel, Color(0xFC1B2029))), shape)
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x52FFFFFF), Color(0x18FFFFFF))), shape)
}

// Only animate the arriving layer. Closing immediately removes its hit targets.
@Composable
internal fun Modifier.appear(identity: Any): Modifier {
    val fraction = remember(identity) { Animatable(0f) }
    LaunchedEffect(fraction) { fraction.animateTo(1f, animationSpec = tween(155)) }
    return graphicsLayer {
        alpha = .45f + .55f * fraction.value
        translationY = 7.dp.toPx() * (1f - fraction.value)
    }
}
