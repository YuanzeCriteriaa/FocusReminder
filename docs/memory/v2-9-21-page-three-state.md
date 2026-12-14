---
name: v2-9-21-page-three-state
description: 2026-12-11 A 切片（监控改名+专注空壳页+页面三态）已发版 code 47 待装机验收；含三态闸门矩阵、设置不参与三态等定稿与坑
metadata:
  node_type: memory
  type: project
  originSessionId: sess_b41eaa74-eaf7-47ac-b264-33e2a16ee42e
---

v2.9.21（code 47）A 切片已实现发版（2026-12-11，4 提交：8e1490a 基座/265d704 改名+空壳页/8159f9c 三态卡/506929b 发版），单测 134 全过，**待装机验收**（验收助手 v47：1 AUTO + 10 MANUAL）。

定稿（本会话新增，补 [[next-batch-backlog-decisions]]）：
- 专注空壳页=底栏第 6 tab（route focusPlaceholder，监控旁边，沿用旧时钟图标）；监控图标=**Icons.Outlined.MonitorHeart**（12-11 渲染图四选一用户拍板，见该记忆「v2.9.21 开工确认」节；c281a7f 已换上）。
- **设置页不参与三态**（防「藏了进不去」死锁）；三态卡只列监控/记账/日历/统计。
- 知乎三帖已读确认（帖2 edmond CTDP/帖3 小猫倩倩），设计无需改。

实现要点（详见 HANDOFF v2.9.21 节）：
- 三态=显示/隐藏/静默；`core/notification/PageDisplayConfig`（prefs "page_display"）；静默才停打扰，**数据不删、统计照跑**；DetectionHelper 走「遮罩即撤、会话计时照跑」而非 pauseAll。
- 闸门矩阵：日历页闸 TaskDue/Todo/Reminder/Assignment.postDueAlert/CalendarReminderReceiver 两 show/强提醒链 reconcileLocked；记账只闸 DraftNotifications.post（草稿照进库）；监控闸 DetectionHelper/健康告警/课表联动通知。豁免照发：每日记账汇总、200_001 常驻。
- 坑：强提醒链 reconcile 有 2 秒节流；装机渠道名不自动刷新（课表联动监控）；提醒(30xxx)按随日历页闸；统计副标题 v2.9.20 已是「时间、金钱使用趋势」（笔记旧触点失效）。

下一步：装机验收 → B 切片（统计折叠+两挂起项）→ C 切片（AI 底座，开场「继续问 PowerCal 保留项」）。

**v2.9.23（code 49，2026-12-11 已装机待验收）**：v2.9.21 复核回改（说明行精简、课表联动通知「已自动开启上课监控」）+ 专注页入三态卡（Page.FOCUS，底栏六 tab 全入卡、设置仍不参与）+ 页名 DragHandle 拖动排序（Config.order 持久化、effectiveOrder 归一化、设置恒最后；prefs key "states" 不变且 load 兼容 code 47 纯 map 旧格式）。**用户否掉「越邻行中心即交换」→ 重做：自由跟手 + 松手按插入位 Animatable 240ms 平滑落槽（假设行高一致）**；验收助手条目区改常驻 Column(animateContentSize) 平滑动画（热区仍仅箭头）。**版本号定稿（反复后）：code 变则版本名也变，一包一号——修复轮也升 versionName**（code 48=v2.9.22 曾短暂装机被 49 取代；49=v2.9.23，patch+26 映射保持）。单测 136 过。新清单 docs/text-audit/v2.9.23-新增与更改文字.md（拖动手柄无障碍描述 1 条，**用户已复核：保持**）。文字清单新约定：新文列 `**` = 换行（已入 [[wrap-up-text-checklist]]）。

**v2.9.27（code 53，2026-12-13 装机待复测，097a703）=弹簧触发点统一**：弹簧「拖监控不触发」复现定位=**弹簧插入位按「越过下一行中心」比换位（中点）晚半行**，前半程无反应且拖行叠压不动行。修=抽 `targetSlot(cur)`（相邻槽中点±12% 迟滞推进）两模式共用（onDrag+onDragEnd）。**第一行上拖无反应属预期**（上方无可让行），v53 节列了说明项防误报。v53 节；无文字改动。**验收助手改版再顺延，更名 v2.10.0（原 v2.9.28，拟 code 55；2026-12-13 版本号 XYZ 规则定稿见 AGENTS.md）**。

**v2.9.28（code 54，2026-12-13 装机待复测，0cf1305）=首展拖动竞态修复**：冷启动第一次展开小卡即拖异常、收起重开正常——根因=**rowCenters（remember map）重开有缓存、首展从空靠 onGloballyPositioned 逐行回填**，拖起拿到半成品快照→dragOffset 巨错/让位乱/手势死变滚页（cold1-5 真机实验定位）。修=onDragStart 防御（行测量齐全+pitch>0 才启动，否则本次不置 dragging）。v54 节；无文字改动。

**v2.9.26（code 52，2026-12-13 装机待复测，c85827b）=抓取漂移修复**：换位「有时手柄不贴指」根因=**滑回动画中再抓，锚点没算动画中偏移 a₀**。修=Animatable 改**父级持有**（rowAnims）+拖起 pointerY=视觉中心（含 anim.value）+被拖行 translation 不叠加 anim（`if(isDragging) 0f else anim.value`）。v52 节；无文字改动。装机后提醒文字清单已入 HANDOFF 流程区（eeb6787）。

**v2.9.25（code 51，2026-12-13 装机待复测，c6db8f4）=v2.9.24 修复轮**：用户装机反馈两模式全不符预期——①换位：瞬跳/带动整页滚/松手卡位，根因=拖拽中换位→order 变→行按位置复用重建 pointerInput→**手势被取消**（onDragCancel 走了 onDragEnd）；修=行套 **key(page)** 实例跟页走。②弹簧无反应：springTarget 门条件写成 isDragging（该行是被拖行），改 dragging!=null。验收 v51 节（两模式回归+重对比定稿）；无文字改动。**待用户复测两模式→定稿→下版删输方+开关**。

**v2.9.24（code 50，2026-12-13 02:13 装机）**：拖动改**实时让位**（用户反馈：不等松手其他行就要让开）。两种手感临时 A/B：**换位**（跨相邻槽中点+12% 迟滞，被让开行 240ms 滑入空槽，gen 递增可连续换位）默认 / **弹簧**（拖拽中布局不动，让开行 ±行距目标 spring MediumBouncy 追赶，松手才重排零偏移衔接）。判定用「手指绝对位置+槽位中心快照」防测量滞后抖动；临时开关 prefs `page_display/drag_yield_mode`（不进 Config，**装机对比后定稿删一+删开关**，验收 v50 节）。坑：settle map 要带 gen 否则同值不重触发吞连续换位；弹簧松手瞬间未到位会小幅跳槽（待观察）。清单 v2.9.24-新增与更改文字.md（开关 3 条待复核）；单测 136 过。验收顺序建议：先验 49 再装 50。

**验收助手改版（2026-12-13 设计定稿 8dea01b，已实现为 v2.10.0 code 55，详见 [[v2-10-0-acceptance-redesign]]）**：①渠道块可收起 ②状态核查删除、版本信息并入更新自检行 ③各节 summary 压一行短语 ④已验收节默认隐藏+「显示已验收版本」开关（判定=进度满；42/43 当年没勾故永不自动算已验收，用户拍板接受）⑤列表最新在前——**只许 UI 反转，checklists 数据序不动（current=last() 依赖升序）**。

**2026-12-13 验收代跑（code 49 装机态，adb 驱动+截图验证）**：44/45/46 三节用户已全勾（7/7、7/7、8/8）；49 节实测过：v23_focus_row（五行三态+专注隐藏→底栏 5 tab→恢复）、v23_anim（功能）、v23_tests、v23_text 说明行✓（**课表联动通知正文待明天 09:35 上课实测**）；47 节实测过：v21_tabs/placeholder（含去监控跳转）/pagedisplay_card（三态切换恢复）/mute_bookkeeping（**静默期一键验收：草稿 id=186 照入库、通知栏无弹窗**）/widget_text（「监控 21 分 · 4次」）/channel_name（timetable_focus 已建）；exempt_summary 部分证据（200_001 常驻挂栏+daily ENQUEUED）。**残留用户项**：v23_reorder/anim 手感主观确认、v21_mute_calendar（可明天跟课）、v21_mute_monitor、v41 全部 5 项（App 日志被 ColorOS 压，night_skip 无法机验；flight/reboot disruptive）。测试痕迹：草稿 185/186 待确认或删。
