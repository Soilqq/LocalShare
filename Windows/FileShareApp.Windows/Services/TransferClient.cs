using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using FileShareApp.Windows.Models;

namespace FileShareApp.Windows.Services
{
    public class SendProgress
    {
        public long BytesSent;
        public long TotalBytes;
        public bool Declined;
        public bool Completed;
        public string? Error;
    }

    public static class TransferClient
    {
        // paths: список файлов и/или папок, которые нужно отправить
        public static async Task SendAsync(
            string receiverIp,
            int receiverPort,
            string senderName,
            IEnumerable<string> paths,
            IProgress<SendProgress> progress,
            CancellationToken token)
        {
            var items = BuildItemList(paths);
            var totalSize = items.Sum(i => i.Size);
            var transferId = Guid.NewGuid().ToString("N");

            var header = new TransferHeader
            {
                Kind = "offer",
                TransferId = transferId,
                SenderName = senderName,
                Items = items,
                TotalSize = totalSize
            };

            var state = new SendProgress { TotalBytes = totalSize };

            using var control = new TcpClient();
            await control.ConnectAsync(receiverIp, receiverPort, token);
            control.NoDelay = true;
            var controlStream = control.GetStream();

            var headerBytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(header, JsonOptions.Options) + "\n");
            await controlStream.WriteAsync(headerBytes, token);

            var respLine = await ReadLineAsync(controlStream, token);
            if (respLine == null)
            {
                state.Error = "The recipient did not respond";
                progress.Report(state);
                return;
            }

            var response = JsonSerializer.Deserialize<TransferResponse>(respLine, JsonOptions.Options)!;
            if (!response.Accept)
            {
                state.Declined = true;
                progress.Report(state);
                return;
            }

            // Общая очередь файлов — параллельные потоки разбирают её по мере готовности
            var queue = new ConcurrentQueue<TransferItem>(items);
            var parallel = Math.Max(1, response.Parallel);
            var workers = new Task[parallel];

            for (int i = 0; i < parallel; i++)
            {
                workers[i] = Task.Run(() => WorkerLoop(receiverIp, receiverPort, transferId, queue, state, progress, token), token);
            }

            try
            {
                await Task.WhenAll(workers);
                state.Completed = true;
                progress.Report(state);
            }
            catch (Exception ex)
            {
                state.Error = ex.Message;
                progress.Report(state);
            }
            finally
            {
                control.Close();
            }
        }

        private static async Task WorkerLoop(
            string receiverIp, int receiverPort, string transferId,
            ConcurrentQueue<TransferItem> queue, SendProgress state,
            IProgress<SendProgress> progress, CancellationToken token)
        {
            if (queue.IsEmpty) return;

            using var dataClient = new TcpClient();
            await dataClient.ConnectAsync(receiverIp, receiverPort, token);
            dataClient.NoDelay = true;
            dataClient.SendBufferSize = 1 << 20;
            var stream = dataClient.GetStream();

            var handshake = new DataHandshake { Kind = "data", TransferId = transferId };
            var hsBytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(handshake, JsonOptions.Options) + "\n");
            await stream.WriteAsync(hsBytes, token);

            var buffer = new byte[1 << 20];

            while (queue.TryDequeue(out var item))
            {
                var fileHeader = new FileChunkHeader { Path = item.RelativePath.Replace('\\', '/'), Size = item.Size };
                var fhBytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(fileHeader, JsonOptions.Options) + "\n");
                await stream.WriteAsync(fhBytes, token);

                await using var fs = new FileStream(item.AbsoluteSourcePath!, FileMode.Open, FileAccess.Read, FileShare.Read, buffer.Length, FileOptions.SequentialScan);
                int read;
                while ((read = await fs.ReadAsync(buffer, token)) > 0)
                {
                    await stream.WriteAsync(buffer.AsMemory(0, read), token);
                    var done = Interlocked.Add(ref state.BytesSent, read);
                    progress.Report(new SendProgress { BytesSent = done, TotalBytes = state.TotalBytes });
                }
            }

            dataClient.Close();
        }

        // Строит плоский список файлов из выбранных путей (файлы и/или папки), сохраняя относительную структуру
        private static List<TransferItem> BuildItemList(IEnumerable<string> paths)
        {
            var result = new List<TransferItem>();
            foreach (var path in paths)
            {
                if (File.Exists(path))
                {
                    var fi = new FileInfo(path);
                    result.Add(new TransferItem { RelativePath = fi.Name, Size = fi.Length, AbsoluteSourcePath = fi.FullName });
                }
                else if (Directory.Exists(path))
                {
                    var rootName = new DirectoryInfo(path).Name;
                    foreach (var file in Directory.EnumerateFiles(path, "*", SearchOption.AllDirectories))
                    {
                        var rel = Path.GetRelativePath(path, file);
                        var relWithRoot = Path.Combine(rootName, rel);
                        var fi = new FileInfo(file);
                        result.Add(new TransferItem { RelativePath = relWithRoot, Size = fi.Length, AbsoluteSourcePath = fi.FullName });
                    }
                }
            }
            return result;
        }

        private static async Task<string?> ReadLineAsync(NetworkStream stream, CancellationToken token)
        {
            var bytes = new List<byte>(256);
            var one = new byte[1];
            while (true)
            {
                var read = await stream.ReadAsync(one.AsMemory(0, 1), token);
                if (read == 0) return bytes.Count == 0 ? null : Encoding.UTF8.GetString(bytes.ToArray());
                if (one[0] == (byte)'\n') break;
                bytes.Add(one[0]);
            }
            return Encoding.UTF8.GetString(bytes.ToArray());
        }
    }
}
