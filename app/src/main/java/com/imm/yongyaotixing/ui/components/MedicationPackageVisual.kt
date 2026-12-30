package com.imm.yongyaotixing.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.ui.theme.AppColors

/**
 * 智能拆分药名为双行排版（保留给其他页面使用）
 */
fun splitMedicationName(name: String): Pair<String, String> {
    if (name.length <= 4) return Pair(name, "")
    val prefixes = listOf(
        "苯磺酸", "盐酸", "马来酸", "硫酸", "酒石酸", "富马酸", "复方",
        "阿莫西林", "阿司匹林", "银杏叶", "乳果糖", "硝苯地平", "厄贝沙坦", "缬沙坦"
    )
    for (p in prefixes) {
        if (name.startsWith(p) && name.length - p.length in 2..6) {
            return Pair(p, name.substring(p.length))
        }
    }
    val suffixes = listOf(
        "肠溶片", "缓释片", "控释片", "口服溶液", "提取物片",
        "分散片", "口服液", "泡腾片", "咀嚼片", "软胶囊", "胶囊", "片"
    )
    for (s in suffixes) {
        if (name.endsWith(s) && name.length - s.length in 2..5) {
            return Pair(name.substring(0, name.length - s.length), s)
        }
    }
    val mid = if (name.length >= 6) 4 else (name.length + 1) / 2
    return Pair(name.take(mid), name.substring(mid))
}

/** 首页、确认框与完成清单共用药品设置里的包装和颜色。 */
@Composable
internal fun MedicationPackageIcon(medication: Medication, size: Dp = 46.dp) {
    val color = remember(medication.color) {
        runCatching { Color(android.graphics.Color.parseColor(medication.color)) }
            .getOrDefault(AppColors.PrimaryBlue)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(color.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center
    ) {
        MedicationPackageVisual(
            name = "",
            packageType = medication.packageType.ifEmpty { medication.pillType },
            themeColor = color,
            size = size * 0.87f,
            showPackageShape = true
        )
    }
}

@Composable
fun MedicationPackageVisual(
    name: String,
    manufacturer: String? = null,
    packageType: String,
    themeColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    largeWidth: Dp = 224.dp,
    largeHeight: Dp = 148.dp,
    monochrome: Boolean = false,
    tintBg: Color? = null,
    showPackageShape: Boolean = false,
    leftAlignBoxName: Boolean = false
) {
    val shape = PackageShape.fromKey(packageType)
    if (showPackageShape) {
        Canvas(modifier.size(size).graphicsLayer()) {
            drawPackageArtwork(shape, themeColor)
        }
        return
    }

    if (size <= 60.dp || monochrome) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.30f))
                .background(tintBg ?: themeColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(size * 0.80f)) {
                drawPackageArtwork(shape, themeColor)
            }
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier.size(width = largeWidth, height = largeHeight),
        contentAlignment = Alignment.Center
    ) {
        val viewport = shape.viewport
        val factor = minOf(maxWidth.value / viewport.width, maxHeight.value / viewport.height)
        if (factor > 0f) {
            val label = shape.labelArea
            val cleanName = name.trim()
            val cleanManufacturer = manufacturer?.trim().orEmpty()
            val showLabel = label != null && (cleanName.isNotEmpty() || cleanManufacturer.isNotEmpty())
            Box(Modifier.size((viewport.width * factor).dp, (viewport.height * factor).dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawPackageArtwork(shape, themeColor, showPlaceholder = !showLabel)
                }
                if (label != null && showLabel) {
                    PackageLabel(
                        label = label,
                        shape = shape,
                        factor = factor,
                        name = cleanName,
                        manufacturer = cleanManufacturer,
                        leftAlignBoxName = leftAlignBoxName
                    )
                }
            }
        }
    }
}

@Composable
private fun PackageLabel(
    label: PackageLabelArea,
    shape: PackageShape,
    factor: Float,
    name: String,
    manufacturer: String,
    leftAlignBoxName: Boolean
) {
    val bounds = label.bounds.translate(-shape.viewport.topLeft)
    val width = (bounds.width * factor).dp
    val height = (bounds.height * factor).dp
    val labelModifier = Modifier
        .absoluteOffset((bounds.left * factor).dp, (bounds.top * factor).dp)
        .size(width, height)
        .graphicsLayer { rotationZ = label.tilt }
    if (shape == PackageShape.LONG_BOX || shape == PackageShape.SQUARE_BOX) {
        PaperBoxLabel(name, manufacturer, shape, labelModifier, leftAlignBoxName)
        return
    }
    val manufacturerStyle = TextStyle(
        fontSize = 7.sp,
        fontWeight = FontWeight.Medium,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val widthPx = with(density) { width.roundToPx() }.coerceAtLeast(1)
    val heightPx = with(density) { height.roundToPx() }.coerceAtLeast(1)
    val manufacturerHeight = remember(measurer, manufacturer, manufacturerStyle, widthPx) {
        if (manufacturer.isEmpty()) {
            0
        } else {
            measurer.measure(
                AnnotatedString(manufacturer),
                style = manufacturerStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = widthPx)
            ).size.height
        }
    }
    val nameHeight = (heightPx - manufacturerHeight).coerceAtLeast(0)

    Column(
        modifier = labelModifier,
        verticalArrangement = Arrangement.Center
    ) {
        if (name.isNotEmpty() && nameHeight > 0) {
            val style = fittedNameStyle(
                name = name,
                widthPx = widthPx,
                heightPx = nameHeight,
                preferred = 16.sp,
                minimum = 7.5.sp,
                weight = FontWeight.ExtraBold
            )
            Text(
                text = name,
                modifier = Modifier.fillMaxWidth().heightIn(max = with(density) { nameHeight.toDp() }),
                style = style,
                color = Color(0xFF1A2233),
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (manufacturer.isNotEmpty()) {
            Text(
                text = manufacturer,
                modifier = Modifier.fillMaxWidth(),
                style = manufacturerStyle,
                color = Color(0xFF526A87),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 厂家固定在左上角，药名在色带左侧的印刷区域独立居中。 */
@Composable
private fun PaperBoxLabel(
    name: String,
    manufacturer: String,
    shape: PackageShape,
    modifier: Modifier,
    leftAlignBoxName: Boolean
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val longBox = shape == PackageShape.LONG_BOX
    val lines = if (longBox) 2 else 3
    val maker = manufacturer.removeSurrounding("「", "」").trim()
    val makerStyle = TextStyle(
        fontSize = 9.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color(0xFF526A87),
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val top = if (maker.isEmpty()) 0 else {
            measurer.measure(AnnotatedString("「」"), style = makerStyle, maxLines = 1).size.height +
                with(density) { 2.dp.roundToPx() }
        }
        if (maker.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                Text("「", style = makerStyle)
                Text(
                    maker, modifier = Modifier.weight(1f, fill = false), style = makerStyle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text("」", style = makerStyle)
            }
        }
        if (name.isEmpty() || height <= top || width <= 0) return@BoxWithConstraints
        // 先允许换行，再按真实字形寻找能完整放下的最大字号。
        val (style, x, y) = remember(measurer, name, width, height, top, longBox, leftAlignBoxName) {
            val text = AnnotatedString(name)
            val base = TextStyle(
                fontWeight = FontWeight.ExtraBold,
                textAlign = if (leftAlignBoxName) TextAlign.Left else TextAlign.Center,
                lineBreak = LineBreak.Heading,
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            )
            val limits = Constraints(maxWidth = width, maxHeight = height - top)
            fun measure(size: Int) = measurer.measure(
                text,
                style = base.copy(fontSize = size.sp, lineHeight = size.sp * 1.12f),
                maxLines = lines,
                constraints = limits
            )
            var low = 8
            var high = if (longBox) 29 else 25
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (measure(mid).hasVisualOverflow) high = mid - 1 else low = mid
            }
            val fitted = measure(low)
            // 按最宽一行居中整组药名，保留原有测量宽度，避免移动后重新断行。
            val offsetX = if (leftAlignBoxName && !fitted.hasVisualOverflow) {
                val widest = (0 until fitted.lineCount).maxOf { fitted.getLineRight(it) }
                ((width - widest) / 2f).toInt().coerceAtLeast(0)
            } else 0
            val offsetY = (height * 0.46f - fitted.size.height / 2f).toInt().coerceAtLeast(top)
            Triple(fitted.layoutInput.style, offsetX, offsetY)
        }
        Text(
            text = name,
            modifier = Modifier
                .absoluteOffset(x = with(density) { x.toDp() }, y = with(density) { y.toDp() })
                .fillMaxWidth()
                .heightIn(max = with(density) { (height - y).toDp() }),
            style = style,
            color = Color(0xFF192336),
            maxLines = lines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 详情和服药引导的药名优先单行显示，超长名称可水平滑动查看全文。 */
@Composable
internal fun MedicationTitle(
    name: String,
    fontSize: TextUnit,
    color: Color,
    centered: Boolean = false
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart
    ) {
        val style = fittedNameStyle(
            name = name,
            widthPx = constraints.maxWidth,
            preferred = fontSize,
            minimum = 15.sp,
            weight = FontWeight.Bold
        )
        Text(
            text = name,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun fittedNameStyle(
    name: String,
    widthPx: Int,
    heightPx: Int = Int.MAX_VALUE,
    preferred: TextUnit,
    minimum: TextUnit,
    weight: FontWeight
): TextStyle {
    val measurer = rememberTextMeasurer()
    return remember(measurer, name, widthPx, heightPx, preferred, minimum, weight) {
        val style = TextStyle(
            fontSize = preferred,
            fontWeight = weight,
            lineHeight = preferred * 1.20f,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
        val natural = measurer.measure(
            AnnotatedString(name), style = style, maxLines = 1, softWrap = false
        ).size
        val ratio = minOf(
            1f,
            (widthPx - 1).coerceAtLeast(1).toFloat() / natural.width.coerceAtLeast(1),
            heightPx.toFloat() / natural.height.coerceAtLeast(1)
        )
        val size = (preferred.value * ratio).coerceAtLeast(minimum.value).sp
        style.copy(fontSize = size, lineHeight = size * 1.20f)
    }
}
