using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
#if WINDOWS
using Windows.Networking.Connectivity;
#endif

namespace LagCheck.WinUI.Diagnostic;

public interface ISystemEnvironmentMonitor : IDisposable
{
    NetworkEnvironmentSnapshot Current { get; }
    event EventHandler<NetworkEnvironmentSnapshot>? NetworkChanged;
    event EventHandler? PowerSuspended;
    void Start();
}

internal sealed record NetworkAdapterCandidate(
    string Id,
    NetworkInterfaceType InterfaceType,
    bool IsUp,
    string? GatewayIpv4,
    string? LocalIpv4);

/// <summary>
/// Sensor do Windows para tipo de conexão, limite de dados, gateway, IP local,
/// troca de rede e suspensão do sistema. Não presume Wi-Fi nem cabo quando o sistema
/// não informa o dado: devolve "unknown" com gateway nulo.
/// </summary>
public sealed class WindowsSystemEnvironmentMonitor : ISystemEnvironmentMonitor
{
    private readonly object _gate = new();
    private NetworkEnvironmentSnapshot _current;
    private bool _started;
    private bool _disposed;

#if WINDOWS
    private nint _powerNotifyHandle;
    private DeviceNotifyCallbackRoutine? _powerCallback;
#endif

    private readonly Func<NetworkEnvironmentSnapshot> _capture;

    public WindowsSystemEnvironmentMonitor()
        : this(CaptureSnapshotSafe)
    {
    }

    internal WindowsSystemEnvironmentMonitor(Func<NetworkEnvironmentSnapshot> capture)
    {
        _capture = capture;
        _current = capture();
    }

    /// <summary>
    /// Leitura do momento. Não mexe na referência usada para detectar troca de rede: se mexesse,
    /// uma leitura feita entre a troca e o aviso do Windows esconderia a troca e o teste não seria cancelado.
    /// </summary>
    public NetworkEnvironmentSnapshot Current => _capture();

    public event EventHandler<NetworkEnvironmentSnapshot>? NetworkChanged;
    public event EventHandler? PowerSuspended;

    public void Start()
    {
        lock (_gate)
        {
            if (_disposed || _started) return;
            _started = true;
            _current = _capture();
        }

        try
        {
            NetworkChange.NetworkAddressChanged += OnNetworkChange;
            NetworkChange.NetworkAvailabilityChanged += OnNetworkAvailabilityChanged;
        }
        catch
        {
            // Ambiente sem suporte de eventos de rede: mantém leitura sob demanda.
        }

#if WINDOWS
        try
        {
            NetworkInformation.NetworkStatusChanged += OnWinRtNetworkStatusChanged;
        }
        catch
        {
            // Sem perfil WinRT disponível.
        }

        RegisterPowerNotifications();
#endif
    }

    private void OnNetworkChange(object? sender, EventArgs e) => EvaluateNetworkChange();

    private void OnNetworkAvailabilityChanged(object? sender, NetworkAvailabilityEventArgs e) =>
        EvaluateNetworkChange(forceUnavailable: !e.IsAvailable);

#if WINDOWS
    private void OnWinRtNetworkStatusChanged(object? sender) => EvaluateNetworkChange();
#endif

    internal void EvaluateNetworkChange(bool forceUnavailable = false)
    {
        NetworkEnvironmentSnapshot next;
        NetworkEnvironmentSnapshot previous;
        bool changed;

        if (forceUnavailable)
        {
            next = NetworkEnvironmentSnapshot.Unknown;
        }
        else
        {
            next = _capture();
        }

        lock (_gate)
        {
            if (_disposed) return;
            previous = _current;
            changed = next.HasRouteChangedFrom(previous) || (!previous.IsMetered && next.IsMetered);
            if (!changed) return;
            _current = next;
        }

        NetworkChanged?.Invoke(this, next);
    }

    private static NetworkEnvironmentSnapshot CaptureSnapshotSafe()
    {
        try
        {
            Guid? profileAdapterId = null;
            var profileMetered = false;
            string? profileTransport = null;

#if WINDOWS
            try
            {
                var profile = NetworkInformation.GetInternetConnectionProfile();
                if (profile is not null)
                {
                    var level = profile.GetNetworkConnectivityLevel();
                    if (level == NetworkConnectivityLevel.None)
                    {
                        return NetworkEnvironmentSnapshot.Unknown;
                    }

                    var cost = profile.GetConnectionCost();
                    if (cost is not null)
                    {
                        profileMetered = cost.NetworkCostType is NetworkCostType.Fixed or NetworkCostType.Variable
                            || cost.Roaming
                            || cost.ApproachingDataLimit
                            || cost.OverDataLimit;
                    }

                    if (profile.NetworkAdapter is { } adapter)
                    {
                        profileAdapterId = adapter.NetworkAdapterId;
                        profileTransport = MapIanaInterfaceType(adapter.IanaInterfaceType);
                    }
                }
            }
            catch
            {
                // Fallback para NetworkInterface caso WinRT não esteja disponível.
            }
#endif

            var candidates = ReadInterfaceCandidates();
            return SelectSnapshot(candidates, profileAdapterId, profileMetered, profileTransport);
        }
        catch
        {
            return NetworkEnvironmentSnapshot.Unknown;
        }
    }

    private static IReadOnlyList<NetworkAdapterCandidate> ReadInterfaceCandidates()
    {
        var list = new List<NetworkAdapterCandidate>();
        foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (nic.OperationalStatus != OperationalStatus.Up) continue;
            if (nic.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel) continue;

            string? gatewayIpv4 = null;
            string? localIpv4 = null;
            try
            {
                var props = nic.GetIPProperties();
                gatewayIpv4 = props.GatewayAddresses
                    .Select(g => g.Address)
                    .FirstOrDefault(IsValidGatewayIpv4)?
                    .ToString();
                localIpv4 = props.UnicastAddresses
                    .Select(u => u.Address)
                    .FirstOrDefault(IsUsableLocalIpv4)?
                    .ToString();
            }
            catch
            {
                // Adaptador sem propriedades IP acessíveis.
            }

            list.Add(new NetworkAdapterCandidate(
                nic.Id,
                nic.NetworkInterfaceType,
                IsUp: true,
                GatewayIpv4: gatewayIpv4,
                LocalIpv4: localIpv4));
        }
        return list;
    }

    internal static NetworkEnvironmentSnapshot SelectSnapshot(
        IReadOnlyList<NetworkAdapterCandidate> candidates,
        Guid? preferredAdapterId,
        bool profileMetered,
        string? profileTransportOverride)
    {
        NetworkAdapterCandidate? chosen = null;

        if (preferredAdapterId is { } targetGuid)
        {
            chosen = candidates.FirstOrDefault(c => c.IsUp && Guid.TryParse(c.Id, out var g) && g == targetGuid);
        }

        chosen ??= candidates
            .Where(c => c.IsUp && c.GatewayIpv4 is not null && c.LocalIpv4 is not null)
            .OrderBy(c => TransportPriority(MapNetworkInterfaceType(c.InterfaceType)))
            .FirstOrDefault();

        chosen ??= candidates
            .Where(c => c.IsUp && c.LocalIpv4 is not null)
            .OrderBy(c => TransportPriority(MapNetworkInterfaceType(c.InterfaceType)))
            .FirstOrDefault();

        if (chosen is null)
        {
            // Se nem o adaptador foi encontrado, nunca presume Wi-Fi ou cabo.
            return new NetworkEnvironmentSnapshot("unknown", profileMetered, null, null, null);
        }

        var transport = profileTransportOverride
            ?? MapNetworkInterfaceType(chosen.InterfaceType);
        if (transport is not ("ethernet" or "wifi" or "cellular" or "unknown"))
        {
            transport = "unknown";
        }

        var gateway = transport == "unknown" ? null : chosen.GatewayIpv4;
        return new NetworkEnvironmentSnapshot(
            TransportType: transport,
            IsMetered: profileMetered,
            GatewayAddress: gateway,
            LocalIp: chosen.LocalIpv4,
            InterfaceId: chosen.Id);
    }

    internal static string MapNetworkInterfaceType(NetworkInterfaceType type) => type switch
    {
        NetworkInterfaceType.Ethernet
            or NetworkInterfaceType.Ethernet3Megabit
            or NetworkInterfaceType.FastEthernetT
            or NetworkInterfaceType.FastEthernetFx
            or NetworkInterfaceType.GigabitEthernet => "ethernet",
        NetworkInterfaceType.Wireless80211 => "wifi",
        NetworkInterfaceType.Wwanpp
            or NetworkInterfaceType.Wwanpp2 => "cellular",
        _ => "unknown",
    };

    internal static string? MapIanaInterfaceType(uint ianaType) => ianaType switch
    {
        6 => "ethernet",
        71 => "wifi",
        243 or 244 => "cellular",
        _ => null,
    };

    private static int TransportPriority(string transport) => transport switch
    {
        "ethernet" => 0,
        "wifi" => 1,
        "cellular" => 2,
        _ => 3,
    };

    private static bool IsValidGatewayIpv4(IPAddress address)
    {
        if (address.AddressFamily != AddressFamily.InterNetwork) return false;
        if (IPAddress.IsLoopback(address) || address.Equals(IPAddress.Any)) return false;
        var bytes = address.GetAddressBytes();
        return !(bytes[0] == 169 && bytes[1] == 254);
    }

    private static bool IsUsableLocalIpv4(IPAddress address)
    {
        if (address.AddressFamily != AddressFamily.InterNetwork) return false;
        if (IPAddress.IsLoopback(address) || address.Equals(IPAddress.Any)) return false;
        var bytes = address.GetAddressBytes();
        return !(bytes[0] == 169 && bytes[1] == 254);
    }

#if WINDOWS
    private const uint DEVICE_NOTIFY_CALLBACK = 2;
    private const uint PBT_APMSUSPEND = 0x0004;

    [UnmanagedFunctionPointer(CallingConvention.Winapi)]
    private delegate uint DeviceNotifyCallbackRoutine(nint context, uint type, nint setting);

    [StructLayout(LayoutKind.Sequential)]
    private struct DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS
    {
        public nint Callback;
        public nint Context;
    }

    [DllImport("powrprof.dll", ExactSpelling = true)]
    private static extern uint PowerRegisterSuspendResumeNotification(
        uint flags,
        ref DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS recipient,
        out nint registrationHandle);

    [DllImport("powrprof.dll", ExactSpelling = true)]
    private static extern uint PowerUnregisterSuspendResumeNotification(nint registrationHandle);

    private void RegisterPowerNotifications()
    {
        try
        {
            _powerCallback = OnPowerEvent;
            var parameters = new DEVICE_NOTIFY_SUBSCRIBE_PARAMETERS
            {
                Callback = Marshal.GetFunctionPointerForDelegate(_powerCallback),
                Context = nint.Zero,
            };
            if (PowerRegisterSuspendResumeNotification(DEVICE_NOTIFY_CALLBACK, ref parameters, out var handle) == 0)
            {
                _powerNotifyHandle = handle;
            }
        }
        catch
        {
            _powerNotifyHandle = nint.Zero;
        }
    }

    private uint OnPowerEvent(nint context, uint type, nint setting)
    {
        if (type == PBT_APMSUSPEND && !_disposed)
        {
            try { PowerSuspended?.Invoke(this, EventArgs.Empty); }
            catch { /* nunca derruba callback nativo */ }
        }
        return 0;
    }
#endif

    public void Dispose()
    {
        lock (_gate)
        {
            if (_disposed) return;
            _disposed = true;
        }

        try
        {
            NetworkChange.NetworkAddressChanged -= OnNetworkChange;
            NetworkChange.NetworkAvailabilityChanged -= OnNetworkAvailabilityChanged;
        }
        catch { }

#if WINDOWS
        try
        {
            NetworkInformation.NetworkStatusChanged -= OnWinRtNetworkStatusChanged;
        }
        catch { }

        if (_powerNotifyHandle != nint.Zero)
        {
            try { PowerUnregisterSuspendResumeNotification(_powerNotifyHandle); }
            catch { }
            _powerNotifyHandle = nint.Zero;
        }
        _powerCallback = null;
#endif
    }
}
