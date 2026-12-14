---
name: v2-9-16-acceptance-assistant
description: v2.9.16 验收助手已提交（134bb19，code 42）——App 内置状态核查/触发器/清单/自检，单测 124 全过，剩装机验收；含 WorkManager 2.12 await() 等 4 个编译坑。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_0c08aa64-8e00-4829-b9df-36edc1407f48
---

2026-12-07 验收助手 v2.9.16（code 42）**已提交 `134bb19`**：`settings/acceptance/` 5 文件（Config/Prefs/StateChecker/ViewModel+SelfCheck/Dialog）+ 单测 21 例（Config 7 + StateChecker 14），全量 124 例全过 + assembleDebug 成功。三处接入完成（Settings 入口卡/Application 自检钩子/versionCode 42），HANDOFF 已加 v2.9.16 节。装机后「设置→验收助手」：状态核查（16 渠道静态表/权限五项/DB v17/周期任务/下一提醒近似）、8 个手动触发器（强提醒试弹=合成 StrongCardSpec itemId=-1）、按 versionCode 键控版本清单（2.9.15 剩 5 项 + 2.9.16 自身 3 AUTO+6 MANUAL）打勾导出 Markdown、覆盖安装后 delay(8s) 自动 smoke。**剩：覆盖安装 OPPO 真机验收**（清单在 App 内可打勾导出）。

**验收流程定稿（2026-12-07 用户拍板，长期约定）**：之后**每个版本验收都调用验收助手**——发版时在 `AcceptanceConfig.checklists` 追加本版本清单节（MANUAL 项+所需触发器），装机后用页面核查/触发器/打勾导出替代连电脑逐项手查；logcat/dumpsys 只在助手读数存疑时补充抽查。已写入 HANDOFF 顶部。

**编译坑（复用价值高，HANDOFF v2.9.16 节有全记录）**：
- WorkManager 2.12 ktx `await()` 不适配 `getWorkInfosForUniqueWork` 的 ListenableFuture（只匹配 Operation.await）→ 用 `.get(5, TimeUnit.SECONDS)`。
- 非 inline 局部函数参数 `block: () -> Int` 里不能调 suspend；runCatching/buildList/let 内联块才可以。
- `a to b ?: c` 优先级陷阱：elvis 绑到 Pair 上，要写 `a to (b ?: c)`。
- worker 存在性检查按配置开关判定（`DailySummaryConfig.enabled`/`CanvasImportConfig.autoEnabled` 关=cancelUniqueWork），停用不算异常。

相关：[[v2-9-15-canvas-auto-import]]、[[android-build-environment]]。
