package com.yunduo.stretchbox.i18n

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/** 兼容旧界面的文字入口。使用者输入、应用名称和诊断原文可明确关闭转换。 */
@Composable
fun LocalizedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
    translate: Boolean = true,
) {
    val locale = LocalConfiguration.current.locales[0]
    val shown = if (translate) AppLanguage.text(text, AppLanguage.isTraditional(locale)) else text
    androidx.compose.material3.Text(text = shown, modifier = modifier, color = color, fontSize = fontSize,
        fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = fontFamily,
        letterSpacing = letterSpacing, textDecoration = textDecoration, textAlign = textAlign,
        lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
        minLines = minLines, onTextLayout = onTextLayout, style = style)
}

/** 诊断里的样式范围与原文位置对应，保留原始内容。 */
@Composable
fun LocalizedText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    androidx.compose.material3.Text(text = text, modifier = modifier, color = color,
        fontSize = fontSize, fontFamily = fontFamily, style = style)
}

object LocalizedToast {
    const val LENGTH_SHORT = android.widget.Toast.LENGTH_SHORT
    const val LENGTH_LONG = android.widget.Toast.LENGTH_LONG
    fun makeText(context: android.content.Context, text: CharSequence?, duration: Int): android.widget.Toast =
        android.widget.Toast.makeText(context, AppLanguage.text(text?.toString().orEmpty()), duration)
}

@Composable
fun appString(id: Int): String {
    val base = androidx.compose.ui.platform.LocalContext.current
    val config = LocalConfiguration.current
    val traditional = AppLanguage.isTraditional(config.locales[0])
    val localized = androidx.compose.runtime.remember(base, config, traditional) {
        val copy = android.content.res.Configuration(config)
        copy.setLocale(java.util.Locale.forLanguageTag(if (traditional) "zh-Hant-TW" else "zh-Hans-CN"))
        base.createConfigurationContext(copy)
    }
    return localized.getString(id)
}
