using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;

namespace FocusReminder
{
    /// <summary>
    /// 通过 Windows API 获取当前前台窗口及其所在进程信息。
    /// 相当于手机版“检测当前前台应用”的那一环。
    /// </summary>
    public static class ForegroundWindow
    {
        private delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

        [DllImport("user32.dll")]
        private static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll")]
        private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);

        [DllImport("user32.dll")]
        private static extern bool IsWindowVisible(IntPtr hWnd);

        [DllImport("user32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
        private static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);

        [DllImport("user32.dll")]
        private static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);

        /// <summary>当前前台窗口的程序描述（进程名），找不到返回 null。</summary>
        public static string? GetActiveProcessName()
        {
            IntPtr hwnd = GetForegroundWindow();
            if (hwnd == IntPtr.Zero) return null;

            uint pid;
            GetWindowThreadProcessId(hwnd, out pid);
            if (pid == 0) return null;

            // 排除我们自己（专注提醒窗口）
            using var self = Process.GetCurrentProcess();
            if (pid == (uint)self.Id) return null;

            try
            {
                using var proc = Process.GetProcessById((int)pid);
                return proc.ProcessName;
            }
            catch
            {
                return null;
            }
        }

        /// <summary>当前前台窗口的窗口标题，找不到返回 null。</summary>
        public static string? GetActiveWindowTitle()
        {
            IntPtr hwnd = GetForegroundWindow();
            if (hwnd == IntPtr.Zero) return null;
            var sb = new StringBuilder(512);
            GetWindowText(hwnd, sb, sb.Capacity);
            string t = sb.ToString().Trim();
            return t.Length == 0 ? null : t;
        }

        /// <summary>枚举有可见窗口、可被列表选择的目标程序（去重）。</summary>
        public static List<string> ListVisibleProcesses()
        {
            var result = new List<string>();
            EnumWindows((hwnd, _) =>
            {
                if (!IsWindowVisible(hwnd)) return true;

                uint pid;
                GetWindowThreadProcessId(hwnd, out pid);
                if (pid == 0) return true;
                try
                {
                    using var self = Process.GetCurrentProcess();
                    if (pid == (uint)self.Id) return true;

                    using var proc = Process.GetProcessById((int)pid);
                    if (string.IsNullOrEmpty(proc.ProcessName)) return true;
                    if (!result.Contains(proc.ProcessName))
                        result.Add(proc.ProcessName);
                }
                catch
                {
                    // 忽略无法读取的进程
                }
                return true;
            }, IntPtr.Zero);

            result.Sort(StringComparer.OrdinalIgnoreCase);
            return result;
        }

        /// <summary>一个可选监控项：进程名（匹配用）+ 可读显示名（优先用窗口标题，往往为中文）。</summary>
        public sealed class ProcItem
        {
            public string ProcessName { get; set; } = "";
            public string DisplayName { get; set; } = "";
            public override string ToString() => DisplayName;
        }

        /// <summary>列出所有运行中的进程作为可选监控程序，并用窗口标题作为可读名（双路兜底，覆盖更多中文应用）。</summary>
        public static List<ProcItem> ListVisibleItems()
        {
            var selfId = Process.GetCurrentProcess().Id;

            // 1) 收集所有运行中的进程：pid -> (进程名, MainWindowTitle 兜底)
            var pids = new Dictionary<uint, (string name, string mwt)>();
            foreach (var proc in Process.GetProcesses())
            {
                try
                {
                    if (proc.Id == selfId) continue;
                    string pn = proc.ProcessName;
                    if (string.IsNullOrEmpty(pn)) continue;
                    string mwt;
                    try { mwt = proc.MainWindowTitle?.Trim() ?? ""; }
                    catch { mwt = ""; }
                    pids[(uint)proc.Id] = (pn, mwt);
                }
                catch { }
                finally { try { proc.Dispose(); } catch { } }
            }

            // 2) 用 EnumWindows 收集每个进程有非空标题的窗口（不要求可见）
            var titles = new Dictionary<uint, string>();
            EnumWindows((hwnd, _) =>
            {
                uint pid;
                GetWindowThreadProcessId(hwnd, out pid);
                if (pid == 0) return true;
                if (pids.ContainsKey(pid))
                {
                    var sb = new StringBuilder(512);
                    GetWindowText(hwnd, sb, sb.Capacity);
                    string t = sb.ToString().Trim();
                    if (t.Length > 0 && !titles.ContainsKey(pid)) titles[pid] = t;
                }
                return true;
            }, IntPtr.Zero);

            // 3) 汇总可读名：窗口标题 > MainWindowTitle > 进程名
            var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (var kv in pids)
            {
                string pn = kv.Value.name;
                if (IsNoiseProcess(pn)) continue;
                string display = titles.TryGetValue(kv.Key, out string? t) && !string.IsNullOrEmpty(t)
                    ? t
                    : (!string.IsNullOrEmpty(kv.Value.mwt) ? kv.Value.mwt : pn);
                if (!map.ContainsKey(pn))
                    map[pn] = display;
                else if (display != pn)
                    map[pn] = display;
            }

            return map
                .Select(e => new ProcItem { ProcessName = e.Key, DisplayName = e.Value })
                .OrderBy(x => x.ProcessName, StringComparer.OrdinalIgnoreCase)
                .ToList();
        }

        /// <summary>忽略常见系统进程，避免列表过于杂乱。</summary>
        private static bool IsNoiseProcess(string name)
        {
            switch (name.ToLowerInvariant())
            {
                case "svchost":
                case "conhost":
                case "winlogon":
                case "csrss":
                case "lsass":
                case "smss":
                case "fontdrvhost":
                case "dwm":
                case "runtimebroker":
                case "shellexperiencehost":
                case "searchhost":
                case "system":
                case "idle":
                case "spoolsv":
                case "services":
                    return true;
                default:
                    return false;
            }
        }
    }
}
