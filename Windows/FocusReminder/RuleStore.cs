using System;
using System.Collections.Generic;
using System.IO;
using System.Text.Json;

namespace FocusReminder
{
    /// <summary>规则的 JSON 持久化存储（保存在 %AppData%\FocusReminder\rules.json）。</summary>
    public class RuleStore
    {
        private readonly string _path;

        public RuleStore()
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                "FocusReminder");
            Directory.CreateDirectory(dir);
            _path = Path.Combine(dir, "rules.json");
        }

        public List<Rule> Load()
        {
            try
            {
                if (!File.Exists(_path)) return new List<Rule>();
                string json = File.ReadAllText(_path);
                var list = JsonSerializer.Deserialize<List<Rule>>(json);
                return list ?? new List<Rule>();
            }
            catch
            {
                return new List<Rule>();
            }
        }

        public void Save(IEnumerable<Rule> rules)
        {
            string json = JsonSerializer.Serialize(rules, new JsonSerializerOptions { WriteIndented = true });
            File.WriteAllText(_path, json);
        }

        public long NextId() => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
    }
}
