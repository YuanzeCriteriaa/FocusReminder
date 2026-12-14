---
name: ics-calendar-v2-9-4-design
description: v2.9.4 Outlook .ics 日历接入——已收尾（tag v2.9.4-ics-calendar，2026-11-14），含课表 UI 四连改
metadata:
  node_type: memory
  type: project
  originSessionId: sess_1d01c1b9-aae4-445c-87c5-7ed92caadcd4
---

v2.9.4 已全部收尾（tag `v2.9.4-ics-calendar`，ad70317，2026-11-14）：设计定稿（三轮问答）→ 实现 → 真实课表导入修复（BOM+MIME）→ 捏合缩放（质心锚定）→ 周课表 UI 四连改（文字竖排固定 9sp、疏朗排版留缝/圆角/标题+@地点两段式、分簇分道仅重叠压窄、色块点击 BlockDetailPopup 点外关闭）→ 真机验收通过。

- **数据来源**：手动导入 .ics 文件（SAF 选文件），biweekly 库解析（约 1MB，minSdk 24 兼容）；不读系统日历、不订阅 URL。
- **导入合并**：按 UID 合并——同 UID（+SEQUENCE/LAST-MODIFIED）更新，本次文件未出现的旧 UID 删除；UI 显示「上次导入时间」。
- **存储**：独立 ics_events 表（不与自建日程混），**存原始 RRULE/EXDATE 规则，查询/渲染时实时展开**（用户原话「按outlook日历的规则存储」）——月网格标记、周表、冲突查询均需展开，要按月缓存展开结果。
- **第二页结构**：HorizontalPager 双页左右滑（现有日历无横向手势，无冲突，CalendarScreen 月份切换是按钮）；顶部月网格与第一页共享选中日期，下方 WakeUp 课程表风格周时间表：7 列 × 30 分钟/行，默认 7:00–23:00 可滚动，全天事件顶部单独条不占行。
- **叠加显示**：课程表同时画 Outlook 事件（蓝）+ 自建日程/截止/提醒/代办（绿/橙），同格重叠 = 红边框+冲突角标（冲突可视化的载体）。
- **冲突检测**：保存日程/提醒/代办时检测（提示不阻止），范围=全部现有类型+Outlook 事件；日程/有时间代办按区间重叠；提醒按「时间点落在事件内」才算（用户选仅重叠，接受漏掉紧贴会议前的提醒）；无时间代办不参与。现有代码无任何冲突检查，需从零实现。
- **备份**：Outlook 数据**不进**备份 ZIP，恢复后重导 .ics。

已知缺陷（已向用户说明）：忙/闲按「有事件=忙」近似（TRANSP 透明事件另定）；浮动时间按本地区域处理；文件快照会过期（>7 天提示重导）；大文件导入需后台+进度；RRULE 展开长尾（EXDATE/单次修改）靠 biweekly。

关联：[[calendar-module-decisions]]、[[focusreminder-revived]]。实现建议新会话，先读此记忆+HANDOFF。
