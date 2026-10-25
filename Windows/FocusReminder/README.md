# 专注提醒（Windows 版）

监控你在**电脑上某个程序里停留多久**，超过设定时长就弹出提醒，可自定义停留时长、重复提醒间隔与提醒内容。

> 这是手机版「专注提醒」的 Windows 桌面版（从零用 C# 开发），监控对象从「手机 App」变为「电脑上的程序窗口」。

## 功能
- 选择要监控的 Windows 程序（自动列出当前运行的可见程序）
- 设置停留时长（时 : 分 : 秒）
- 可选「重复提醒间隔」：未确认时反复提醒（如每 2 分钟）
- 自定义提醒内容
- 到时长弹出提醒，可一键关闭当前程序

## 目录结构
```
FocusReminder/
├─ FocusReminder.csproj   # 项目文件（.NET 8 / WinForms）
├─ Program.cs             # 入口
├─ ForegroundWindow.cs    # 获取当前前台程序（Win API）
├─ Rule.cs / RuleStore.cs # 规则模型与 JSON 存储
├─ SessionStore.cs        # 会话状态
├─ Monitor.cs             # 监控检测引擎（5 秒轮询）
├─ MainForm.cs            # 主界面
├─ RuleDialog.cs          # 规则编辑对话框
└─ README.md
```

## 如何编译运行（任选其一）

### 方式一：Visual Studio（推荐）
1. 安装 **Visual Studio 2022**，勾选「.NET 桌面开发」工作负载
2. 双击打开 `FocusReminder.csproj`
3. 按 `F5` 直接运行；或「生成」→「生成解决方案」得到 exe

### 方式二：.NET SDK 命令行
1. 安装 **.NET 8 SDK**（https://dotnet.microsoft.com/download）
2. 在项目目录打开终端，执行：
   ```
   dotnet run
   ```
   或发布成单文件：
   ```
   dotnet publish -c Release -r win-x64 --self-contained -o out
   ```
   生成的 exe 在 `out\FocusReminder.exe`

## 快速使用
1. 顶部选择要监控的程序 →「＋ 添加规则」
2. 设置停留时长、是否重复提醒、提醒内容 → 保存
3. 点「开始监控」
4. 在该程序里停留超过时长 → 弹出提醒
   - 点「是」→ 尝试关闭当前程序并在确认后停止重复提醒
   - 点「否」→ 仅确认，若设置了重复间隔会按间隔继续提醒

## 说明
- 规则保存在 `%AppData%\FocusReminder\rules.json`
- Windows 桌面无手机后台限制，监控轮询稳定可靠
- 「关闭当前程序」为尽力而为：能正常关闭则关闭，否则建议手动退出
