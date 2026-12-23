package com.yunduo.stretchbox.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.i18n.appString

// Static Inter subset. Scoped to the signature so it never changes the user's UI font.
private val AstraFace = FontFamily(Font(R.font.astra_ui))

/** The edition is a theme name. It does not advertise a model or an in-app AI service. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AstraMark(modifier: Modifier = Modifier, compact: Boolean = false) {
    val name = appString(R.string.app_name)
    val edition = appString(R.string.astra_edition)
    val colors = MaterialTheme.colorScheme
    val ink = if (colors.surface.luminance() < .35f) Color(0xFF78E5C5) else Color(0xFF00664F)
    val size = if (compact) 16.sp else 21.sp
    FlowRow(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "$name × ChatGPT $edition"
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            name, modifier = Modifier.align(Alignment.CenterVertically),
            fontFamily = if (name == "StretchBox") AstraFace else FontFamily.SansSerif,
            fontWeight = if (name == "StretchBox") FontWeight.Normal else FontWeight.SemiBold,
            style = MaterialTheme.typography.titleLarge, fontSize = size,
            letterSpacing = (-.025).em, color = colors.onSurface,
        )
        Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
            Text("×", fontSize = size, fontFamily = AstraFace, color = colors.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Text(
                "ChatGPT", fontFamily = AstraFace, fontWeight = FontWeight.Normal, fontSize = size,
                style = MaterialTheme.typography.titleLarge, letterSpacing = (-.04).em, color = colors.onSurface,
            )
        }
        Row(
            Modifier.align(Alignment.CenterVertically).background(ink.copy(alpha = .105f), CircleShape)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(13.dp)) {
                val r = this.size.minDimension / 2f
                val star = Path().apply {
                    moveTo(r, 0f)
                    quadraticTo(r * 1.12f, r * .88f, 2 * r, r)
                    quadraticTo(r * 1.12f, r * 1.12f, r, 2 * r)
                    quadraticTo(r * .88f, r * 1.12f, 0f, r)
                    quadraticTo(r * .88f, r * .88f, r, 0f)
                    close()
                }
                drawPath(star, ink)
            }
            Text(
                edition, color = ink, style = MaterialTheme.typography.labelLarge, fontFamily = AstraFace,
                fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.em,
            )
        }
    }
}
