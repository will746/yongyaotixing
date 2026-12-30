package com.imm.yongyaotixing.ui.theme

import android.app.Activity
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * 全应用统一视觉色板（消除各页面硬编码色值漂移）
 */
object AppColors {
    val PageBg = Color(0xFFF2F2F5)
    val CardBg = Color.White
    val CardBorder = Color(0xFFE9EDF5)
    val DialogBorder = Color(0xFFDDE2EC)
    val TrackGray = Color(0xFFE6E6EA)
    val SoftFieldBg = Color(0xFFF0F0F4)
    val Hairline = Color(0xFFEEEEF2)

    val InkDark = Color(0xFF1E222A)
    val MutedSlate = Color(0xFF7A7D86)
    val SubtleText = Color(0xFF8C909A)

    val PrimaryBlue = Color(0xFF1677FF)
    // 所有弹窗与悬浮窗共用「编辑服药时间」底部操作的颜色。
    val PrimaryAction = PrimaryBlue
    val OnPrimaryAction = Color.White
    val SecondaryAction = CardBg
    val OnSecondaryAction = Color(0xFF4B5260)
    val SecondaryActionBorder = DialogBorder
    val DisabledAction = Color(0xFFD5DCE6)

    val SoftBlueBg = Color(0xFFEAF2FF)
    val SuccessGreen = Color(0xFF10B981)
    val SoftGreenBg = Color(0xFFECFDF5)
    val CoralRed = Color(0xFFEF4444)
    val DangerText = Color(0xFFD9534F)
    val SoftRedBg = Color(0xFFFEECEE)
    val SoftRedBorder = Color(0xFFF1C5C4)
}

private object NoRippleIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = NoRippleNode()

    override fun hashCode(): Int = -1

    override fun equals(other: Any?): Boolean = other === this

    private class NoRippleNode : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
            drawContent()
        }
    }
}

private val DarkColorScheme = darkColorScheme(
    primary = AppColors.PrimaryBlue,
    secondary = AppColors.CoralRed,
    background = Color(0xFF151921),
    surface = Color(0xFF1E2430),
    onPrimary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = AppColors.PrimaryBlue,
    secondary = AppColors.CoralRed,
    background = AppColors.PageBg,
    surface = AppColors.CardBg
)

@Composable
fun YongyaotixingTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
    CompositionLocalProvider(LocalIndication provides NoRippleIndication) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
