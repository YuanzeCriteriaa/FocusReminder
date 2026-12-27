# 时账 FocusReminder（v2.19.0）

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](./LICENSE)

本地优先的 Android 个人时间与生活管理应用，基于 Jetpack Compose + Material 3 构建，整合**应用监控 + 专注计时 + 记账 + 日历/课表/待办/作业 + 统计 + 独立 AI 助手**。

无需账号，无自有云端服务器，所有业务数据默认保存在本机 Room 数据库（DB v22）。仅在用户主动配置并使用 **Canvas 课程作业导入** 或 **自定义 AI 助手** 时发起网络请求。

---

## 核心功能

### 1. 六大主模块（底栏支持显示 / 隐藏 / 静默三态与拖动排序）

- **监控**：按应用设置停留阈值，超时先提醒，宽限结束仍停留则弹出全屏遮罩；支持预设切换、跨应用规则、每日违规计数，以及基于 ICS 课表的**课表联动上课监控**。
- **专注**：双系统并行，覆盖日常养成与深度任务：
  - **专注链**：单条活跃链（支持结链/放弃归档与只读查看）、最多 4 层树状导图（折叠小窗 2D 平移双击归位 + 全屏双指缩放与全景适应）、叶子内嵌步骤清单（半自动完成提示、计时中勾选/新增、拆子保留只读步骤与耗时）、隐藏已完成整支联动、就位确认交接棒回显与回想顺位推进；主链 `#N` / 预约链 `#A` 与「下必为例」严格纪律改为可选（默认关闭，仅约束单节，不清空已完成节点）。
  - **每日打卡**：连胜火焰、本周 7 天点阵、按每 5 分钟拆分的分格进度条、多打卡项管理。
  - **低门槛与心流辅助**：5 分钟侦查任务（默认 5 分，可调 1–15 分，不加主链不触发裁决，完成后支持快捷建子/加步骤）、番茄钟/正计时、无障碍自动暂停（独立白名单 / 复用监控黑名单，15 秒宽限回溯）、绑定日程/截止/待办/作业、一句话回想与连续同主题切科提示、手动补录。单击顶栏「专注」标题可打开隐藏用法速查。
- **记账**：账户、分类、手动流水、预算与月度报表；支持微信/支付宝账单 CSV/XLSX/ZIP 导入、去重、退款匹配、批次撤销、自动分类；支持通知监听生成支付草稿、校园卡截图 OCR；支持为流水添加**图片/视频附件**（每笔最多 9 个，随 ZIP 备份完整导出与恢复）。
- **日历**：整合自建日程、截止、通用提醒、一次性待办、**Outlook ICS 课表**与 **Canvas 课程作业**（支持手动导入与昼间每小时自动导入，23:00–8:00 夜间跳过）；支持日/周/月视图与搜索，待办/截止/作业可一键「安排到日历」，日程/截止/待办/作业编辑弹窗支持「去专注」预填直达；内置 **Wakeup 风格强提醒大卡与闹钟流 TTS 语音播报**（支持逐条选色与按名称管理）及分类型通知规则总开关。
- **统计**：监控趋势、应用排行、时段分布、会话明细；记账收支与分类报表；专注统计汇总。所有统计模块均采用可折叠卡片展示摘要。
- **设置**：权限与保活、页面显示三态与排序、强拦截参数、强提醒与 TTS 模板、免扰时段、AI 助手配置、Canvas 导入、JSON/ZIP 备份恢复、诊断与内置**验收助手**（更新自检、一键验收、版本清单导出）。

### 2. 全屏 AI 助手（各 Tab 顶栏 `✨`）

- 支持自定义 OpenAI 兼容接口（Base URL / API Key / Model）与 200 字个人习惯备注。
- 独立全屏流式对话页，支持 Markdown 排版、历史会话抽屉、未确认提案角标、上下文模块/参考日期切换，以及退出页面后后台不断流生成。
- **多图识别（最多 3 张）双模切换**：支持视觉模型直传（上传压缩原图）与本地离线 OCR（ML Kit 中文识别后纯文本发送）。
- **安全提案闭环**：基于本地上下文快照与 `<user_data>` 防注入隔离，生成结构化待确认提案卡片（支持勾选、单行微调、事务写入、4 秒撤销回滚与「去查看」跳转），目前支持：
  - 记账（新增/修改）
  - 日程（新增/修改，含 ICS 课表与自建日程撞车检测）
  - 待办（新增/修改）
  - 专注（补录记录、打卡项增改、专注链常规设置修改、准备专注预填跳转；严格禁止 AI 修改 `#N`/`#A` 计数、绕过裁决或直接删除数据）

### 3. 桌面小组件（Glance）

- 快捷打卡、今日课表与安排、今日摘要 3 款桌面小组件，随本地数据变化自动去抖刷新。

---

## 权限说明

| 权限 | 用途 |
|---|---|
| 无障碍服务 | 检测目标应用前台停留（监控拦截与专注自动暂停） |
| 通知权限 | 专注计时、强提醒大卡、日历、提醒、待办、每日汇总等通知 |
| 精确闹钟 | 计时到点、课表联动、强提醒与待办准点触发；未授权时降级 |
| 通知监听 | 从微信/支付宝支付通知生成记账草稿（可选） |
| 相机 | 记账附件拍照与 AI 助手拍照识图（可选；相册走系统照片选择器） |
| 网络访问 | 仅用于 Canvas 课程作业导入与用户自行配置的 AI 助手接口 |
| 使用情况访问 | 辅助应用使用统计与监控检测 |
| 前台服务（媒体播放） | 强提醒闹钟流 TTS 语音播报兜底，播完自动停止 |
| 电池优化白名单 | 减少后台检测与定时任务被系统冻结（建议开启） |
| 开机广播 | 重启后恢复监控、提醒、专注计时与强提醒闹钟链 |

---

## 技术栈与构建

- **工具链**：AGP `9.4.1` · Gradle `9.8.2` · Kotlin `2.2.10` · JDK `17` 字节码目标
- **SDK**：`compileSdk 37` · `targetSdk 37` · `minSdk 24`
- **主要依赖**：Jetpack Compose (BOM `2026.09.00`) · Material 3 · Room `2.8.5` · WorkManager `2.12.0` · Glance `1.2.0` · OkHttp `4.12.0` · ML Kit 中文离线 OCR · biweekly · zip4j

```bash
# 运行全部单元测试
JAVA_HOME="D:/Android Studio/jbr" ./gradlew :app:testDebugUnitTest

# 构建 Debug APK
JAVA_HOME="D:/Android Studio/jbr" ./gradlew :app:assembleDebug

# 覆盖安装到真机（覆装后需在系统设置重开无障碍服务）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 隐私与数据

- **无自有服务器**：所有联网请求均直连用户自行填写的第三方 OpenAI 兼容接口或 Canvas API 地址。
- **明文备份**：导出的 JSON / ZIP 备份包含账单、日程与专注记录（ZIP 另含记账附件），请妥善保管；AI 会话记录与聊天图片存放在应用私有目录，暂未纳入备份 ZIP。
- **本地解析**：通知监听仅在本地提取支付草稿；离线 OCR 完全在本机执行，不上传原图。
- **卸载提示**：卸载应用会清除本地数据库与私有文件，请提前导出备份。

---

## 项目文档

- [DESIGN.md](DESIGN.md)：产品与功能设计
- [PLAN.md](PLAN.md)：分阶段实施计划
- [HANDOFF.md](HANDOFF.md)：版本变更记录、设计决策与交接笔记
- [AGENTS.md](AGENTS.md)：仓库开发与协作规范

---

## 开源协议与品牌声明 / License & Branding

Copyright (C) 2026 YuanzeCriteriaa

### 源代码协议

本项目 **FocusReminder（时账）** 的源代码基于 [GNU 通用公共许可证 v3.0（GPL-3.0）](./LICENSE) 开源。

你可以自由地运行、研究、分享和修改本项目的源代码；但如果你分发本软件的修改版本，或将本项目代码集成到其他项目中发布，**必须遵守以下核心要求**：

- **相同方式开源**：衍生作品的完整源代码必须同样以 GPL-3.0 协议公开；
- **保留声明**：保留原作者的版权声明、协议文本及显著修改说明；
- **无担保声明**：本软件按「原样」提供，不附带任何明示或暗示的担保。

完整条款请参阅仓库根目录的 [LICENSE](./LICENSE) 文件。

### 名称、图标与品牌资产（保留所有权利）

**上述 GPL-3.0 协议仅适用于源代码，不授予任何商标权或品牌使用权。**

以下内容均保留所有权利（All Rights Reserved），归原作者所有：

- 项目名称 **「FocusReminder」**、**「时账」** 及相关标识性称呼；
- 应用图标（App Icon）、Logo 及启动页/宣传视觉素材（例如 `app/src/main/res/mipmap-*/ic_launcher*` 与相关品牌矢量资源）。

如果你基于本项目创建了修改版、衍生版或非官方构建（Fork / Unofficial Build）并对外发布，**请务必**：

1. 更换应用名称、应用图标及品牌视觉素材；
2. 更改 Android 包名（`applicationId`），避免与官方版本冲突；
3. 明确标注其为非官方衍生版本，不得暗示获得原作者背书或冒充官方版本。

> 注：仅用于个人学习、本地自编译未修改源码，或在介绍、评测、致谢中合理引用本项目名称与图标的，不受上述限制。

### Source Code & Branding (English)

The source code of **FocusReminder (时账)** is licensed under the [GNU General Public License v3.0 (GPL-3.0)](./LICENSE). If you distribute modified versions or incorporate this code into another project, you must disclose the complete corresponding source code under GPL-3.0, preserve notices, and state significant changes.

Trademarks and brand assets (**"FocusReminder"**, **"时账"**, app icons, logos, and promotional artwork) are **All Rights Reserved** and not licensed under GPL-3.0. Unofficial forks or builds must replace branding assets, change the Android `applicationId`, and clearly disclaim affiliation or endorsement.
