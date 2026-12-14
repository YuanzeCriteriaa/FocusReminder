---
name: v2-9-14-strong-reminder
description: v2.9.14 强提醒（Wakeup 大窗格+TTS 四类通用）已实现装机（414910b+e1a874b+docs
  d5c5899，code 40），待用户装机验收；关键结论与验收坑
metadata:
  node_type: memory
  type: project
  originSessionId: sess_e108a5bb-3653-487f-91f8-c1f3f24d7b65
---

v2.9.14 强提醒实现完毕（2026-11-30，同日设计+实现，三提交：①`414910b` 链路+TTS+富样式、②`e1a874b` RemoteViews 大窗格、`d5c5899` docs），OPPO 真机 2.9.14 覆盖安装成功、DB v16→17 迁移验证通过、零崩溃、单测 100 项全过。**装机验收 17 项清单在 HANDOFF v2.9.14 节，待用户操作确认。**

实现关键（后续排查直接用）：
- 模块 `core/strongreminder/`：Config/Card(纯函数)/Notification(渠道 strong_reminder「强提醒」HIGH，id 段 300_000–349_999)/TtsService(前台 mediaPlayback+USAGE_ALARM)/Scheduler(链式 44001，全量重放+OnlyAlertOnce 换文案不重响)。
- 链只托管 ICS 课程+非重复日程；待办=TodoNotification.post 入口拦截+TodoReceiver 免扰豁免；日程=CalendarReminderReceiver.showEventNotification 拦截；提醒=ReminderNotification.post 入口拦截（生命周期照搬 dismissMode，TTS 仅 ADVANCE/ON_TIME）。
- 待办大卡 occurrenceKey 恒 0；间隔型未完成挂当天 24:00（复用 todoId+1_000_000 ACTION_END）。
- ICS 保留=按 (uid, recurrenceIdAt) 抢救；**存量课程迁移后=0，重新导入 ICS 才默认开（验收第一步）**。
- 限制：重复手动日程仅原提醒时刻弹卡、无自动撤（无实例展开逻辑）。
- 诊断：`am broadcast -a com.example.focusreminder.strongreminder.ACTION_STRONG_TICK -n com.example.focusreminder/.core.strongreminder.StrongReminderReceiver`（debug 可打未导出 receiver）；logcat 过滤 StrongReminder；无条目时链 cancel、44001 不注册属正常。

**How to apply:** 验收走 HANDOFF 17 项清单；动到强提醒时先读 HANDOFF v2.9.14 实现记录。关联 [[wakeup-class-reminder-feasibility]]、[[android-build-environment]]。

**代验收追加（2026-11-30 晚，用户授权 adb 驱动）：** UI 实测七项过（管理列表/seed 全开/天蓝/历史过滤/编辑四件套/规则落盘/运行时读取），真实弹卡两轮成功（RemoteViews 加载✓）。

**ColorOS 秒撤大卡——已破案并修复（12-01 凌晨 `ffa0143`，四轮二分实锤）：**
- **根因：大卡布局里点线分隔 View 的 `layerType="software"` + line shape 背景**。ColorOS（mbrain 智能通知内核 + OplusNotificationFixHelper）对含 software layer 的 RemoteViews 校验失败，**以 app 身份撤除通知**（events reason=4=REASON_CANCEL_APP，但 app 侧 cancel() 全部加栈日志证实无调用者——系统伪装 app 撤卡，极易误导排查方向）。
- **修复：点线分隔改文本「· · · · · ·」（TextView）**，删 line shape drawable。修复后大卡稳定存活，锁屏组内展开大窗格完整渲染（天蓝底+大字时间段+教室+课程名）。
- 排查方法论（下次 ColorOS 通知异常直接复用）：①events 缓冲看 enqueue→cancel 间隔与 reason；②app 内所有 cancel() 加 RuntimeException 栈日志自证清白；③**同轮 A/B 对照**（问题卡+极简卡并弹，看谁死）；④对幸存卡逐项加回特征（RemoteViews→布局内容→单控件）二分。附带发现：ColorOS 通知洪水控制（同 id 高频 cancel+notify 会被丢）→ 首弹响铃/重放静默（OnlyAlertOnce 开关）+reconcile 2s 节流；spreadNotificationOffset 输出域仅 50_000，需要宽 id 空间时必须绕开它直接取模。
- 遗留观察：ColorOS 智能归组折叠——大卡收进「时账」组，锁屏需展开组看完整窗格；折叠摘要不显示状态行/按钮（系统高度策略）。
- 复验后已清理测试规则与试验代码；诊断日志（logcat -s StrongRem）暂留发布前删。
