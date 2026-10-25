using System;

namespace FocusReminder
{
    /// <summary>一条提醒规则：监控某个 Windows 程序，停留超过阈值提醒。</summary>
    public class Rule
    {
        public long Id { get; set; }
        public string ProcessName { get; set; } = "";
        public string DisplayName { get; set; } = "";
        public long ThresholdMillis { get; set; }
        public string Message { get; set; } = "";
        /// <summary>未确认时重复提醒间隔；0 = 不重复。</summary>
        public long RepeatIntervalMillis { get; set; }
    }
}
