using System;
using System.IO;
using System.Text.Json;

namespace FileShareApp.Windows.Services
{
    public class AppSettings
    {
        public string Theme { get; set; } = "Light"; // "Light" | "Dark"
        public string Language { get; set; } = "en"; // "en" | "ru" — English by default
        public string DownloadFolder { get; set; } = GetDefaultDownloadFolder();
        public string DeviceName { get; set; } = Environment.MachineName;
        public string DeviceId { get; set; } = Guid.NewGuid().ToString();
        public int ParallelStreams { get; set; } = 3;

        // .NET has no Environment.SpecialFolder.Downloads — the standard folder lives
        // at <user profile>\Downloads on every normal Windows installation.
        private static string GetDefaultDownloadFolder()
        {
            var downloads = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads");
            return Directory.Exists(downloads)
                ? downloads
                : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "LocalShare");
        }
    }

    public static class SettingsService
    {
        private static readonly string SettingsDir =
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "LocalShare");

        private static readonly string SettingsFile = Path.Combine(SettingsDir, "settings.json");

        private static AppSettings? _cache;

        public static AppSettings Load()
        {
            if (_cache != null) return _cache;

            try
            {
                if (File.Exists(SettingsFile))
                {
                    var json = File.ReadAllText(SettingsFile);
                    var loaded = JsonSerializer.Deserialize<AppSettings>(json);
                    if (loaded != null)
                    {
                        _cache = loaded;
                        return _cache;
                    }
                }
            }
            catch
            {
                // повреждённый файл настроек — используем значения по умолчанию
            }

            _cache = new AppSettings();
            Directory.CreateDirectory(_cache.DownloadFolder);
            Save(_cache);
            return _cache;
        }

        public static void Save(AppSettings settings)
        {
            _cache = settings;
            Directory.CreateDirectory(SettingsDir);
            Directory.CreateDirectory(settings.DownloadFolder);
            var json = JsonSerializer.Serialize(settings, new JsonSerializerOptions { WriteIndented = true });
            File.WriteAllText(SettingsFile, json);
        }
    }
}
