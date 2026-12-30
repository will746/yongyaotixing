package com.imm.yongyaotixing.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

internal object Springs {
    fun <T> glide(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 223.8f)
    fun <T> snap(): SpringSpec<T> = spring(dampingRatio = 0.88f, stiffness = 503.6f)
    fun <T> pop(): SpringSpec<T> = spring(dampingRatio = 0.68f, stiffness = 385.5f)
    fun <T> rewardPop(): SpringSpec<T> = spring(dampingRatio = 0.75f, stiffness = 85.4f)
}
