using System.Collections.Generic;
using System.Windows.Media;
using WpfColor = System.Windows.Media.Color;

namespace FileShareApp.Windows.Services
{
    // Раньше тема переключалась заменой целого MergedDictionary (Themes/Light|DarkTheme.xaml).
    // Это иногда не обновляло уже открытые окна корректно. Более надёжный способ —
    // менять значения конкретных ключей прямо в Application.Resources: WPF гарантированно
    // уведомляет все элементы, использующие DynamicResource с этими ключами.
    public static class ThemeManager
    {
        private static readonly Dictionary<string, WpfColor> LightPalette = new()
        {
            ["BackgroundBrush"] = WpfColor.FromRgb(0xFF, 0xFF, 0xFF),
            ["SurfaceBrush"] = WpfColor.FromRgb(0xF5, 0xF5, 0xF7),
            ["CardBrush"] = WpfColor.FromRgb(0xFF, 0xFF, 0xFF),
            ["TextPrimaryBrush"] = WpfColor.FromRgb(0x1A, 0x1A, 0x1A),
            ["TextSecondaryBrush"] = WpfColor.FromRgb(0x76, 0x76, 0x76),
            ["AccentBrush"] = WpfColor.FromRgb(0xE6, 0x00, 0x23),
            ["AccentHoverBrush"] = WpfColor.FromRgb(0xC8, 0x00, 0x1F),
            ["BorderBrush"] = WpfColor.FromRgb(0xE5, 0xE5, 0xE5),
            ["IconBrush"] = WpfColor.FromRgb(0x33, 0x33, 0x33),
            ["SuccessBrush"] = WpfColor.FromRgb(0x2E, 0x7D, 0x32),
        };

        private static readonly Dictionary<string, WpfColor> DarkPalette = new()
        {
            ["BackgroundBrush"] = WpfColor.FromRgb(0x12, 0x12, 0x12),
            ["SurfaceBrush"] = WpfColor.FromRgb(0x1E, 0x1E, 0x1E),
            ["CardBrush"] = WpfColor.FromRgb(0x24, 0x24, 0x24),
            ["TextPrimaryBrush"] = WpfColor.FromRgb(0xF2, 0xF2, 0xF2),
            ["TextSecondaryBrush"] = WpfColor.FromRgb(0xA0, 0xA0, 0xA0),
            ["AccentBrush"] = WpfColor.FromRgb(0xE6, 0x00, 0x23),
            ["AccentHoverBrush"] = WpfColor.FromRgb(0xFF, 0x33, 0x55),
            ["BorderBrush"] = WpfColor.FromRgb(0x33, 0x33, 0x33),
            ["IconBrush"] = WpfColor.FromRgb(0xE0, 0xE0, 0xE0),
            ["SuccessBrush"] = WpfColor.FromRgb(0x66, 0xBB, 0x6A),
        };

        public static void Apply(string theme)
        {
            var palette = theme == "Dark" ? DarkPalette : LightPalette;
            var resources = System.Windows.Application.Current.Resources;

            foreach (var (key, color) in palette)
            {
                resources[key] = new SolidColorBrush(color);
            }
        }
    }
}
