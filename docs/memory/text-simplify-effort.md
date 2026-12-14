---
name: text-simplify-effort
description: 2026-12-09~11 页面文字简化工程全部完成：8 簇 1454 条复核回改（9 笔提交）+ 发版 v2.9.20/code 46（63d2f50，v46 验收节+测试同步，单测 130 过）；待用户装机验收
metadata:
  node_type: memory
  type: project
  originSessionId: sess_65cab223-982d-49b8-84e9-0200ce7280f9
---

「简化页面文字」工程状态（2026-12-09）：

**产出：** `docs/text-audit/` 八份清单共 1454 条，已全部预填建议到「新文」列（改 99 / 删 7 / 保持 1348）。分簇条数：01 专注 159、02 日历 393、03 设置 364、04 记账 250、05 统计 62、06 通知规则 88、07 杂项 29、08 通知与小组件 109。

**进度（2026-12-11 全部完成）：** 八簇+错别字共 9 笔提交，每笔单测 130 全过：错别字 f742cd7、01 专注 6691011（18 条+排版 4 处间距）、02 日历 ad11c85（29 条删 3）、03 设置 e93b4cb（46 条）、04 记账 76db708（25 条删 1+顺手修 ManageBookkeepingDialog.kt:154-156 拼接优先级 bug：if 表达式加括号，「· 已归档」对内置分类生效）、05 统计 e555958（4 条删 1，副标题用户定稿「时间、金钱使用趋势」）、06 通知规则 f12baf1（6 条删 1）、07 杂项 ed549b6（删死代码 PlaceholderScreen 组件）、08 通知小组件 5d2c463（4 条）。用户复核风格：大部分采纳建议稿，少量自填/填~。**发版已完成（63d2f50，2026-12-11）：** v2.9.20/code 46（build.gradle.kts）、AcceptanceConfig v46 节（1 AUTO + 7 MANUAL：文字抽查/删除项/归档标签/排版/渠道错别字/日期格式/单测）、AcceptanceConfigTest 同步（current=46、byVersionCode(46)）、单测 130 全过 + assembleDebug 出包、HANDOFF.md 顶部加 v2.9.20 节。**只剩用户装机走验收助手。**遗留可选小单：「M 月 d 日」带空格日期格式在清单外还有 ~5 处（CalendarViewModel.kt:640 等），想全局统一另开小清单。回改模式已验证：派 general-purpose 子代理照单应用（以原文匹配定位、行号会漂移、模板行 ${...} 变量逐个保留、~ 删元素收空容器、应用前 grep 测试断言同步），主会话跑 `JAVA_HOME="D:/Android Studio/jbr" ./gradlew :app:testDebugUnitTest`，分簇提交（不升版本号）。

**规范（用户定）：** 新文列=建议稿；用户复核：清空=保持原文、填~=删除文字及界面元素、填其他=用用户文字；每页文字改完后该页重新排版。

**回改要点：**
- strings.xml 8 条仅 Manifest 用，R.string 引用 0 → 直接改 Kotlin 字面量，不抽资源。
- 单测锁定文案 5 测试文件：DurationFormatTest、SummaryCardLogicTest、TimetableCardLogicTest、TodayPlanCardLogicTest、StrongReminderCardTest（08 清单已标 25 条「单测锁定」保持）。
- 保持类（预填时已按此执行）：状态词（待确认/已完成等，与代码比较值耦合）、「安排到日历」（跨簇统一）、默认分类名/种子账户名/内置规则名/「失败：{x}」（存储或逻辑耦合）、渠道名 16+ 条（装机不更新，AcceptanceStateChecker.kt:64-75 展示表需两处同步）、微信测试草稿模拟文案（解析匹配输入）、正则示例 placeholder。
- 严禁动：BillParser.kt、CampusCardOcrParser.kt、DetectionHelper.kt、种子分类名（餐饮/交通/人情/工资/奖金/理财/红包/退款，与解析按名称耦合）。
- 「代办→待办」已修并提交（f742cd7，TodoNotification.kt 5 处）。

**环境坑：** 子代理并发 ≈6 时网关限流（Too many concurrent requests）；网络偶发断连，SendMessage 续跑即可；清单生成/预填全部用子代理完成，主会话只留结论。

Related: [[v2-9-19-one-click-acceptance]], [[focusreminder-revived]]
