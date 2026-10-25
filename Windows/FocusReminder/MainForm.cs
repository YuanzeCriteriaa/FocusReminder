using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Windows.Forms;

namespace FocusReminder
{
    /// <summary>
    /// 主界面：管理规则、启动/停止监控、接收提醒。
    /// 纯代码构建界面，无需 Designer 文件。
    /// </summary>
    public class MainForm : Form
    {
        private readonly RuleStore _store = new();
        private Monitor? _monitor;

        // 控件
        private ComboBox _cmbProcess = null!;
        private Button _btnRefresh = null!;
        private Button _btnAdd = null!;
        private ListView _listView = null!;
        private Button _btnStart = null!;
        private Button _btnStop = null!;
        private List<ForegroundWindow.ProcItem> _procItems = new();

        public MainForm()
        {
            AutoScaleMode = AutoScaleMode.Dpi;
            BuildUi();
            LoadRules();
            RefreshProcessList();
        }

        private void BuildUi()
        {
            Text = "专注提醒（Windows 版）";
            StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(760, 560);
            MinimumSize = new Size(700, 540);

            // 顶部第一行：标签 + 下拉框 + 刷新按钮（横向排布）
            var rowProcess = new FlowLayoutPanel
            {
                Dock = DockStyle.Top,
                Height = 44,
                Padding = new Padding(6, 6, 6, 0),
                WrapContents = false,
                AutoScroll = false
            };

            var lbl = new Label
            {
                Text = "监控程序：",
                AutoSize = true,
                Margin = new Padding(0, 10, 6, 0)
            };

            _cmbProcess = new ComboBox
            {
                DropDownStyle = ComboBoxStyle.DropDownList,
                Width = 300,
                Margin = new Padding(0, 6, 6, 0)
            };

            _btnRefresh = new Button
            {
                Text = "刷新列表",
                AutoSize = true,
                AutoSizeMode = AutoSizeMode.GrowAndShrink,
                MinimumSize = new Size(80, 30),
                Margin = new Padding(6, 6, 0, 0)
            };
            _btnRefresh.Click += (_, _) => RefreshProcessList();

            rowProcess.Controls.Add(lbl);
            rowProcess.Controls.Add(_cmbProcess);
            rowProcess.Controls.Add(_btnRefresh);

            // 顶部第二行：添加规则（独立通栏，必定可见）
            _btnAdd = new Button
            {
                Text = "＋ 添加提醒规则",
                Dock = DockStyle.Top,
                Height = 40,
                Padding = new Padding(6)
            };
            _btnAdd.Click += (_, _) => ShowAddRuleDialog();

            var panelTop = new Panel
            {
                Dock = DockStyle.Top,
                Height = 90,
                Padding = new Padding(0),
                Margin = new Padding(0)
            };
            panelTop.Controls.Add(_btnAdd);
            panelTop.Controls.Add(rowProcess);

            var btnAddRule = new Button { Text = "＋ 添加提醒规则", Dock = DockStyle.Top, Height = 40, Padding = new Padding(6) };
            btnAddRule.Click += (_, _) => ShowAddRuleDialog();

            _listView = new ListView
            {
                Dock = DockStyle.Fill,
                View = View.Details,
                FullRowSelect = true,
                MultiSelect = false
            };
            _listView.Columns.Add("程序", 160);
            _listView.Columns.Add("停留时长", 120);
            _listView.Columns.Add("重复提醒", 110);
            _listView.Columns.Add("提醒内容", 140);
            _listView.KeyUp += (_, e) =>
            {
                if (e.KeyCode == Keys.Delete) RemoveSelectedRule();
            };

            var btnEdit = new Button { Text = "编辑选中", Dock = DockStyle.Top, Height = 36, Margin = new Padding(3) };
            btnEdit.Click += (_, _) => EditSelectedRule();
            var btnDelete = new Button { Text = "删除选中", Dock = DockStyle.Top, Height = 36, Margin = new Padding(3) };
            btnDelete.Click += (_, _) => RemoveSelectedRule();

            _btnStart = new Button { Text = "▶ 开始监控", Dock = DockStyle.Top, Height = 48 };
            _btnStart.Click += (_, _) => StartMonitoring();
            _btnStop = new Button { Text = "■ 停止监控", Dock = DockStyle.Top, Height = 48 };
            _btnStop.Click += (_, _) => StopMonitoring();

            // 右侧按钮列（编辑/删除）
            var btnCol = new Panel { Width = 110, Dock = DockStyle.Right };
            btnCol.Controls.Add(btnDelete);
            btnCol.Controls.Add(btnEdit);

            // 列表区
            var listPanel = new Panel { Dock = DockStyle.Fill };
            listPanel.Controls.Add(_listView);
            listPanel.Controls.Add(btnCol);

            // 底部监控控制
            var bottom = new Panel { Dock = DockStyle.Bottom, Height = 100 };
            bottom.Controls.Add(_btnStop);
            bottom.Controls.Add(_btnStart);
            _btnStart.Dock = DockStyle.Top;
            _btnStop.Dock = DockStyle.Top;

            Controls.Add(listPanel);
            Controls.Add(panelTop);
            Controls.Add(bottom);
        }

        private void RefreshProcessList()
        {
            _procItems = ForegroundWindow.ListVisibleItems();
            _cmbProcess.Items.Clear();
            foreach (var it in _procItems) _cmbProcess.Items.Add(it);
            if (_procItems.Count > 0) _cmbProcess.SelectedIndex = 0;
        }

        private void LoadRules()
        {
            _listView.Items.Clear();
            foreach (var r in _store.Load())
            {
                _listView.Items.Add(new ListViewItem(new[]
                {
                    r.DisplayName,
                    FormatDuration(r.ThresholdMillis),
                    FormatInterval(r.RepeatIntervalMillis),
                    r.Message
                }) { Tag = r });
            }
        }

        private void ShowAddRuleDialog()
        {
            var sel = _cmbProcess.SelectedItem as ForegroundWindow.ProcItem;
            if (sel == null || string.IsNullOrEmpty(sel.ProcessName))
            {
                MessageBox.Show("请先在顶部选择一个要监控的程序。", "提示", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }

            using var dlg = new RuleDialog(sel.ProcessName, null);
            if (dlg.ShowDialog(this) == DialogResult.OK)
            {
                _store.Save(_store.Load().Append(dlg.ResultRule()).ToList());
                LoadRules();
            }
        }

        private void EditSelectedRule()
        {
            if (_listView.SelectedItems.Count == 0) return;
            var rule = (Rule)_listView.SelectedItems[0].Tag;
            using var dlg = new RuleDialog(rule.ProcessName, rule);
            if (dlg.ShowDialog(this) == DialogResult.OK)
            {
                var rules = _store.Load();
                rules.RemoveAll(r => r.Id == rule.Id);
                rules.Add(dlg.ResultRule());
                _store.Save(rules);
                LoadRules();
            }
        }

        private void RemoveSelectedRule()
        {
            if (_listView.SelectedItems.Count == 0) return;
            var rule = (Rule)_listView.SelectedItems[0].Tag;
            var rules = _store.Load();
            rules.RemoveAll(r => r.Id == rule.Id);
            _store.Save(rules);
            LoadRules();
        }

        private void StartMonitoring()
        {
            var rules = _store.Load();
            if (rules.Count == 0)
            {
                MessageBox.Show("请先添加至少一条规则。", "提示", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }

            if (_monitor != null) { _monitor.Dispose(); _monitor = null; }
            _monitor = new Monitor(this);
            _monitor.Notify += ShowReminder;
            _monitor.Enabled = true;

            _btnStart.Enabled = false;
            _btnStop.Enabled = true;
            MessageBox.Show("监控已启动：当你在设定的程序中停留超过时长，将弹出提醒。", "专注提醒",
                MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        private void StopMonitoring()
        {
            _monitor?.Dispose();
            _monitor = null;
            _btnStart.Enabled = true;
            _btnStop.Enabled = false;
            MessageBox.Show("监控已停止。", "专注提醒", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        private void ShowReminder(string content)
        {
            var result = MessageBox.Show(content + "\n\n是否退出当前程序？",
                "专注提醒", MessageBoxButtons.YesNo, MessageBoxIcon.Warning);
            // 用户确认（点“我知道了”）后停止重复提醒
            _monitor?.Acknowledge();
            // 点“是”可关闭前台程序（尽力而为）
            if (result == DialogResult.Yes)
            {
                try
                {
                    var proc = System.Diagnostics.Process.GetProcesses()
                        .FirstOrDefault(p => p.Id == 0); // 占位，见下方 CloseActiveApp
                        CloseActiveApp();
                    _monitor?.Acknowledge();
                }
                catch { /* 忽略 */ }
            }
        }

        // 尽力关闭当前前台程序（通过任务栏/结束进程；失败则忽略）
        private void CloseActiveApp()
        {
            // 通过主窗口句柄结束前台进程
            IntPtr hwnd = Win32.GetForegroundWindowSafe();
            if (hwnd == IntPtr.Zero) return;
            uint pid;
            Win32.GetWindowThreadProcessIdSafe(hwnd, out pid);
            if (pid == 0) return;
            try
            {
                using var p = System.Diagnostics.Process.GetProcessById((int)pid);
                if (!p.CloseMainWindow())
                {
                    // 关闭失败则强制结束
                    p.Kill(entireProcessTree: true);
                }
            }
            catch { /* 忽略 */ }
        }

        public static string FormatDuration(long ms)
        {
            long total = ms / 1000;
            long h = total / 3600, m = (total % 3600) / 60, s = total % 60;
            return $"{h:D2}:{m:D2}:{s:D2}";
        }

        public static string FormatInterval(long ms)
        {
            if (ms <= 0) return "不重复";
            long total = ms / 1000;
            long h = total / 3600, m = (total % 3600) / 60, s = total % 60;
            if (h > 0) return $"每{h}时{m}分";
            if (m > 0) return $"每{m}分{s}秒";
            return $"每{s}秒";
        }

        private static class Win32
        {
            [System.Runtime.InteropServices.DllImport("user32.dll")]
            public static extern IntPtr GetForegroundWindow();

            [System.Runtime.InteropServices.DllImport("user32.dll")]
            public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);

            public static IntPtr GetForegroundWindowSafe()
            {
                try { return GetForegroundWindow(); } catch { return IntPtr.Zero; }
            }
            public static void GetWindowThreadProcessIdSafe(IntPtr w, out uint pid)
            {
                pid = 0;
                try { GetWindowThreadProcessId(w, out pid); } catch { }
            }
        }
    }
}
