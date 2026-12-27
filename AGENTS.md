# AGENTS.md — FocusReminder

> 本文件是常驻指令，每次开工自动生效。历史与版本状态看 `HANDOFF.md`，设计看 `DESIGN.md`。
> ZCode 时代的历史记忆存档在 `docs/memory/`（索引 `docs/memory/MEMORY.md`），需要背景时按名查阅。

## 会话纪律（必须遵守）

1. **开场先读 `HANDOFF.md`**：凡是笔记里已有结论的文件不要重复读。
2. **一个会话 = 一个版本/里程碑**：换版本、换主题时提醒用户新开会话，不要在旧会话里继续。
3. **里程碑即提醒压缩**：每完成一个节点（一稿验收、一个功能落地、一次重构完成），主动提醒用户压缩上下文（Gemini CLI 用 `/compress`，ZCode 用 `/compact`）。
4. **高效读取不盲翻**：大范围找代码用检索只带结论回话；长文档与源码读取严格遵循下方「文件与文档读取规范」。
5. **版本收尾即交接**：一个版本收尾时更新根目录 `HANDOFF.md`——本版本做了什么、已定的设计决策、已读文件结论、踩过的坑、下一步。

## 文件与文档读取规范

- **交接文档一次读完**：新会话读取 `HANDOFF.md` 时直接全文读取，禁止小步分段翻阅。
- **长文档先搜后读**：查阅 `DESIGN.md`、`PLAN.md` 时，先搜索章节标题或关键词定位行号，再按完整区间一次性读取，严禁从头逐页遍历。
- **源码精准拉取**：排查 `.kt`、`.xml`、Gradle 配置或 `AcceptanceConfig` 时，先按文件名/正则搜索锁定路径，再一次性读取目标文件全文。
- **跳过无关产物**：禁止读取 `build/`、`.gradle/`、`.idea/` 及 `.db` / `.db-wal` 等编译与二进制文件。
- **Desktop Commander MCP 补充**（仅使用该工具时生效）：调用 `read_file`（Read File or URL）时默认将 `length` 设为 `1000` 以上（如 `100000` 或服务端上限），严禁使用 `190`、`300` 等小步长轮询同一文件。

## 模型通道

- **主通道：Gemini CLI**（Google 登录 OAuth / AI Studio API key / Vertex AI 三选一）；学校 westlake 网关是 OpenAI 协议，Gemini CLI 用不了。
- **偶尔在 ZCode 中改代码时**（2026-12-18 用户确认）：压缩命令用 `/compact`；若走学校 westlake 网关，旧 413 请求体预算规则仍适用——请求体上限 ≈ 900KB~1MB，单会话工具调用累计 ~150 次或每完成一个节点即提醒压缩。

## 长期纪律（常驻提醒）

- **改任何用户可见文案，先查 `docs/text-audit/` 对应清单再动代码**；改完更新清单并提醒用户复核；装机完成后主动提醒复核本版文字清单，结论回填清单标头。
- **严禁动**：`BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt`（解析关键词耦合）；状态词、「安排到日历」、种子分类/账户/内置规则名、单测锁定文案等耦合项见 HANDOFF v2.9.20 节「保持不动」清单。
- **每次版本验收走 App 内「验收助手」**：`AcceptanceConfig.checklists` 追加本版本节（MANUAL 项 + 触发器），`AcceptanceConfigTest` 同步 versionCode；验收条目面向实际操作者，采用简洁、中性的 QA 口径（动作 + 预期结果，用 `；` 分隔，保留「叶子」等界面既定术语，不写入字段名、像素值与测试类名），技术细节留在 `HANDOFF.md`。
- **一包一号**：每次发版 versionCode +1 且版本名必变；通知渠道名系统固化，一次定好勿改。
- **README 版本号自动同步（Git Hook）**：仓库提供 `.githooks/pre-commit`；新克隆环境执行一次 `git config core.hooksPath .githooks` 启用（Linux/macOS 若缺执行权限再执行 `chmod +x .githooks/pre-commit`）。仅当暂存区包含 `app/build.gradle.kts` 或 `FocusBookDatabase.kt` 时触发，从暂存区读取 `versionName` 与 DB `version`，精准同步 `README.md` 首行标题与 `Room 数据库（DB vN）` 并自动暂存（保持 UTF-8 无 BOM 与 LF 换行）；若 `README.md` 有未暂存修改且需同步则中止提交，避免误带入无关改动。新增功能、权限、依赖等正文变更仍需手动补充。

## 版本号规则（2026-12-13 用户定稿）

三段 X.Y.Z，看号能答三问：哪一代、哪个里程碑、第几包。

- **第一位 X（代）**：只有推倒重写/换代才 +1（v1→v2 唯一一次），预期长期不动。
- **第二位 Y（里程碑）**：模块级新特性落地即 +1 且 Z 归 0（类 SemVer：新功能进 Y；量级参照
  强提醒 v2.9.14、验收助手 v2.9.16 这一级）。
- **第三位 Z（修订）**：只留给修复、打磨、文字调整（修复轮、复核回改这类）。
- **一包一号不变**：无论动哪一位，每次发版 versionCode +1 且版本名必变；版本名恒为纯三段
  数字，不加字母后缀（v2.9.6(A-D) 弯路勿重蹈）。

## 单版本标准工作流（7 步速查）

1. **新开会话对齐**：一版本一会话；开场一次性读完 `AGENTS.md` 与 `HANDOFF.md`。
2. **先定方案再动手**：新功能或复杂改动先经多轮澄清问答拍板交互与边界，再写代码。
3. **开发守红线**：不碰耦合禁区（见上）；改用户可见文案先查 `docs/text-audit/`，有增改则建本版文字清单（纯修复无文案改动可免）。
4. **升号同步验收**：按 `X.Y.Z` 与一包一号更新 `app/build.gradle.kts`；`AcceptanceConfig.kt` 追加本版节，`AcceptanceConfigTest.kt` 同步 `versionCode`。
5. **单测与打包**：跑 `:app:testDebugUnitTest`（100% 通过）与 `:app:assembleDebug`（本机可用 `.tmp-build-runner\run-and-notify.ps1` 后台跑完弹窗提醒）。
6. **真机装包与验收**：`adb install -r` 覆盖安装并重开无障碍服务；有文字清单则装机即复核并回填标头；在「设置 → 验收助手」完成本版勾选验收。
7. **交接提交打标**：更新 `HANDOFF.md` 顶部记录变更/决策/坑点/验收结论，并确认 `README.md` 标题版本号与 DB 版本已同步（启用 `.githooks/pre-commit` 后会在提交时自动同步；如有新功能、权限、依赖变动需手动补齐正文）；统一 Git 提交、打附注标签 `vX.Y.Z` 并推送到远端（`git push origin master --follow-tags`；节点完成及时压缩上下文或收尾）。
