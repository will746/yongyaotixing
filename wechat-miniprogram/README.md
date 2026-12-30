# 用药提醒 · 家庭云同步（微信小程序体验版 + 微信云开发 0 元方案）

本目录包含：
- `assets/miniprogram-avatar-144.png`：144×144 px 小程序头像（基于 Android App 3D 双色胶囊图标渲染，可直接上传到微信公众平台「基础信息 → 头像」）。
- `cloudfunctions/familySync/`：单云函数后端，同时支持微信小程序 `wx.cloud.callFunction`（自带免费 `OPENID` 自动识别）与 Android App HTTP 网关 POST JSON 调用。
- `miniprogram/`：1:1 对齐 Android App 视觉风格的原生微信小程序家属端（无需 npm、自定义悬浮导航，免备案免发布正式版）。

---

## 零、首次本地配置（敏感配置不入库）

仓库中不保存真实的 `AppID`、CloudBase `envId` 和 HTTP 网关地址。拉取代码后请先复制模板文件并填入自己的环境信息（以下目标文件均已加入 `.gitignore`）：

```bash
cp wechat-miniprogram/project.config.example.json wechat-miniprogram/project.config.json
cp wechat-miniprogram/cloudbaserc.example.json wechat-miniprogram/cloudbaserc.json
cp wechat-miniprogram/miniprogram/config.local.example.js wechat-miniprogram/miniprogram/config.local.js
```

Android 端请在根目录 `local.properties`（可从 `local.properties.example` 复制）中设置 `familySync.endpointUrl=<你的 HTTPS 地址>`，或通过环境变量 `FAMILY_SYNC_ENDPOINT` 注入。

---

## 一、0 元上线部署步骤

### 1. 填基础信息（可选）
- 登录微信公众平台 `https://mp.weixin.qq.com` → **小程序基础信息 → 填写**
- 头像直接上传本目录下的：`wechat-miniprogram/assets/miniprogram-avatar-144.png`
- **不要点击备案 / 微信认证 / 正式发布上线**。

### 2. 开通微信云开发免费环境
- 微信开发者工具（使用本地 `project.config.json` 中填写的 `<你的 AppID>`）顶部点 **「云开发」**，开通免费体验环境（未上线阶段免费）。
- 如账号有多个云环境，将环境 ID 填入本地 `miniprogram/config.local.js` 的 `envId`（切勿提交到 Git）。

### 3. 创建 2 张数据库集合表（仅需这 2 张，无需新增）
在云开发控制台 → **数据库** 中新建两个集合：
- `family_spaces`（同时存药单、配置版本、5 分钟动态绑定码、已绑定微信 `memberOpenIds`）
- `family_daily_status`（按日期存各时段服药状态）

### 4. 部署云函数 `familySync`
- 在微信开发者工具左侧右键 `cloudfunctions/familySync` → **上传并部署：云端安装依赖**。
- *（可选推荐）* 云开发控制台 → 云函数 → `familySync` → 环境变量，新增 `SYNC_SECRET`（自定义密码）。

### 5. 开启 HTTP 访问服务（供父母 Android App 连接）
- 云开发控制台 → **HTTP 访问服务** → 新建路由，触发路径填 `/familySync`，关联云函数选 `familySync`。
- 记下生成的完整 HTTPS 地址，形如：`https://<环境域名>/familySync`。

### 6. 上传体验版并添加体验成员
- 微信开发者工具右上角点 **「上传」**。
- 微信公众平台 → **管理 → 版本管理** → 设为 **体验版**。
- **管理 → 成员管理 → 体验成员** → 添加你和家人的微信号（最多 15 人）。

---

## 二、5 分钟动态绑定码 + 微信自动绑定流程

1. **在 Android 端邀请家人**
   - 家庭云同步默认运行。应用首次启动时拉取一次，切回前台和切换页面不重复拉取。修改药单或记录服药时主动上报，后台只补传未上传的改动。以前关闭过同步的设备升级后也会恢复同步。
   - 打开 **设置 → 家庭云同步**，可以查看最近同步时间，点家庭名可编辑名称。
   - 点 **微信绑定码**，选择 **复制** 或 **复制并分享**。两者都会复制六位数字，后者还会打开系统分享面板。绑定码有效期为 5 分钟，有效期内再次打开会显示同一个码。
2. **微信小程序只需绑定一次**
   - 启动时先核对微信绑定状态，网络异常可重试。未绑定时直接进入「输入绑定码」，不显示底部导航。
   - 点「粘贴并绑定」，可粘贴六位数字或 App 的完整分享文案。直接在输入框粘贴六位数字也会自动绑定。手动输入时，点「确认绑定」。
   - 绑定成功后自动进入「今日用药」并显示「今日用药 / 设置」底部导航，解绑后返回绑定页。以后通过微信身份恢复绑定，无需重复输入。
   - 换码后旧码立即失效。其他家人也可在有效期内使用同一绑定码，过期后请在 App 中重新生成。
   - 微信只能通过有效的六位绑定码加入家庭。要换绑，请先在「设置」中点「解除绑定」，云端记录会保留。

### 方案生效与打卡回传

- 小程序编辑时会提交打开页面时的方案版本。其他人已保存新版本时，重新加载后再编辑。连续保存时，管理页可查看最新方案，首页仍用 App 上一次确认的方案，并显示「待 App 同步」。
- App 首次启动时拉取，修改记录后上报。收到新方案后会立即回传应用结果。小程序重新进入或手动刷新时查询，不轮询。只有云端保存成功不能说明手机已应用。
- 当天暂停与长期停用分开记录。打卡请求失败时，App 会暂存当天记录，次日再同步时每次最多补传 3 个历史日期。云端按计划日确认，补传不改变现行方案。首次确认的已服剂量保留在当日清单。
- `familyCode` 是数据标识。微信端校验绑定关系。Android HTTP 入口仅在配置 `SYNC_SECRET` 时校验共享密钥，启用前须让客户端和云端配置一致。

---

## 三、本地测试与 Git 回退

```bash
# 运行云函数单元测试
node --test wechat-miniprogram/cloudfunctions/familySync/test/*.test.js wechat-miniprogram/test/*.test.js

# 如需撤回纯离线 v1.0 版本
git checkout main   # 或 git checkout v1.0
```

## 家庭重置

已绑定家庭时，在微信「设置 → 家庭同步 → ⋯ → 记录管理」确认重置。云端立即切换记录版本，App 下次同步自动跟进。未绑定时由原设备在「数据备份 → ⋯」确认重置。两种方式都保留药品、方案和闹钟，不生成额外备份。需要备份时请事先手动导出。

请配套更新 familySync、Android 和小程序。新版本不会执行旧版待确认的申请。
