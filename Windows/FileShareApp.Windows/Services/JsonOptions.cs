using System.Text.Json;

namespace FileShareApp.Windows.Services
{
    // Общие настройки JSON для всего протокола. camelCase выбран, чтобы формат совпадал
    // с тем, что естественно пишется на Android (org.json), плюс регистронезависимый
    // разбор на случай расхождений — так протокол одинаково понятен обеим платформам.
    public static class JsonOptions
    {
        public static readonly JsonSerializerOptions Options = new()
        {
            PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
            PropertyNameCaseInsensitive = true
        };
    }
}
