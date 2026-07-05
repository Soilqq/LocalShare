using System.Collections.Generic;

namespace FileShareApp.Windows.Services
{
    // Простая локализация без ресурсов .resx — достаточно для двух языков.
    // Английский используется по умолчанию для новых пользователей.
    public static class Strings
    {
        public const string English = "en";
        public const string Russian = "ru";

        public static string Lang { get; set; } = English;

        private static readonly Dictionary<string, (string En, string Ru)> Map = new()
        {
            ["AppTitle"] = ("LocalShare", "LocalShare"),
            ["SendFile"] = ("Send file", "Отправить файл"),
            ["Settings"] = ("Settings", "Настройки"),
            ["Back"] = ("Back", "Назад"),
            ["ChooseDevice"] = ("Choose a device", "Выберите устройство"),
            ["SearchingDevices"] = ("Searching for devices...", "Поиск устройств..."),
            ["NoDevicesYet"] = ("No devices found yet. Make sure both apps are open on the same Wi-Fi network.", "Устройства не найдены. Убедитесь, что оба приложения открыты в одной Wi-Fi сети."),
            ["WhatToSend"] = ("What do you want to send?", "Что отправить?"),
            ["WhatToSendHint"] = ("Choose one or more files, or an entire folder", "Выберите один или несколько файлов, либо целую папку"),
            ["File"] = ("File", "Файл"),
            ["Folder"] = ("Folder", "Папка"),
            ["Cancel"] = ("Cancel", "Отмена"),
            ["ChooseFilesTitle"] = ("Choose files to send", "Выберите файлы для отправки"),
            ["ChooseFolderTitle"] = ("Choose a folder to send", "Выберите папку для отправки"),
            ["Sending"] = ("Sending to {0}...", "Отправка на {0}..."),
            ["SendingPct"] = ("Sending to {0}: {1}%", "Отправка на {0}: {1}%"),
            ["Done"] = ("Done ✓", "Готово ✓"),
            ["Declined"] = ("The recipient declined the transfer", "Получатель отклонил передачу"),
            ["SendError"] = ("Send error: {0}", "Ошибка отправки: {0}"),
            ["Receiving"] = ("Receiving files...", "Приём файлов..."),
            ["ReceivingPct"] = ("Receiving: {0}%", "Приём: {0}%"),
            ["SavedTo"] = ("Saved to {0} ✓", "Сохранено в {0} ✓"),
            ["WantsToSend"] = ("{0} wants to send a file", "{0} хочет отправить файл"),
            ["ItemsAndSize"] = ("{0} item(s) · {1}", "{0} эл. · {1}"),
            ["Accept"] = ("Accept", "Принять файл"),
            ["Decline"] = ("Decline", "Отклонить"),
            ["DeviceName"] = ("Device name", "Имя устройства"),
            ["Theme"] = ("Theme", "Тема оформления"),
            ["ThemeLight"] = ("Light", "Светлая"),
            ["ThemeDark"] = ("Dark", "Тёмная"),
            ["Language"] = ("Language", "Язык"),
            ["DownloadFolder"] = ("Download folder", "Папка для загрузок"),
            ["Browse"] = ("Browse...", "Обзор..."),
            ["ChooseDownloadFolderTitle"] = ("Choose a folder for received files", "Выберите папку для сохранения принятых файлов"),
            ["ParallelStreams"] = ("Parallel transfer streams", "Параллельных потоков передачи"),
            ["StreamsCount"] = ("{0} stream(s)", "{0} поток(ов)"),
            ["Save"] = ("Save", "Сохранить"),
            ["SavedConfirmation"] = ("Settings saved ✓", "Настройки сохранены ✓"),
            ["PlatformWindows"] = ("Windows", "Windows"),
            ["PlatformAndroid"] = ("Android", "Android"),
        };

        public static string Get(string key)
        {
            if (!Map.TryGetValue(key, out var pair)) return key;
            return Lang == Russian ? pair.Ru : pair.En;
        }

        public static string Get(string key, params object[] args)
            => string.Format(Get(key), args);
    }
}
