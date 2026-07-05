using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using FileShareApp.Windows.Models;
using FileShareApp.Windows.Services;

namespace FileShareApp.Windows
{
    public partial class MainWindow : Window
    {
        private enum Screen { Home, DeviceList, Settings }

        private readonly DiscoveryService _discovery;
        private readonly TransferServer _server;
        private AppSettings _settings;

        private TransferHeader? _pendingHeader;
        private Action<bool>? _pendingRespond;

        public MainWindow()
        {
            InitializeComponent();

            _settings = SettingsService.Load();

            _discovery = new DiscoveryService(_settings.DeviceId, _settings.DeviceName);
            _discovery.DeviceUpdated += (_) => Dispatcher.Invoke(RefreshDeviceList);
            _discovery.DeviceLost += (_) => Dispatcher.Invoke(RefreshDeviceList);
            _discovery.Start();

            _server = new TransferServer();
            _server.IncomingTransferRequested += Server_IncomingTransferRequested;
            _server.Progress += Server_Progress;
            _server.Start(DiscoveryService.TransferPort);

            Closing += (_, _) => { _discovery.Dispose(); _server.Dispose(); };

            ApplyLocalization();
            ShowScreen(Screen.Home);
        }

        // ---------- Localization ----------

        private void ApplyLocalization()
        {
            Title = Strings.Get("AppTitle");
            HomeTitleText.Text = Strings.Get("AppTitle");
            SendButton.Content = Strings.Get("SendFile");
            NoDevicesText.Text = Strings.Get("NoDevicesYet");

            LblDeviceName.Text = Strings.Get("DeviceName");
            LblTheme.Text = Strings.Get("Theme");
            LightThemeRadio.Content = Strings.Get("ThemeLight");
            DarkThemeRadio.Content = Strings.Get("ThemeDark");
            LblLanguage.Text = Strings.Get("Language");
            LblDownloadFolder.Text = Strings.Get("DownloadFolder");
            BrowseButton.Content = Strings.Get("Browse");
            LblParallelStreams.Text = Strings.Get("ParallelStreams");
            SaveSettingsButton.Content = Strings.Get("Save");

            DeclineBtn.Content = Strings.Get("Decline");
            AcceptBtn.Content = Strings.Get("Accept");
        }

        // ---------- Navigation ----------

        private void ShowScreen(Screen screen)
        {
            HomeView.Visibility = screen == Screen.Home ? Visibility.Visible : Visibility.Collapsed;
            DeviceListView.Visibility = screen == Screen.DeviceList ? Visibility.Visible : Visibility.Collapsed;
            SettingsView.Visibility = screen == Screen.Settings ? Visibility.Visible : Visibility.Collapsed;

            HomeTopBar.Visibility = screen == Screen.Home ? Visibility.Visible : Visibility.Collapsed;
            SettingsButton.Visibility = screen == Screen.Home ? Visibility.Visible : Visibility.Collapsed;
            SubTopBar.Visibility = screen == Screen.Home ? Visibility.Collapsed : Visibility.Visible;

            if (screen == Screen.DeviceList)
            {
                ScreenTitleText.Text = Strings.Get("ChooseDevice");
                RefreshDeviceList();
            }
            else if (screen == Screen.Settings)
            {
                ScreenTitleText.Text = Strings.Get("Settings");
                LoadSettingsIntoForm();
            }
        }

        private void SettingsButton_Click(object sender, RoutedEventArgs e) => ShowScreen(Screen.Settings);

        private void SendButton_Click(object sender, RoutedEventArgs e) => ShowScreen(Screen.DeviceList);

        private void BackButton_Click(object sender, RoutedEventArgs e) => ShowScreen(Screen.Home);

        private void RefreshDeviceList()
        {
            var devices = _discovery.Devices.Values.OrderBy(d => d.Name).ToList();
            DevicesList.ItemsSource = devices;
            NoDevicesText.Visibility = devices.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        // ---------- Settings (embedded screen, explicit Save button) ----------

        private void LoadSettingsIntoForm()
        {
            DeviceNameBox.Text = _settings.DeviceName;
            DownloadFolderBox.Text = _settings.DownloadFolder;
            ParallelSlider.Value = _settings.ParallelStreams;
            ParallelValueLabel.Text = Strings.Get("StreamsCount", _settings.ParallelStreams);

            if (_settings.Theme == "Dark") DarkThemeRadio.IsChecked = true;
            else LightThemeRadio.IsChecked = true;

            if (_settings.Language == Strings.Russian) RussianRadio.IsChecked = true;
            else EnglishRadio.IsChecked = true;

            SavedConfirmationText.Text = "";
        }

        private void ParallelSlider_ValueChanged(object sender, RoutedPropertyChangedEventArgs<double> e)
        {
            // WPF can raise this event while the window is still being constructed
            // (e.g. when the Slider's Value is coerced to Minimum right after parsing
            // the XAML), before every named element below it has been wired up yet.
            if (ParallelValueLabel == null) return;
            ParallelValueLabel.Text = Strings.Get("StreamsCount", (int)e.NewValue);
        }

        private void BrowseFolder_Click(object sender, RoutedEventArgs e)
        {
            using var dlg = new System.Windows.Forms.FolderBrowserDialog
            {
                Description = Strings.Get("ChooseDownloadFolderTitle"),
                SelectedPath = DownloadFolderBox.Text
            };
            if (dlg.ShowDialog() == System.Windows.Forms.DialogResult.OK)
            {
                DownloadFolderBox.Text = dlg.SelectedPath;
            }
        }

        // Settings are only persisted when the user explicitly presses Save —
        // nothing is written to disk just from moving a slider or typing a name.
        private void SaveSettings_Click(object sender, RoutedEventArgs e)
        {
            _settings.DeviceName = string.IsNullOrWhiteSpace(DeviceNameBox.Text) ? _settings.DeviceName : DeviceNameBox.Text.Trim();
            _settings.DownloadFolder = string.IsNullOrWhiteSpace(DownloadFolderBox.Text) ? _settings.DownloadFolder : DownloadFolderBox.Text;
            _settings.Theme = DarkThemeRadio.IsChecked == true ? "Dark" : "Light";
            _settings.Language = RussianRadio.IsChecked == true ? Strings.Russian : Strings.English;
            _settings.ParallelStreams = (int)ParallelSlider.Value;

            try
            {
                SettingsService.Save(_settings);
            }
            catch (Exception ex)
            {
                SavedConfirmationText.Text = $"Error saving settings: {ex.Message}";
                return;
            }

            _discovery.UpdateSelfName(_settings.DeviceName);
            App.ApplyTheme(_settings.Theme);
            Strings.Lang = _settings.Language;
            ApplyLocalization();
            LoadSettingsIntoForm();

            SavedConfirmationText.Text = Strings.Get("SavedConfirmation");
        }

        // ---------- Sending ----------

        private async void DeviceCard_Click(object sender, MouseButtonEventArgs e)
        {
            if (((FrameworkElement)sender).Tag is not DeviceInfo device) return;

            var dialog = new SendChoiceDialog { Owner = this };
            var accepted = dialog.ShowDialog() == true;

            List<string> paths = new();

            if (accepted && dialog.Choice == SendChoice.Files)
            {
                var dlg = new Microsoft.Win32.OpenFileDialog { Multiselect = true, Title = Strings.Get("ChooseFilesTitle") };
                if (dlg.ShowDialog() == true) paths.AddRange(dlg.FileNames);
            }
            else if (accepted && dialog.Choice == SendChoice.Folder)
            {
                using var dlg = new System.Windows.Forms.FolderBrowserDialog { Description = Strings.Get("ChooseFolderTitle") };
                if (dlg.ShowDialog() == System.Windows.Forms.DialogResult.OK) paths.Add(dlg.SelectedPath);
            }
            else
            {
                return;
            }

            if (paths.Count == 0) return;

            ShowScreen(Screen.Home);
            ShowProgressCard(Strings.Get("Sending", device.Name));

            var progress = new Progress<SendProgress>(p =>
            {
                if (p.Error != null)
                {
                    ProgressLabel.Text = Strings.Get("SendError", p.Error);
                    HideProgressCardDelayed();
                    return;
                }
                if (p.Declined)
                {
                    ProgressLabel.Text = Strings.Get("Declined");
                    HideProgressCardDelayed();
                    return;
                }
                if (p.TotalBytes > 0)
                {
                    var pct = Math.Min(100.0, 100.0 * p.BytesSent / p.TotalBytes);
                    ProgressBar.Value = pct;
                    ProgressLabel.Text = p.Completed
                        ? Strings.Get("Done")
                        : Strings.Get("SendingPct", device.Name, (int)pct);
                }
                if (p.Completed) HideProgressCardDelayed();
            });

            try
            {
                await TransferClient.SendAsync(device.IpAddress, device.Port, _settings.DeviceName, paths, progress, default);
            }
            catch (Exception ex)
            {
                ProgressLabel.Text = Strings.Get("SendError", ex.Message);
                HideProgressCardDelayed();
            }
        }

        private void ShowProgressCard(string text)
        {
            ProgressLabel.Text = text;
            ProgressBar.Value = 0;
            ProgressCard.Visibility = Visibility.Visible;
        }

        private async void HideProgressCardDelayed()
        {
            await System.Threading.Tasks.Task.Delay(2500);
            Dispatcher.Invoke(() => ProgressCard.Visibility = Visibility.Collapsed);
        }

        // ---------- Receiving ----------

        private void Server_IncomingTransferRequested(object? sender, IncomingTransferEventArgs e)
        {
            Dispatcher.Invoke(() =>
            {
                _pendingHeader = e.Header;
                _pendingRespond = e.Respond;

                var sizeText = FormatSize(e.Header.TotalSize);
                NotifTitle.Text = Strings.Get("WantsToSend", e.Header.SenderName);
                NotifSubtitle.Text = Strings.Get("ItemsAndSize", e.Header.Items.Count, sizeText);
                ShowNotification();
            });
        }

        private void AcceptButton_Click(object sender, RoutedEventArgs e)
        {
            _pendingRespond?.Invoke(true);
            _pendingRespond = null;
            HideNotification();
            ShowProgressCard(Strings.Get("Receiving"));
        }

        private void DeclineButton_Click(object sender, RoutedEventArgs e)
        {
            _pendingRespond?.Invoke(false);
            _pendingRespond = null;
            HideNotification();
        }

        private void Server_Progress(object? sender, TransferProgressEventArgs e)
        {
            Dispatcher.Invoke(() =>
            {
                if (e.TotalBytes <= 0) return;
                var pct = Math.Min(100.0, 100.0 * e.BytesDone / e.TotalBytes);
                ProgressCard.Visibility = Visibility.Visible;
                ProgressBar.Value = pct;
                ProgressLabel.Text = e.Completed ? Strings.Get("SavedTo", e.SavedFolder) : Strings.Get("ReceivingPct", (int)pct);
                if (e.Completed) HideProgressCardDelayed();
            });
        }

        // ---------- Slide-up notification animation ----------

        private void ShowNotification()
        {
            var anim = new DoubleAnimation
            {
                To = 0,
                Duration = TimeSpan.FromMilliseconds(420),
                EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
            };
            NotificationTransform.BeginAnimation(TranslateTransform.YProperty, anim);
        }

        private void HideNotification()
        {
            var anim = new DoubleAnimation
            {
                To = 260,
                Duration = TimeSpan.FromMilliseconds(320),
                EasingFunction = new CubicEase { EasingMode = EasingMode.EaseIn }
            };
            NotificationTransform.BeginAnimation(TranslateTransform.YProperty, anim);
        }

        private static string FormatSize(long bytes)
        {
            string[] units = { "B", "KB", "MB", "GB" };
            double size = bytes;
            int i = 0;
            while (size >= 1024 && i < units.Length - 1) { size /= 1024; i++; }
            return $"{size:F1} {units[i]}";
        }
    }
}
