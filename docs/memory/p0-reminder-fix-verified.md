---
name: p0-reminder-fix-verified
description: v2.8.4 P0 提醒修复已真机验收主体通过（2026-11-13 凌晨）；剩专注族划掉恢复与进 APP 退出补发两项待测
metadata:
  node_type: memory
  type: project
  originSessionId: sess_9406782e-f392-4d6f-a71e-2d21d79ed1d9
---

v2.8.4（code 22，commit 5029995 + 版本号提交）2026-11-13 凌晨装 OPPO 真机，P0 两项主体验收通过：

- **P0-1 划掉恢复**：StickyRepostReceiver 重写（deleteIntent 只带最小 ID，按族重建）。
  实测通用提醒两次划掉 18/24ms 弹回、代办强提醒两次划掉 21ms 弹回；按钮/进 APP 结束后不回弹。
- **P0-2 action 按钮**：完成/延后/跳过恢复且 ACTION_COMPLETE 端到端日志确认。
- **待测两项后续（2026-11-13 下午）**：专注强提醒划掉恢复已补验通过（两次划掉
  15/16ms 弹回；进 APP ack 后无重发）；「通用提醒退出 APP 后 60s 补发」用户选择
  跳过，视为接受设计行为，日后嫌烦给补发加宽限即可。P0 全部收口。
- **坑**：run-as cat 拉 WAL 活跃的 Room 库，本地必然 malformed，.recover 无效；
  验收用 dumpsys notification + logcat -b events 即可，别离线读库。

Links: [[backlog-2026-11-13]]（P0 两项划掉）、[[android-build-environment]]、[[v2-8-3-optimizations]]。
