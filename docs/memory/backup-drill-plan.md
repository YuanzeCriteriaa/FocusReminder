---
name: backup-drill-plan
description: 备份真机演练 A-D 已于 2026-11-13 全过；两个遗留发现（CSV 乱码、恢复僵尸闹钟）已于 v2.9.3（e3c1add）修复，待真机复验
metadata:
  node_type: memory
  type: project
  originSessionId: sess_02d11523-2d82-4e5a-86f1-bc90879c27c9
---

备份真机演练方案（2026-11-11 备好）。**✅ 2026-11-13 傍晚已全过**（会话代操作，OPPO）：
A 导出校验 / D 建 DrillTest→B 恢复覆盖回滚 / C1 schemaVersion=2 拒绝 / C2 缺 todoItems 代办保留。
流式 ZIP 导出实测顺带闭环。细节见 HANDOFF 顶部小节。

**遗留两个发现 → ✅ v2.9.3 已修（2026-11-14，`e3c1add`，code 26，构建+单测过，待真机复验）**：
1. ZIP 内 CSV 条目名乱码 → `writeBackupZip` 条目名改 ASCII `transactions.csv`。
2. 恢复不取消被删代办的旧闹钟 → `TodoRepository.cancelRuntimeForMissing(oldIds)` +
   `SettingsViewModel.restoreBackup` 恢复前快照全部代办 id、恢复后补撤。
   复验：导出 ZIP 条目名不乱码；恢复后 dumpsys alarm 无已删代办闹钟。

**How to apply:** 下次再跑备份相关验收时先看 HANDOFF 记录；OPPO SAF 选择器要先进目录
才有预填文件名，搜索不索引 adb push 的新文件；uiautomator dump 坐标=真实像素，
截图 Read 显示 910 宽需 ×1.187 换算。

## 代码路径结论（Explore 已核实，勿重查）

- 导出：SettingsScreen「数据与备份」卡（SettingsScreen.kt:268-306），SAF CreateDocument，ZIP=JSON+流水CSV；JSON 含全部表 + todoItems，schemaVersion 必须=1（BackupRepository.kt SCHEMA_VERSION）。
- 恢复：「从 JSON 恢复（覆盖当前数据）」，OpenDocument + 确认对话框，单事务 deleteAll+插入（BackupRepository.kt:154-234）；缺 todoItems=null 时跳过代办表（不误清空）。
- 恢复后重排链：SettingsViewModel.restoreBackup → focusRuleRepository.refresh → 两个 ensureSeeded → calendarRepository.rescheduleAll → reminderRepository.rescheduleAll → todoRepository.rescheduleAll。无单元测试、无恢复日志、无 Downloads 辅助。
- 权限：无需存储权限（纯 SAF）。

## 演练方案

- A 安全备份：导出 JSON+CSV → adb pull → 校验 schemaVersion/表数/todoItems。
- B 同份恢复：恢复后验 Toast 计数、数据完好、dumpsys alarm 三类闹钟重排。
- C1：改 schemaVersion=2 → 应拒恢复且数据不动；C2：删 todoItems 字段 → 代办保留。
- D 回滚：恢复前造测试代办 → 恢复后应被覆盖消失。
- 分工：用户点真机、会话截图验证（用户 2026-11-11 选定）。

**How to apply:** 开跑前先确认无专注会话（dumpsys alarm 见 HealthCheck 重复闹钟 + 遮罩盖前台 App 即会话进行中）；adb 在 D:\Sdk\platform-tools\adb.exe，坐标换算见 [[android-build-environment]]。
