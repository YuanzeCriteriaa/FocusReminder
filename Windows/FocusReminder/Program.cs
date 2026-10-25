using System;
using System.Windows.Forms;

namespace FocusReminder
{
    internal static class Program
    {
        [STAThread]
        static void Main()
        {
            // 150% 高分屏缩放：用 PerMonitorV2 精确缩放，避免控件截半
            Application.SetHighDpiMode(HighDpiMode.PerMonitorV2);
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new MainForm());
        }
    }
}

