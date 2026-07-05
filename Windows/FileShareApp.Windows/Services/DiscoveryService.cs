using System;
using System.Collections.Concurrent;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using FileShareApp.Windows.Models;

namespace FileShareApp.Windows.Services
{
    // Обнаружение устройств в локальной сети без ручного подключения:
    // каждое устройство раз в 2 сек шлёт broadcast-пакет "hello" на UDP-порт DiscoveryPort.
    // Все, кто слушает этот порт, узнают друг о друге автоматически.
    public class DiscoveryService : IDisposable
    {
        public const int DiscoveryPort = 47500;
        public const int TransferPort = 47600;

        private readonly ConcurrentDictionary<string, DeviceInfo> _devices = new();
        private UdpClient? _listener;
        private CancellationTokenSource? _cts;
        private readonly string _selfId;
        private string _selfName;

        public event Action<DeviceInfo>? DeviceUpdated;
        public event Action<string>? DeviceLost;

        public DiscoveryService(string selfId, string selfName)
        {
            _selfId = selfId;
            _selfName = selfName;
        }

        public void UpdateSelfName(string name) => _selfName = name;

        public ConcurrentDictionary<string, DeviceInfo> Devices => _devices;

        public void Start()
        {
            _cts = new CancellationTokenSource();
            var token = _cts.Token;

            _listener = new UdpClient();
            _listener.EnableBroadcast = true;
            _listener.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _listener.Client.Bind(new IPEndPoint(IPAddress.Any, DiscoveryPort));

            _ = Task.Run(() => ListenLoop(token), token);
            _ = Task.Run(() => BroadcastLoop(token), token);
            _ = Task.Run(() => PruneLoop(token), token);
        }

        private async Task BroadcastLoop(CancellationToken token)
        {
            using var sender = new UdpClient();
            sender.EnableBroadcast = true;

            while (!token.IsCancellationRequested)
            {
                try
                {
                    var packet = new DiscoveryPacket
                    {
                        T = "hello",
                        Id = _selfId,
                        Name = _selfName,
                        Platform = "windows",
                        Port = TransferPort
                    };
                    var bytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(packet, JsonOptions.Options));
                    await sender.SendAsync(bytes, bytes.Length, new IPEndPoint(IPAddress.Broadcast, DiscoveryPort));
                }
                catch
                {
                    // сеть временно недоступна — пробуем на следующей итерации
                }

                await Task.Delay(2000, token).ContinueWith(_ => { });
            }
        }

        private async Task ListenLoop(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                try
                {
                    var result = await _listener!.ReceiveAsync(token);
                    var json = Encoding.UTF8.GetString(result.Buffer);
                    var packet = JsonSerializer.Deserialize<DiscoveryPacket>(json, JsonOptions.Options);
                    if (packet == null || packet.Id == _selfId) continue;

                    var info = new DeviceInfo
                    {
                        Id = packet.Id,
                        Name = packet.Name,
                        Platform = packet.Platform,
                        IpAddress = result.RemoteEndPoint.Address.ToString(),
                        Port = packet.Port,
                        LastSeen = DateTime.UtcNow
                    };

                    _devices[packet.Id] = info;
                    DeviceUpdated?.Invoke(info);
                }
                catch (OperationCanceledException)
                {
                    break;
                }
                catch
                {
                    // игнорируем битые пакеты
                }
            }
        }

        private async Task PruneLoop(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                await Task.Delay(1000, token).ContinueWith(_ => { });
                var cutoff = DateTime.UtcNow.AddSeconds(-6);
                foreach (var kv in _devices)
                {
                    if (kv.Value.LastSeen < cutoff && _devices.TryRemove(kv.Key, out _))
                    {
                        DeviceLost?.Invoke(kv.Key);
                    }
                }
            }
        }

        public void Dispose()
        {
            _cts?.Cancel();
            _listener?.Dispose();
        }
    }
}
