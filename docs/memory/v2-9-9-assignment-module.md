---
name: v2-9-9-assignment-module
description: v2.9.9 独立作业模块（与提醒并列/汇总常驻/Canvas 导入改落作业表）已实现+提交 336c76c，待装机验收
metadata:
  node_type: memory
  type: project
  originSessionId: sess_e0b74fa3-16d0-4618-ad98-9a1bd1c8e78b
---

v2.9.9「独立作业模块」（2026-11-16，`336c76c`+修复 `ca55b7b`，code 35）：作业从代办升级为与提醒并列的独立模块。**装机验收 7.5/8 通过**（方式 A，详见 HANDOFF）：迁移✅/汇总常驻✅（改 BigTextStyle 折行+不限行数+课名缩短）/闹钟✅/勾选✅/划掉重发✅/到点强提醒 logcat 实锤✅/再导入对账✅；**剩旧备份恢复**（有覆盖数据风险，并入下次备份演练）。

**坑**：迁移里建了实体未声明的索引 → Room schema 校验失败回滚 → 启动崩溃；迁移不得建实体未声明的索引。

设计定稿（grilling 三问）：
- **一条汇总常驻**（id 200_001，channel assignment_persistent LOW，InboxStyle 展开逐行作业名+截止，划掉经 StickyRepost 重发，进 APP 不撤）；不每条作业一挂。
- **截止到点**：撤常驻+弹一次强提醒（id 200_100+，channel assignment_due HIGH，登记 isStrongReminderId 进 APP 清理），标「已过期」保留可补勾；汇总口径=未完成且未过期（过期不回常驻防霸屏）。
- 旧 7 条 canvas 代办由 MIGRATION_14_15 自动迁入（完成状态保留）。

结构：`assignment/` 五件套（Logic 纯函数/Repository/Notification/Receiver/EditorDialog）；日历页作业区块+总览第五段+新建菜单第五项；Canvas 导入（[[v2-9-8-canvas-import]]）落库目标改 assignmentRepository。
