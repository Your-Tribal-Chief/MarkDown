package dev.markforge.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateDpAsState
import dev.markforge.core.designsystem.theme.LocalGlassConfig
import dev.markforge.core.designsystem.theme.LocalGlassIsDark
import dev.markforge.core.model.UiStyle

data class GlassNavItem(val label: String, val icon: ImageVector)

/** Floating pill tab bar. The selection "lens" glides between tabs on a spring. */
@Composable
fun LiquidGlassNavBar(
    items: List<GlassNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val config = LocalGlassConfig.current
    val dark = LocalGlassIsDark.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val lensColor = when (config.uiStyle) {
        UiStyle.LIQUID_GLASS -> Color(config.tintArgb).copy(alpha = if (dark) 0.30f else 0.24f)
        UiStyle.MATERIAL_YOU -> MaterialTheme.colorScheme.secondaryContainer
        UiStyle.MINIMAL_FLAT -> MaterialTheme.colorScheme.surfaceVariant
    }
    LiquidGlassSurface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(66.dp),
        shape = CircleShape,
        elevation = 18.dp,
        role = null,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
            val itemWidth = maxWidth / items.size.coerceAtLeast(1)
            val lensOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                animationSpec = spring(dampingRatio = 0.66f, stiffness = 420f),
                label = "lens",
            )
            Box(
                Modifier
                    .offset(x = lensOffset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(lensColor)
                    .border(1.dp, Color.White.copy(alpha = if (config.uiStyle == UiStyle.LIQUID_GLASS) 0.35f else 0f), CircleShape),
            )
            Row(Modifier.fillMaxSize().selectableGroup()) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val color by animateColorAsState(
                        if (selected) onSurface else onSurface.copy(alpha = 0.58f),
                        label = "navColor",
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) { onSelect(index) }
                            .semantics { this.selected = selected },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
