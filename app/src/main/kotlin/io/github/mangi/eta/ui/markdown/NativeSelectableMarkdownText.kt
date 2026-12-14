package io.github.mangi.eta.ui.markdown

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.ratex.RaTeXRenderer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 已完成的 Markdown 文本块改用系统原生 [TextView] 渲染：长按即进入系统文本选择，
 * 工具栏与输入框一致（复制、全选、分享、搜索等），选区可在单个文本块内任意拖动。
 *
 * 排版与 Compose 文本保持一致：字号、字重、字色、字间距、对齐直接映射；行高通过 [LineHeightSpan]
 * 做居中半行距切分，首行基线与 `LineHeightStyle.Alignment.Center` 相同，因此有序列表 marker 仍能按基线对齐。
 * 行内公式用 [ReplacementSpan] 复用 RaTeX 绘制结果；公式在文本中占一个占位字符，因此复制时该位置
 * 对应占位字符而非 LaTeX 原文（这是已知限制）。
 *
 * 只用于静态视图；流式显现仍走 Compose 文本，以保留逐字显现动画。
 */
@Composable
internal fun NativeSelectableMarkdownText(
    text: AnnotatedString,
    style: TextStyle,
    inlineMath: List<InlineMathSpec>,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    maxInlineMathWidth: Dp? = null,
) {
    val density = LocalDensity.current
    val fontResolver = LocalFontFamilyResolver.current
    val uriHandler = LocalUriHandler.current
    val windowWidthPx = LocalWindowInfo.current.containerSize.width
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val mathFontsReady = inlineMath.isEmpty() || RaTeXFontRegistry.rememberFontsReady()

    val maxMathWidthPx = with(density) {
        when {
            maxInlineMathWidth != null -> maxInlineMathWidth.roundToPx()
            windowWidthPx > 0 -> (windowWidthPx - 56.dp.roundToPx()).coerceAtLeast(120.dp.roundToPx())
            else -> (screenWidthDp.dp.roundToPx() - 56.dp.roundToPx()).coerceAtLeast(120.dp.roundToPx())
        }
    }
    val defaultTextSizePx = with(density) { 16.sp.toPx() }
    val textSizePx = style.fontSize.toPxOrNull(density, defaultTextSizePx) ?: defaultTextSizePx
    val lineHeightPx: Int? = style.lineHeight.toPxOrNull(density, textSizePx)?.roundToInt()
    val letterSpacingPx = style.letterSpacing.toPxOrNull(density, textSizePx)
    val letterSpacingEm = if (letterSpacingPx != null && textSizePx > 0f) {
        letterSpacingPx / textSizePx
    } else {
        0f
    }
    val baseColor = if (style.color != Color.Unspecified) style.color else fallbackColor
    val baseFamily = style.fontFamily
    val baseWeight = style.fontWeight ?: FontWeight.Normal
    val baseFontStyle = style.fontStyle ?: FontStyle.Normal
    val baseTypeface = remember(fontResolver, baseFamily, baseWeight, baseFontStyle) {
        resolveNativeTypeface(fontResolver, baseFamily, baseWeight, baseFontStyle)
    }
    val baseMetrics = remember(baseTypeface, textSizePx) {
        TextPaint().apply {
            isAntiAlias = true
            typeface = baseTypeface
            textSize = textSizePx
        }.fontMetricsInt
    }
    // 与 LineHeightSpan 使用相同的半行距，保证首行基线等于 Compose 文本的首行基线。
    val baselinePx = -baseMetrics.ascent + (
        lineHeightPx?.let { (it - (baseMetrics.descent - baseMetrics.ascent)) / 2 } ?: 0
        )
    val onLinkClick = remember(uriHandler) {
        { url: String ->
            runCatching { uriHandler.openUri(url) }
            Unit
        }
    }
    val rendered = remember(
        text,
        inlineMath,
        density,
        fontResolver,
        baseFamily,
        baseWeight,
        baseFontStyle,
        baseColor,
        baseTypeface,
        textSizePx,
        lineHeightPx,
        mathFontsReady,
        maxMathWidthPx,
        onLinkClick,
    ) {
        buildNativeMarkdownText(
            text = text,
            inlineMath = inlineMath,
            density = density,
            resolver = fontResolver,
            baseFamily = baseFamily,
            baseWeight = baseWeight,
            baseFontStyle = baseFontStyle,
            baseColor = baseColor,
            baseTypeface = baseTypeface,
            textSizePx = textSizePx,
            lineHeightPx = lineHeightPx,
            mathFontsReady = mathFontsReady,
            maxMathWidthPx = maxMathWidthPx,
            onLinkClick = onLinkClick,
        )
    }
    val render = NativeTextRender(
        text = rendered,
        textSizePx = textSizePx,
        textColor = baseColor.toArgb(),
        typeface = baseTypeface,
        letterSpacingEm = letterSpacingEm,
        alignment = nativeTextAlignment(style.textAlign),
        softWrap = softWrap,
    )
    AndroidView(
        factory = { context -> SelectableMarkdownTextView(context) },
        update = { view -> view.bind(render) },
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height, mapOf(FirstBaseline to baselinePx)) {
                placeable.place(0, 0)
            }
        },
    )
}

private data class NativeTextRender(
    val text: CharSequence,
    val textSizePx: Float,
    val textColor: Int,
    val typeface: Typeface,
    val letterSpacingEm: Float,
    val alignment: Int,
    val softWrap: Boolean,
)

private fun nativeTextAlignment(align: TextAlign?): Int = when (align) {
    TextAlign.Center -> View.TEXT_ALIGNMENT_CENTER
    TextAlign.End -> View.TEXT_ALIGNMENT_VIEW_END
    TextAlign.Start -> View.TEXT_ALIGNMENT_VIEW_START
    else -> View.TEXT_ALIGNMENT_INHERIT
}

private fun resolveNativeTypeface(
    resolver: FontFamily.Resolver,
    family: FontFamily?,
    weight: FontWeight,
    fontStyle: FontStyle,
): Typeface =
    resolver.resolve(
        fontFamily = family,
        fontWeight = weight,
        fontStyle = fontStyle,
        fontSynthesis = FontSynthesis.All,
    ).value as? Typeface ?: Typeface.DEFAULT

private val NativeSpanFlags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE

/**
 * 把 TextUnit 换算为像素。Compose 的 `Density.toPx()` 只接受 sp，对 em 调用会抛出
 * "Only Sp can convert to Px"（行内代码的 0.87.em 即如此），所以这里分开处理：
 * sp 按密度换算，em 相对于 [basePx]（所在段落的字号），其余或未指定返回 null。
 */
private fun TextUnit.toPxOrNull(density: Density, basePx: Float): Float? = when {
    this == TextUnit.Unspecified -> null
    isSp -> with(density) { this@toPxOrNull.toPx() }
    isEm -> value * basePx
    else -> null
}

/** 把 Compose 富文本翻译为原生 Spannable；文本内容与偏移保持不变，因此行内公式区间可直接复用。 */
private fun buildNativeMarkdownText(
    text: AnnotatedString,
    inlineMath: List<InlineMathSpec>,
    density: Density,
    resolver: FontFamily.Resolver,
    baseFamily: FontFamily?,
    baseWeight: FontWeight,
    baseFontStyle: FontStyle,
    baseColor: Color,
    baseTypeface: Typeface,
    textSizePx: Float,
    lineHeightPx: Int?,
    mathFontsReady: Boolean,
    maxMathWidthPx: Int,
    onLinkClick: (String) -> Unit,
): SpannableStringBuilder {
    val builder = SpannableStringBuilder(text.text)
    val styler = NativeSpanStyler(density, resolver, baseFamily, baseWeight, baseFontStyle, textSizePx)
    for (range in text.spanStyles) {
        styler.applyTo(builder, range.start, range.end, range.item)
    }
    for (range in text.getLinkAnnotations(0, text.length)) {
        val link = range.item as? LinkAnnotation.Url ?: continue
        link.styles?.style?.let { styler.applyTo(builder, range.start, range.end, it) }
        builder.setSpan(
            NativeLinkSpan(link.url, onLinkClick),
            range.start,
            range.end,
            NativeSpanFlags,
        )
    }
    if (mathFontsReady && inlineMath.isNotEmpty()) {
        val paint = TextPaint().apply {
            isAntiAlias = true
            typeface = baseTypeface
            textSize = textSizePx
        }
        val fm = paint.fontMetricsInt
        for (spec in inlineMath) {
            if (spec.rangeStart < 0 || spec.rangeStart >= spec.rangeEnd || spec.rangeEnd > builder.length) continue
            val metrics = computeInlineMathBoxMetrics(
                displayListWidthEm = spec.displayList.width,
                displayListHeightEm = spec.displayList.height,
                displayListDepthEm = spec.displayList.depth,
                hasItems = spec.displayList.items.isNotEmpty(),
                textFontSizePx = textSizePx,
                fontAscentPx = fm.ascent,
                fontDescentPx = fm.descent,
                leadingSpaceEm = spec.leadingSpaceEm,
                trailingSpaceEm = spec.trailingSpaceEm,
                maxAvailableWidthPx = maxMathWidthPx,
            )
            val spanColor = text.nativeSpanColor(spec.rangeStart, spec.rangeEnd) ?: baseColor
            val renderer = RaTeXRenderer(
                spec.displayList.bindDefaultColor(spanColor),
                metrics.mathFontSizePx,
                RaTeXFontRegistry::resolveTypeface,
            )
            builder.setSpan(
                InlineMathReplacementSpan(renderer, metrics, fm.ascent + fm.descent),
                spec.rangeStart,
                spec.rangeEnd,
                NativeSpanFlags,
            )
        }
    }
    if (lineHeightPx != null && builder.isNotEmpty()) {
        builder.setSpan(NativeLineHeightSpan(lineHeightPx), 0, builder.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    return builder
}

private fun AnnotatedString.nativeSpanColor(start: Int, end: Int): Color? =
    spanStyles.lastOrNull { range ->
        range.start <= start && range.end >= end && range.item.color != Color.Unspecified
    }?.item?.color

private class NativeSpanStyler(
    private val density: Density,
    private val resolver: FontFamily.Resolver,
    private val baseFamily: FontFamily?,
    private val baseWeight: FontWeight,
    private val baseFontStyle: FontStyle,
    private val baseSizePx: Float,
) {
    fun applyTo(builder: SpannableStringBuilder, start: Int, end: Int, style: SpanStyle) {
        if (start >= end) return
        if (style.color != Color.Unspecified) {
            builder.setSpan(ForegroundColorSpan(style.color.toArgb()), start, end, NativeSpanFlags)
        }
        if (style.background != Color.Unspecified) {
            builder.setSpan(BackgroundColorSpan(style.background.toArgb()), start, end, NativeSpanFlags)
        }
        style.textDecoration?.let { decoration ->
            if (decoration.contains(TextDecoration.LineThrough)) {
                builder.setSpan(StrikethroughSpan(), start, end, NativeSpanFlags)
            }
            if (decoration.contains(TextDecoration.Underline)) {
                builder.setSpan(UnderlineSpan(), start, end, NativeSpanFlags)
            }
        }
        style.fontSize.toPxOrNull(density, baseSizePx)?.let { sizePx ->
            builder.setSpan(AbsoluteSizeSpan(sizePx.roundToInt(), false), start, end, NativeSpanFlags)
        }
        if (style.fontFamily != null || style.fontWeight != null || style.fontStyle != null) {
            val typeface = resolveNativeTypeface(
                resolver,
                style.fontFamily ?: baseFamily,
                style.fontWeight ?: baseWeight,
                style.fontStyle ?: baseFontStyle,
            )
            builder.setSpan(NativeTypefaceSpan(typeface), start, end, NativeSpanFlags)
        }
    }
}

/**
 * 居中半行距：每行高度固定为 [lineHeightPx]，多余的高度上下各分一半，与 Compose 的
 * `LineHeightStyle.Alignment.Center` 一致。
 */
private class NativeLineHeightSpan(private val lineHeightPx: Int) : LineHeightSpan {
    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        v: Int,
        fm: Paint.FontMetricsInt,
    ) {
        val natural = fm.descent - fm.ascent
        val half = (lineHeightPx - natural) / 2
        val rest = lineHeightPx - natural - half
        fm.ascent -= half
        fm.top -= half
        fm.descent += rest
        fm.bottom += rest
    }
}

private class NativeTypefaceSpan(private val typeface: Typeface) : MetricAffectingSpan() {
    override fun updateMeasureState(textPaint: TextPaint) {
        textPaint.typeface = typeface
    }

    override fun updateDrawState(textPaint: TextPaint) {
        textPaint.typeface = typeface
    }
}

/** 链接保持 Compose 的样式（颜色与字重由 SpanStyle 提供），点击交给 Compose 的 UriHandler。 */
private class NativeLinkSpan(
    private val url: String,
    private val openUrl: (String) -> Unit,
) : ClickableSpan() {
    override fun onClick(widget: View) {
        openUrl(url)
    }

    override fun updateDrawState(ds: TextPaint) {
        // 不沿用系统默认的下划线，与正文链接样式保持一致。
        ds.isUnderlineText = false
    }
}

/**
 * 行内公式占位：宽高与基线偏移与 Compose 的 `PlaceholderVerticalAlign.TextCenter` 占位框一致，
 * 绘制逻辑与 [rememberInlineMathContentMap] 相同。
 */
private class InlineMathReplacementSpan(
    private val renderer: RaTeXRenderer,
    private val metrics: InlineMathBoxMetrics,
    fontAscentPlusDescentPx: Int,
) : ReplacementSpan() {
    private val boxTopFromBaseline = (fontAscentPlusDescentPx - metrics.boxHeightPx) / 2

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int {
        if (fm != null) {
            val boxBottom = boxTopFromBaseline + metrics.boxHeightPx
            fm.ascent = min(fm.ascent, boxTopFromBaseline)
            fm.top = min(fm.top, boxTopFromBaseline)
            fm.descent = max(fm.descent, boxBottom)
            fm.bottom = max(fm.bottom, boxBottom)
        }
        return metrics.boxWidthPx
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val boxTop = y + boxTopFromBaseline
        canvas.save()
        if (metrics.scrollable) {
            canvas.clipRect(x, boxTop.toFloat(), x + metrics.boxWidthPx, (boxTop + metrics.boxHeightPx).toFloat())
        }
        canvas.translate(x + metrics.drawLeftPx, boxTop + metrics.drawTopPx)
        renderer.draw(canvas)
        canvas.restore()
    }
}

/**
 * 系统选中用的 TextView。
 *
 * 长按选中、拖动选区与链接点击都由 TextView 自己处理。若手指在选区形成前就明显拖动，
 * 则把这次拖动交还给外层滚动容器（聊天列表），避免文本块挡住列表滚动。
 */
private class SelectableMarkdownTextView(context: Context) : TextView(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var render: NativeTextRender? = null
    private var downX = 0f
    private var downY = 0f
    private var handedOff = false

    init {
        setTextIsSelectable(true)
        setIncludeFontPadding(false)
        movementMethod = LinkMovementMethod.getInstance()
    }

    fun bind(next: NativeTextRender) {
        val previous = render
        if (previous == next) return
        render = next
        if (previous?.typeface !== next.typeface) typeface = next.typeface
        if (previous?.textSizePx != next.textSizePx) setTextSize(TypedValue.COMPLEX_UNIT_PX, next.textSizePx)
        if (previous?.textColor != next.textColor) setTextColor(next.textColor)
        if (previous?.letterSpacingEm != next.letterSpacingEm) letterSpacing = next.letterSpacingEm
        if (previous?.alignment != next.alignment) textAlignment = next.alignment
        if (previous?.softWrap != next.softWrap) setHorizontallyScrolling(!next.softWrap)
        if (previous?.text !== next.text) setText(next.text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                handedOff = false
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop
                if (!handedOff && moved && !hasSelection()) {
                    handedOff = true
                    cancelPendingGesture(event)
                }
            }
        }
        if (handedOff) return false
        return super.onTouchEvent(event)
    }

    /** 取消 TextView 内部尚未触发的长按计时，让外层拿到后续的拖动事件。 */
    private fun cancelPendingGesture(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.onTouchEvent(cancel)
        cancel.recycle()
    }
}
