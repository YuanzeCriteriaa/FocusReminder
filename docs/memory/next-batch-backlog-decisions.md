---
name: next-batch-backlog-decisions
description: 2026-12-10 grilling 收口 + 12-14 B 切片定稿并实现：B=v2.11.0/code 56 已提交 946f78e 待装机验收（5 类通知总开关+统计折叠）；C 切片与 PowerCal ②③ 留后续
metadata:
  node_type: memory
  type: project
  originSessionId: sess_a11ac065-9571-49f6-b0b4-19315575be64
---

2026-12-10 用户手写笔记 OCR（v2.9.20 之后需求池），grilling 四轮收口，定稿如下。

## 改名与新页（A 切片）
1. 原「专注」→「监控」：底栏 tab+页标题改，图标换新；**旧图标留给新「专注」页**。
2. 新「专注」页=空壳占位：说明卡+「去监控」跳转按钮。
3. 改名文案**全部跟着改**：统计副标题「专注时长与使用趋势」/模块 chip、widget「专注 1小时25分」、渠道显示名「课表联动专注」（渠道 id 不变，显示名可直接更新）、「开专注」按钮、AcceptanceStateChecker 显示名、单测锁定文案。8 处清单已查（FocusBookShell.kt:45、FocusScreen.kt:152、StatsScreen.kt:86/102、SummaryCardLogic.kt:48、TimetableFocusNotification.kt:61、strong_reminder_card.xml:88、AcceptanceStateChecker.kt:72）。

## 三态开关（A 切片）
4. 设置页小卡片：底栏五页（监控/记账/日历/统计/设置）各三态=显示·功能正常／不显示·功能正常／不显示·只停打扰类。
5. 打扰类=通知/提醒/强执行；统计采集等静默行为照跑，数据一律不删。
6. 强提醒链（四类通用）**跟随条目所属页**暂停；待办/作业不在底栏，**随日历页**。
7. 常驻汇总通知（每日记账汇总/作业常驻）**不算打扰，暂停时照发**【用户跳过此题，ZCode 定的默认，可改】。
8. 残留入口**全不藏**：「不显示」只抽底栏入口，总览卡分段/搜索/桌面小组件照旧。
9. 暂停提示=设置卡徽标「n 个页面已暂停」。

## 统计与管理（B 切片）
10. 统计页卡片折叠复用 v2.9.18 那套，**默认全收起**（摘要行可见）。
11. 统计页新增内容：**挂起**（用户还没想好；ZCode 猜=趋势图）。
12. 日历「管理」按钮换图标；弹窗扩充功能：**挂起**。现状=StrongRuleManagerDialog 仅强提醒（四类条目开关/颜色/文案/提前量），ICS 导入在第二分页 IcsCalendarPage。

## AI 工具（C 切片）
13. 设置页配 OpenAI 兼容端点（IP+密钥，密钥进 EncryptedSharedPreferences）。
14. 各页右上角 AI 图标→**底部弹层**对话（用户说"初步定为"，仍可改）；每页固定系统提示+摘要上下文。
15. 第一版**纯文字建议**；数据**摘要脱敏**（只发汇总/分类，不发明细）；记录**按页保留**（需清理入口）。
16. 知乎三帖（三态交互参考）**新开会话时再读并确认**：zhihu.com/question/58772932/answer/1295278256、/question/19888447/answer/1930799480401293785、/question/28358499/answer/278409457。

## 切片与流程
A（三态+改名+空壳页）→ B（折叠+两个挂起项）→ C（AI 底座+逐页）。v2.9.20 先收尾，不掺这批。

## PowerCal 参考范围（2026-12-10）
- ✅ 已采纳记 backlog：「截图→ML Kit 本地中文 OCR→人工核对错字→AI 结构化」四段式管道（C 切片后评估优先级；需加 ML Kit 依赖约几十 MB；无相机权限，走应用内选图）。
- ⏸ 用户保留三项，**留到对应切片开工的那个会话开场再问**：①AI 线参考范围→C 切片会话（ZCode 推荐全盘吸收）②「意图表+对账」调度与 MISSED/BLOCKED 诚实状态→日历/可靠性相关切片会话（推荐部分吸收）③日历导入侧（系统日历快照导入 / ICS 改草稿审核，可多选）→同上。分析结论见 [[powercal-analysis]]，到时说「继续问 PowerCal 保留项」即可。

## 实现注意
- 改名牵动 AcceptanceConfigTest 硬编码 versionCode 与单测锁定文案（见 [[text-simplify-effort]]、[[v2-9-18-settings-collapse]] 的坑）。
- 每页打扰清单已查：监控=overlay(DetectionHelper.kt:482)/强提醒链(StrongReminderScheduler)/TTS(StrongTtsService)/健康重发(HealthCheckReceiver:100)；记账=通知监听(PaymentNotificationListenerService)/草稿(DraftNotifications:52)/每日汇总(DailySummaryWorker:80)；日历=日程提醒(CalendarReminderReceiver:364)/截止(TaskDueNotification:69)/强提醒链；待办/作业=TodoNotification:37/AssignmentNotification:42。
- 统计页现有卡片清单（StatsScreen.kt）：总览/每日时长/应用排行/时段分布热力/停留会话+回填说明。
- 事实已由 Explore 查过，实现会话勿重复精读，先读本笔记。

## B 切片定稿（2026-12-14，新会话拍板）
- B 切片 = **v2.11.0（code 56）**，**2026-12-14 实现提交 946f78e + 装机代跑复核全过（c8a8a96 修复弹窗超高裁切：M3 AlertDialog 加 verticalScroll）**；单测 138 过；剩用户在助手勾 v56 节 9 MANUAL 项 + 实弹到点验证待日常；**坑：Git Bash 把 adb shell 的 /sdcard 路径改写成 /Files/Git/sdcard → dump 读旧文件，用 `exec-out 'uiautomator dump /dev/tty'` 规避**。
- 挂起项 11（统计新增内容）→ **这版不加**，以后单独立项；当时猜的趋势图作废。
- 挂起项 12（弹窗扩充）→ **通知规则收编·A 类别总开关**（用户看示意图拍板）：弹窗改名「通知管理」，强提醒列表下加「通知规则 · 到点弹总开关」区 **5 开关**（日程提醒含课程/提醒/截止提醒/待办通知/作业到点提醒——比原拟 4 个多「提醒」，因 ReminderItemEntity 走独立 ReminderNotification/ReminderReceiver）；prefs `notification_rules`；六处触发闸断只停普通通知，常驻汇总照发、强提醒链不拦。
- 管理按钮图标 = **Tune＋「管理」二字**（渲染图三选一用户拍板，Rule/Settings 落选）。
- 统计折叠：SettingsCard 抽共享 core/ui/CollapsibleCard（设置页 11 处改引用零变化），统计五卡改内容-only 挂折叠卡，默认全收起+摘要行，不持久化。
- PowerCal ②③：**这版不掺**，等以后日历相关版本会话开场再问（①AI 线仍留 C 切片）。
- 踩坑：FocusStatsData 无 dayCount（在 UI state 上）；文字清单 v2.11.0 **已复核（12-14 全部保持无回改），清单本身已按 v2.9.24/v2.10.0 精简格式重写（94f6c64）**。

## v2.9.21 开工确认（2026-12-11）
- 用户确认：v2.9.21=仅 A 切片（code 47），B/C 后续版本、独立会话。
- 挂起项落定——新「专注」页入口：**底栏 tab，与记账/日历同级**（底栏从五项变六项）；专注 tab 不参与三态卡（空壳无打扰可停）。tab 顺序用户未定，ZCode 建议 监控/专注/记账/日历/统计/设置。
- 常驻汇总通知不算打扰（暂停照发）默认：**维持**。
- 知乎三帖由实现主会话读取确认中；若有三态交互修正以主会话结论为准，读不到就按本笔记定稿走。
- 「监控」底栏图标定稿（2026-12-11，真实渲染图四选一，用户拍板）：**Icons.Outlined.MonitorHeart（监护仪）**；旧 Icons.Outlined.Timer 留给新「专注」页。四候选（Policy 盾+眼 / Visibility 眼 / Radar 雷达 / MonitorHeart）均已验证存在于 material-icons-extended 1.7.8，不加依赖。
- v2.9.20（code 46）仍待装机验收，建议先验 46 再装 47。
