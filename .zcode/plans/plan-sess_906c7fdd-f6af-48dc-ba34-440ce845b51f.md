## v2.9.9：D 卡改为「今日摘要卡」2×2（记账 + 时间统计）

### Context
原计划的 D 卡（专注状态条 4×1）取消，改为 2×2 摘要卡：**上块=今日支出摘要，下块=时间摘要（专注时长 + 屏幕使用时间两者都要），分块各自跳转**（记账块→记账页，时间块→统计页）。布局前提变化：B 2×2 + C 4×2 + D 2×2 = 6 行（原定 5 行），若同页放不下 D 可放第二屏，不阻塞实现。

### 新文件（`widget/` 包 + 资源，仿 B/C 卡模式）
1. **`widget/TodaySummaryWidget.kt`**：`TodaySummaryWidget : GlanceAppWidget` + `TodaySummaryReceiver : GlanceAppWidgetReceiver`（`renderMutex` 全程持有，仿 `QuickCheckInWidget.kt`）。
   - 布局仿 B 卡（`QuickCheckInWidget.kt:110-216`）：Column + 居中标题「今日摘要」(12sp Bold) → 上下两个 `Box(fillMaxWidth().defaultWeight())`，各块 `.clickable(actionStartActivity<ComposeShellActivity>(actionParametersOf(OpenRouteParam to "bookkeeping"/"stats")))`（根 Column 不加 clickable）。
   - 上块（蓝格 `SlotColors[0]` 同族色）：「今日支出」+「¥42.50 · 6笔」。
   - 下块（绿格 `SlotColors[1]` 同族色）两行：「专注 1小时25分 · 4次」「屏幕 3小时10分」（未授权/无数据显示「屏幕 --」）。
   - 配色沿用文件内私有 `DayNightColorProvider` 日浅夜深模式（B 卡 L44-53）。
2. **`widget/SummaryCardLogic.kt`**：纯函数层（无 Android 依赖，可单测）：
   - 输入：今日支出 cents/笔数、今日专注 millis/次数、屏幕 millis（可空）、当前时间 → 输出 `SummaryCardModel`（格式化好的文案字段）。
   - 金额格式抄 `BookkeepingViewModel.formatMoney`（`"%.2f"`，cents/100）；时长格式抄 `FocusStatsViewModel.formatDuration`（「X 小时 Y 分」），复用其分钟/小时分档逻辑。
   - 单测 `app/src/test/.../widget/SummaryCardLogicTest.kt`（仿 `TimetableCardLogicTest`）：金额/笔数、时长分档、屏幕空值、0 元 0 分边界等 5~6 例。
3. **`res/xml/today_summary_widget_info.xml`**：抄 `quick_check_in_widget_info.xml`（targetCell 2×2，min 125×110dp，`updatePeriodMillis=1800000` 兜底）。
4. **屏幕使用时间查询**（写在 `TodaySummaryWidget.kt` 内的小函数或独立小类）：`UsageStatsManager.queryUsageStats(INTERVAL_DAILY, 当日0点, now)`，跨 bucket 按 packageName 去重合并后累加 `totalTimeInForeground`（合并模式抄 `FocusStatsRepository.kt:109-135` 的按日聚合写法）；无 `PACKAGE_USAGE_STATS` 权限（`queryUsageStats` 返回 null）→ 返回 null，卡片显示「--」。

### 数据获取（provideGlance 内）
- 支出：`bookkeepingRepository.loadTransactions(今日0点, now)`（`BookkeepingRepository.kt:46`）→ filter EXPENSE → sumOf amountCents + count（口径同 `DailySummaryWorker.kt:28-36`）。
- 专注：`focusStatsRepository.loadStats(today, today, rules)`（`FocusStatsRepository.kt:138`）→ `dailyTotals.firstOrNull{ it.date == today }?.millis`，单日区间下 `sessionCount` 即今日次数。
- 屏幕时间：上述新查询函数。

### 改动（3 处，全部小改）
1. **`AndroidManifest.xml`**：加 `.widget.TodaySummaryReceiver`（APPWIDGET_UPDATE + meta-data，仿 L132-142 的 B 卡声明）。
2. **`AppContainer.registerWidgetRefresh()`**（`core/di/AppContainer.kt:142-173`）：Observer 表扩为 `("book_category", "ics_event", "book_transaction", "focus_segment")`，去抖后 updateAll 三张卡——记账写入、专注段落落库都会即时刷新 D 卡。
3. **`TodayTimetableWidget.kt` 的 `WidgetTimetableRefreshReceiver`**（L275-292）：闹钟触发时除 C 卡外顺带 `TodaySummaryWidget().updateAll(context)`——复用现成 0 点闹钟链解决 D 卡跨天清零，D 卡不自建 Scheduler。
- 无需新启动钩子：D 卡与 B 卡同策略（30min 周期 + DB 监听 + 闹钟搭车），`FocusBookApplication`/`StartupReceiver` 不动。
- 版本 2.9.9 / code 32。

### 复用清单
- 路由：`ComposeShellActivity.handleIntent` 的 `EXTRA_ROUTE="open_route"`，`"bookkeeping"`/`"stats"` 均为现成 route（`FocusBookShell.kt:44-50`），无需新增 Activity 解析代码。
- 权限：`PACKAGE_USAGE_STATS` 已在 Manifest（L12），专注规则功能已用过该权限的检查/引导模式（`RuleEditorDialog.kt`）。

### 验证
1. 单测：`gradle :app:testDebugUnitTest --tests "*SummaryCardLogicTest*"`。
2. 出包装机（OPPO 3B163300JX500000）：添加 D 卡→核对支出/专注/屏幕数值与 App 内一致；点上块进记账页、点下块进统计页；记账一笔记账后 D 卡金额自动变（DB 监听）；跨 0 点后数值清零（闹钟搭车）；深浅色两套配色。
3. 屏幕时间口径提示：系统「使用情况访问权限」未授权时显示「屏幕 --」不崩溃。
4. 收尾：更新 `HANDOFF.md`（D 卡改版记录 + C 卡验收状态）。