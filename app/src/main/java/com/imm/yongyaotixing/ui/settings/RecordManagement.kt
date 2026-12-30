package com.imm.yongyaotixing.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imm.yongyaotixing.sync.RecordControl
import com.imm.yongyaotixing.ui.medication.MedicationViewModel
import com.imm.yongyaotixing.ui.theme.AppColors

private val ResetRed = Color(0xFFAA3937)
private val SummaryBg = Color(0xFFF5F7FB)
private val BalancedText = TextStyle(lineBreak = LineBreak.Heading)

private val RowIconSize = 36.dp
private val RowIconGap = 12.dp
private val RowEndSize = 48.dp

@Composable
internal fun BackupSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.CardBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
internal fun BackupSettingsHeader(expanded: Boolean, toggle: () -> Unit) {
    BackupSettingsRow(Icons.Default.Lock, "数据备份", "换机或重装前请先备份", trailing = {
        RecordOptionsButton(expanded, toggle)
    })
}

@Composable
private fun RecordOptionsButton(expanded: Boolean, toggle: () -> Unit) {
    IconButton(onClick = toggle) {
        Box(
            Modifier.size(32.dp).background(if (expanded) AppColors.SoftBlueBg else SummaryBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (expanded) Icons.Default.Close else Icons.Default.MoreVert,
                if (expanded) "收起记录管理" else "数据备份更多选项",
                Modifier.size(20.dp).rotate(if (expanded) 0f else 90f),
                tint = if (expanded) AppColors.PrimaryBlue else AppColors.OnSecondaryAction
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecordManagementMenu(vm: MedicationViewModel, expanded: Boolean) {
    val control by vm.recordControl.collectAsStateWithLifecycle()
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val version by vm.recordVersion.collectAsStateWithLifecycle()
    var selected by remember(control, version, expanded) { mutableStateOf<RecordControl?>(null) }
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    val requester = remember { BringIntoViewRequester() }
    // 备份卡片位于设置页末尾，展开后滚动到新增内容。
    LaunchedEffect(visibility.isIdle, expanded) {
        if (expanded && visibility.isIdle) requester.bringIntoView()
    }
    AnimatedVisibility(
        visibleState = visibility,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
    ) {
        Column(
            Modifier.fillMaxWidth().bringIntoViewRequester(requester),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(color = AppColors.Hairline)
            val state = control
            when {
                state == null -> {
                    val checking = status.busy
                    BackupSettingsRow(
                        Icons.Default.Refresh, if (checking) "正在核对家庭状态…" else "核对家庭状态",
                        onClick = if (checking) null else ({ vm.refreshBinding() })
                    )
                }
                state.bound -> BackupSettingsRow(
                    Icons.Default.DateRange, "重置服药记录", "仅限微信小程序发起",
                    trailing = { Icon(Icons.Default.Lock, null, Modifier.size(17.dp), tint = AppColors.SubtleText) }
                )
                else -> BackupSettingsRow(Icons.Default.DateRange, "重置服药记录") {
                    selected = state
                }
            }
        }
    }
    selected?.let { state -> ConfirmRecordReset(vm, state, version) { selected = null } }
}

// 备份和记录管理共用图标列、文字起点和尾部操作列。说明换行时只增加行高。
@Composable
private fun BackupSettingsRow(
    icon: ImageVector,
    title: String,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val action = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Row(
        Modifier.fillMaxWidth().then(action).heightIn(min = RowEndSize),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(RowIconSize).background(AppColors.SoftBlueBg, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = AppColors.PrimaryBlue)
        }
        Spacer(Modifier.width(RowIconGap))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, color = AppColors.InkDark
            )
            if (description != null) {
                Text(
                    description, style = BalancedText, fontSize = 13.sp, lineHeight = 19.sp,
                    color = AppColors.OnSecondaryAction
                )
            }
        }
        Box(Modifier.size(RowEndSize), contentAlignment = Alignment.Center) {
            if (trailing != null) {
                trailing()
            } else if (onClick != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = AppColors.SubtleText)
            }
        }
    }
}

@Composable
private fun ConfirmRecordReset(
    vm: MedicationViewModel,
    state: RecordControl,
    version: String,
    close: () -> Unit
) {
    val busy by vm.resetting.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Dialog(
        onDismissRequest = { if (!busy) close() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, dismissOnBackPress = !busy, dismissOnClickOutside = !busy
        )
    ) {
        Surface(
            modifier = Modifier.padding(20.dp).widthIn(max = 400.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp), color = AppColors.CardBg
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("重置服药记录？", modifier = Modifier.semantics { heading() },
                    color = AppColors.InkDark, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                Text("清空全部打卡记录，保留用药方案。", color = AppColors.OnSecondaryAction,
                    fontSize = 15.sp, lineHeight = 22.sp)
                ResetActions(busy, close) {
                    vm.confirmRecordReset(state, version) { message ->
                        close()
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetActions(busy: Boolean, close: () -> Unit, confirm: () -> Unit) {
    if (busy) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(Modifier.size(20.dp), color = AppColors.PrimaryAction, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("正在重置…", fontSize = 16.sp, color = AppColors.OnSecondaryAction)
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 230.dp * LocalDensity.current.fontScale
        val shape = RoundedCornerShape(14.dp)
        val actions: @Composable (Modifier) -> Unit = { item ->
            Button(
                onClick = close, modifier = item.heightIn(min = 52.dp), shape = shape,
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.PrimaryAction, contentColor = AppColors.OnPrimaryAction),
                contentPadding = PaddingValues(10.dp)
            ) { Text("取消", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            OutlinedButton(
                onClick = confirm, modifier = item.heightIn(min = 52.dp), shape = shape,
                border = BorderStroke(1.dp, AppColors.SoftRedBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ResetRed),
                contentPadding = PaddingValues(10.dp)
            ) { Text("重置", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { actions(Modifier.fillMaxWidth()) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { actions(Modifier.weight(1f)) }
        }
    }
}
