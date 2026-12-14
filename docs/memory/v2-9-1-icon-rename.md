---
name: v2-9-1-icon-rename
description: v2.9.1 图标重设计（玻璃层叠卡+进度环时钟）+ 改名「时账」已装机验收通过，commit 846bdfe
metadata:
  node_type: memory
  type: project
  originSessionId: sess_fa9e1d9e-3766-454e-9a78-bc4293765b7d
---

v2.9.1（code 24，commit `846bdfe`，2026-11-14 真机验收通过）：

- **图标 J3 定稿**：三段柔和渐变底 `#85B6FF→#529BEE→#20C9E8`；玻璃拟态三卡 180° 中心对称
  （主卡 88% 白居中，底卡 30%/45% 左上/右下各露一角）；蓝色进度环 `#4F8CFF` + 浅蓝指针
  `#7FB2FF`（长 9.4/宽 4.6）。新增 monochrome 主题图标；legacy 同步重绘。
- **改名「时账」**：用户从 20+ 候选选定（双关：时间账+钱账）；通知渠道名/体检通知标题同步改。
  渠道名系统固化，覆盖安装后系统设置可能仍显旧名。
- 设计踩坑：adaptive icon 主体必须居中（偏置层叠卡真机上明显歪）；矢量圆角 <25% 小尺寸读作矩形；
  用户要求逐轮真机+预览图迭代，共 20+ 方案。

Links: [[focusreminder-revived]]、[[android-build-environment]]。
