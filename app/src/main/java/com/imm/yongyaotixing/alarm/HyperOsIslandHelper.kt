package com.imm.yongyaotixing.alarm

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.imm.yongyaotixing.R

internal data class HyperOsFocusState(
    val supported: Boolean,
    val enabled: Boolean?,
    val protocolVersion: Int
)

/**
 * 小米澎湃 OS 超级岛 / 焦点通知（param_v2 / protocol 3）适配工具。
 * 所有图标和动作均通过 Notification extras 本地传递，纯离线可用，非小米或未授权设备自动平滑降级。
 */
internal object HyperOsIslandHelper {
    const val EXTRA_FOCUS_PARAM = "miui.focus.param"
    const val EXTRA_FOCUS_PICS = "miui.focus.pics"
    const val EXTRA_FOCUS_ACTIONS = "miui.focus.actions"

    const val PIC_APP_KEY = "miui.focus.pic_app"
    const val PIC_SMALL_KEY = "miui.focus.pic_small"
    const val ACTION_TAKE_MED_KEY = "miui.focus.action_take_med"
    const val ACTION_TAKE_MED_LABEL = "去吃药"
    const val MAX_PAYLOAD_BYTES = 3072

    private const val FOCUS_URI = "content://miui.statusbar.notification.public"
    private const val ACCENT_HEX = "#2563EB"

    fun readFocusNotificationState(context: Context): HyperOsFocusState {
        val protocolVersion = runCatching {
            Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
        }.getOrDefault(0)
        val enabled = runCatching {
            val args = Bundle().apply { putString("package", context.packageName) }
            val result = context.contentResolver.call(Uri.parse(FOCUS_URI), "canShowFocus", null, args)
            if (result != null && result.containsKey("canShowFocus")) {
                result.getBoolean("canShowFocus", false)
            } else {
                null
            }
        }.getOrNull()
        return HyperOsFocusState(
            supported = protocolVersion > 0 || enabled != null,
            enabled = enabled,
            protocolVersion = protocolVersion
        )
    }

    /**
     * 构造符合澎湃 OS 超级岛 `param_v2` 协议的紧凑 JSON（纯函数，便于 JVM 单测校验体积与字段）。
     * 为保护隐私，仅使用计划时刻，不暴露药名与用户自定义时段名称。
     */
    fun buildFocusParamJson(
        plan: ReminderPlan,
        early: Boolean,
        nowMillis: Long,
        upcoming: Boolean,
        quiet: Boolean
    ): String {
        val isCountdown = early && plan.dueAt > nowMillis
        val timeLabel = plan.slot.formattedTime().removePrefix("0")
        val timeoutSeconds = if (isCountdown) {
            ((plan.dueAt - nowMillis) / 1000L).coerceIn(15L, 3600L) + 10L
        } else {
            1800L
        }

        val paramV2 = JsonObject().apply {
            addProperty("protocol", 3)
            addProperty("business", "medication_reminder")
            addProperty("tickerPic", PIC_APP_KEY)
            addProperty("updatable", true)
            addProperty("timeout", timeoutSeconds)
            addProperty("enableFloat", if (isCountdown) upcoming else !quiet)

            if (isCountdown) {
                addProperty("ticker", "距离 $timeLabel 吃药提醒倒计时")
                addProperty("aodTitle", "$timeLabel 吃药提醒")
            } else {
                addProperty("ticker", "$timeLabel 该吃药啦")
                addProperty("aodTitle", "$timeLabel 该吃药啦")
            }

            add("baseInfo", JsonObject().apply {
                addProperty("type", 2)
                if (isCountdown) {
                    addProperty("title", "$timeLabel 吃药提醒")
                    addProperty(
                        "content",
                        plan.noticeMessage(nowMillis) ?: "您设置了 $timeLabel 的吃药提醒，该准备吃药了哦～"
                    )
                    addProperty("subTitle", if (upcoming) "即将到点" else "准备吃药")
                } else {
                    addProperty("title", "该吃药啦")
                    addProperty(
                        "content",
                        plan.noticeMessage(nowMillis) ?: "您设置的 $timeLabel 用药时间到了，该吃药啦～"
                    )
                    addProperty("subTitle", timeLabel)
                }
                addProperty("colorTitle", ACCENT_HEX)
            })

            add("picInfo", JsonObject().apply {
                addProperty("type", 1)
                addProperty("pic", PIC_APP_KEY)
            })

            if (isCountdown) {
                add("hintInfo", JsonObject().apply {
                    addProperty("type", 1)
                    addProperty("title", "距服药还剩")
                    add("timerInfo", buildCountdownTimerInfo(plan, nowMillis))
                })
            }

            add("textButton", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("type", 2)
                    addProperty("action", ACTION_TAKE_MED_KEY)
                    addProperty("actionTitle", ACTION_TAKE_MED_LABEL)
                    addProperty("actionBgColor", ACCENT_HEX)
                    addProperty("actionTitleColor", "#FFFFFF")
                })
            })

            add("param_island", JsonObject().apply {
                addProperty("islandProperty", 1)
                addProperty("islandTimeout", timeoutSeconds)
                addProperty("highlightColor", ACCENT_HEX)
                add("bigIslandArea", JsonObject().apply {
                    add("imageTextInfoLeft", JsonObject().apply {
                        addProperty("type", 1)
                        add("picInfo", JsonObject().apply {
                            addProperty("type", 1)
                            addProperty("pic", PIC_APP_KEY)
                        })
                        add("textInfo", JsonObject().apply {
                            addProperty("title", if (isCountdown) "吃药提醒" else "该吃药啦")
                            addProperty("content", timeLabel)
                        })
                    })
                    if (isCountdown) {
                        add("sameWidthDigitInfo", JsonObject().apply {
                            add("timerInfo", buildCountdownTimerInfo(plan, nowMillis))
                        })
                    } else {
                        add("imageTextInfoRight", JsonObject().apply {
                            addProperty("type", 2)
                            add("textInfo", JsonObject().apply {
                                addProperty("title", ACTION_TAKE_MED_LABEL)
                            })
                        })
                    }
                })
                add("smallIslandArea", JsonObject().apply {
                    add("picInfo", JsonObject().apply {
                        addProperty("type", 1)
                        addProperty("pic", PIC_SMALL_KEY)
                    })
                })
            })
        }

        val root = JsonObject().apply {
            add("param_v2", paramV2)
        }
        return root.toString()
    }

    private fun buildCountdownTimerInfo(plan: ReminderPlan, nowMillis: Long): JsonObject =
        JsonObject().apply {
            addProperty("timerType", -1)
            addProperty("timerWhen", plan.dueAt)
            addProperty("timerTotal", plan.leadMillis)
            addProperty("timerSystemCurrent", nowMillis)
        }

    fun attachToNotification(
        context: Context,
        builder: NotificationCompat.Builder,
        plan: ReminderPlan,
        early: Boolean,
        nowMillis: Long,
        upcoming: Boolean,
        quiet: Boolean,
        takeMedPendingIntent: PendingIntent
    ) {
        val focusJson = buildFocusParamJson(
            plan = plan,
            early = early,
            nowMillis = nowMillis,
            upcoming = upcoming,
            quiet = quiet
        )
        val islandIcon = Icon.createWithResource(context, R.drawable.ic_island_pill)
        val picsBundle = Bundle().apply {
            putParcelable(PIC_APP_KEY, islandIcon)
            putParcelable(PIC_SMALL_KEY, islandIcon)
        }
        val nativeAction = Notification.Action.Builder(
            islandIcon,
            ACTION_TAKE_MED_LABEL,
            takeMedPendingIntent
        ).build()
        val actionsBundle = Bundle().apply {
            putParcelable(ACTION_TAKE_MED_KEY, nativeAction)
        }
        val extras = Bundle().apply {
            putString(EXTRA_FOCUS_PARAM, focusJson)
            putBundle(EXTRA_FOCUS_PICS, picsBundle)
            putBundle(EXTRA_FOCUS_ACTIONS, actionsBundle)
        }
        builder.addExtras(extras)
    }
}
