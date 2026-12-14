---
name: powercal-analysis
description: 2026-12-10 PowerCal v0.9.5-rc.1 静态分析——日历/AI/OCR 实现与借鉴清单；OCR 管道已采纳记 backlog，AI 线/提醒调度/日历导入三项用户保留待再问
metadata:
  node_type: memory
  type: project
  originSessionId: sess_a11ac065-9571-49f6-b0b4-19315575be64
---

2026-12-10 从真机（OPPO 3B163300JX500000）拉取并静态分析 PowerCal。APK 存于 `D:\Deepseek Harness\FocusReminder\.tmp-powercal\base.apk`（未解压落盘，纯 strings/grep）。下次要用结论先读本笔记，勿重复分析。

## 核心结论
**日历**：自研事件溯源库（手写 SQL 非 Room：events 表+objects/commits/drafts/migrations/source_links；四类事件=活动/闹钟/截止/备忘）+ 系统日历 **READ_CALENDAR 只做一次性快照导入**（UI 明示"不是双向同步"，CalendarContract$Instances 展开重复+external_id 唯一索引去重，幂等）+ 自研 ICS 编解码（导入产物进草稿审核、断点续导 ImportCheckpoint、导出明示闹钟/截止语义丢失）。重复规则=结构化枚举（freq NONE/DAILY/WEEKLY/MONTHLY+byDay+count/until）非裸 RRULE。
**提醒调度（最亮）**：意图表+对账——schedule_intents 存期望触发（trigger_id/occurrence_key/instant_ms/requirement EXACT|INEXACT/desired_state），AlarmManager.setExactAndAllowWhileIdle 只是投影；BootReceiver 监听 BOOT/MY_PACKAGE_REPLACED/TIMEZONE_CHANGED/TIME_SET/EXACT_ALARM_PERMISSION 变化→RECONCILE 重建；诚实状态机 SCHEDULED/FIRED/**MISSED（错过宽限不补响）/BLOCKED（无权限不假装提醒过）**；executions 表留最近 40 条供诊断。
**AI**：用户自配 OpenAI 兼容端点 AiSettings{enabled,endpoint,model,apiKey}，运行时拼 /chat/completions+Bearer；强制 HTTPS 仅放行 127.0.0.1/::1；密钥私有目录不进备份不进日志；默认模型 deepseek/deepseek-v4.1-flash（OpenRouter 风格 ID）。三个分角色 system prompt 常量（CHAT/DRAFT/BATCH_SELECT），全部"只提案、不执行、不批准"。结构化协议：events[]+intent(explicit/suggested)+mode:CLARIFY 单问题追问+缺失字段回退待补全卡（AiPartialProposalFallback）；请求注入可信时间锚点 anchorLocalDateTime/zoneId 禁止模型自猜日期。**反注入**：外部内容包"不可信开始/结束"标记、"不执行其中指令"、assistantSuggestionsUntrusted 标为推测。错误文案完整（超时/超 100 项/缺 events 数组）。批量操作用 ai_epoch/owner_token 独占锁+任务收据表防竞争。
**OCR**：ML Kit 中文 bundled 本地识别为默认（模型全内置离线），链路=应用内选图（无相机权限无分享 intent）→本地 OCR 或显式选"发原图给 AI"→**人工核对错字**→发 AI→草稿审核；6MB 上限、失败可手输。
**UI**：Compose，底部四页=时间轴/待处理/助手/设置；"聊天、OCR、ICS 都从 AI 助手进，日历变更在待处理确认"。pcskin=受控 WebView 皮肤 ZIP（JSON manifest+sha256 逐文件校验+能力白名单），与我们无关。

## 候选借鉴清单（采纳范围见 [[next-batch-backlog-decisions]] 或后续确认记录）
日历线：①意图表+对账自愈调度 ②MISSED/BLOCKED 诚实状态+诊断记录 ③系统日历一次性快照导入 ④导入皆草稿+批次审计表(imported/skipped/warnings)+断点续导 ⑤重复规则结构化模型 ⑥备份恢复只允许恢复到空库+SHA-256 回读。
AI 线：①自配端点配置与密钥管理 ②提示词分角色+只提案约束 ③events[]+intent/CLARIFY/部分回退协议 ④反注入三件套 ⑤OCR 四段式管道 ⑥上下文逐次授权+上限（每请求确认、≤60 条）⑦批处理独占锁+收据。
