package com.imm.yongyaotixing.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

val DialogGrayBg = AppColors.PageBg
val DialogCardBorder = AppColors.DialogBorder

/**
 * 弹框独立 Window 的底部导航条 / 状态栏全屏沉浸适配：
 * - matchParentLayout = true：用于自定义全屏/底滑式 Dialog（SlotReminderDialog / GuidedTakingDialog / MedicationDetailDialog）
 * - matchParentLayout = false：用于 Material 3 AlertDialog / DatePickerDialog，严禁改动其 WRAP_CONTENT 高度避免撑满全屏
 */
@Composable
fun EdgeToEdgeDialogWindowSetup(
    lightNavigationBars: Boolean = true,
    lightStatusBars: Boolean = true,
    dimAmount: Float = 0.36f,
    matchParentLayout: Boolean = true
) {
    val view = LocalView.current
    DisposableEffect(view, lightNavigationBars, lightStatusBars, dimAmount, matchParentLayout) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
            )
            if (dimAmount <= 0.001f) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.decorView.findViewById<android.view.View>(android.R.id.statusBarBackground)
                ?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            window.decorView.findViewById<android.view.View>(android.R.id.navigationBarBackground)
                ?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            if (matchParentLayout) {
                window.setWindowAnimations(0)
                window.setBackgroundDrawable(
                    android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
                )
                window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.attributes = window.attributes.apply {
                        fitInsetsTypes = 0
                    }
                } else {
                    @Suppress("DEPRECATION")
                    window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                }
            }
            window.setDimAmount(dimAmount)
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightNavigationBars = lightNavigationBars
                isAppearanceLightStatusBars = lightStatusBars
            }
        }
        onDispose {}
    }
}

/**
 * 统一底部抽屉弹窗容器：
 * - 入场：卡片从屏幕底部弹性上升，蒙层同步平滑渐暗；
 * - 退场：无论点击「×」、点击外部蒙层、按系统返回键，还是点击保存/删除触发关闭，
 *   都会先完整播放底部下滑 + 蒙层渐隐退场动画，结束后再真正卸载 Dialog，彻底消除瞬间闪断。
 * - 动画进度仅在 `drawBehind` 与 `graphicsLayer` 阶段读取，全程零 Recomposition。
 */
@Composable
fun AnimatedBottomSheetDialog(
    onDismiss: () -> Unit,
    lightNavigationBars: Boolean = true,
    scrimAlpha: Float = 0.36f,
    dismissOnOutsideClick: Boolean = true,
    content: @Composable (dismissWithAnimation: (afterExit: (() -> Unit)?) -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 250,
                easing = FastOutSlowInEasing
            )
        )
    }

    val dismissWithAnimation: ((() -> Unit)?) -> Unit = remember(onDismiss) {
        { afterExit ->
            if (!isDismissing) {
                isDismissing = true
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = 220,
                            easing = FastOutSlowInEasing
                        )
                    )
                    afterExit?.invoke()
                    onDismiss()
                }
            }
        }
    }

    BackHandler {
        dismissWithAnimation(null)
    }

    // 复用 Activity 全屏 Edge-to-Edge 窗口直接叠层渲染：
    // 1. 灰色蒙层从屏幕最顶端（状态栏背后）完整铺满到底部导航栏，彻底杜绝独立 Dialog 窗口状态栏截断/白条；
    // 2. 零 PhoneWindow 创建与系统弹窗动画冲突，120fps 首帧顺滑滑入无抖动。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .drawBehind {
                val a = (scrimAlpha * progress.value).coerceIn(0f, scrimAlpha)
                if (a > 0.001f) {
                    drawRect(Color.Black.copy(alpha = a))
                }
            }
            .then(
                if (dismissOnOutsideClick) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { dismissWithAnimation(null) }
                    )
                } else {
                    // 遮罩仍拦截触摸，防止误点首页按钮，也不暴露空的无障碍点击操作。
                    Modifier.pointerInput(Unit) { detectTapGestures(onTap = {}) }
                }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = progress.value
                    translationY = size.height * (1f - p)
                    alpha = (p * 4f).coerceIn(0f, 1f)
                }
        ) {
            content(dismissWithAnimation)
        }
    }
}

/**
 * 同色系按压态着色：避免 Material 默认灰黑波纹把蓝色/浅蓝按钮盖脏发灰
 */
fun harmoniousPressedColor(base: Color): Color {
    return if (base.luminance() > 0.78f) {
        // 白底或浅冰蓝底按压时保持纯净微深冷调
        Color(
            red = (base.red * 0.945f).coerceIn(0f, 1f),
            green = (base.green * 0.955f).coerceIn(0f, 1f),
            blue = (base.blue * 0.985f).coerceIn(0f, 1f),
            alpha = base.alpha
        )
    } else {
        // 饱和彩底按压时保持饱和度并微收明度（蓝块只变深蓝，不泛灰）
        Color(
            red = (base.red * 0.84f).coerceIn(0f, 1f),
            green = (base.green * 0.88f).coerceIn(0f, 1f),
            blue = (base.blue * 0.95f).coerceIn(0f, 1f),
            alpha = base.alpha
        )
    }
}

/**
 * 统一加粗关闭按钮：34dp 纯白圆底 + 极细外框 + 弹性按压无灰波纹
 */
@Composable
fun BoldCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconColor: Color = AppColors.OnSecondaryAction
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "closeScale"
    )
    // 外层保留至少 44dp 适老触控热区，内层保持精致视觉尺寸
    Box(
        modifier = modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(if (isPressed) harmoniousPressedColor(Color.White) else Color.White)
                .border(0.6.dp, Color(0xFFE3E7F0), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(size * 0.42f)) {
                val stroke = 2.6.dp.toPx()
                val pad = 1.dp.toPx()
                drawLine(
                    color = iconColor,
                    start = Offset(pad, pad),
                    end = Offset(this.size.width - pad, this.size.height - pad),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = iconColor,
                    start = Offset(this.size.width - pad, pad),
                    end = Offset(pad, this.size.height - pad),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * 统一带细框的次要 / 取消 / 删除操作按钮（精细 0.7dp 细边 + 同色系按压反馈 + 无灰波纹）
 */
@Composable
fun BorderedActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    cornerRadius: Dp = 14.dp,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.SemiBold
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "borderedBtnScale"
    )
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(cornerRadius))
            .background(if (isPressed) harmoniousPressedColor(AppColors.SecondaryAction) else AppColors.SecondaryAction)
            .border(0.7.dp, AppColors.SecondaryActionBorder, RoundedCornerShape(cornerRadius))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = AppColors.OnSecondaryAction,
            maxLines = 1
        )
    }
}

/**
 * 统一主行动按钮：与 BorderedActionButton 完全等高对齐，按压采用同色系深调 + 微缩弹跳，彻底消除灰色涟漪闪烁
 */
@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    cornerRadius: Dp = 14.dp,
    leadingIcon: ImageVector? = null,
    fontSize: TextUnit = 15.sp,
    enabled: Boolean = true,
    fontWeight: FontWeight = FontWeight.Bold
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "primaryBtnScale"
    )
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(cornerRadius))
            .background(when {
                !enabled -> AppColors.DisabledAction
                isPressed -> harmoniousPressedColor(AppColors.PrimaryAction)
                else -> AppColors.PrimaryAction
            })
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = AppColors.OnPrimaryAction,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = fontWeight,
                color = AppColors.OnPrimaryAction,
                maxLines = 1
            )
        }
    }
}

/**
 * 「已服用 ✓」弹跳盖章叠加动效：
 * 直接使用 Animatable + graphicsLayer(clip = false) 驱动放大落印与旋转，
 * 避免 AnimatedVisibility 过渡期按原宽高裁切导致放大缩小过程中边缘被截断。
 */
@Composable
fun TakenStampBadge(
    visible: Boolean,
    modifier: Modifier = Modifier,
    label: String = "已服用",
    large: Boolean = false
) {
    val scaleAnim = remember { Animatable(if (visible) 1f else 0.85f) }
    val alphaAnim = remember { Animatable(if (visible) 1f else 0f) }
    val rotationAnim = remember { Animatable(-8f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!initialized) {
            initialized = true
            scaleAnim.snapTo(1f)
            alphaAnim.snapTo(if (visible) 1f else 0f)
            rotationAnim.snapTo(-8f)
            return@LaunchedEffect
        }
        if (visible) {
            scaleAnim.snapTo(1.55f)
            alphaAnim.snapTo(0.18f)
            rotationAnim.snapTo(-14f)
            coroutineScope {
                launch { alphaAnim.animateTo(1f, tween(120)) }
                launch {
                    scaleAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.45f,
                            stiffness = 340f
                        )
                    )
                }
                launch {
                    rotationAnim.animateTo(
                        targetValue = -8f,
                        animationSpec = spring(
                            dampingRatio = 0.52f,
                            stiffness = 340f
                        )
                    )
                }
            }
        } else {
            coroutineScope {
                launch { alphaAnim.animateTo(0f, tween(130)) }
                launch { scaleAnim.animateTo(0.84f, tween(130)) }
            }
        }
    }

    if (visible || alphaAnim.value > 0.01f) {
        val corner = if (large) 14.dp else 10.dp
        val badgeShape = RoundedCornerShape(corner)
        Box(
            modifier = modifier
                .zIndex(6f)
                .graphicsLayer {
                    val s = scaleAnim.value
                    scaleX = s
                    scaleY = s
                    rotationZ = rotationAnim.value
                    alpha = alphaAnim.value
                    clip = false
                }
        ) {
            Row(
                modifier = Modifier
                    .background(Color(0xF7EBF3FF), badgeShape)
                    .border(
                        width = if (large) 1.15.dp else 0.9.dp,
                        color = AppColors.PrimaryBlue.copy(alpha = 0.85f),
                        shape = badgeShape
                    )
                    .padding(
                        horizontal = if (large) 14.dp else 8.dp,
                        vertical = if (large) 7.dp else 3.5.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (large) 6.dp else 3.dp)
            ) {
                SlotCompletionSmileIcon(size = if (large) 26.dp else 17.dp)
                Text(
                    text = label,
                    fontSize = if (large) 16.sp else 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AppColors.PrimaryBlue,
                    maxLines = 1
                )
            }
        }
    }
}

private val SkipStampOrange = Color(0xFFEA7A18)
private val SkipStampBg = Color(0xF7FFF4E5)

/**
 * 「不需要服 ↷」橙色印章叠加动效：
 * 与 `TakenStampBadge` 完全对齐尺寸、间距、角度与弹跳动画，内部使用弯曲跳过箭头矢量 SVG 区分语义。
 */
@Composable
fun SkippedStampBadge(
    visible: Boolean,
    modifier: Modifier = Modifier,
    label: String = "不需要服",
    large: Boolean = false
) {
    val scaleAnim = remember { Animatable(if (visible) 1f else 0.85f) }
    val alphaAnim = remember { Animatable(if (visible) 1f else 0f) }
    val rotationAnim = remember { Animatable(-8f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!initialized) {
            initialized = true
            scaleAnim.snapTo(1f)
            alphaAnim.snapTo(if (visible) 1f else 0f)
            rotationAnim.snapTo(-8f)
            return@LaunchedEffect
        }
        if (visible) {
            scaleAnim.snapTo(1.55f)
            alphaAnim.snapTo(0.18f)
            rotationAnim.snapTo(-14f)
            coroutineScope {
                launch { alphaAnim.animateTo(1f, tween(120)) }
                launch {
                    scaleAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.45f,
                            stiffness = 340f
                        )
                    )
                }
                launch {
                    rotationAnim.animateTo(
                        targetValue = -8f,
                        animationSpec = spring(
                            dampingRatio = 0.52f,
                            stiffness = 340f
                        )
                    )
                }
            }
        } else {
            coroutineScope {
                launch { alphaAnim.animateTo(0f, tween(130)) }
                launch { scaleAnim.animateTo(0.84f, tween(130)) }
            }
        }
    }

    if (visible || alphaAnim.value > 0.01f) {
        val corner = if (large) 14.dp else 10.dp
        val badgeShape = RoundedCornerShape(corner)
        Box(
            modifier = modifier
                .zIndex(6f)
                .graphicsLayer {
                    val s = scaleAnim.value
                    scaleX = s
                    scaleY = s
                    rotationZ = rotationAnim.value
                    alpha = alphaAnim.value
                    clip = false
                }
        ) {
            Row(
                modifier = Modifier
                    .background(SkipStampBg, badgeShape)
                    .border(
                        width = if (large) 1.15.dp else 0.9.dp,
                        color = SkipStampOrange.copy(alpha = 0.85f),
                        shape = badgeShape
                    )
                    .padding(
                        horizontal = if (large) 14.dp else 8.dp,
                        vertical = if (large) 7.dp else 3.5.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (large) 6.dp else 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (large) 20.dp else 13.dp)
                        .background(SkipStampOrange, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (large) 10.dp else 6.5.dp)
                            .height(if (large) 2.4.dp else 1.8.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
                Text(
                    text = label,
                    fontSize = if (large) 16.sp else 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SkipStampOrange,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 分条清晰排版：按分号/换行拆分条件或停用说明，每条独立一行并带小圆点，避免长文案挤成一团
 */
@Composable
fun StructuredRuleLines(
    rawText: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color(0xFF475569),
    dotColor: Color = Color(0xFF6B93D6),
    fontSize: TextUnit = 12.5.sp,
    lineHeight: TextUnit = 18.sp
) {
    val clauses = rawText
        .split('；', ';', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (clauses.size <= 1) {
            Text(
                text = rawText.trim(),
                fontSize = fontSize,
                color = textColor,
                lineHeight = lineHeight
            )
        } else {
            clauses.forEach { clause ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(4.5.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = clause,
                        fontSize = fontSize,
                        color = textColor,
                        lineHeight = lineHeight,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 弹性按压缩放修饰符：让卡片与按钮具备轻快跟手的物理按压回弹手感
 */
fun Modifier.bouncyClickable(
    pressedScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bouncyScale"
    )
    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * 通用弹性滑动分段胶囊 Tab（零 SubcomposeLayout，纯 Draw 阶段亮蓝滑块 + 纯白文字，60/120fps 零布局重排）
 */
@Composable
fun SpringSegmentedPillBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    trackColor: Color = AppColors.TrackGray,
    indicatorColor: Color = AppColors.PrimaryBlue,
    selectedTextColor: Color = Color.White,
    unselectedTextColor: Color = AppColors.MutedSlate,
    fontSize: TextUnit = 13.sp
) {
    val haptics = LocalHapticFeedback.current
    val count = options.size.coerceAtLeast(1)
    // 仅保留 State<Float> 引用并在 drawBehind 阶段读 .value，切换 Tab 动画全程 0 次 Composable 重组
    val animatedIndexState = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 440f
        ),
        label = "segPillIndex"
    )

    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(trackColor)
            .drawBehind {
                val animatedIndex = animatedIndexState.value
                val padPx = 3.dp.toPx()
                val innerW = (size.width - padPx * 2f).coerceAtLeast(0f)
                val innerH = (size.height - padPx * 2f).coerceAtLeast(0f)
                val segW = innerW / count
                val stretch = 1f + (abs(animatedIndex - selectedIndex) * 0.14f).coerceAtMost(0.12f)
                val drawW = (segW * stretch).coerceAtMost(innerW)
                val centerX = padPx + segW * (animatedIndex + 0.5f)
                val left = (centerX - drawW / 2f).coerceIn(padPx, padPx + innerW - drawW)
                val radius = innerH / 2f
                drawRoundRect(
                    color = indicatorColor,
                    topLeft = Offset(left, padPx),
                    size = Size(drawW, innerH),
                    cornerRadius = CornerRadius(radius, radius)
                )
            }
            .padding(3.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val isSelected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape((height - 6.dp) / 2))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!isSelected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = fontSize,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) selectedTextColor else unselectedTextColor,
                    maxLines = 1
                )
            }
        }
    }
}
