using System.Collections.Generic;
using System.Linq;

namespace FocusReminder
{
    /// <summary>每条规则的内存会话状态：会话起点、最近提醒时间、是否已确认。</summary>
    public class SessionStore
    {
        private readonly Dictionary<long, long> _starts = new();
        private readonly Dictionary<long, long> _lastNotified = new();
        private readonly HashSet<long> _acknowledged = new();

        public long GetOrCreateStart(long ruleId, long now)
        {
            if (_starts.TryGetValue(ruleId, out long v) && v != 0) return v;
            _starts[ruleId] = now;
            return now;
        }

        public long? GetLastNotified(long ruleId)
            => _lastNotified.TryGetValue(ruleId, out long v) ? (long?)v : null;

        public void MarkNotified(long ruleId, long now) => _lastNotified[ruleId] = now;

        public void MarkAcknowledged(long ruleId, bool ack = true)
        {
            if (ack) _acknowledged.Add(ruleId);
            else _acknowledged.Remove(ruleId);
        }

        public bool IsAcknowledged(long ruleId) => _acknowledged.Contains(ruleId);

        public void ClearActive()
        {
            _starts.Clear();
            _lastNotified.Clear();
            _acknowledged.Clear();
        }
    }
}
