# HANDOFF — v2.8.1（2026-11-09 暂停）

## 状态

- **基线提交**：`f09c69c` — v2.8.0「任务→截止、一次性代办、免打扰时段」。
- **当前工作区**：v2.8.1 修复**未提交**（versionCode 21 / versionName 2.8.1），24 个文件改动。
- **真机**：OPPO 已覆盖安装 2.8.1（code 21），数据完整；免扰时段已恢复为关闭。
- **构建/测试**：最后一次 `testDebugUnitTest assembleDebug` 通过；此后又改了一处
  `TodoEditorDialog` 删除后关闭弹窗，**尚未重新构建/安装**。
- 详细修改与验证证据见根目录 `V2.8.1-CHANGE-REPORT.md`。

## 本版本做了什么

- 修复免扰时段按 UTC 计算（改为设备本地时区），并补 Asia/Shanghai 回归测试。
- 备份 JSON 增加 `todoItems`；旧备份缺字段时不清空本机代办；恢复后重排代办。
- 开机 / 应用更新后重排代办闹钟。
- 已停用代办新增「已停用」区块与「启用」入口；编辑停用代办不会再发通知。
- 时间段代办：进入 APP 不再被强提醒清理撤掉（独立 42xxx ID 段），窗口结束自动撤除；
  免扰顺延越过窗口结束时不再补发。
- 普通代办通知点击后自动清除；编辑器拒绝已过去的时间点和已结束的窗口。
- 搜索覆盖代办；补全「任务→截止」遗漏（设置诊断/备份说明/搜索副标题/渠道描述）。
- 免扰配置修改后立即重排已有闹钟；免扰说明不再声称会延迟专注通知。
- 移除代办模块临时诊断日志；DESIGN/PLAN/README 已更新到 v2.8.1。

## 已定的关键决策

- 时间段代办使用独立通知 ID 段（42xxx），**不**纳入「进入 APP 清理强提醒」。
- 旧备份没有 `todoItems` 字段时，恢复**不删除**本机代办（避免旧备份误清空）。
- 免扰时段只覆盖日历日程提醒、截止提醒、通用提醒、代办；不覆盖专注提醒/遮罩。
- 免扰时区显式按 `ZoneId.systemDefault()` 解释；纯函数测试传固定 Asia/Shanghai。

## 踩过的坑

- 原 `QuietHours` 用 `epochMillis / 60000 % 1440`，得到的是 UTC 分钟数；在 UTC+8
  会把 23:00–07:00 实际落到本地 07:00–15:00，测试因按 UTC 天锚定而全绿。
- OPPO 的闹钟对齐会给 `setExactAndAllowWhileIdle` 加最长约 40 分钟的 window；
  dumpsys 里 `origWhen` 正确不代表准点触发，真机验证要预留批处理时间。
- 真机截图在会话里被缩放/裁切，`input tap` 坐标不能按显示尺寸直接换算；
  用 `wm size` + 截图像素定位（PowerShell 找色块）最可靠。
- 代办编辑器原来的「删除」只删数据、不关闭弹窗，看起来像没生效；已改为删除后
  `onDismiss()`，但该改动未进当前安装包。

## 下次继续（按顺序）

1. 重新构建并安装，确认删除代办后弹窗关闭：
   ```bash
   JAVA_HOME="D:/Android Studio/jbr" ./gradlew testDebugUnitTest assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. 检查 02:35 创建的 `PointTest`（按时间点、普通通知）是否已发通知、是否
   `AUTO_CANCEL`；确认后删除该测试代办。
3. 如需补验：备份 JSON 导出后检查 `todoItems`；关闭系统「睡眠/免打扰」后复测
   普通代办的声音/震动（当前系统免打扰到 06:50）。
4. 通过后提交 v2.8.1、打 tag（建议 `v2.8.1-todo-quiet-fixes`），更新
   `phase-10-todos-quiet-hours` 记忆并写 checkpoint。
5. 之后进入阶段 6：测试矩阵、性能/耗电、release 签名 APK。

## 真机断点数据（2026-11-09 02:35）

- 版本 2.8.1（code 21）；时区 Asia/Shanghai；系统 DND「睡眠」到 06:50。
- 活跃代办：TestTodo2、TestTodo3（均间隔 1 小时，下一次 03:00）。
- 测试代办：PointTest（02:35 时间点、普通通知），待确认结果后删除。
- 免扰时段：关闭（已恢复会话开始前的状态）。
- 已删除测试代办 WinTest（窗口 02:10–02:15，验证通过）。
