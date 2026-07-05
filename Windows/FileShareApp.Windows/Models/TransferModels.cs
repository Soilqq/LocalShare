using System.Collections.Generic;

namespace FileShareApp.Windows.Models
{
    // Один файл (внутри одиночной отправки или внутри папки) — относительный путь + размер
    public class TransferItem
    {
        public string RelativePath { get; set; } = "";
        public long Size { get; set; }

        // Не сериализуется — используется только на стороне отправителя
        [System.Text.Json.Serialization.JsonIgnore]
        public string? AbsoluteSourcePath { get; set; }
    }

    // Заголовок предложения передачи, отправляется по контрольному соединению первым
    public class TransferHeader
    {
        public string Kind { get; set; } = "offer"; // маркер типа сообщения
        public string TransferId { get; set; } = "";
        public string SenderName { get; set; } = "";
        public List<TransferItem> Items { get; set; } = new();
        public long TotalSize { get; set; }
    }

    // Ответ получателя на предложение
    public class TransferResponse
    {
        public bool Accept { get; set; }
        public int Parallel { get; set; } = 3;
    }

    // Заголовок дата-соединения (отправитель -> приёмник, отдельный TCP-сокет на поток)
    public class DataHandshake
    {
        public string Kind { get; set; } = "data";
        public string TransferId { get; set; } = "";
    }

    // Заголовок перед байтами конкретного файла внутри дата-соединения
    public class FileChunkHeader
    {
        public string Path { get; set; } = "";
        public long Size { get; set; }
    }

    public class DiscoveryPacket
    {
        public string T { get; set; } = "hello";
        public string Id { get; set; } = "";
        public string Name { get; set; } = "";
        public string Platform { get; set; } = "windows";
        public int Port { get; set; }
    }
}
