---
name: focusreminder-read-policy
description: FocusReminder 项目文档与源码的高效读取规范。在读取 HANDOFF.md、DESIGN.md、PLAN.md 或排查 Android 源码前加载，用于减少无效分段读取和工具确认打断。
---

# FocusReminder 文件与文档读取规范

## 通用原则（ZCode / Codex / Gemini CLI 等所有 Agent 适用）
1. **交接文档一次读完**：新会话启动读取 `HANDOFF.md` 时一次性读取全文，禁止小步分段翻阅。
2. **长文档先搜后读**：查阅 `DESIGN.md`、`PLAN.md` 时，先搜索章节标题或关键词定位行号，再按完整区间一次性读取，严禁从头逐页遍历。
3. **源码精准拉取**：排查 `.kt`、`.xml`、Gradle 配置或 `AcceptanceConfig` 时，先按文件名/正则搜索锁定路径，再一次性读取目标文件全文。
4. **跳过无关产物**：禁止读取 `build/`、`.gradle/`、`.idea/` 及 `.db` / `.db-wal` 等编译与二进制文件。

## Desktop Commander MCP 补充规则（仅在使用该 MCP 工具时生效）
- 调用 `read_file`（Read File or URL）读取文件时，默认将 `length` 设为 `1000` 以上（如 `100000` 或服务端上限）、`offset` 设为 `0`（或搜索定位到的起始行），严禁使用 `190`、`300` 等小步长轮询同一文件。
