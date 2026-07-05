using System;
using System.Collections.Concurrent;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using FileShareApp.Windows.Models;

namespace FileShareApp.Windows.Services
{
    public class IncomingTransferEventArgs : EventArgs
    {
        public TransferHeader Header { get; }
        public string SenderIp { get; }
        public Action<bool> Respond { get; } // true = принять, false = отклонить

        public IncomingTransferEventArgs(TransferHeader header, string senderIp, Action<bool> respond)
        {
            Header = header;
            SenderIp = senderIp;
            Respond = respond;
        }
    }

    public class TransferProgressEventArgs : EventArgs
    {
        public string TransferId { get; set; } = "";
        public long BytesDone { get; set; }
        public long TotalBytes { get; set; }
        public bool Completed { get; set; }
        public string? SavedFolder { get; set; }
    }

    // Принимает контрольные соединения (предложение передачи) и дата-соединения (сами байты),
    // сопоставляя их по TransferId. Каждое дата-соединение — отдельный TCP-поток, поэтому
    // передача идёт в несколько параллельных потоков одновременно (выше суммарная пропускная способность).
    public class TransferServer : IDisposable
    {
        private TcpListener? _listener;
        private CancellationTokenSource? _cts;

        // Активные принятые передачи: transferId -> папка назначения
        private readonly ConcurrentDictionary<string, TransferContext> _active = new();

        public event EventHandler<IncomingTransferEventArgs>? IncomingTransferRequested;
        public event EventHandler<TransferProgressEventArgs>? Progress;

        private class TransferContext
        {
            public string DownloadFolder = "";
            public long TotalBytes;
            public long BytesDone;
        }

        public void Start(int port)
        {
            _cts = new CancellationTokenSource();
            _listener = new TcpListener(IPAddress.Any, port);
            _listener.Start();
            _ = Task.Run(() => AcceptLoop(_cts.Token));
        }

        private async Task AcceptLoop(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                TcpClient client;
                try
                {
                    client = await _listener!.AcceptTcpClientAsync(token);
                }
                catch (OperationCanceledException) { break; }
                catch { continue; }

                client.NoDelay = true;
                client.ReceiveBufferSize = 1 << 20; // 1 МБ — крупный буфер сокета для скорости
                client.SendBufferSize = 1 << 20;

                _ = Task.Run(() => HandleConnection(client, token), token);
            }
        }

        private async Task HandleConnection(TcpClient client, CancellationToken token)
        {
            var stream = client.GetStream();
            try
            {
                var firstLine = await ReadLineAsync(stream, token);
                if (firstLine == null) { client.Close(); return; }

                using var doc = JsonDocument.Parse(firstLine);
                string? kind = null;
                foreach (var prop in doc.RootElement.EnumerateObject())
                {
                    if (string.Equals(prop.Name, "kind", StringComparison.OrdinalIgnoreCase))
                    {
                        kind = prop.Value.GetString();
                        break;
                    }
                }

                if (kind == "offer")
                {
                    var header = JsonSerializer.Deserialize<TransferHeader>(firstLine, JsonOptions.Options)!;
                    var remoteIp = ((IPEndPoint)client.Client.RemoteEndPoint!).Address.ToString();

                    var tcs = new TaskCompletionSource<bool>();
                    IncomingTransferRequested?.Invoke(this, new IncomingTransferEventArgs(header, remoteIp, accept =>
                    {
                        tcs.TrySetResult(accept);
                    }));

                    // Ждём решения пользователя не более 30 секунд
                    var accepted = false;
                    var completed = await Task.WhenAny(tcs.Task, Task.Delay(30000, token));
                    if (completed == tcs.Task) accepted = tcs.Task.Result;

                    var settings = SettingsService.Load();
                    var response = new TransferResponse { Accept = accepted, Parallel = settings.ParallelStreams };
                    var respBytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(response, JsonOptions.Options) + "\n");
                    await stream.WriteAsync(respBytes, token);

                    if (accepted)
                    {
                        _active[header.TransferId] = new TransferContext
                        {
                            DownloadFolder = settings.DownloadFolder,
                            TotalBytes = header.TotalSize
                        };
                    }

                    // Контрольное соединение больше не нужно для передачи байт — держим до закрытия отправителем
                    while (client.Connected && !token.IsCancellationRequested)
                    {
                        var l = await ReadLineAsync(stream, token);
                        if (l == null) break;
                    }
                    client.Close();
                }
                else if (kind == "data")
                {
                    var handshake = JsonSerializer.Deserialize<DataHandshake>(firstLine, JsonOptions.Options)!;
                    if (!_active.TryGetValue(handshake.TransferId, out var ctx))
                    {
                        client.Close();
                        return;
                    }
                    await ReceiveFilesLoop(stream, ctx, handshake.TransferId, token);
                    client.Close();
                }
                else
                {
                    client.Close();
                }
            }
            catch
            {
                try { client.Close(); } catch { /* ignore */ }
            }
        }

        private async Task ReceiveFilesLoop(NetworkStream stream, TransferContext ctx, string transferId, CancellationToken token)
        {
            var buffer = new byte[1 << 20]; // 1 МБ буфер копирования

            while (true)
            {
                var headerLine = await ReadLineAsync(stream, token);
                if (headerLine == null) break; // отправитель закрыл соединение — файлы этого потока закончились

                var fileHeader = JsonSerializer.Deserialize<FileChunkHeader>(headerLine, JsonOptions.Options)!;
                var destPath = Path.Combine(ctx.DownloadFolder, fileHeader.Path.Replace('/', Path.DirectorySeparatorChar));
                Directory.CreateDirectory(Path.GetDirectoryName(destPath)!);

                await using var fs = new FileStream(destPath, FileMode.Create, FileAccess.Write, FileShare.None, buffer.Length, FileOptions.SequentialScan);

                long remaining = fileHeader.Size;
                while (remaining > 0)
                {
                    var toRead = (int)Math.Min(buffer.Length, remaining);
                    var read = await stream.ReadAsync(buffer.AsMemory(0, toRead), token);
                    if (read <= 0) throw new IOException("Connection interrupted during file transfer");
                    await fs.WriteAsync(buffer.AsMemory(0, read), token);
                    remaining -= read;

                    var done = Interlocked.Add(ref ctx.BytesDone, read);
                    Progress?.Invoke(this, new TransferProgressEventArgs
                    {
                        TransferId = transferId,
                        BytesDone = done,
                        TotalBytes = ctx.TotalBytes
                    });
                }
            }

            if (ctx.BytesDone >= ctx.TotalBytes)
            {
                Progress?.Invoke(this, new TransferProgressEventArgs
                {
                    TransferId = transferId,
                    BytesDone = ctx.BytesDone,
                    TotalBytes = ctx.TotalBytes,
                    Completed = true,
                    SavedFolder = ctx.DownloadFolder
                });
                _active.TryRemove(transferId, out _);
            }
        }

        private static async Task<string?> ReadLineAsync(NetworkStream stream, CancellationToken token)
        {
            var bytes = new System.Collections.Generic.List<byte>(256);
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

        public void Dispose()
        {
            _cts?.Cancel();
            _listener?.Stop();
        }
    }
}
