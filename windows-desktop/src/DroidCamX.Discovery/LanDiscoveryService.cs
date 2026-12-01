using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;
using Makaretu.Dns;

namespace DroidCamX.Discovery;

public sealed class LanDiscoveryService : IDisposable
{
    private readonly ServiceDiscovery _mdns = new();
    private ServiceProfile? _serviceProfile;
    private UdpClient? _udpClient;
    private CancellationTokenSource? _cts;

    public bool IsVirtualCamActive { get; set; }

    public string GetPrimaryLocalIpv4()
    {
        foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (ni.OperationalStatus != OperationalStatus.Up ||
                ni.NetworkInterfaceType == NetworkInterfaceType.Loopback)
                continue;

            var props = ni.GetIPProperties();
            foreach (var ua in props.UnicastAddresses)
            {
                if (ua.Address.AddressFamily == AddressFamily.InterNetwork &&
                    !IPAddress.IsLoopback(ua.Address))
                {
                    return ua.Address.ToString();
                }
            }
        }
        return "127.0.0.1";
    }

    public void StartAdvertising(int wsPort = ProtocolConstants.DefaultWsPort)
    {
        StopAdvertising();
        _cts = new CancellationTokenSource();

        var pcName = Environment.MachineName;
        var hostIp = GetPrimaryLocalIpv4();

        _serviceProfile = new ServiceProfile(
            instanceName: pcName,
            serviceName: ProtocolConstants.MdnsServiceType,
            port: (ushort)wsPort,
            addresses: IPAddress.TryParse(hostIp, out var ip) ? new[] { ip } : null
        );
        _mdns.Advertise(_serviceProfile);

        _udpClient = new UdpClient(ProtocolConstants.UdpDiscoveryPort) { EnableBroadcast = true };
        _ = Task.Run(() => BeaconAndProbeLoopAsync(pcName, wsPort, _cts.Token));
    }

    private async Task BeaconAndProbeLoopAsync(string pcName, int wsPort, CancellationToken ct)
    {
        var broadcastEp = new IPEndPoint(IPAddress.Broadcast, ProtocolConstants.UdpDiscoveryPort);

        _ = Task.Run(async () =>
        {
            while (!ct.IsCancellationRequested && _udpClient != null)
            {
                try
                {
                    var result = await _udpClient.ReceiveAsync(ct);
                    var msg = Encoding.UTF8.GetString(result.Buffer);
                    if (msg.Contains("DROIDCAMX_PROBE", StringComparison.Ordinal))
                    {
                        var bytes = BuildBeaconBytes(pcName, wsPort);
                        await _udpClient.SendAsync(bytes, bytes.Length, result.RemoteEndPoint);
                    }
                }
                catch { /* ignore timeout/dispose */ }
            }
        }, ct);

        while (!ct.IsCancellationRequested && _udpClient != null)
        {
            try
            {
                var bytes = BuildBeaconBytes(pcName, wsPort);
                await _udpClient.SendAsync(bytes, bytes.Length, broadcastEp);
            }
            catch { /* ignore transient network failure */ }

            try { await Task.Delay(3000, ct); } catch { break; }
        }
    }

    private byte[] BuildBeaconBytes(string pcName, int wsPort)
    {
        var beacon = new DiscoveryBeacon(
            Magic: "DROIDCAMX_PC",
            PcName: pcName,
            HostIp: GetPrimaryLocalIpv4(),
            WsPort: wsPort,
            VirtualCamActive: IsVirtualCamActive
        );
        var json = JsonSerializer.Serialize(beacon, ProtocolConstants.JsonOptions);
        return Encoding.UTF8.GetBytes(json);
    }

    public void StopAdvertising()
    {
        _cts?.Cancel();
        if (_serviceProfile != null)
        {
            _mdns.Unadvertise(_serviceProfile);
            _serviceProfile = null;
        }
        _udpClient?.Dispose();
        _udpClient = null;
    }

    public void Dispose() => StopAdvertising();
}
