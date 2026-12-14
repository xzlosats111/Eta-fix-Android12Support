package io.github.mangi.eta.ui.markdown

import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.viewinterop.AndroidView
import io.github.mangi.eta.ui.components.EtaMonospace

/**
 * Static chat text is backed by Android TextView so the platform owns long-press selection,
 * selection handles, and the Copy / Select all action mode (rather than Compose's text toolbar).
 */
@Composable
internal fun NativeSelectableText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
) {
    val uriHandler = LocalUriHandler.current
    val spannable = remember(text, style, uriHandler) { text.toAndroidSpannable(uriHandler) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                includeFontPadding = false
                background = ColorDrawable(android.graphics.Color.TRANSPARENT)
                setPadding(0, 0, 0, 0)
            }
        },
        update = { view ->
            applyTextStyle(view, style, softWrap)
            if (view.tag !== spannable) {
                view.text = spannable
                view.tag = spannable
            }
        },
    )
}

private fun applyTextStyle(
    view: TextView,
    style: TextStyle,
    softWrap: Boolean,
) {
    if (style.color != Color.Unspecified) view.setTextColor(style.color.toArgb())
    if (style.fontSize != TextUnit.Unspecified) {
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, style.fontSize.value)
    }
    val baseTypeface = when (style.fontFamily) {
        FontFamily.Monospace, EtaMonospace -> Typeface.MONOSPACE
        else -> Typeface.DEFAULT
    }
    val typefaceStyle = when {
        style.fontWeight?.weight?.let { it >= 600 } == true && style.fontStyle == FontStyle.Italic -> Typeface.BOLD_ITALIC
        style.fontWeight?.weight?.let { it >= 600 } == true -> Typeface.BOLD
        style.fontStyle == FontStyle.Italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }
    view.typeface = Typeface.create(baseTypeface, typefaceStyle)
    view.letterSpacing = style.letterSpacing.value.takeIf { it.isFinite() } ?: 0f
    if (style.lineHeight != TextUnit.Unspecified && style.fontSize != TextUnit.Unspecified) {
        val extraPx = (style.lineHeight.value - style.fontSize.value) * view.resources.displayMetrics.scaledDensity
        if (extraPx.isFinite()) view.setLineSpacing(extraPx, 1f)
    }
    view.setHorizontallyScrolling(!softWrap)
    view.movementMethod = LinkMovementMethod.getInstance()
    view.linksClickable = true
}

private fun AnnotatedString.toAndroidSpannable(
    uriHandler: androidx.compose.ui.platform.UriHandler,
): SpannableStringBuilder = SpannableStringBuilder(text).also { target ->
    spanStyles.forEach { range ->
        val span = range.item
        val start = range.start
        val end = range.end
        if (start >= end || start < 0 || end > length) return@forEach
        if (span.color != Color.Unspecified) target.setSpan(ForegroundColorSpan(span.color.toArgb()), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (span.background != Color.Unspecified) target.setSpan(BackgroundColorSpan(span.background.toArgb()), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        val bold = span.fontWeight?.weight?.let { it >= 600 } == true
        val italic = span.fontStyle == FontStyle.Italic
        if (bold || italic) {
            target.setSpan(
                StyleSpan(when {
                    bold && italic -> Typeface.BOLD_ITALIC
                    bold -> Typeface.BOLD
                    else -> Typeface.ITALIC
                }),
                start,
                end,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (span.fontFamily == FontFamily.Monospace || span.fontFamily == EtaMonospace) {
            target.setSpan(TypefaceSpan("monospace"), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (span.fontSize != TextUnit.Unspecified) {
            target.setSpan(RelativeSizeSpan((span.fontSize.value / 16f).coerceIn(0.5f, 2.5f)), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        span.textDecoration?.let { decoration ->
            if (decoration.contains(androidx.compose.ui.text.style.TextDecoration.Underline)) {
                target.setSpan(UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (decoration.contains(androidx.compose.ui.text.style.TextDecoration.LineThrough)) {
                target.setSpan(StrikethroughSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        span.baselineShift?.let { shift ->
            val baselineSpan = when {
                shift.multiplier > 0f -> SuperscriptSpan()
                shift.multiplier < 0f -> SubscriptSpan()
                else -> null
            }
            baselineSpan?.let { target.setSpan(it, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
    }

    getLinkAnnotations(0, length).forEach { range ->
        val url = (range.item as? LinkAnnotation.Url)?.url ?: return@forEach
        if (range.start >= range.end || range.start < 0 || range.end > length) return@forEach
        target.setSpan(
            object : ClickableSpan() {
                override fun onClick(widget: View) {
                    uriHandler.openUri(url)
                }

                override fun updateDrawState(ds: TextPaint) {
                    ds.isUnderlineText = true
                }
            },
            range.start,
            range.end,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
}
