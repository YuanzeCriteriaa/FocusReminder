using System;
using System.Linq;
using System.Windows.Forms;

namespace FocusReminder
{
    /// <summary>
    /// 监控引擎：定期检查当前前台程序，累计在该程序停留的时长，达到阈值则提醒。
    /// Windows 无手机后台限制，使用 System.Windows.Forms.Timer 轮询即可稳定运行。
    /// </summary>
    public class Monitor : IDisposable
    {
        private readonly RuleStore _store = new();
        private readonly SessionStore _session = new();
        private readonly System.Windows.Forms.Timer _timer;
        private bool _enabled;
        private readonly MainForm _form;

        private const int PollIntervalMs = 5000;

        public event Action<string>? Notify; // 需要弹出提醒（传入规则展示文本）

        public Monitor(MainForm form)
        {
            _form = form;
            _timer = new System.Windows.Forms.Timer { Interval = PollIntervalMs };
            _timer.Tick += (_, _) => Tick();
        }

        public bool Enabled
        {
            get => _enabled;
            set
            {
                _enabled = value;
                if (value)
                {
                    _session.ClearActive();
                    _timer.Start();
                }
                else
                {
                    _timer.Stop();
                }
            }
        }

        private void Tick()
        {
            if (!_enabled) return;

            var rules = _store.Load();
            if (rules.Count == 0) return;

            string? current = ForegroundWindow.GetActiveProcessName();
            if (current == null)
            {
                _session.ClearActive();
                return;
            }

            var rule = rules.FirstOrDefault(r =>
                string.Equals(r.ProcessName, current, StringComparison.OrdinalIgnoreCase));

            long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

            if (rule == null)
            {
                _session.ClearActive();
                return;
            }

            long sessionStart = _session.GetOrCreateStart(rule.Id, now);
            long elapsed = now - sessionStart;
            if (elapsed < rule.ThresholdMillis)
            {
                return; // 尚未达到阈值
            }

            if (rule.RepeatIntervalMillis > 0)
            {
                // 重复提醒模式
                if (_session.IsAcknowledged(rule.Id))
                {
                    long? lastNotified = _session.GetLastNotified(rule.Id);
                    if (lastNotified != null && now - lastNotified.Value < rule.ThresholdMillis)
                        return;
                    Fire(rule);
                    _session.MarkNotified(rule.Id, now);
                }
                else
                {
                    long? lastAlert = _session.GetLastNotified(rule.Id);
                    if (lastAlert == null || now - lastAlert.Value >= rule.RepeatIntervalMillis)
                    {
                        Fire(rule);
                        _session.MarkNotified(rule.Id, now);
                    }
                }
            }
            else
            {
                // 不重复模式：一个阈值窗口内只提醒一次
                long? lastNotified = _session.GetLastNotified(rule.Id);
                if (lastNotified != null && now - lastNotified.Value < rule.ThresholdMillis)
                    return;
                Fire(rule);
                _session.MarkNotified(rule.Id, now);
            }
        }

        private void Fire(Rule rule)
        {
            string content = string.IsNullOrWhiteSpace(rule.Message)
                ? $"{rule.DisplayName}: 已连续使用超过设定时长，请注意休息。"
                : rule.Message;
            Notify?.Invoke(content);
        }

        public void Acknowledge()
        {
            // 用户点了“我知道了”，停止所有规则的重复提醒并清空会话
            var rules = _store.Load();
            foreach (var r in rules) _session.MarkAcknowledged(r.Id, true);
            _session.ClearActive();
        }

        public void Dispose()
        {
            _enabled = false;
            _timer.Stop();
            _timer.Dispose();
        }
    }
}
