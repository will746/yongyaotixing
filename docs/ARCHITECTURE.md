# 架构与模块职责

本文档帮助开发者与 AI 快速理解 `yongyaotixing` 的端到端结构、核心数据流以及关键文件职责。

## 1. 系统架构

```mermaid
flowchart TD
    subgraph Android["Android 主端 (Kotlin + Jetpack Compose)"]
        UI["UI Layer (ui/*)"]
        VM["MedicationViewModel"]
        STORE["LocalStorage (SharedPreferences + Gson)"]
        ALARM["AlarmScheduler / Receivers / Overlay / Island"]
        WIDGET["MedicationWidget (AppWidget)"]
        SYNC["FamilySyncEngine + JobService + Transport"]
    end

    subgraph Cloud["微信云开发 CloudBase"]
        FN["familySync 云函数 (Node.js 20.19)"]
        DB_SPACE[("family_spaces")]
        DB_DAILY[("family_daily_status")]
    end

    subgraph MP["微信小程序家属端 (原生)"]
        MP_APP["app.js (OPENID 会话与多家庭管理)"]
        MP_API["utils/api.js"]
        MP_PAGES["pages/* (bind / today / history / plan / settings)"]
    end

    UI --> VM
    VM --> STORE
    VM --> ALARM
    VM --> WIDGET
    VM --> SYNC
    SYNC -- "HTTP POST JSON (可选 SYNC_SECRET)" --> FN
    MP_PAGES --> MP_APP
    MP_PAGES --> MP_API
    MP_API -- "wx.cloud.callFunction" --> FN
    FN --> DB_SPACE
    FN --> DB_DAILY
```

## 2. 核心同步与业务数据流

1. **启动拉取**：Android 首次启动触发一次 `FamilySyncEngine.sync()`，切回前台或切页不重复拉取。
2. **变更检测**：`FamilySyncMd5` 对方案配置（时段 + 药品）与当日状态（打卡 + 当天暂停）分别计算 MD5，未变化时被动同步跳过网络请求。
3. **离线补传**：打卡或变更请求失败时，将当日快照存入 `PendingDoseDay` 队列，后续同步通过 `previousDays` 补传，收到 `receivedDays` 确认后清理。
4. **绑定与多家庭**：Android 调用 `createPairCode` 获取 6 位 5 分钟有效绑定码；小程序通过 `OPENID` 兑换绑定码加入家庭，后续通过云函数上下文自动恢复，支持多家庭切换与解绑。
5. **记录重置**：已绑定时由微信端发起并切换云端 `recordVersion`，Android 下次同步跟进；未绑定时由 Android 端通过 `RecordReset` 执行。均保留长期药品与闹钟方案。

## 3. Android 模块文件清单

### 入口与提醒（`app/src/main/java/com/imm/yongyaotixing/`）
- `MainActivity.kt`：单 Activity Compose 宿主与启动流程
- `alarm/AlarmScheduler.kt`：精确闹钟与提前提醒调度
- `alarm/AlarmReceiver.kt`：闹钟触发广播接收与分发
- `alarm/BootReceiver.kt`：系统重启后恢复闹钟
- `alarm/FloatingReminderService.kt` / `OverlayGeometry.kt` / `PillDrag.kt`：悬浮提醒面板服务、几何边界与拖拽交互
- `alarm/HyperOsIslandHelper.kt`：HyperOS 超级岛适配
- `alarm/ReminderDelivery.kt` / `ReminderPlan.kt` / `ReminderTrace.kt`：通知策略、提醒计划与诊断记录

### 数据层（`data/`）
- `data/model/Medication.kt`：药品与时段配置核心模型
- `data/model/BackupSchema.kt`：导入导出及同步传输 Schema（`BackupSlot`、`BackupMedication`、`BackupLog`）
- `data/model/DailyChecklist.kt` / `TakingProgress.kt`：当日清单与服药进度计算
- `data/model/MedicationCalendar.kt` / `MedicationNameSorter.kt`：历史日历与拼音/名称排序
- `data/model/DiscomfortStreak.kt` / `ReminderLog.kt` / `Review.kt` / `SupplementalDosePolicy.kt`：连续不适、日志、回顾与补服规则
- `data/repository/LocalStorage.kt`：本地持久化读写入口

### 家庭云同步（`sync/`）
- `sync/FamilySyncModels.kt`：同步配置、请求/响应 DTO（默认端点来自 `BuildConfig.FAMILY_SYNC_ENDPOINT`）
- `sync/FamilySyncEngine.kt`：核心同步状态机（拉取、上传、MD5 比对、断网补传、配对码）
- `sync/FamilySyncMd5.kt`：配置与状态摘要计算
- `sync/FamilySyncPreferences.kt`：同步元数据、待补传日期与 `recordVersion` 存储
- `sync/FamilySyncTransport.kt`：HTTP POST JSON 传输实现
- `sync/FamilySyncScheduler.kt` / `FamilySyncJobService.kt`：后台补传调度
- `sync/RecordReset.kt`：绑定状态查询与未绑定设备记录重置

### UI 与桌面小组件（`ui/`、`widget/`）
- `ui/home/`：`HomeScreen`、`DoseChecklistScreen`、`GuidedTakingDialog`、`OptionalDoseReview`、`SlotReminderDialog`
- `ui/medication/`：`MedicationViewModel`、`MedicationListScreen`、`MedicationCategoryScreen`、`MedicationPlanDetailScreen`、`SlotSelectionPolicy`
- `ui/history/HistoryScreen.kt`：历史服药记录
- `ui/alarm/`：`AlarmActivity`、`ReminderScreen`、`FloatingReminderPanel`
- `ui/complete/`：`CompleteScreen`、`RewardConfetti`、`RewardMotion`
- `ui/settings/`：`SettingsScreen`、`FamilySyncSection`、`RecordManagement`、`ReminderAccess`、`BackgroundAccessReader`
- `ui/components/`：通用弹性滚动、弹窗边框、胶囊/药盒视觉组件、图标、转场、底部悬浮导航栏（`LiquidGlassTabBar`）
- `ui/theme/`：`Theme.kt`、`Type.kt`、`Springs.kt`
- `widget/MedicationWidget.kt` / `WidgetSchedule.kt`：桌面小组件视图与排期计算

## 4. 微信小程序与云函数清单（`wechat-miniprogram/`）

### 云函数（`cloudfunctions/familySync/`）
- `index.js`：CloudBase 入口、集合读写与事务包装
- `core.js`：统一路由与业务逻辑（小程序调用 & HTTP 网关调用）
- `recordReset.js`：记录重置校验与版本切换
- `test/core.test.js`、`test/store.test.js`：核心协议与事务存储测试

### 小程序（`miniprogram/`）
- `app.js`：全局会话、`config.local.js` 环境读取、多家庭切换与绑定路由守卫
- `utils/api.js`：云函数调用封装与 `NOT_BOUND` 自动跳转处理
- `utils/format.js` / `packages.js` / `plan.js` / `render.js` / `review.js` / `schedule.js` / `slotIcon.js`：格式化、包装图形、方案校验、渲染与排期逻辑
- `utils/vendor/pinyin-pro.js`：内置拼音排序库
- `components/slot-dialog/`：时段选择/编辑弹窗组件
- `pages/bind/`：启动核对与 6 位绑定码输入页（默认首屏，无底部导航）
- `pages/today/`：今日用药看板（Tab 1）
- `pages/settings/`：家庭与方案管理入口（Tab 2）
- `pages/history/`：历史记录页
- `pages/plan/` / `pages/planDetail/`：方案概览与详情页
- `pages/medEdit/` / `pages/slotEdit/`：药品与时段编辑页
- `test/*.test.js`：启动、绑定、管理、渲染与回顾单元测试
