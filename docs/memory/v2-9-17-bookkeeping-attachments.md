---
name: v2-9-17-bookkeeping-attachments
description: 2026-12-07 记账附件（备注挂图片/视频）已装机验收通过并提交（8aac9eb，code 43 DB v18）；含 ZIP 备份补恢复路径与编译坑。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_db74a386-194a-4d10-ae8b-9b9ebf9af076
---

v2.9.17 记账附件（code 43，DB v17→v18）2026-12-07 **已装机验收通过并提交（8aac9eb，22 文件 +1521/-103）**：adb 核查全绿（user_version=18、流水 145 笔与装前快照一致、新表 8 列+索引就位、启动无 FATAL、自检 smoke PASS 4/4），12 项 MANUAL 用户在验收助手验证通过；单测 129 例全过。设计三问用户已拍板：拍照+相册（视频仅相册选）、每笔 9 个+图片压长边 1600 JPEG q85（EXIF 烤进像素）、附件进 ZIP 备份。

**关键口径**（详见 HANDOFF v2.9.17 节）：
- 新表 `book_transaction_attachment`，无外键（全库惯例），删流水在 BookkeepingRepository 清行+删文件；文件区 `filesDir/attachments/`（App 首个持久文件区），UUID 文件名。
- 草稿编辑器**不做**附件（草稿确认生成全新 id，附件只挂已落库交易）。
- 备份 `SCHEMA_VERSION 1→2`：JSON 导出含附件行、文件只在 ZIP `attachments/` 条目；**顺手补齐 ZIP 恢复路径**（此前 ZIP 备份只能导出不能恢复，restoreFromZip 先解缓存再换入，失败不动本机文件）；仅 JSON 恢复后 prune+sweep 对账（同机重装附件可存活）。
- 保存流改挂起：`addTransaction/updateTransaction` 变 suspend 返回 id/Boolean，暂存文件取消时清、保存成功才落库。
- **坑**：AppContainer 每个迁移都要单独 import（MIGRATION_17_18 漏 import 编译挂）；AcceptanceStateCheckerTest 的 `state()` 默认 dbVersion 要跟 EXPECTED_DB_VERSION 同步 bump（17→18 挂过一次）；v42 清单 DB 项在 v43 上会以 18 显示 PASS（历史标题写 17，纯显示误差）。
- 新依赖 androidx.exifinterface:1.3.7；Manifest 新增 CAMERA + FileProvider（file_paths.xml）。

相关：[[v2-9-16-acceptance-assistant]]（验收流程）、[[android-build-environment]]。
