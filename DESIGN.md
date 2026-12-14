# FocusBook 设计文档（v2）

> 状态：已与用户确认（2026-10-24）  
> 代号：FocusBook（正式名称待定）  
> 基线：现有 Android 应用 `com.example.focusreminder` v1.0  
> 关联文档：[PLAN.md](PLAN.md)（分阶段实施计划）

---

## 0. 文档目的

本文档是 v2 的唯一设计依据，覆盖产品定位、功能规格、交互、数据模型、导入算法、技术选型、权限、测试与发布。

实现阶段以本文档为准；若实现中发现冲突，先更新本文档并告知用户，再改代码。

---

## 1. 背景

### 1.1 原应用（Android v1）实际功能

根目录旧 README 已过时。实际代码能力如下：

| 模块 | 实际行为 |
|---|---|
| 规则 | 目标应用、停留阈值（时:分:秒）、自定义提醒内容、重复提醒间隔（0=不重复）、两个通知按钮文字（默认「我知道了」「那我走？」）、短离开宽限（0~60 分钟，默认 10 分钟） |
| 检测主路径 | 无障碍服务 `MonitorAccessibilityService`：窗口事件即时检测 + 5 秒定时器 + 30 秒低频兜底 + 30 秒 AlarmManager 周期闹钟 |
| 前台判定 | 优先无障碍事件包名；兜底 UsageStats 最近 60 秒的 `MOVE_TO_FOREGROUND` |
| 计时 | 每规则独立累计；离开 ≤ 宽限续算，超过宽限清零；打开本 App 暂停；SystemUI/输入法瞬态豁免 |
| 提醒 | 高优先级通知；未确认按间隔重复；「我知道了」确认并清零计时；「那我走？」通过无障碍回桌面 |
| 界面 | 权限状态面板、检测心跳（🟢/🟡/🔴）、无障碍假死重新激活、国产 ROM 引导、规则列表进度条、最近应用选择器（7 天/30 个） |
| 其他 | 开机广播恢复、SharedPreferences JSON 持久化、`MonitorService`（前台服务）已不被启动、`MonitorWorker`（WorkManager）从未入队，均为死代码 |

### 1.2 原应用技术债

1. README 与实际实现不一致。
2. 两套废弃检测代码（`MonitorService`、`MonitorWorker`）仍保留，容易误导维护。
3. UI 全部为 XML 单页 + 系统弹窗，扩展性差。
4. 无数据库、无历史记录、无统计。
5. 无测试。
6. 申请了 `QUERY_ALL_PACKAGES`，与应用选择器的实际实现（UsageStats 最近应用）不匹配。
7. 包名 `com.example.focusreminder` 不可上架。

### 1.3 Windows 版

Windows 版（C#/WinForms）功能更简单，本次**不改动**，仅作为功能参考。

### 1.4 访谈结论摘要

| # | 决策 | 结论 |
|---|---|---|
| 1 | 项目目标 | 升级重做现有应用 + 增加新功能 |
| 2 | 平台 | Android 原生 |
| 3 | 功能基准 | Android v1 全量复刻 |
| 4 | 扩展 | 专注使用统计；新增记账大模块 |
| 5 | 产品形态 | 一个 App，双板块：专注 / 记账 |
| 6 | 改造幅度 | 保留检测内核，重构上层 |
| 7 | UI | Jetpack Compose + Material 3 |
| 8 | 分发 | 先自用，按可上架标准设计 |
| 9 | 账号 | 第一版不做账号/云同步 |
| 10 | 数据 | 纯本地；手动 JSON 全量备份 + 账单 CSV 导出 |
| 11 | 统计 | 专注与记账合并为一个统计页 |
| 12 | 记账范围 | 手动记账、账户分类、自动分类、统计报表、预算 |
| 13 | 余额 | 只记流水，不算账户余额 |
| 14 | 预算 | 月度总预算 + 分类预算；每日 21:00 汇总提醒 |
| 15 | 导入 | 文件选择 + 分享导入 + 通知监听 + 截图 OCR；ZIP/CSV/XLSX |
| 16 | 退款 | 冲抵原支出；未匹配放入「待匹配」列表 |
| 17 | 转账 | 单独展示，不计收支 |
| 18 | 分类 | 内置常用 + 自定义；内置商户库 + 用户规则 + 学习 |
| 19 | 主题 | 动态取色（Android 12+）+ 品牌色回退 |
| 20 | 版本 | versionCode 15 / versionName 2.5.0；保留 applicationId 以覆盖安装 |
| 21 | 顺序 | 先专注重构（含统计），再记账 |
| 22 | 服务号通知 | 不支持直接读取服务号数据；消费类通知走「自定义通知解析规则」生成草稿；优先寻找账单导出 |
| 23 | 校园卡数据源 | 小富宝 H5 无导出，采用截图 OCR（本地、不联网），不引入 INTERNET |
| 24 | 规则唯一性 | 一应用一条；v1 重复规则迁移时保留一条启用，其余停用 |
| 25 | 财务隐私 | 暂不加应用锁/加密备份，保留为后续增强 |
| 26 | 记账检索 | 支持搜索、筛选与批量改分类/删除 |
| 27 | 应用选择器 | 保持最近 30 个；全量+搜索列为后续 |
| 28 | Bug 范围 | 阶段 1 只修 P0；P1/P2 记录为 backlog |
| 29 | 无障碍兜底 | 只发健康告警，不做 UsageStats 自动检测 |
| 30 | 快捷暂停 | 30 分钟 / 1 小时 / 到明天；暂停期间不检测不告警 |
| 31 | 每日记账提醒 | 合并进每日汇总，带「记一笔」「导入账单」动作 |
| 32 | 统计报表 | 周报/月报 + 上期对比 |
| 33 | 导出 | 默认 JSON 全量 + 账单 CSV |
| 34 | 锁屏隐私 | 隐藏金额，只显示通用提醒 |
| 35 | 诊断页 | 设置内新增测试通知/OCR/导入/日志导出 |

---

## 2. 产品定位

### 2.1 一句话

一个本地优先的 Android 工具：**帮你发现时间花在哪、钱花在哪**。专注模块在你沉迷某个 App 时提醒你；记账模块把手动记录与微信/支付宝账单导入结合起来，给出收支与预算视角。

### 2.2 目标用户与场景

- 主要用户：本人（自用），后续可能给朋友侧载。
- 场景一：刷短视频/游戏/社交 App 超时 → 通知提醒 → 一键确认或回桌面。
- 场景二：月底想知道钱花在哪 → 导入微信/支付宝账单 → 自动分类 → 看分类占比与预算进度。
- 场景三：日常小额支出 → 手动记一笔，或由支付通知生成草稿后确认。
- 场景四：校园卡消费 → 小富宝 H5 截图 → 本地 OCR 识别金额/商户/流水号 → 确认后计入支出；充值截图标记为转账，不计支出。

### 2.3 设计原则

1. **本地优先**：不申请 `INTERNET` 权限，不上传任何数据。
2. **可解释**：计时、分类、退款匹配、预算计算都能在界面上找到依据。
3. **低打扰**：专注提醒只在超阈值时出现；记账提醒默认每天一次汇总。
4. **可恢复**：任何导入都可整批撤销；任何自动分类都可手动改。
5. **渐进增强**：先保证检测与记账闭环稳定，再谈图表和自动化。

### 2.4 非目标（v1 不做）

- 账号、云同步、多设备、多账本。
- 账户余额、资产总览、多币种。
- 银行短信解析、通用 CSV 列映射、银行账单导入。
- 专注「每日累计限额」「生效时段」「延后提醒」。
- Windows 版改动。
- 云备份、自动备份。
- ZIP 密码穷举破解。
- 无障碍抓取账单页面。
- 周期账单/订阅管理。
- iOS / 鸿蒙原生版本。

---

## 3. 信息架构

### 3.1 底部导航

四个一级入口：

1. **专注**：监控状态、规则列表、开始/停止、权限与心跳。
2. **记账**：月度概览、预算进度、按日流水、添加/导入。
3. **统计**：顶部切换「专注 / 记账」。
4. **设置**：权限、通知、记账配置、数据备份、关于。

### 3.2 页面清单

| 路由 | 页面 | 说明 |
|---|---|---|
| `focus` | 专注首页 | 状态卡、规则卡、FAB/按钮添加规则 |
| `focus/rule/new` | 新建规则 | 选应用、阈值、内容、重复间隔、按钮文字、宽限 |
| `focus/rule/{id}` | 编辑规则 | 同上，含删除 |
| `focus/permissions` | 权限与诊断 | 通知、电池、使用情况、无障碍、心跳、厂商引导 |
| `bookkeeping` | 记账首页 | 月度概览、预算进度、按日流水 |
| `bookkeeping/transaction/new` | 新增流水 | 收入/支出/转账，金额键盘、分类、账户、时间、备注 |
| `bookkeeping/transaction/{id}` | 编辑流水 | 导入记录锁定原始字段 |
| `bookkeeping/import` | 导入向导 | 选文件 → 密码 → 解析预览 → 确认导入 |
| `bookkeeping/import/history` | 导入历史 | 批次列表、整批撤销 |
| `bookkeeping/import/screenshot` | 截图导入 | 分享/选择账单截图，本地 OCR 识别并确认 |
| `bookkeeping/refunds` | 待匹配退款 | 未匹配退款列表与关联操作 |
| `bookkeeping/drafts` | 待确认草稿 | 通知监听生成的支付草稿 |
| `bookkeeping/budgets` | 预算管理 | 总预算 + 分类预算 |
| `bookkeeping/categories` | 分类管理 | 二级分类增删改 |
| `bookkeeping/accounts` | 账户管理 | 微信/支付宝/银行卡/现金/自定义 |
| `bookkeeping/classification-rules` | 自动分类规则 | 关键词 → 分类 |
| `bookkeeping/notification-rules` | 通知解析规则 | 内置微信/支付宝规则 + 自定义服务号规则、测试解析 |
| `stats` | 统计 | 专注/记账切换 |
| `settings` | 设置 | 分组列表 |
| `settings/notifications` | 通知设置 | 渠道、每日汇总时间与内容 |
| `settings/backup` | 备份 | JSON 导出/导入、CSV 导出 |
| `settings/diagnostics` | 诊断 | 测试通知、测试 OCR、测试导入、导出日志 |
| `settings/about` | 关于 | 版本、隐私说明、开源许可 |

---

## 4. 专注模块

### 4.1 规则模型

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | Long | 主键；迁移旧规则时沿用旧 id |
| `packageName` | String | 目标应用包名 |
| `appLabel` | String | 显示名快照 |
| `thresholdMillis` | Long | 停留阈值，> 0 |
| `message` | String | 自定义提醒内容，可空 |
| `repeatIntervalMillis` | Long | 0 = 不重复；> 0 = 未确认时按此间隔重复 |
| `ackText` | String? | 按钮 1 文字；空 = 不显示 |
| `closeText` | String? | 按钮 2 文字；空 = 不显示 |
| `shortLeaveGraceMillis` | Long | 0~60 分钟，默认 10 分钟 |
| `enabled` | Boolean | 默认 true；便于暂停单条规则 |
| `createdAt` / `updatedAt` | Long | 毫秒时间戳 |
| `syncId` | String | UUID，预留给未来同步 |

同一应用只允许一条规则（`packageName` 唯一索引）。迁移 v1 重复规则时保留一条启用，其余转停用并在规则列表提示，避免计时与统计双算。

### 4.2 检测机制

保留 v1 已验证的多重保障：

1. **无障碍事件驱动**（主）：`TYPE_WINDOW_STATE_CHANGED` / `TYPE_WINDOW_CONTENT_CHANGED` 事件包名即时检测。
2. **5 秒 Handler 定时器**：补充事件缺失。
3. **30 秒低频兜底**：长时间无事件时强制检测。
4. **30 秒 AlarmManager 周期闹钟**：对抗厂商冻结 Handler。
5. **UsageStats 兜底**：仅在无障碍服务进程存活时，用最近 60 秒 `MOVE_TO_FOREGROUND` / `MOVE_TO_BACKGROUND` 判定前台；服务被杀后不自动检测，只发健康告警。
6. **心跳**：每次实际检测记录时间戳；UI 按 <15s 绿、<70s 黄、≥70s 红显示。落盘节流为 P1 backlog，阶段 1 暂按现有频率。
7. **息屏保护**：每次 tick 先检查 `PowerManager.isInteractive`；息屏时视为离开，立即 pause 并记录 lastLeft，避免 UsageStats 兜底在锁屏后继续累计。
8. **健康告警**：监控开启且心跳超过 70 秒时，通过 `monitor_health` 渠道发通知「检测已停止，请重新开启无障碍」；点击进入权限/诊断页；心跳恢复后自动取消。服务被杀后不做自动检测兜底。
9. **快捷暂停**：`pausedUntil` 期间跳过检测、提醒与健康告警；到时间自动恢复。

监控开关关闭时，检测循环继续存在但不累计、不提醒，并清空活动会话。

### 4.3 计时算法

保留 `SessionStore` 语义，每条规则独立维护：

- `start_$id`：当前在场段起点。
- `accum_$id`：已冻结的累计毫秒。
- `lastLeft_$id`：最近一次离开时刻。
- `notified_$id`：最近提醒时刻。
- `ack_$id`：是否已确认。

`totalElapsed = accum + (start != 0 ? now - start : 0)`。

`enter(ruleId, now, grace)`：

- 已在场：沿用 start。
- 无累计：start = now。
- 有累计且 `now - lastLeft > grace`：长离开，清零后 start = now。
- 有累计且 `now - lastLeft ≤ grace`：短离开续算，`start = now - accum`，清空 accum 与 lastLeft。

`pause(ruleId, now)`：把 `now - start` 折入 accum，删除 start，记录 lastLeft。

`resetRule`：清空该规则所有状态。

**Tick 伪代码**

```text
onTick(foregroundPkg, now):
  rules = enabledRules()
  if rules.isEmpty(): return

  if foregroundPkg == null || foregroundPkg == selfPkg:
      pauseAllExcept(null, now)
      return

  if isTransientOverlay(foregroundPkg):
      return

  rule = rules.firstOrNull { it.packageName == foregroundPkg }
  if rule == null:
      pauseAllExcept(null, now)
      resetTimedOutRules(rules, now)
      return

  pauseAllExcept(rule.id, now)
  session.enter(rule.id, now, rule.shortLeaveGraceMillis)
  elapsed = session.totalElapsed(rule.id, now)

  if elapsed >= rule.thresholdMillis:
      maybeNotify(rule, now)
```

**瞬态覆盖层**：`android`、`com.android.systemui*`、输入法（包名含 `inputmethod` / `.ime`，或已知输入法包名）不计时、不暂停。

**桌面 Launcher**：不豁免，视为离开目标应用，走宽限判定。

**本 App 前台**：暂停所有规则计时，但不清零。

### 4.4 提醒逻辑

| 模式 | 行为 |
|---|---|
| `repeatIntervalMillis > 0` 且未确认 | 每 `repeatIntervalMillis` 提醒一次，直到确认 |
| `repeatIntervalMillis > 0` 且已确认 | 一个阈值窗口内去重，不再重复 |
| `repeatIntervalMillis = 0` | 一个阈值窗口内只提醒一次 |

提醒通知（v2.6.0 起全部为强提醒）：

- 一律不可划掉（常驻）：`setOngoing(true)`；Android 14+ 用户强制划掉时通过 `deleteIntent` 原样重发。
- 通知上不再放置确认/延后等快捷按钮。
- 唯一结束方式：进入 APP（`ComposeShellActivity.onResume`）——统一定点清理提醒类通知，专注提醒同时视同「确认」（标记已确认、清零计时），避免回到目标应用后立刻再次弹出。
- 每日汇总、支付草稿等信息类通知不在此列，仍可划掉。

强拦截遮罩（v2.7.0 加固后）：

- **宽限三档**：固定 10 秒起步，不可配置；当日每违规 1 次收紧——0 次→10 秒，1 次→5 秒，≥2 次→0 秒（通知照发，遮罩立即弹出）。当日违规数每天清零。
- **违规定义**：使用紧急逃生口（长按 5 秒）计 1 次；遮罩期间按 Home/切走（等同紧急使用）计 1 次；被强制送回桌面后 5 分钟内回归同一目标应用加计 1 次（`FocusViolationStore` 按日期记录）。正常等完倒计时被踢出本身不计违规。
- **遮罩按钮**：删除「立即离开」和「休息」；仅剩倒计时自动回桌面、可选「延后」（保持原逻辑，不计违规）、长按 5 秒紧急使用（计违规，给 60 秒紧急窗口，到期重新进入宽限→遮罩循环）。
- 遮罩上显示「今日违规 N 次 · 本次宽限 X 秒」，让代价升级可见。
- 设置页移除「宽限时间」「离开按钮文字」「休息按钮文字」「显示休息按钮」；遮罩配色、倒计时、延后按钮等其余配置保留。
- 强拦截模式之后的遮罩逻辑不变。

- 标题：应用显示名。
- 正文：自定义内容；空则默认「你已在「X」停留超过阈值，注意休息！」。
- 点击通知主体：打开专注首页。
- 通知 ID 使用独立的 Int 映射（规则 id → 小整数），不直接用 `rule.id.toInt()`，避免毫秒时间戳截断后不同规则碰撞、通知或按钮串号。

### 4.5 权限与保活

启动监控前按顺序引导：

1. 通知权限（Android 13+）。
2. 电池不优化。
3. 使用情况访问。
4. 无障碍服务。

返回 App 后自动继续未完成的引导。额外提供：

- 无障碍「已开启但未真正运行」检测与一键重新激活引导。
- 国产 ROM（OPPO/vivo/小米/华为/荣耀/一加/realme）后台白名单引导。
- 心跳指示器，判断后台是否被冻结。
- 心跳超过 70 秒时发 `monitor_health` 通知；点击进入权限/诊断页；心跳恢复后自动取消。

### 4.6 专注 UI

- **状态卡**：监控开关、心跳、权限摘要、开始/停止按钮、快捷暂停（时长滚轮；快捷 30 分钟 / 1 小时，特殊「到明天」）。暂停中显示「已暂停至 HH:mm」，可一键恢复。
- **规则卡**：应用名/包名、阈值、提醒内容、按钮说明、实时进度条（绿 → 红「已超阈值·提醒中」）、启用/停用开关、编辑/删除。
- **新建/编辑规则**：应用选择器、停留阈值/重复间隔/短离开宽限统一使用时长滚轮（快捷 20 秒 / 30 秒 / 1 分钟 / 5 分钟 / 10 分钟 / 30 分钟 / 1 小时，宽限另用 5/10/30/60 分钟）、按钮文字。
- **应用选择器**：UsageStats 最近 7 天使用过的应用，去重、按最近使用排序、最多 30 个；排除本 App；显示应用名，失败回退包名。v1 保持最近 30 个，不申请全量应用列表；「全量 + 搜索」列为后续增强。

**快捷暂停**

- 状态卡提供「暂停」按钮，点击后打开统一时长滚轮：快捷 30 分钟 / 1 小时，特殊「到明天」。
- 写入 `pausedUntil`；暂停期间不检测、不提醒、不发健康告警。
- 到时间自动恢复；用户也可手动恢复。
- 暂停不是停止监控：无障碍服务保持连接，只是跳过 tick 累计与提醒。

**统一时间/时长选择（2.4.0）**

- 所有日期时间入口先弹系统日期盘，再弹 24 小时制时间盘（分钟精度），显示 `yyyy-MM-dd HH:mm`；全天事件只选日期。
- 中文日期盘使用日历专用 locale（zh-TW），确保星期显示为「日/一/二/三/四/五/六」，首列为周日；避免部分 Android 版本把中文窄星期名全部退化为「星」。
- 所有时长入口共用同一滚轮组件：时/分/秒按场景显示，下方提供场景化快捷项；预设限时另提供「到明天 / 一直」。
- 覆盖入口：规则阈值/重复间隔/宽限、记账流水、OCR 草稿、通知草稿、日历活动与任务、预设限时、快捷暂停、强拦截倒计时。
- v2.7.0 起遮罩内不再提供休息时长选择（休息按钮已删除）。

### 4.7 专注统计

**指标**

1. 每日时长趋势（7 天 / 30 天 / 本月）。
2. 应用时长排行。
3. 时段分布热力图（小时 × 星期）。
4. 停留会话明细（进入时间、持续时长、每天次数、最长一次）；卡片可收起/展开，默认收起并显示天数、条数与短会话摘要。

**范围**

- 默认只统计规则内应用。
- 其他应用折叠在「其他应用」区域，可展开；设置中可关闭「统计其他应用」。

**数据来源**

- 本地精确记录：`focus_segment`。
- 系统回填：`focus_daily_usage`，来源标记 `SYSTEM`，界面显示「系统记录」。
- 去重口径：某天已有本地记录时，系统回填不参与该天该应用的合计，避免双算。

**会话定义**

- 原始段：一次连续在前台的区间。
- 会话：同规则相邻段之间间隔 ≤ 该规则短离开宽限时合并为一个会话。
- 会话明细按会话展示；趋势与排行按原始段累计。

**保留**

- 明细保留 1 年。
- 更早数据每月聚合到 `focus_monthly_agg` 后删除明细。
- 聚合只保留：月份、包名、总时长、会话次数、来源。

### 4.8 边界情况

| 情况 | 处理 |
|---|---|
| 屏幕熄灭/解锁 | 视为离开，走宽限；每次 tick 检查 `PowerManager.isInteractive`，息屏立即 pause |
| 分屏/自由窗口 | 以无障碍事件包名为准；无法判定时按离开处理，避免虚增 |
| 通知栏/输入法抢前台 | 瞬态豁免，保持计时 |
| 打开本 App | 暂停所有规则，不清零 |
| 切换目标应用到另一个目标应用 | 前者 pause，后者 enter |
| 目标应用被卸载 | 规则卡标记「应用不存在」，允许删除 |
| 时间被用户手动修改 | 使用墙钟时间；检测到时间回拨时，`elapsed` 负数按 0 处理并记录日志 |
| 无障碍断开 | 心跳变红并发 `monitor_health` 告警；不做自动检测兜底；重新开启后恢复 |
| 快捷暂停中 | 跳过检测与提醒；心跳仍可显示服务是否存活，但不发健康告警 |
| 规则阈值被改小 | 下一 tick 立即按新阈值判断 |

---

## 5. 记账模块

### 5.1 领域模型

**账户 `book_account`**

- 类型：`WECHAT` / `ALIPAY` / `BANK` / `CASH` / `CAMPUS_CARD` / `CUSTOM`。
- 字段：名称、类型、图标、排序、是否归档。
- 默认账户：微信、支付宝、银行卡、现金、校园卡。
- 不记录余额。

**分类 `book_category`**

- 类型：`EXPENSE` / `INCOME`。
- 支持二级分类：`parentId` 为空表示一级。
- 内置常用分类可隐藏，不可删除；自定义可增删改。
- 预算只能绑定一级或二级分类。

**交易 `book_transaction`**

| 字段 | 说明 |
|---|---|
| `type` | `EXPENSE` / `INCOME` / `TRANSFER` / `REFUND` / `OTHER` |
| `amountCents` | Long，始终为正；方向由 `type` 决定 |
| `occurredAt` | 交易时间（毫秒） |
| `accountId` | 账户 |
| `categoryId` | 分类，可空（未分类） |
| `merchant` | 交易对方/商户 |
| `description` | 商品说明 |
| `note` | 用户备注 |
| `source` | `MANUAL` / `WECHAT` / `ALIPAY` / `NOTIFICATION` / `SCREENSHOT_OCR` |
| `externalId` | 交易单号/订单号 |
| `merchantOrderNo` | 商户单号 |
| `dedupKey` | 去重键（唯一索引） |
| `importBatchId` | 导入批次，可空 |
| `refundOfTransactionId` | 退款关联的原交易，可空 |
| `matchStatus` | `NONE` / `PENDING` / `MATCHED` |
| `rawJson` | 原始行快照（可选，便于排查） |
| `createdAt` / `updatedAt` / `syncId` | 审计与同步预留 |

**金额与方向**

- 全部用「分」存储，避免浮点误差。
- 支出：正数计入支出。
- 收入：正数计入收入。
- 退款：正数，匹配到原支出后冲减该笔支出；未匹配进入待匹配列表，不参与报表，直到用户处理。
- 转账/提现/还款：不参与收支报表，单独列表展示。
- 其他：不参与报表。

### 5.2 手动记账

- 新增：类型切换（支出/收入/转账）、金额键盘、分类、账户、时间（默认现在）、商户、备注。
- 编辑/删除：手动记录完全可编辑。
- 转账：需要选择转出账户与转入账户；不计收支。
- 收入分类单独维护。
- 检索：按日期范围、账户、分类、金额区间、商户/备注搜索；支持批量改分类、批量删除。

### 5.3 导入管道

#### 5.3.1 官方导出路径（用户侧操作）

- 微信：我 → 服务 → 钱包 → 账单 → 右上角「…」→ 账单下载 → 选时间范围 → 填邮箱；收到加密 ZIP，密码通过微信支付聊天/邮件告知。
- 支付宝：我的 → 账单 → 右上角「…」→ 开具交易流水证明/账单导出 → 选时间范围 → 填邮箱；收到加密 ZIP，常见密码为身份证后 6 位。

App 内提供同样的图文引导，并说明「微信/支付宝没有对第三方开放的账单 API」。

- 校园卡/服务号账单页：若提供导出（CSV/Excel）或邮件账单，优先走本导入管道；只有消费通知时，走 5.4 的自定义通知解析。

#### 5.3.2 文件识别

入口：

1. 系统文件选择器 `ACTION_OPEN_DOCUMENT`（`application/zip`、`text/csv`、`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`、`*/*`）。
2. 分享 `ACTION_SEND` / `ACTION_VIEW` 到本 App。
3. 导入历史中重新导入同一文件。

识别顺序：

1. 读文件头：
   - `PK\x03\x04` → ZIP。
   - `D0 CF 11 E0` → 旧版 XLS（不支持，提示另存为 xlsx）。
   - 其他 → 按文本/CSV。
2. ZIP：列出条目，找 `.csv` / `.xlsx`；若加密，先要密码。
3. CSV/XLSX：读取前 30 行，查找来源标记。

来源标记：

- 微信：包含「微信支付账单明细列表」。
- 支付宝：包含「电子客户回单」或「支付宝交易明细」。
- 找不到标记 → 提示「无法识别账单来源」，允许用户手动选择来源后重试。

#### 5.3.3 编码

- 有 UTF-8 BOM → UTF-8。
- 无 BOM：先严格 UTF-8 解码；失败或出现大量替换字符 → GBK（CP936）。
- XLSX 由 XML 读取，不存在编码问题。
- 预览页显示检测到的编码，并允许手动切换 UTF-8 / GBK。

#### 5.3.4 表头与列映射

不依赖固定行号，按标记定位：

- 找到标记行后，向下找第一行包含「交易时间」的行作为表头。
- 按列名映射，兼容列顺序变化；找不到列名时回退到已知版本的固定索引。

**微信（11 列）**

`交易时间`、`交易类型`、`交易对方`、`商品`、`收/支`、`金额(元)`、`支付方式`、`当前状态`、`交易单号`、`商户单号`、`备注`

**支付宝（12~13 列）**

`交易时间`、`交易分类`、`交易对方`、`对方账号`、`商品说明`、`收/支`、`金额`、`收/付款方式`、`交易状态`、`交易订单号`、`商家订单号`、`备注`（部分版本多一列，按列名映射忽略未知列）

#### 5.3.5 行解析

- 去除首尾空白、全角空格、`¥`/`￥`、千分位逗号。
- 金额转 BigDecimal → 分（四舍五入）。
- 时间支持 `yyyy-MM-dd HH:mm:ss`，以及带 `T` 的 ISO 格式。
- 「收/支」：
  - `收入` → INCOME
  - `支出` → EXPENSE
  - `不计收支` → TRANSFER（再结合交易类型/商品说明判断是否为转账、提现、还款）
  - 空/`/` → OTHER
- 退款：交易类型或商品说明含「退款」→ REFUND。
- 状态：
  - 成功类：`交易成功`、`支付成功`、`已收钱`、`已完成` → 正常入账。
  - 关闭类：`交易关闭`、`已关闭`、`支付失败` → 跳过并计数。
  - 全额退款：标记为退款行，原交易保持，退款进入匹配流程。

#### 5.3.6 去重

唯一键 `dedupKey`：

1. `source + ":" + externalId`（交易单号存在时）。
2. 否则 `source + ":" + occurredAt + ":" + amountCents + ":" + merchant + ":" + merchantOrderNo` 的 SHA-256。

同一文件重复导入、跨文件重叠时间段、通知监听生成的手动记录，都按此键去重。

#### 5.3.7 退款匹配

1. 退款行优先用 `merchantOrderNo` 匹配原交易的 `merchantOrderNo`。
2. 否则用 `externalId` / 原交易单号匹配。
3. 否则用「同商户 + 金额 ≤ 原金额 + 时间在原交易之后 90 天内」做候选，最多 3 条，交给用户选择。
4. 匹配成功：`refundOfTransactionId` 写入，`matchStatus = MATCHED`，报表冲减原分类支出。
5. 匹配失败：`matchStatus = PENDING`，进入「待匹配退款」列表，不参与报表。
6. 用户在待匹配列表可：
   - 关联到某笔原交易；
   - 标记「无原单退款」→ 计入负支出（默认归入「退款」分类）；
   - 忽略。

#### 5.3.8 预览、批次与撤销

预览页展示：

- 来源、文件、编码、总行数。
- 新增 / 重复 / 无效 / 跳过（关闭交易）数量。
- 前 20 行样例（时间、商户、金额、类型、分类建议）。
- 无效行原因（缺列、金额无法解析、时间格式错误等）。

确认导入：

- 只写入有效且非重复行。
- 创建 `import_batch`，记录统计与文件 SHA-256。
- 写入后按规则自动分类。

撤销：

- 导入历史中可「整批撤销」。
- 撤销删除该批次的所有交易；若其中包含已匹配退款，先解除关联；若交易被手动编辑过，二次确认后仍可撤销。
- 撤销后批次标记 `UNDONE`，不可重复撤销。

#### 5.3.9 ZIP 密码

- 加密 ZIP → 弹框输入密码。
- 可选「记住最近一次」：使用 Android Keystore 支持的 `EncryptedSharedPreferences` 存储；设置中可清除。
- 不实现穷举破解；密码错误提示重新输入或重新导出。
- 密码只用于本次解压，不写入日志、不进备份。

#### 5.3.10 错误处理

- 单行错误不阻塞整批；预览中列出原因。
- 文件级错误（损坏 ZIP、无法识别、密码错误）给出明确提示。
- 解析异常写入本地日志（不含金额/商户等敏感内容），供排查。

#### 5.3.11 截图 OCR 导入（校园卡）

**背景**：小富宝校园卡账单页（`webapp.xiaofubao.com`）是 H5 页面，没有导出功能，也没有对第三方开放的 API；服务号只作为入口，第三方读不到消息。第一版用截图 OCR 作为校园卡流水的导入方式，保持不联网。

**入口**

- 系统分享：在相册/截图预览中选择「分享」→ 本 App（`ACTION_SEND image/*`）。由 `MainActivity` 接收 `EXTRA_STREAM` 后路由到截图导入页。
- App 内：记账首页「+」→「从截图导入」→ 系统照片选择器（Android 13+ Photo Picker，低版本 `ACTION_GET_CONTENT`）。

**OCR**

- 使用 ML Kit 中文文字识别（bundled 离线模型），不申请 `INTERNET`。
- 只在本机处理图片，不上传；确认页只保留缩略图缓存，保存或取消后立即删除临时文件。
- 首次构建需验证 ML Kit 在不依赖 Google Play 服务的设备上可用。

**字段提取**

| 字段 | 规则 |
|---|---|
| 金额 | 优先匹配带 `元`/`¥`/`￥` 的行，如 `-17元`、`¥12.50`；负数或「消费」→ 支出；正数 +「收入」→ 收入 |
| 商户 | 金额上方、字号最大的非标签行；排除「交易流水号」「交易时间」「到账时间」「消费」「充值」「退款」等标签行 |
| 流水号 | `交易流水号[:：]?\s*([A-Za-z0-9]+)` |
| 交易时间 | `交易时间[:：]?\s*(\d{2,4}-\d{1,2}-\d{1,2}\s+\d{1,2}:\d{2}:\d{2})`；只有 `MM-DD` 时按当前年份推断，若晚于今天则减一年 |
| 类型 | 消费 → 支出；充值 → 转账；退款 → 退款；收入 → 收入；无法判断 → 支出（用户可改） |
| 到账时间 | 仅保存在原始文本中，不参与记账时间 |

**排除项**：OCR 结果中的「卡交易查询」「webapp.xiaofubao.com」、状态栏时间、日期选择器、按钮文字等不参与字段提取；优先使用带「交易时间」「交易流水号」「交易对方/商户」标签的行。

**确认页**

- 左侧截图缩略图，右侧可编辑字段：金额、商户、时间、类型、账户（默认「校园卡」）、分类（按商户自动分类，如「食堂」→ 餐饮）。
- 显示识别到的流水号，用于去重。
- 保存 → 写入交易，`source = SCREENSHOT_OCR`，生成一个可撤销的导入批次。
- 无法识别时保留手动补录入口，不让用户卡死。

**限制**

- 第一版一张截图只识别一笔；列表页多笔请逐笔截图，后续再评估多笔识别。
- OCR 对字体、对比度、遮挡敏感；所有字段都允许手动修正。
- 截图可能包含隐私信息；原图不进入备份、不上传、不长期保留。

### 5.4 通知监听

> 校园卡主路径是 5.3.11 截图 OCR；本节的通知解析作为可选辅助（如果服务号/App 会推送带金额的通知）。

**权限**：`BIND_NOTIFICATION_LISTENER_SERVICE`，用户在系统「通知使用权」中开启。设置页显示状态与开关。

**监听范围**：

- 内置规则覆盖微信（`com.tencent.mm`）与支付宝（`com.eg.android.AlipayGphone`）的支付类通知。
- 用户可添加「自定义通知解析规则」，匹配其他发送方（例如微信服务号「西湖大学 Campus Services」）。
- 只处理命中已启用规则的通知；未命中的通知一律忽略，不读取、不落库。

**内置规则**

- 微信支付：标题/副标题含「微信支付」，正文含「支付成功」「付款成功」「已支付」「支出」「消费」「转账」等关键词。
- 支付宝：标题/副标题含「支付宝」「支付助手」等，正文含支付关键词。
- 默认忽略营销、聊天、收款到账；设置中可开启「收入也生成草稿」。

**自定义通知解析规则**

适用场景：某个 App/服务号会推送带金额的消费提醒，但不在微信/支付宝账单里。例如校园卡服务号推送「消费提醒 ¥12.50」。

规则字段：

| 字段 | 说明 |
|---|---|
| 名称 | 便于识别，如「西湖大学校园卡消费」 |
| 应用包名 | 默认 `com.tencent.mm`（服务号消息由微信发出） |
| 发送方关键词 | 匹配通知标题/副标题，如「Campus Services」 |
| 正文关键词 | 可选，匹配正文，如「消费」「扣款」 |
| 金额正则 | 默认 `(?:¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)`，可在编辑页测试 |
| 商户正则 | 可选，从正文提取商户 |
| 类型 | 支出 / 收入 / 转账 / 退款 / 自动 |
| 默认账户/分类 | 生成草稿时预填 |
| 优先级 | 多条规则命中时取优先级最高 |
| 启用 | 可随时关闭 |

规则编辑页提供「测试解析」：粘贴一条通知标题和正文，实时显示提取到的金额、商户、类型，避免规则写错。

示例：

- 「Campus Services 消费提醒」→ 类型支出，账户微信，分类未分类。
- 「Campus Services 充值成功」→ 类型转账，不计支出。
- 「Campus Services 退款到账」→ 类型退款，进入待匹配。

**草稿生成**：

- 命中规则后解析金额（`¥12.34`、`12.34元`）、商户、时间。
- 写入 `payment_draft`，记录命中的规则 id、发送方、原始文本摘要，状态 `PENDING`。
- 同一规则 + 金额 + 文本在 2 分钟内只生成一条草稿。
- 发一条低优先级通知「检测到一笔支付，点击确认记账」。

**确认页**：

- 预填金额、商户、时间、账户、类型、分类建议。
- 用户确认 → 写入交易，`source = NOTIFICATION`。
- 用户忽略 → 草稿标记 `IGNORED`。
- 可在「待确认草稿」列表中批量处理。

**去重**：

- 草稿确认时用与导入相同的 `dedupKey` 规则，避免与已导入账单重复。
- 同一通知被多个规则命中时只取最高优先级，不重复生成。

**隐私**：

- 只解析并保存金额/商户/时间等必要字段；原始通知文本默认只保留 24 小时，可在设置中关闭保存。
- 只监听用户显式添加的发送方；未命中规则的通知不读取、不落库。
- 不申请 `INTERNET`，不上传。

### 5.5 自动分类

**优先级**：

1. 用户手动规则（按优先级/命中次数）。
2. 学习规则。
3. 内置商户库。
4. 未命中 → 「未分类」。

**匹配字段**：`merchant` + `description` 归一化（去空白、全角转半角、小写）。

**内置商户库**：随 App 打包的 JSON（商户关键词 → 分类名），覆盖餐饮、交通、购物、生活缴费、娱乐、医疗、教育、数码、旅行等常见商户。

**学习**：

- 用户修改某笔交易的分类时，显示「以后将「商户」归为「分类」」复选框，默认勾选。
- 勾选后创建/更新一条 `LEARNED` 规则。
- 在自动分类规则页可查看、停用、删除。

**批量重分类**：

- 修改规则后，提供「对未分类/本规则历史交易重新分类」操作，需用户确认影响范围。

### 5.6 预算与每日汇总

**预算**

- 月度总预算：每月固定金额。
- 分类预算：可绑定一级或二级分类。
- 不结转、不按周/年。
- 进度计算：当月支出（含退款冲减）÷ 预算。
- 超支状态：≥100% 红色；≥80% 黄色；其余正常。

**每日汇总 / 每日记账提醒**

- 每天 21:00（本地时区），时间可在设置中修改。
- 使用 WorkManager 调度，不申请精确闹钟权限；实际触发可能有几分钟偏差。
- 内容可配置，默认：
  - 今日支出、收入。
  - 预算进度（总预算 + 超支/接近超支的分类）。
  - 待匹配退款数量。
  - 可选：今日专注时长、专注提醒次数（默认关闭）。
- 同时作为每日记账提醒：通知带「记一笔」「导入账单」两个动作。
- 当天无流水时文案为「今天还没有记账，记一笔或导入账单」；有流水时显示汇总。
- 锁屏只显示通用提醒，不显示金额；解锁后显示完整内容（`VISIBILITY_PRIVATE` + 脱敏 public version）。
- 即使当天无支出也发送（按用户选择的「每天固定发」）。
- 通知渠道：`daily_summary`。

**即时超支提醒**

- v1 不做。`book_budget` 渠道保留，未来加 80%/100% 即时提醒时使用。

### 5.7 报表

**月度**

- 支持周/月切换，并显示上期对比（环比）。
- 收入合计、支出合计、结余。
- 分类占比（饼图/环形图）。
- 每日收支趋势（柱状/折线）。
- 预算进度。
- 退款冲减单独标注。

**筛选**

- 月份切换。
- 账户筛选。
- 分类筛选。
- 类型筛选（支出/收入/转账）。

### 5.8 首次引导

首次进入记账：

1. 设月度总预算（可跳过）。
2. 选择要启用的内置分类（默认全开）。
3. 导入第一份账单（可跳过）。
4. 完成 → 进入记账首页；空状态显示「添加一笔 / 导入账单」。

### 5.9 记账 UI

- **首页**：月份切换、收入/支出/结余卡片、总预算进度、分类预算摘要、按日分组流水（日期头 + 当日合计）。
- **检索**：顶部搜索框 + 筛选面板（日期、账户、分类、金额区间、类型）；结果支持批量改分类、批量删除。
- **流水项**：分类图标、商户、备注、账户、金额（支出红/收入绿/转账灰）。
- **新增**：金额键盘优先，减少输入步骤；分类九宫格；账户选择；日期时间。
- **导入**：步骤条（选文件 → 密码 → 预览 → 完成），错误行可展开。
- **待匹配退款/草稿**：列表 + 批量操作。

### 5.10 日历、提醒与搜索（2.5.0）

> v2.8.0 起「任务」在界面上统一改称「截止」，数据库表与字段不变；本节历史文字保留原称。

**类型**

- 日历页新建类型：日程 / 截止 / 提醒 / 代办；提醒与截止、日程同级。
- 提醒标题、备注均可空；为空时通知标题回退为「提醒」。

**日期与时间计划**

- 日期：单日、日期范围、重复（每天 / 每周选星期几 / 每 N 天 / 每 N 周，每 N 周可多选星期几，可选结束日期）。
- 时间计划：指定时间（1–5 个）/ 间隔提醒（自定义起止时间与间隔）/ 仅日历显示。
- 仅显示模式不发送通知，也不产生待确认状态。
- 间隔模式不叠加提前量，避免每段间隔都提前响。

**通知与状态**

- 指定时间可设提前量：提前一次，到点仍未完成再提醒一次；主动延后后从操作时刻重新计时。
- 延后间隔、无限/有限延后次数每条提醒单独设置；有限次数用完后发一条静默的最终未确认通知。
- 通知为强提醒：不可划掉、无快捷按钮（完成/延后/跳过在 APP 内操作），进入 APP 后通知结束。
- 旧周期未确认、新周期到来时，旧周期标记未确认并停止，只提醒新周期。
- 状态：计划 / 待确认 / 未确认 / 已完成 / 已跳过；提醒在匹配日期和月视图标记中显示。
- 日历页月视图下方提供可展开的提醒总览，按待确认 / 今天 / 未来 / 历史 / 已停用分组。

**搜索**

- 日历页顶部搜索入口，覆盖日程、截止、提醒、代办。
- 文本匹配标题、备注、地点、分类、时间摘要与状态；支持类型、状态、日期范围筛选。
- 结果按未来/最近优先排序，历史结果排后；重复提醒显示下一次触发。

**专注提醒联动**

- v2.6.0 起专注提醒通知全部为强提醒：不可划掉、无按钮，进入 APP 即确认并结束；原「通知防误划」「划掉=延后」「通知按钮文字」设置随之移除（数据库字段保留兼容旧数据）。

### 5.11 代办与免扰时段（2.8.0 / 2.8.1）

**代办（一次性待办）**

- 与截止不同：代办没有日期归属，做完即止，完成后永不再提醒；不需要在截止列表里维护。
- 三种提醒策略：
  - 按间隔：从起始时间起每 N 小时 / 天提醒一次，直到完成；起始时间已过则从下一个间隔点开始。
  - 按时间点：到点提醒一次，错过不补；编辑器不允许保存已过去的时间点。
  - 按时间段：窗口开始提醒一次，随后通知常驻不可划掉；窗口结束自动撤除，未完成也不再到点提醒。
- 通知方式：间隔 / 时间点可选普通或强提醒；时间段恒为强提醒常驻。
  - 普通通知可划掉、点击进入 APP 后自动清除。
  - 强提醒不可划掉（Android 14+ 划掉后重发），进入 APP 统一清理；未完成的代办会在下一个间隔点再次提醒。
  - 时间段常驻通知使用独立 ID 段，进入 APP 不会被清理，只有完成 / 停用 / 窗口结束才撤除。
- 日视图提供「代办」与「已停用」两个区块：完成、停用、启用；停用后闹钟与通知立即撤除，重新启用时按当前时间重排。
- 搜索覆盖代办标题、备注、策略摘要与状态。

**免扰时段（全局）**

- 设置页可启用，起止时间按**设备本地时区**解释；支持跨夜（如 23:00–07:00），起止相同视为未配置。
- 适用对象：日历日程提醒、截止提醒、通用提醒、代办；免扰内到点的提醒顺延到时段结束再发。
- 不适用：专注提醒与已进入的强拦截遮罩（专注提醒由检测会话实时触发，延后会让遮罩与计时脱节）。
- 时间段代办在免扰内开始时：若窗口在免扰结束前就结束，则不再补发；否则在免扰结束时补发常驻通知。
- 修改免扰配置后立即重排已有闹钟，不必等下次启动。
- 免扰顺延只改变发送时刻，不改变提醒本身的计划时间与状态。

**数据与恢复**

- 新增 `todo` 表（Room v10），备份 JSON 增加 `todoItems`；旧备份缺少该字段时恢复不会清空本机代办。
- 开机 / 应用更新 / 恢复备份后都会重排未完成代办。

---

## 6. 统计页

顶部 SegmentedButton：「专注 / 记账」。

**专注**

- 时间范围：7 天 / 30 天 / 本月；支持上期对比。
- 每日时长趋势（折线/柱状）。
- 应用排行（横向条形）。
- 时段热力图（24 小时 × 7 天）。
- 会话明细列表（分页/按天）。
- 系统回填数据带「系统记录」标签。

**记账**

- 月份选择。
- 收入/支出/结余卡片。
- 分类占比环形图 + 明细。
- 每日趋势。
- 预算进度。

**空状态**：无数据时显示引导，不显示空图表。

---

## 7. 设置

分组：

1. **专注**：监控开关、权限与诊断、心跳、厂商后台引导。
2. **记账**：账户、分类、预算、自动分类规则、导入历史、截图导入（校园卡）、待匹配退款、待确认草稿。
3. **通知**：三个（+1）渠道入口、每日汇总时间与内容、通知监听开关与权限状态、自定义通知解析规则、免扰时段（v2.8.0）。
4. **数据**：JSON 导出、JSON 导入、账单 CSV 导出、清空数据（二次确认）。
5. **外观**：动态取色开关、深色模式（跟随系统/浅色/深色）。
6. **诊断**：测试通知、测试 OCR、测试导入、导出本地日志。
7. **关于**：版本、隐私说明、开源许可、正式名称占位。

---

## 8. 数据设计

### 8.1 Room 表

#### `focus_rule`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK |
| packageName | String | index |
| appLabel | String | |
| thresholdMillis | Long | |
| message | String | |
| repeatIntervalMillis | Long | |
| ackText | String? | |
| closeText | String? | |
| shortLeaveGraceMillis | Long | |
| enabled | Boolean | index |
| createdAt / updatedAt | Long | |
| syncId | String | unique index |

#### `focus_segment`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| ruleId | Long? | index；系统回填可空 |
| packageName | String | index |
| startAt / endAt | Long | index(startAt) |
| durationMillis | Long | |
| source | String | `LOCAL` / `SYSTEM` |
| createdAt | Long | |

#### `focus_daily_usage`

| 列 | 类型 | 约束 |
|---|---|---|
| date | String | `yyyy-MM-dd`，联合主键 |
| packageName | String | 联合主键 |
| totalMillis | Long | |
| source | String | `SYSTEM` |
| updatedAt | Long | |

#### `focus_monthly_agg`

| 列 | 类型 | 约束 |
|---|---|---|
| yearMonth | String | `yyyy-MM`，联合主键 |
| packageName | String | 联合主键 |
| totalMillis | Long | |
| sessionCount | Int | |
| source | String | `LOCAL` / `SYSTEM` / `MIXED` |

#### `book_account`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| name | String | unique |
| type | String | WECHAT/ALIPAY/BANK/CASH/CAMPUS_CARD/CUSTOM |
| icon | String? | |
| sortOrder | Int | |
| archived | Boolean | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

#### `book_category`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| name | String | index(kind, name) |
| kind | String | EXPENSE/INCOME |
| parentId | Long? | index |
| icon / color | String? | |
| sortOrder | Int | |
| builtIn | Boolean | |
| archived | Boolean | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

#### `book_transaction`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| type | String | index |
| amountCents | Long | |
| occurredAt | Long | index |
| accountId | Long? | index |
| categoryId | Long? | index |
| merchant | String | index |
| description | String? | |
| note | String? | |
| source | String | |
| externalId | String? | |
| merchantOrderNo | String? | index |
| dedupKey | String | unique index |
| importBatchId | Long? | index |
| refundOfTransactionId | Long? | index |
| matchStatus | String | index |
| rawJson | String? | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

#### `book_budget`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| scopeType | String | TOTAL/CATEGORY |
| categoryId | Long? | index |
| monthlyLimitCents | Long | |
| enabled | Boolean | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

同一分类只允许一个启用预算；总预算只允许一个。

#### `classification_rule`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| keyword | String | index |
| matchField | String | MERCHANT/DESCRIPTION/BOTH |
| categoryId | Long | index |
| priority | Int | |
| source | String | BUILTIN/USER/LEARNED |
| enabled | Boolean | |
| hitCount | Long | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

#### `import_batch`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| source | String | WECHAT/ALIPAY/SCREENSHOT_OCR |
| fileName | String | |
| fileSha256 | String | index |
| importedAt | Long | |
| totalRows / insertedRows / duplicateRows / invalidRows | Int | |
| status | String | COMPLETED/UNDONE |
| undoneAt | Long? | |

#### `notification_rule`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| name | String | |
| packageName | String | index |
| senderKeyword | String? | 匹配标题/副标题 |
| textKeyword | String? | 匹配正文 |
| amountRegex | String | 默认 `(?:¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)` |
| merchantRegex | String? | |
| typeHint | String | EXPENSE/INCOME/TRANSFER/REFUND/AUTO |
| accountId | Long? | index |
| categoryId | Long? | index |
| priority | Int | |
| source | String | BUILTIN/USER |
| enabled | Boolean | |
| createdAt / updatedAt | Long | |
| syncId | String | unique |

#### `payment_draft`

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| ruleId | Long? | index |
| sourcePackage | String | |
| sender | String? | 通知标题/发送方 |
| amountCents | Long | |
| merchant | String? | |
| typeHint | String | EXPENSE/INCOME/TRANSFER/REFUND |
| occurredAt | Long | |
| rawText | String? | 默认保留 24 小时 |
| status | String | PENDING/CONFIRMED/IGNORED |
| createdAt | Long | |

#### `todo`（v10）

一次性代办，见 5.11。

| 列 | 类型 | 约束 |
|---|---|---|
| id | Long | PK auto |
| title | String | |
| notes | String? | |
| strategy | String | INTERVAL / TIME_POINT / WINDOW |
| startAt | Long | 起始 / 提醒 / 窗口开始时刻 |
| endAt | Long? | 仅 WINDOW |
| intervalCount | Int? | 仅 INTERVAL |
| intervalUnit | String? | HOUR / DAY，仅 INTERVAL |
| notifyMode | String | NORMAL / STRONG |
| completedAt | Long? | 非空即完成，不再提醒 |
| enabled | Boolean | 停用后撤销闹钟与通知 |
| createdAt | Long | |

### 8.2 索引与约束

- `book_transaction.dedupKey` 唯一索引，防止重复导入。
- `focus_rule.packageName` 普通索引，检测时快速匹配。
- `book_transaction(occurredAt, type)` 联合索引，报表查询。
- `book_transaction(importBatchId)` 索引，批次撤销。
- `book_transaction(refundOfTransactionId)` 索引，退款冲减。
- `classification_rule(priority DESC, hitCount DESC)` 查询排序。
- `notification_rule(packageName, enabled, priority)` 联合索引，通知匹配。
- `payment_draft(status, createdAt)` 联合索引，待确认列表。
- 金额、时间统一用 Long；日期字符串仅用于聚合表。
- Room 开启 `exportSchema`，schema JSON 入库；每次加表/改列写迁移测试；开发期不使用 destructive migration 清除用户规则。

### 8.3 DataStore

`settings` Preferences DataStore：

| Key | 类型 | 默认 |
|---|---|---|
| `monitorEnabled` | Boolean | false |
| `statsIncludeOtherApps` | Boolean | true |
| `dynamicColor` | Boolean | true |
| `darkMode` | String | SYSTEM |
| `dailySummaryEnabled` | Boolean | true |
| `dailySummaryHour` / `dailySummaryMinute` | Int | 21 / 0 |
| `summaryIncludeFocus` | Boolean | false |
| `pausedUntil` | Long | 0（0 = 未暂停） |
| `notificationListenerEnabled` | Boolean | false |
| `listenerIncludeIncome` | Boolean | false |
| `rememberZipPassword` | Boolean | false |
| `v1Migrated` | Boolean | false |
| `lastBackupAt` | Long | 0 |

### 8.4 v1 数据迁移

触发：首次启动且 `v1Migrated = false`。

1. 读取旧 SharedPreferences：
   - `focus_reminder_prefs` → `rules`（JSON 数组）。
   - `monitor_state` → `monitor_enabled`。
2. 逐条解析为 `focus_rule`，保留 `id`、`packageName`、`appLabel`、`thresholdMillis`、`message`、`repeatIntervalMillis`、`ackText`、`closeText`、`shortLeaveGraceMillis`。
3. 旧会话状态（`focus_reminder_session`）不迁移，避免跨版本脏计时；迁移完成后清空活动会话。
4. 迁移成功写入 `v1Migrated = true`；失败保留旧数据并记录日志，下次重试。
5. 旧 SharedPreferences 不删除，作为回滚保障。

### 8.5 保留与聚合

- `focus_segment`：保留 365 天。
- 每天凌晨（WorkManager）聚合 1 年前的数据到 `focus_monthly_agg`，再删除明细。
- `focus_daily_usage`：与明细同周期。
- 账单、预算、分类、规则：永久保留。
- `payment_draft`：确认/忽略后保留 30 天，之后清理。
- `import_batch`：永久保留（用于审计与撤销）。

### 8.6 备份 JSON

```json
{
  "schemaVersion": 1,
  "exportedAt": "2026-10-24T12:00:00+08:00",
  "appVersion": "2.5.0",
  "focusRules": [],
  "focusSegments": [],
  "focusDailyUsage": [],
  "focusMonthlyAgg": [],
  "bookAccounts": [],
  "bookCategories": [],
  "bookTransactions": [],
  "bookBudgets": [],
  "notificationRules": [],
  "calendarReminders": [],
  "reminderItems": [],
  "reminderOccurrences": [],
  "todoItems": [],
  "settings": {}
}
```

- 不包含：ZIP 密码、通知原始文本、v1 旧会话状态、OCR 截图原图。
- 导入模式：
  - **替换**：清空业务数据后导入，需二次确认（v1 唯一模式）。
  - **合并**：按 `syncId` / `dedupKey` 去重；冲突 UI 与“较新”判定放到后续版本，避免覆盖手改。
- 导入前校验 `schemaVersion`；不兼容时提示升级 App。
- 手动导出默认同时生成 JSON 全量 + 账单 CSV；设置中可只导出其一。
- 备份为明文 JSON，界面提示「包含账单隐私，请妥善保管」；加密备份列为后续增强。

### 8.7 账单 CSV 导出

- UTF-8 with BOM，Excel 直接打开不乱码。
- 列：日期时间、类型、金额(元)、分类、账户、商户、说明、备注、来源、交易单号。
- 退款行标注「退款（冲抵：原交易时间/商户）」。
- 转账行标注「不计收支」。

---

## 9. 架构与技术选型

### 9.1 工程结构

单模块 `:app`，内部按功能分包：

```text
com.example.focusreminder
├─ core/
│  ├─ database/        # Room 实体、DAO、迁移
│  ├─ datastore/       # 设置
│  ├─ di/              # AppContainer（手动依赖注入）
│  ├─ model/           # 共享枚举/领域模型
│  ├─ util/            # 时间、金额、编码、哈希
│  └─ ui/              # 主题、通用组件
├─ focus/
│  ├─ data/            # 规则仓库、会话状态
│  ├─ service/         # 无障碍、闹钟、心跳
│  ├─ stats/           # 统计聚合
│  └─ ui/              # 专注首页、规则编辑、权限页
├─ bookkeeping/
│  ├─ data/            # 账户/分类/交易/预算仓库
│  ├─ import/          # 文件识别、解析、去重、批次
│  ├─ notify/          # 通知监听、草稿
│  ├─ report/          # 报表计算
│  └─ ui/              # 记账首页、导入、预算、分类
├─ stats/              # 合并统计页
├─ settings/           # 设置、备份、关于
└─ MainActivity.kt     # Compose 入口
```

### 9.2 分层

- **UI**：Compose Screen + ViewModel + `StateFlow<UiState>`。
- **Domain**：UseCase（导入、预算汇总、退款匹配、统计聚合）。
- **Data**：Repository + Room DAO + DataStore。
- **Service**：AccessibilityService、NotificationListenerService、BroadcastReceiver、Worker。
- **DI**：`AppContainer` 在 `Application` 中初始化，ViewModel 通过工厂获取；不引入 Hilt，减少构建复杂度。

### 9.3 依赖

| 用途 | 库 |
|---|---|
| UI | Compose BOM 2026.09.00、Material 3、Navigation Compose、Lifecycle ViewModel Compose |
| 数据库 | Room 2.8.5 + KSP 2.2.10-2.0.2 |
| 设置 | DataStore Preferences |
| 密码存储 | androidx.security:security-crypto（EncryptedSharedPreferences） |
| 后台任务 | WorkManager |
| ZIP | zip4j（支持密码） |
| CSV | kotlin-csv |
| XLSX | fastexcel（只读轻量） |
| 编码检测 | 自研 UTF-8/GBK 探测（先严格解码，失败回退 GBK） |
| OCR | com.google.mlkit:text-recognition-chinese（bundled，离线） |
| 时间 | java.time + core library desugaring（minSdk 24） |
| 图表 | Compose Canvas 自绘（折线、柱状、环形、热力图） |
| 测试 | JUnit、Truth、Robolectric、Room in-memory、Compose UI Test |

### 9.4 工具链与 SDK（阶段 0 已锁定）

- Gradle 9.8.2、AGP 9.4.1、JDK 25（Android Studio 自带 JBR）。
- AGP 9 内置 Kotlin 2.2.10；Compose 编译器插件 2.2.10。
- `compileSdk = 37`、`targetSdk = 37`、`minSdk = 24`（Navigation 2.10.2 要求 ≥ 24）。
- Java 17（源码/字节码目标）。
- Compose BOM 2026.09.00（runtime/ui 1.12.1、material3 1.4.0）。
- Room 2.8.5 + KSP 2.2.10-2.0.2。
- 已开启 core library desugaring（desugar_jdk_libs 2.1.5）。
- KSP 与 AGP 9 内置 Kotlin 共存需要 `android.disallowKotlinSourceSets=false`；后续升级 AGP 时复查。

### 9.5 Manifest 权限

保留：

- `POST_NOTIFICATIONS`
- `PACKAGE_USAGE_STATS`（特殊权限，需系统设置授予）
- `RECEIVE_BOOT_COMPLETED`
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
- 无障碍服务声明（`BIND_ACCESSIBILITY_SERVICE`）
- 通知监听服务声明（`BIND_NOTIFICATION_LISTENER_SERVICE`）

移除：

- `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`
- `QUERY_ALL_PACKAGES`
- `MonitorService`、`MonitorWorker` 的组件声明及相关 intent-filter

不申请：

- `INTERNET`
- 精确闹钟权限
- 存储读写权限（SAF / Photo Picker 不需要）

OCR 使用 bundled 离线模型，不依赖网络或 Google Play 服务。

### 9.6 后台任务

- 每日汇总：WorkManager 周期任务，21:00 本地时间；修改时间后重排；通知带「记一笔」「导入账单」动作。
- 健康检查：AlarmManager 周期性检查心跳；监控开启且心跳超过 70 秒时发 `monitor_health` 通知；不做 UsageStats 自动检测。
- 月度聚合/清理：WorkManager 周期任务，每天一次。
- 系统回填：首次进入统计页或每天一次，查询 UsageStats 最近 30 天。
- 开机：`StartupReceiver` 只恢复监控开关状态与心跳标记；若监控开启则重排健康检查闹钟；不启动设置页、不弹 Activity。WorkManager 自身持久化。

---

## 10. 通知设计

### 10.1 渠道

| 渠道 ID | 名称 | 重要性 | 用途 |
|---|---|---|---|
| `focus_alert` | 专注提醒 | HIGH | 专注超阈值提醒 |
| `book_budget` | 预算超支 | DEFAULT | 预留：未来即时超支提醒；v1 基本不发 |
| `daily_summary` | 每日汇总/记账提醒 | DEFAULT | 每天 21:00 记账/预算汇总 + 记一笔/导入 |
| `book_draft` | 记账草稿 | LOW | 通知监听生成的待确认支付 |
| `monitor_health` | 检测健康 | DEFAULT | 无障碍/心跳异常告警 |
| `reminder_alert` | 定时提醒 | HIGH | 通用提醒；响铃+震动，直到完成/延后/跳过 |
| `todo_normal` | 代办提醒 | HIGH | 普通代办到点提醒，可划掉 |
| `todo_strong` | 代办强提醒 | HIGH | 强提醒代办与时间段常驻通知，不可划掉 |

> 说明：访谈时确认「三个渠道」。实现中依次增加了 `book_draft`、`monitor_health`、`reminder_alert` 以及 `todo_normal`/`todo_strong`，当前为 8 个渠道。健康告警独立成渠道，避免用户关闭专注提醒后错过「检测已停止」。

### 10.2 通知 ID 与 PendingIntent

- 专注提醒：`rule.id`；动作 PendingIntent requestCode 用 `rule.id` 与 `rule.id + 1000`，避免冲突；通知默认常驻，可划掉模式使用 `snoozeUntil` 延后。
- 日历提醒：`10000 + reminderId % 9000`。
- 通用提醒：`30000 + reminderId % 9000`。
- 代办：强提醒 `40000 + id % 999`、普通 `41000 + id % 999`、时间段常驻 `42000 + id % 999`。
  - 进入 APP 清理强提醒时包含 40000 段，不包含 41000 / 42000 段；时间段常驻必须留到窗口结束。
- 每日汇总：固定 ID `10001`。
- 草稿提醒：固定 ID `10002`，或按草稿 id。
- 健康告警：固定 ID `10003`；心跳恢复后取消。
- 点击通知：
  - 专注提醒 → `focus`。
  - 通用提醒 → `calendar`，并定位到提醒日期。
  - 每日汇总 → `bookkeeping`；动作「记一笔」→ `bookkeeping/transaction/new`，「导入账单」→ `bookkeeping/import`。
  - 草稿 → `bookkeeping/drafts` 或直接打开确认页。
  - 健康告警 → `focus/permissions`。

### 10.3 每日汇总内容

默认模板：

```text
今日支出 ¥123.45，收入 ¥0.00
预算：¥1234 / ¥3000（41%）
超支分类：餐饮（112%）
待匹配退款：1 笔
[记一笔] [导入账单]
```

锁屏 public version 只显示「今日记账汇总已生成，解锁查看」，不显示金额；解锁后显示完整内容。

可选追加：

```text
专注：2 小时 15 分，提醒 3 次
```

---

## 11. 隐私与安全

- 不申请 `INTERNET`，无网络请求、无统计 SDK、无广告。
- 账单、通知、使用记录全部存本地。
- 通知监听只处理微信/支付宝支付类通知，只保留必要字段；可在设置中关闭。
- ZIP 密码可选保存到 `EncryptedSharedPreferences`，可一键清除；不写入日志、不进备份。
- 备份 JSON 为明文，导出时明确提示隐私风险。
- 卸载 App 会删除本地数据库；引导用户定期导出备份。
- 上架前需补：隐私政策、无障碍/通知使用权用途说明、数据安全表单。

---

## 12. 测试策略

### 12.1 单元测试（JVM）

- 计时算法：enter/pause/reset、短离开续算、长离开清零、多规则独立、确认后清零。
- 导入解析：
  - 微信 CSV（UTF-8/GBK、带说明行、¥ 符号、引号逗号）。
  - 支付宝 CSV（GBK、12/13 列、前导说明行）。
  - ZIP（有密码/无密码）、XLSX。
  - 无效行、关闭交易、退款、转账、不计收支。
- 去重：单号去重、复合键去重、跨文件重叠。
- 退款匹配：单号匹配、商户+金额+时间匹配、未匹配、人工关联。
- 自动分类：优先级、学习规则、归一化。
- 通知解析：发送方关键词、金额正则、类型映射、规则优先级、2 分钟去重、Campus Services 消费/充值/退款样例。
- 通知 ID 映射：多条规则同时提醒时通知/按钮不串号。
- 健康告警：心跳超过 70 秒发通知，心跳恢复后自动取消；快捷暂停期间不告警。
- 快捷暂停：暂停期间不累计、不提醒，到时间自动恢复。
- 每日汇总：带「记一笔」「导入账单」动作；锁屏 public version 不显示金额。
- 周/月对比：报表环比计算正确。
- OCR 文本解析：商户、金额（`-17元`/`¥12.50`/`+100元`）、流水号、交易时间、消费/充值/退款类型；流水号去重。
- 预算：总预算、分类预算、退款冲减、跨月。
- 备份：JSON 导出/导入 round-trip、替换模式；合并/冲突后续再加。
- v1 迁移：旧 JSON → Room；重复 package 规则一条启用、其余停用。

### 12.2 数据库测试

- Room in-memory：DAO 查询、唯一索引、级联关系。
- 迁移测试：v1 → v2 规则迁移；Room schema 版本升级。

### 12.3 UI 测试（可选）

- Compose 测试：规则编辑、导入向导、预算设置。
- 重点覆盖状态切换与错误提示。

### 12.4 手工测试矩阵

- Android 版本：7 / 10 / 13 / 14 / 15；阶段 0 已在 API 37 模拟器验证 Compose 壳与 v1 界面。
- 厂商：OPPO、vivo、小米、华为/荣耀、原生 Android。
- 场景：
  - 无障碍开启/关闭/假死。
  - 电池优化开启/关闭。
  - 屏幕熄灭、解锁、通知栏、输入法。
  - 分屏/自由窗口下的前台判定。
  - 两条规则同时提醒，通知与按钮不串号。
  - 重复规则迁移后只有一条启用。
  - 开机后不弹无障碍设置页。
  - 多规则切换、短离开、长离开。
  - 通知按钮确认、回桌面。
  - 微信/支付宝真实账单导入（含加密 ZIP）。
  - 分享校园卡截图导入（OCR）。
  - 通知监听生成草稿。
  - 自定义通知规则：模拟 Campus Services 的消费/充值/退款通知。
  - 每日汇总 21:00。
  - 备份导出/导入、覆盖安装迁移。

---

## 13. 版本、签名与发布

### 13.1 版本号

- 当前：`versionCode = 53` / `versionName = "2.9.27"`（随每版递增，以 `build.gradle.kts` 为准）。
- 进位规则（2026-12-13 用户定稿，全文见 AGENTS.md「版本号规则」）：X.Y.Z 三段——X=代
  （重写才动）、Y=里程碑（模块级新特性 +1 且 Z 归 0）、Z=修订（修复/文字）；一包一号：
  每次发版 versionCode +1 且版本名必变。

### 13.2 包名与升级

- 保留 `applicationId = "com.example.focusreminder"`，以支持覆盖安装和旧数据迁移。
- 覆盖安装要求签名一致：
  - 当前 debug keystore：`C:\Users\admin\.android\debug.keystore`。
  - 若旧 APK 由本机 debug 构建签名，可直接覆盖。
  - 若签名不同，只能卸载（会丢旧数据）或用旧签名重签。
- 建议后续创建固定 release keystore，避免换机/重装后签名不一致。

### 13.3 上架说明

- `com.example.*` 不能上架 Google Play。
- 上架时需：
  1. 换正式唯一包名（作为新应用安装）。
  2. 用 JSON 备份迁移数据。
  3. 补隐私政策、无障碍/通知使用权说明。
  4. 评估 Play 对无障碍与通知监听的政策要求。
- 因此 v2 的包名策略是「自用优先，上架时迁移」。

---

## 14. 风险与开放问题

| 风险 | 影响 | 缓解 |
|---|---|---|
| 微信/支付宝账单格式随版本变化 | 导入失败 | 按标记+列名解析；预览报错；保留 fixtures；手动切换来源/编码 |
| XLSX 实际格式差异 | 解析失败 | fastexcel + 真实样本测试；失败时提示另存 CSV |
| ZIP 密码规则不固定 | 用户无法解压 | 手动输入 + 可选记住；提供重新导出引导 |
| 通知监听漏记/误记 | 记账不准 | 只生成草稿，手动确认；2 分钟去重；可关闭 |
| OCR 识别错误/页面改版 | 校园卡流水不准 | 所有字段可编辑；识别失败转手动；不依赖页面结构 |
| 息屏后 UsageStats 仍报前台 | 专注时长虚增 | 每次 tick 检查 `PowerManager.isInteractive`；息屏立即 pause |
| 通知 ID 截断碰撞 | 通知/按钮串规则 | 独立 Int 通知 ID 映射与单元测试 |
| 开机广播启动 Activity | 开机弹设置页/被系统拦截 | 只恢复状态，不启动界面 |
| Room schema 演进 | 升级崩溃或清库 | `exportSchema` + 迁移测试；禁用 destructive migration |
| 重复规则迁移 | 计时/统计双算 | 一应用一条唯一约束；迁移时其余转停用并提示 |
| 厂商冻结后台 | 专注计时中断 | 保留无障碍+AlarmManager+心跳；厂商引导 |
| Android 14/15 权限收紧 | 无障碍/通知监听不可用 | 自用侧载优先；上架前专项评估 |
| 30 秒 AlarmManager 耗电 | 电池消耗 | 实测；必要时把兜底间隔调到 60 秒 |
| Compose 迁移风险 | UI 回归 | 阶段 0 先搭壳；检测内核不动；逐页替换 |
| AGP 9 内置 Kotlin 与 KSP 的 source set 冲突 | 编译失败 | 已用 `android.disallowKotlinSourceSets=false` 验证；升级 AGP 时复查 |
| 退款匹配歧义 | 报表不准 | 待匹配列表 + 人工关联 + 无原单退款选项 |
| 明文备份泄露 | 隐私 | 导出提示；后续加密备份 |
| 覆盖安装签名不一致 | 旧数据丢失 | 发布前固定签名；先导出备份 |

**开放问题（不阻塞开发）**

1. 正式应用名称与图标（暂用 FocusBook 代号）。
2. 应用锁/加密备份：本次不做，列为后续增强。
3. 是否在后续版本加入即时预算超支提醒（启用 `book_budget` 渠道）。
4. 是否支持多账本/账号（数据模型已预留 `syncId`）。
5. 「西湖大学 Campus Services」是否提供账单导出/邮件账单；若提供，优先改用文件导入而不是通知解析。
6. 需要一条真实的服务号消费通知样本（标题+正文）用于规则测试与 fixtures。
7. OCR 多笔/列表页识别（v1 一张截图只识别一笔）。
8. ML Kit 中文模型带来的 APK 体积增量需实测。
9. `android.disallowKotlinSourceSets=false` 是兼容开关，后续 AGP 版本可能移除；阶段 6 前复查。
10. 全量应用选择器（`<queries>` + 搜索）列为后续增强。
11. 周报/月报、环比、分账/报销/标签/票据附件列为后续版本。
12. P1 backlog（阶段 1 不修）：事件节流、心跳写盘节流、`canRetrieveWindowContent` 收紧、2 秒 `notifyDataSetChanged`、`goHome` 静默失败、删除规则会话残留。
13. 快捷暂停、健康告警、每日记账提醒、周/月对比、诊断页、锁屏隐藏金额已纳入 v1。

---

## 附录 A：v1 → v2 功能映射

| v1 功能 | v2 处理 |
|---|---|
| 规则增删改 | 保留，迁移到 Room |
| 停留阈值/提醒内容/重复间隔 | 保留 |
| 自定义通知按钮 | 保留 |
| 短离开宽限续算 | 保留 |
| 无障碍检测 + 5s/30s/AlarmManager | 保留 |
| UsageStats 兜底 | 保留 |
| 心跳/重新激活/厂商引导 | 保留并重做 UI |
| 最近应用选择器 | 保留 |
| 开始/停止监控 | 保留 |
| 开机恢复 | 保留 |
| 规则进度条 | 保留 |
| `MonitorService` | 删除 |
| `MonitorWorker` | 删除（每日汇总改用新的 Worker） |
| `QUERY_ALL_PACKAGES` | 删除 |
| 前台服务权限 | 删除 |
| 旧 README | 由本文档 + PLAN.md 取代 |
| 无统计 | 新增专注统计 |
| 无记账 | 新增记账模块 |
