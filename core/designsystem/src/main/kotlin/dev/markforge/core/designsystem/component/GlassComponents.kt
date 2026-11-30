package dev.markforge.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.markforge.core.designsystem.theme.LocalGlassConfig

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    LiquidGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        onClick = onClick,
        contentPadding = contentPadding,
    ) {
        Column(content = content)
    }
}

/** Translucent top bar that floats over content (status bar aware). */
@Composable
fun LiquidGlassTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    LiquidGlassSurface(
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(27.dp),
        elevation = 8.dp,
        role = null,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (navigation != null) {
                navigation()
                Spacer(Modifier.width(4.dp))
            } else {
                Spacer(Modifier.width(10.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
    }
}

/** Round glass icon button (44dp touch target). */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassSurface(
        modifier = modifier.size(44.dp),
        shape = CircleShape,
        onClick = onClick,
        onClickLabel = contentDescription,
    ) {
        Icon(icon, contentDescription, Modifier.align(Alignment.Center).size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Pill button. `prominent` pills are filled with the tint (the primary action on a screen);
 * the rest are glass.
 */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    prominent: Boolean = false,
    enabled: Boolean = true,
) {
    val tint = Color(LocalGlassConfig.current.tintArgb)
    val label: @Composable (Color) -> Unit = { color ->
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(20.dp), tint = color)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
        }
    }
    if (prominent) {
        val top = lerp(tint, Color.White, 0.12f)
        val bottom = lerp(tint, Color.Black, 0.28f)
        LiquidGlassSurface(
            modifier = modifier.alpha(if (enabled) 1f else 0.45f),
            shape = CircleShape,
            onClick = if (enabled) onClick else null,
            elevation = if (enabled) 6.dp else 0.dp,
        ) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(top, bottom))),
            ) { label(Color.White) }
        }
    } else {
        LiquidGlassSurface(
            modifier = modifier.alpha(if (enabled) 1f else 0.45f),
            shape = CircleShape,
            onClick = if (enabled) onClick else null,
        ) {
            label(MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Large iOS-style screen title that scrolls with content. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.padding(horizontal = 20.dp)) {
        Text(text, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
