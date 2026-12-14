---
name: wechat-bill-reconcile-2026-11
description: 2026-11-30 微信账单×App
  记账对账（2026-10-29~11-29）——方法/工具链与用户记账习惯结论；对账账期结论与两个待办（高驰616.65、食堂记录改校园卡账户）
metadata:
  node_type: memory
  type: project
  originSessionId: sess_a51971c0-25bc-4f35-b43d-712ff5f85c30
---

2026-11-30 用户要求用微信支付账单 xlsx（`D:\下载\微信支付账单流水文件(20261029-20261129)_*.xlsx`）核验 App 记账，出双向差异报告。已交付完整逐项报告（141 笔微信有 APP 无 + 60 笔 APP 有微信无，原始中间数据在 `D:\Deepseek Harness\FocusReminder\.tmp-reconcile\`，可整目录删）。

**对账工具链（复用价值）**：托管 python `zcode-python`（`/c/Users/admin/.zcode/preinstalled-tools/production/bin/zcode-python`，含 openpyxl 3.1.5 + sqlite3）可替代 node 查库/解析 xlsx；库仍按 [[android-build-environment]] 的 exec-out 拉 focusbook.db+wal。微信账单 xlsx：第 18 行才是表头（交易时间/交易类型/交易对方/商品/收/支/金额(元)/支付方式/当前状态/交易单号/商户单号/备注），文件倒序（最新在前），有尾部汇总行需跳过。
**App 侧关键事实**：book_transaction 的 externalId 全空（读屏来源无微信交易单号），只能按「同向+金额分相等+同日（强 ±30min）」配对；dedupKey 含来源包名（com.tencent.mm / AlipayGphone）可判渠道；matchStatus 全 NONE；payment_draft 确认后会生成交易（已验证 6 条全对上）。

**用户记账习惯结论（影响未来对账/统计口径）**：
- AA 制只记半价（萨莉亚 43→21、老刘 120→60），转账请客记净额（96−收24=72）——「金额不符」多为有意为之；
- 收入系统性不记（账单 87 笔收入 APP 仅记 1 笔，含 5000/838 大额转账）；
- 食堂档口（C17/C18/C19/H5，23 笔 ¥322.50）手动记在微信账户，实付疑似校园卡（账单有 4×100 饭卡充值）→ 待办：建议用户改账户归属；
- 待核对：高驰 Pace 4 ¥616.65（11-06）在微信账单完全无对应；
- 打车后付（高德）扣款可比行程晚 ~39h，跨日配对窗口要放宽。

**How to apply:** 下次对账直接套 zcode-python + 同日同额配对（跨日同额 7 天窗口复核），并预期上述习惯造成的「假差异」。
