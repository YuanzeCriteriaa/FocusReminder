using System;
using System.Windows.Forms;

namespace FocusReminder
{
    /// <summary>添加/编辑规则的对话框：程序、停留时长（时/分/秒）、重复提醒间隔、提醒内容。</summary>
    public class RuleDialog : Form
    {
        private readonly string _process;
        private readonly Rule? _existing;

        private readonly NumericUpDown _hh = new();
        private readonly NumericUpDown _mm = new();
        private readonly NumericUpDown _ss = new();
        private readonly CheckBox _cbRepeat = new();
        private readonly NumericUpDown _repHh = new();
        private readonly NumericUpDown _repMm = new();
        private readonly NumericUpDown _repSs = new();
        private readonly TextBox _txtMessage = new();

        public RuleDialog(string process, Rule? existing)
        {
            _process = process;
            _existing = existing;
            Text = existing == null ? "添加规则" : "编辑规则";
            StartPosition = FormStartPosition.CenterParent;
            ClientSize = new System.Drawing.Size(420, 420);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            BuildUi();
        }

        private void BuildUi()
        {
            var lbl = new Label
            {
                Text = $"监控程序：{_process}",
                AutoSize = true,
                Location = new System.Drawing.Point(20, 20)
            };

            // 停留时长
            var lblDur = new Label { Text = "停留超过（时:分:秒）：", AutoSize = true, Location = new System.Drawing.Point(20, 60) };
            ConfigurePicker(_hh, 0, 23, 20, 95);
            ConfigurePicker(_mm, 0, 59, 150, 95);
            ConfigurePicker(_ss, 0, 59, 280, 95);

            // 重复提醒
            var lblRep = new Label { Text = "重复提醒间隔：", AutoSize = true, Location = new System.Drawing.Point(20, 170) };
            _cbRepeat.Text = "启用重复提醒（未确认时反复提醒）";
            _cbRepeat.AutoSize = true;
            _cbRepeat.Location = new System.Drawing.Point(20, 200);
            _cbRepeat.CheckedChanged += (_, _) => ToggleRepeatPickers();
            ConfigurePicker(_repHh, 0, 23, 20, 240);
            ConfigurePicker(_repMm, 0, 59, 150, 240);
            ConfigurePicker(_repSs, 0, 59, 280, 240);

            // 提醒内容
            var lblMsg = new Label { Text = "提醒内容：", AutoSize = true, Location = new System.Drawing.Point(20, 300) };
            _txtMessage.Location = new System.Drawing.Point(20, 325);
            _txtMessage.Size = new System.Drawing.Size(360, 40);
            _txtMessage.Multiline = true;

            // 初始值
            long threshold = _existing?.ThresholdMillis ?? 0;
            if (threshold <= 0) threshold = 20_000;
            SetPickersFromMs(_hh, _mm, _ss, threshold);

            long rep = _existing?.RepeatIntervalMillis ?? 0;
            if (rep > 0)
            {
                _cbRepeat.Checked = true;
                SetPickersFromMs(_repHh, _repMm, _repSs, rep);
            }
            _txtMessage.Text = _existing?.Message ?? "";
            ToggleRepeatPickers();

            var btnOk = new Button { Text = "保存", DialogResult = DialogResult.OK, Location = new System.Drawing.Point(200, 380), Size = new System.Drawing.Size(90, 34) };
            var btnCancel = new Button { Text = "取消", DialogResult = DialogResult.Cancel, Location = new System.Drawing.Point(300, 380), Size = new System.Drawing.Size(90, 34) };
            AcceptButton = btnOk;
            CancelButton = btnCancel;

            Controls.Add(lbl);
            Controls.Add(lblDur); Controls.Add(_hh); Controls.Add(_mm); Controls.Add(_ss);
            Controls.Add(lblRep); Controls.Add(_cbRepeat);
            Controls.Add(_repHh); Controls.Add(_repMm); Controls.Add(_repSs);
            Controls.Add(lblMsg); Controls.Add(_txtMessage);
            Controls.Add(btnOk); Controls.Add(btnCancel);
        }

        private void ConfigurePicker(NumericUpDown np, int min, int max, int x, int y)
        {
            np.Minimum = min;
            np.Maximum = max;
            np.Location = new System.Drawing.Point(x, y);
            np.Size = new System.Drawing.Size(80, 24);
            np.Width = 80;
        }

        private static void SetPickersFromMs(NumericUpDown h, NumericUpDown m, NumericUpDown s, long ms)
        {
            long total = ms / 1000;
            h.Value = (total / 3600) % 24;
            m.Value = (total % 3600) / 60;
            s.Value = total % 60;
        }

        private void ToggleRepeatPickers()
        {
            bool on = _cbRepeat.Checked;
            _repHh.Enabled = on; _repMm.Enabled = on; _repSs.Enabled = on;
        }

        public Rule ResultRule()
        {
            long id = _existing?.Id ?? new RuleStore().NextId();
            return new Rule
            {
                Id = id,
                ProcessName = _process,
                DisplayName = _process,
                ThresholdMillis = GetMs(_hh, _mm, _ss),
                Message = _txtMessage.Text.Trim(),
                RepeatIntervalMillis = _cbRepeat.Checked ? GetMs(_repHh, _repMm, _repSs) : 0
            };
        }

        private static long GetMs(NumericUpDown h, NumericUpDown m, NumericUpDown s)
            => ((long)h.Value * 3600 + (long)m.Value * 60 + (long)s.Value) * 1000L;
    }
}
