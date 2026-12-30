package com.imm.yongyaotixing.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import com.imm.yongyaotixing.ui.theme.AppColors

/**
 * 全局新一代输入框（基于 Compose Foundation 1.7 TextFieldState / TextField2）：
 * - 彻底修复旧版 BasicTextField(value: String) 拖动光标水滴时文字不跟随自动滚动的历史 Bug；
 * - 单行横向长文本、多行竖向长文本拖动光标到边缘时均丝滑自动滚屏，选区与放大镜 100% 原生顺手。
 */
@Composable
fun SmoothBasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 6,
    maxLength: Int? = null,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: (() -> Unit)? = null,
    cursorBrush: Brush = SolidColor(AppColors.PrimaryBlue),
    placeholder: (@Composable () -> Unit)? = null
) {
    val state = rememberTextFieldState(initialText = value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestValue by rememberUpdatedState(value)

    // 外部程序化变更（切换编辑项 / 步进器改数值 / 清空）同步到内部 TextFieldState
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }

    // 用户输入变化同步回外部 State
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { current ->
                if (current != latestValue) {
                    latestOnChange(current)
                }
            }
    }

    val effectiveTransformation = when {
        inputTransformation != null -> inputTransformation
        maxLength != null -> InputTransformation.maxLength(maxLength)
        else -> null
    }

    BasicTextField(
        state = state,
        modifier = modifier,
        textStyle = textStyle,
        inputTransformation = effectiveTransformation,
        lineLimits = if (singleLine) {
            TextFieldLineLimits.SingleLine
        } else {
            TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = maxLines)
        },
        keyboardOptions = keyboardOptions,
        onKeyboardAction = if (onKeyboardAction != null) {
            KeyboardActionHandler { onKeyboardAction() }
        } else null,
        cursorBrush = cursorBrush,
        decorator = { innerTextField ->
            Box(contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (state.text.isEmpty() && placeholder != null) {
                    placeholder()
                }
                innerTextField()
            }
        }
    )
}
