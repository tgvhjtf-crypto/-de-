package com.yunduo.stretchbox.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.yunduo.stretchbox.i18n.LocalizedText as Text

internal enum class ChoiceIcon { Display, Rate, Settings, Target, Language, Theme }

@Composable
private fun LeadingIcon(kind: ChoiceIcon) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24
        val stroke = Stroke(1.85f * u)
        fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(ink,
            Offset(x * u, y * u), Offset(a * u, b * u), stroke.width, StrokeCap.Round)
        when (kind) {
            ChoiceIcon.Display -> {
                drawRoundRect(ink, Offset(2*u, 4*u), Size(20*u, 14*u), CornerRadius(2*u), stroke)
                line(12,18,12,21)
                line(8,21,16,21)
                line(6,11,18,11)
                line(9,9,9,13)
            }
            ChoiceIcon.Rate -> {
                line(2,12,6,12)
                line(6,12,10,4)
                line(10,4,14,20)
                line(14,20,18,12)
                line(18,12,22,12)
            }
            ChoiceIcon.Language -> {
                drawCircle(ink, 9*u, style = stroke)
                drawOval(ink, Offset(8*u,3*u), Size(8*u,18*u), style = stroke)
                line(3,12,21,12)
            }
            ChoiceIcon.Theme -> {
                drawCircle(ink, 9*u, style = stroke)
                drawArc(ink, 90f, 180f, true, Offset(3*u,3*u), Size(18*u,18*u))
            }
            ChoiceIcon.Target -> {
                drawCircle(ink, 7*u, style = stroke)
                line(12,2,12,7)
                line(12,17,12,22)
                line(2,12,7,12)
                line(17,12,22,12)
            }
            ChoiceIcon.Settings -> {
                for ((y,x) in listOf(6 to 8,12 to 16,18 to 10)) {
                    line(3,y,21,y)
                    line(x,y-2,x,y+2)
                }
            }
        }
    }
}

internal class ChoiceAnchor(private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        fun fit(start: Int, space: Int): Int {
            val room = space.coerceAtLeast(0)
            val gap = minOf(margin, room / 2)
            return start.coerceIn(gap, room - gap)
        }
        val x = if (layoutDirection == LayoutDirection.Ltr)
            anchorBounds.right - popupContentSize.width else anchorBounds.left
        return IntOffset(fit(x, windowSize.width - popupContentSize.width),
            fit(anchorBounds.center.y - margin, windowSize.height - popupContentSize.height))
    }
}

/** 让列表保持原位。独立菜单接管返回键和外部点击，退出动画结束后再移除窗口。 */
@Composable
internal fun <T> ChoiceRow(
    title: String, summary: String, icon: ChoiceIcon, items: List<T>,
    isSelected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit,
    fallback: String = "自定义",
    inlineMenu: Boolean = false,
) {
    val active = items.indexOfFirst(isSelected)
    val colors = MaterialTheme.colorScheme
    val visible = remember { MutableTransitionState(false) }
    val muted = colors.onSurfaceVariant.copy(alpha = 0.83f)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(enabled = items.isNotEmpty(), role = Role.Button) {
            visible.targetState = !visible.targetState
        }.heightIn(min = if (summary.isBlank()) 58.dp else 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LeadingIcon(icon)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (summary.isNotBlank()) Text(summary, color = muted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(8.dp))
            Text(if (active >= 0) label(items[active]) else fallback,
                modifier = Modifier.widthIn(max = 108.dp), color = muted,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(6.dp))
            Canvas(Modifier.size(16.dp, 22.dp)) {
                val u = size.width / 16
                for (sign in listOf(-1, 1)) for (side in listOf(-1, 1)) {
                    drawLine(muted, center + Offset(side*5*u, sign*4*u),
                        center + Offset(0f, sign*9*u), 1.9f*u, StrokeCap.Round)
                }
            }
        }
        if (!visible.isIdle || visible.targetState || visible.currentState) {
            val margin = with(LocalDensity.current) { 14.dp.roundToPx() }
            val limit = (LocalConfiguration.current.screenHeightDp * 0.58f).dp
            val origin = TransformOrigin(.93f, .09f)
            val menu: @Composable () -> Unit = {
                AnimatedVisibility(visibleState = visible,
                    enter = fadeIn(tween(110)) + scaleIn(spring(.72f, 440f), .58f, origin),
                    exit = fadeOut(tween(135)) + scaleOut(tween(165), .67f, origin)) {
                    Surface(shape = CardShape, color = colors.surfaceContainerHigh,
                        shadowElevation = 8.dp, modifier = Modifier.padding(6.dp).then(if (inlineMenu) Modifier.fillMaxWidth() else Modifier.width(228.dp))) {
                        Column(Modifier.heightIn(max = limit).verticalScroll(rememberScrollState())
                            .selectableGroup().padding(7.dp)) {
                            items.forEachIndexed { index, item ->
                                val selected = active == index
                                val shape = MaterialTheme.shapes.medium
                                Row(Modifier.fillMaxWidth().clip(shape)
                                    .then(if (selected) Modifier.background(colors.primary.copy(alpha = .12f)) else Modifier)
                                    .selectable(selected, role = Role.RadioButton) {
                                        if (visible.targetState) {
                                            visible.targetState = false
                                            onClick(item)
                                        }
                                    }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(label(item), Modifier.weight(1f),
                                        color = if (selected) colors.primary else colors.onSurface)
                                    if (selected) Icon(Icons.Default.Check, null, tint = colors.primary,
                                        modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
            // 系统悬浮窗没有 Activity 窗口令牌，直接在面板内展开。
            if (inlineMenu) menu()
            else Popup(remember(margin) { ChoiceAnchor(margin) },
                onDismissRequest = { visible.targetState = false },
                properties = PopupProperties(focusable = true)) { menu() }
        }
    }
}
