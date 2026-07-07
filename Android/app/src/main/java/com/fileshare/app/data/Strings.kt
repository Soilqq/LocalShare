package com.fileshare.app.data

// Простая локализация без ресурсов strings.xml для двух языков — по умолчанию английский.
object Strings {
    const val ENGLISH = "en"
    const val RUSSIAN = "ru"

    var lang: String = ENGLISH

    private val map: Map<String, Pair<String, String>> = mapOf(
        "appTitle" to ("LocalShare" to "LocalShare"),
        "sendFile" to ("Send file" to "Отправить файл"),
        "settings" to ("Settings" to "Настройки"),
        "back" to ("Back" to "Назад"),
        "chooseDevice" to ("Choose a device" to "Выберите устройство"),
        "searchingDevices" to ("Searching for devices..." to "Поиск устройств..."),
        "noDevicesYet" to ("No devices found yet. Make sure both apps are open on the same Wi-Fi network." to
                "Устройства не найдены. Убедитесь, что оба приложения открыты в одной Wi-Fi сети."),
        "whatToSend" to ("What do you want to send?" to "Что отправить?"),
        "file" to ("Files" to "Файлы"),
        "folder" to ("Folder" to "Папка"),
        "decline" to ("Decline" to "Отклонить"),
        "accept" to ("Accept file" to "Принять файл"),
        "deviceName" to ("Device name" to "Имя устройства"),
        "theme" to ("Theme" to "Тема оформления"),
        "themeLight" to ("Light" to "Светлая"),
        "themeDark" to ("Dark" to "Тёмная"),
        "themeSystem" to ("System" to "Системная"),
        "language" to ("Language" to "Язык"),
        "downloadFolder" to ("Download folder" to "Папка для загрузок"),
        "notSelected" to ("Not selected — please choose one" to "Не выбрана — откройте настройки"),
        "chooseFolder" to ("Choose folder" to "Выбрать папку"),
        "parallelStreams" to ("Parallel transfer streams" to "Параллельных потоков передачи"),
        "save" to ("Save" to "Сохранить"),
        "savedConfirmation" to ("Settings saved ✓" to "Настройки сохранены ✓"),
        "sendingTo" to ("Sending to %s..." to "Отправка на %s..."),
        "sendingToPct" to ("Sending to %s: %d%%" to "Отправка на %s: %d%%"),
        "receivingFiles" to ("Receiving files..." to "Приём файлов..."),
        "receivingPct" to ("Receiving: %d%%" to "Приём: %d%%"),
        "savedDone" to ("Files saved ✓" to "Файлы сохранены ✓"),
        "declinedByReceiver" to ("Recipient declined the transfer" to "Получатель отклонил передачу"),
        "nothingToSend" to ("Nothing to send" to "Нечего отправлять"),
        "error" to ("Error: %s" to "Ошибка: %s"),
        "noDownloadFolderConfigured" to (
            "No download folder is set — open Settings and choose one before receiving files" to
            "Папка для загрузок не настроена — откройте настройки и выберите её перед приёмом файлов"
        ),
        "done" to ("Done ✓" to "Готово ✓"),
        "wantsToSend" to ("%s wants to send a file" to "%s хочет отправить файл"),
        "notifActiveTitle" to ("LocalShare" to "LocalShare"),
        "notifActiveText" to ("Ready to receive files over Wi-Fi" to "Готов к приёму файлов по Wi-Fi"),
        "platformWindows" to ("Windows" to "Windows"),
        "platformAndroid" to ("Android" to "Android"),
    )

    fun get(key: String): String {
        val pair = map[key] ?: return key
        return if (lang == RUSSIAN) pair.second else pair.first
    }

    fun get(key: String, vararg args: Any): String = String.format(get(key), *args)
}
