package com.imm.yongyaotixing.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.imm.yongyaotixing.sync.ActivePairCode
import com.imm.yongyaotixing.sync.FamilySyncMd5
import com.imm.yongyaotixing.sync.FamilySyncStatus
import com.imm.yongyaotixing.sync.PairCodeOutcome
import com.imm.yongyaotixing.sync.SyncPhase
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.medication.MedicationViewModel
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SyncActionText = Color(0xFF145ACA)
private val SyncErrorText = Color(0xFFAB3834)

@Composable
internal fun FamilySyncSection(viewModel: MedicationViewModel) {
    val status by viewModel.syncStatus.collectAsStateWithLifecycle()
    val familyName = status.familyName.ifBlank { FamilySyncMd5.DEFAULT_FAMILY_NAME }
    var editing by rememberSaveable { mutableStateOf(false) }
    var pairing by rememberSaveable { mutableStateOf(false) }

    val control by viewModel.recordControl.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "家庭云同步", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = AppColors.OnSecondaryAction, modifier = Modifier.weight(1f)
            )
            val label = when (control?.bound) {
                true -> "已绑定"
                false -> "未绑定"
                null -> if (status.busy) "查询中" else "状态未知"
            }
            val bound = control?.bound == true
            val tint = if (bound) SyncActionText else AppColors.OnSecondaryAction
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !status.busy, role = Role.Button, onClickLabel = "刷新绑定状态") {
                        viewModel.refreshBinding()
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    Modifier.background(if (bound) AppColors.SoftBlueBg else AppColors.CardBg, RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(label, color = tint, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.Refresh, null, Modifier.size(14.dp), tint = tint)
                }
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxWidth().background(AppColors.CardBg, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val stacked = maxWidth < 288.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val openCode = {
                viewModel.requestDynamicPairCode()
                pairing = true
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FamilySyncSummary(status, familyName, Modifier.weight(1f)) { editing = true }
                    if (!stacked) PairCodeButton(onClick = openCode)
                }
                if (status.phase == SyncPhase.ERROR) {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(AppColors.SoftRedBg, RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            status.message.ifBlank { "暂时无法连接云端" }, color = SyncErrorText,
                            fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f).padding(vertical = 8.dp)
                        )
                        TextButton(enabled = !status.busy, onClick = { viewModel.syncNow() }) {
                            Text(if (status.busy) "重试中" else "重试", color = SyncErrorText, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (stacked) PairCodeButton(Modifier.fillMaxWidth(), openCode)
            }
        }
    }
    if (editing) {
        FamilyNameRenameDialog(
            initialName = familyName,
            onDismiss = { editing = false },
            onSave = { name ->
                editing = false
                viewModel.renameFamilySpace(name)
            }
        )
    }
    if (pairing) {
        val result by viewModel.pairCodeResult.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            // 进程重建后，内存里的绑定码可能已丢失。
            if (result == null) viewModel.requestDynamicPairCode()
        }
        PairCodeDialog(result, onRefresh = { viewModel.requestDynamicPairCode(refresh = true) }) {
            pairing = false
            viewModel.refreshBinding()
        }
    }
}

@Composable
private fun FamilySyncSummary(
    status: FamilySyncStatus,
    name: String,
    modifier: Modifier,
    onEdit: () -> Unit
) {
    val failed = status.phase == SyncPhase.ERROR
    val caption = when {
        failed -> "同步失败"
        status.lastSyncAt > 0L -> {
            val time = remember(status.lastSyncAt) {
                SimpleDateFormat("MM/dd HH:mm", Locale.CHINA).format(Date(status.lastSyncAt))
            }
            "上次同步 $time"
        }
        else -> "等待首次同步"
    }
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "编辑家庭名称", onClick = onEdit),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(if (failed) AppColors.SoftRedBg else AppColors.SoftBlueBg, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                when {
                    failed -> Icons.Default.Warning
                    status.lastSyncAt > 0L -> Icons.Default.CheckCircle
                    else -> Icons.Default.Refresh
                },
                contentDescription = null, modifier = Modifier.size(20.dp),
                tint = if (failed) SyncErrorText else AppColors.PrimaryBlue
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    name, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    color = AppColors.InkDark, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(Icons.Default.Edit, null, Modifier.size(16.dp), tint = AppColors.OnSecondaryAction)
            }
            Text(
                caption, fontSize = 13.sp, lineHeight = 18.sp,
                color = if (failed) SyncErrorText else AppColors.OnSecondaryAction
            )
        }
    }
}

@Composable
private fun PairCodeButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(
        onClick = onClick, modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.textButtonColors(containerColor = AppColors.SoftBlueBg, contentColor = SyncActionText)
    ) {
        Text("微信绑定码", fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FamilyNameRenameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "编辑家庭名称",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.InkDark
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    label = { Text("家庭名称") },
                    placeholder = { Text(FamilySyncMd5.DEFAULT_FAMILY_NAME) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "留空恢复为「${FamilySyncMd5.DEFAULT_FAMILY_NAME}」",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = AppColors.OnSecondaryAction
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim().ifEmpty { FamilySyncMd5.DEFAULT_FAMILY_NAME }) }
            ) {
                Text("保存", color = SyncActionText, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = AppColors.OnSecondaryAction)
            }
        }
    )
}

@Composable
private fun PairCodeDialog(result: PairCodeOutcome?, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.padding(20.dp).widthIn(max = 400.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = AppColors.CardBg
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "微信绑定码", fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                        color = AppColors.InkDark, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "关闭", tint = AppColors.OnSecondaryAction)
                    }
                }
                val code = result?.activePairCode
                when {
                    result == null -> {
                        Spacer(Modifier.height(24.dp))
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = AppColors.PrimaryBlue)
                        Spacer(Modifier.height(12.dp))
                        Text("正在生成绑定码…", fontSize = 14.sp, color = AppColors.OnSecondaryAction)
                    }
                    code == null -> PairCodeUnavailable(result.message.ifBlank { "绑定码生成失败" }, onRefresh)
                    else -> PairCodeContent(code, onRefresh)
                }
            }
        }
    }
}

@Composable
private fun PairCodeUnavailable(message: String, onRefresh: () -> Unit) {
    Text(
        message, fontSize = 15.sp, color = AppColors.OnSecondaryAction,
        modifier = Modifier.padding(vertical = 24.dp)
    )
    PrimaryActionButton("重新生成", onRefresh, Modifier.fillMaxWidth(), height = 52.dp)
}

@Composable
private fun PairCodeContent(code: ActivePairCode, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var copied by remember(code) { mutableStateOf(false) }
    var seconds by remember(code) { mutableLongStateOf(code.remainingSeconds(System.currentTimeMillis())) }
    LaunchedEffect(code, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                seconds = code.remainingSeconds(now)
                if (seconds == 0L) break
                delay((code.remainingMillis(now) - 1L) % 1000L + 1L)
            }
        }
    }
    if (seconds == 0L) {
        PairCodeUnavailable("绑定码已过期", onRefresh)
        return
    }

    fun copyCode(share: Boolean = false) {
        seconds = code.remainingSeconds(System.currentTimeMillis())
        if (seconds == 0L) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("用药提醒绑定码", code.pairCode))
        copied = true
        if (share) sharePairCode(context, code)
    }
    Text(
        "家人在微信小程序中输入即可绑定", fontSize = 14.sp, lineHeight = 20.sp,
        color = AppColors.OnSecondaryAction, modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(20.dp))
    PairCodeDigits(code, copied) { copyCode() }
    PairCodeLifetime(seconds, code.ttlSeconds, onRefresh)
    Spacer(Modifier.height(16.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 232.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val buttonHeight = with(LocalDensity.current) { maxOf(52.dp, 24.sp.toDp() + 20.dp) }
        val copyButton: @Composable (Modifier) -> Unit = { modifier ->
            BorderedActionButton(
                text = if (copied) "已复制" else "复制",
                onClick = { copyCode() }, modifier = modifier,
                fontSize = 16.sp, height = buttonHeight
            )
        }
        val shareButton: @Composable (Modifier) -> Unit = { modifier ->
            PrimaryActionButton(
                text = "复制并分享",
                onClick = { copyCode(share = true) }, modifier = modifier,
                fontSize = 17.sp, height = buttonHeight
            )
        }
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                copyButton(Modifier.fillMaxWidth())
                shareButton(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                copyButton(Modifier.weight(1f))
                shareButton(Modifier.weight(1.45f))
            }
        }
    }
}

@Composable
private fun PairCodeDigits(code: ActivePairCode, copied: Boolean, onCopy: () -> Unit) {
    val scale by animateFloatAsState(if (copied) 1f else 0.94f, label = "pairCodeScale")
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.SoftBlueBg)
            .clickable(role = Role.Button, onClickLabel = "复制绑定码", onClick = onCopy)
            .padding(horizontal = 12.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        // 每位等宽，中间单独留白。屏幕阅读器逐位读出，剪贴板仍是连续六位数字。
        val digitWidth = (maxWidth - 16.dp) / 6
        val size = with(LocalDensity.current) { minOf(60f, (digitWidth * 1.28f).toSp().value).sp }
        Row(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
                .clearAndSetSemantics { contentDescription = code.pairCode.toList().joinToString(" ") }
        ) {
            code.pairCode.forEachIndexed { index, digit ->
                if (index == 3) Spacer(Modifier.width(16.dp))
                Box(Modifier.width(digitWidth), contentAlignment = Alignment.Center) {
                    Text(
                        digit.toString(), color = AppColors.InkDark, fontSize = size,
                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                        style = TextStyle(fontFeatureSettings = "tnum", lineHeight = size * 1.1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PairCodeLifetime(seconds: Long, ttlSeconds: Int, onRefresh: () -> Unit) {
    val minutes = seconds / 60
    val remainder = seconds % 60
    val remaining = when {
        minutes == 0L -> "${remainder} 秒"
        remainder == 0L -> "${minutes} 分钟"
        else -> "${minutes} 分 ${remainder} 秒"
    }
    val urgent = seconds <= 30
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "还剩 $remaining", fontSize = 14.sp, lineHeight = 20.sp,
            color = if (urgent) SyncErrorText else AppColors.OnSecondaryAction,
            style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRefresh, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Default.Refresh, null, Modifier.size(16.dp), tint = SyncActionText)
            Spacer(Modifier.width(4.dp))
            Text("换一个", fontSize = 14.sp, color = SyncActionText)
        }
    }
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(AppColors.TrackGray)) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth((seconds.toFloat() / ttlSeconds).coerceIn(0f, 1f))
                .background(if (urgent) SyncErrorText else AppColors.PrimaryBlue, RoundedCornerShape(2.dp))
        )
    }
}

private fun sharePairCode(context: Context, code: ActivePairCode) {
    val expiry = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(code.expiresAt))
    val text = "用药提醒绑定码：${code.pairCode}（$expiry 前有效），请在微信小程序中输入。"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "分享绑定码")) }
        .onFailure { Toast.makeText(context, "绑定码已复制，可直接粘贴给家人", Toast.LENGTH_SHORT).show() }
}
