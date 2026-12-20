using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using DroidCamX.Protocol;
using Makaretu.Dns;

namespace DroidCamX.Discovery;

public sealed record NetworkEndpointCandidate(
    string IpAddress,
    string AdapterName,
    string BroadcastAddress,
    bool HasGateway,
    bool IsVirtual
)
{
    public override string ToString() => $"{IpAddress} ({AdapterName})";
}

public sealed class LanDiscoveryService : IDisposable
{
    private static readonly string[] VirtualKeywords =
    [
        "hyper-v", "vethernet", "wsl", "vmware", "virtualbox", "vbox",
        "docker", "loopback", "tunnel", "teredo", "isatap", "tap-", "tun",
        "vpn", "wireguard", "zerotier", "tailscale", "hamachi", "bluetooth",
        "npcap", "miniport", "virtual"
    ];

    private readonly ServiceDiscovery _mdns = new();
    private ServiceProfile? _serviceProfile;
    private UdpClient? _udpClient;
    private CancellationTokenSource? _cts;
    private string? _preferredHostIp;

    public bool IsVirtualCamActive { get; set; }
    public string? LastError { get; private set; }

    public void SetPreferredHostIp(string? ip)
    {
        _preferredHostIp = string.IsNullOrWhiteSpace(ip) ? null : ip.Trim();
    }

    public List<NetworkEndpointCandidate> GetCandidateEndpoints()
    {
        var candidates = new List<NetworkEndpointCandidate>();

        foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (ni.OperationalStatus != OperationalStatus.Up ||
                ni.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel)
            {
                continue;
            }

            var label = $"{ni.Name} {ni.Description}".ToLowerInvariant();
            var isVirtual = VirtualKeywords.Any(k => label.Contains(k, StringComparison.Ordinal));

            IPInterfaceProperties props;
            try
            {
                props = ni.GetIPProperties();
            }
            catch
            {
                continue;
            }

            var hasGateway = props.GatewayAddresses.Any(g =>
                g.Address.AddressFamily == AddressFamily.InterNetwork &&
                !g.Address.Equals(IPAddress.Any));

            foreach (var ua in props.UnicastAddresses)
            {
                if (ua.Address.AddressFamily != AddressFamily.InterNetwork ||
                    IPAddress.IsLoopback(ua.Address))
                {
                    continue;
                }

                var ipBytes = ua.Address.GetAddressBytes();
                // Skip APIPA link-local (169.254.x.x)
                if (ipBytes[0] == 169 && ipBytes[1] == 254)
                    continue;

                var broadcast = ComputeBroadcastAddress(ua.Address, ua.IPv4Mask);
                candidates.Add(new NetworkEndpointCandidate(
                    IpAddress: ua.Address.ToString(),
                    AdapterName: ni.Name,
                    BroadcastAddress: broadcast,
                    HasGateway: hasGateway,
                    IsVirtual: isVirtual
                ));
            }
        }

        return candidates
            .OrderByDescending(c => !c.IsVirtual)
            .ThenByDescending(c => c.HasGateway)
            .ThenByDescending(c => IsPrivateLanIp(c.IpAddress))
            .ThenBy(c => c.AdapterName, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    public string GetPrimaryLocalIpv4()
    {
        var candidates = GetCandidateEndpoints();
        if (!string.IsNullOrWhiteSpace(_preferredHostIp) &&
            candidates.Any(c => c.IpAddress == _preferredHostIp))
        {
            return _preferredHostIp;
        }
        return candidates.FirstOrDefault()?.IpAddress ?? "127.0.0.1";
    }

    public void StartAdvertising(int wsPort = ProtocolConstants.DefaultWsPort)
    {
        StopAdvertising();
        LastError = null;
        _cts = new CancellationTokenSource();

        var pcName = Environment.MachineName;
        var hostIp = GetPrimaryLocalIpv4();

        try
        {
            _serviceProfile = new ServiceProfile(
                instanceName: pcName,
                serviceName: ProtocolConstants.MdnsServiceType,
                port: (ushort)wsPort,
                addresses: IPAddress.TryParse(hostIp, out var ip) ? new[] { ip } : null
            );
            _mdns.Advertise(_serviceProfile);
        }
        catch (Exception ex)
        {
            // mDNS failure must never block UDP discovery or QR pairing
            _serviceProfile = null;
            LastError = $"mDNS notice: {ex.Message}";
        }

        try
        {
            var udp = new UdpClient();
            udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            udp.ExclusiveAddressUse = false;
            udp.EnableBroadcast = true;
            udp.Client.Bind(new IPEndPoint(IPAddress.Any, ProtocolConstants.UdpDiscoveryPort));
            _udpClient = udp;
            _ = Task.Run(() => BeaconAndProbeLoopAsync(pcName, wsPort, _cts.Token));
        }
        catch (Exception ex)
        {
            LastError = $"UDP discovery unavailable ({ex.Message}) — QR & manual IP still work";
        }
    }

    private async Task BeaconAndProbeLoopAsync(string pcName, int wsPort, CancellationToken ct)
    {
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
                catch when (ct.IsCancellationRequested) { break; }
                catch { /* ignore transient timeout/dispose */ }
            }
        }, ct);

        while (!ct.IsCancellationRequested && _udpClient != null)
        {
            try
            {
                var bytes = BuildBeaconBytes(pcName, wsPort);
                var targets = new HashSet<string>(StringComparer.Ordinal) { IPAddress.Broadcast.ToString() };
                foreach (var c in GetCandidateEndpoints())
                {
                    if (!c.IsVirtual || c.HasGateway)
                    {
                        targets.Add(c.BroadcastAddress);
                    }
                }

                foreach (var target in targets)
                {
                    if (!IPAddress.TryParse(target, out var targetIp)) continue;
                    try
                    {
                        var ep = new IPEndPoint(targetIp, ProtocolConstants.UdpDiscoveryPort);
                        await _udpClient.SendAsync(bytes, bytes.Length, ep);
                    }
                    catch { /* per-interface send failure is safe to ignore */ }
                }
            }
            catch { /* ignore transient network failure */ }

            try { await Task.Delay(2500, ct); } catch { break; }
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

    private static string ComputeBroadcastAddress(IPAddress ip, IPAddress? mask)
    {
        if (mask == null) return IPAddress.Broadcast.ToString();
        var ipBytes = ip.GetAddressBytes();
        var maskBytes = mask.GetAddressBytes();
        if (ipBytes.Length != 4 || maskBytes.Length != 4) return IPAddress.Broadcast.ToString();

        var bcast = new byte[4];
        for (var i = 0; i < 4; i++)
        {
            bcast[i] = (byte)(ipBytes[i] | ~maskBytes[i]);
        }
        return new IPAddress(bcast).ToString();
    }

    private static bool IsPrivateLanIp(string ipStr)
    {
        if (!IPAddress.TryParse(ipStr, out var ip)) return false;
        var b = ip.GetAddressBytes();
        return b[0] == 192 && b[1] == 168
            || b[0] == 10
            || (b[0] == 172 && b[1] >= 16 && b[1] <= 31);
    }

    public void StopAdvertising()
    {
        _cts?.Cancel();
        if (_serviceProfile != null)
        {
            try { _mdns.Unadvertise(_serviceProfile); } catch { }
            _serviceProfile = null;
        }
        _udpClient?.Dispose();
        _udpClient = null;
        _cts?.Dispose();
        _cts = null;
    }

    public void Dispose() => StopAdvertising();
}
