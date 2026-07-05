using System;

namespace FileShareApp.Windows.Models
{
    public class DeviceInfo
    {
        public string Id { get; set; } = "";
        public string Name { get; set; } = "";
        public string Platform { get; set; } = ""; // "windows" | "android"
        public string IpAddress { get; set; } = "";
        public int Port { get; set; }
        public DateTime LastSeen { get; set; }
    }
}
