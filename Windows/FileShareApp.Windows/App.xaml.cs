using System;
using System.Windows;
using FileShareApp.Windows.Services;
using WpfApplication = System.Windows.Application;

namespace FileShareApp.Windows
{
    public partial class App : WpfApplication
    {
        protected override void OnStartup(StartupEventArgs e)
        {
            var settings = SettingsService.Load();
            Strings.Lang = settings.Language;
            ThemeManager.Apply(settings.Theme);
            base.OnStartup(e);
        }

        public static void ApplyTheme(string theme) => ThemeManager.Apply(theme);
    }
}
