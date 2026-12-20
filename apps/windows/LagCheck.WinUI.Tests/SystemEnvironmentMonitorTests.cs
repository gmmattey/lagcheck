using System;
using System.Net.NetworkInformation;
using LagCheck.WinUI.Diagnostic;
using Xunit;

namespace LagCheck.WinUI.Tests;

public sealed class SystemEnvironmentMonitorTests
{
    [Fact]
    public void SelectSnapshot_maps_ethernet_with_gateway_and_local_ip()
    {
        var adapterId = Guid.NewGuid();
        var candidates = new[]
        {
            new NetworkAdapterCandidate(adapterId.ToString("B"), NetworkInterfaceType.Ethernet, IsUp: true, GatewayIpv4: "192.168.1.1", LocalIpv4: "192.168.1.10"),
        };

        var snap = WindowsSystemEnvironmentMonitor.SelectSnapshot(candidates, adapterId, profileMetered: false, profileTransportOverride: "ethernet");

        Assert.Equal("ethernet", snap.TransportType);
        Assert.False(snap.IsMetered);
        Assert.Equal("192.168.1.1", snap.GatewayAddress);
        Assert.Equal("192.168.1.10", snap.LocalIp);
    }

    [Fact]
    public void SelectSnapshot_maps_wifi_and_metered_flag()
    {
        var adapterId = Guid.NewGuid();
        var candidates = new[]
        {
            new NetworkAdapterCandidate(adapterId.ToString("B"), NetworkInterfaceType.Wireless80211, IsUp: true, GatewayIpv4: "10.0.0.1", LocalIpv4: "10.0.0.42"),
        };

        var snap = WindowsSystemEnvironmentMonitor.SelectSnapshot(candidates, adapterId, profileMetered: true, profileTransportOverride: "wifi");

        Assert.Equal("wifi", snap.TransportType);
        Assert.True(snap.IsMetered);
        Assert.Equal("10.0.0.1", snap.GatewayAddress);
        Assert.Equal("10.0.0.42", snap.LocalIp);
    }

    [Fact]
    public void SelectSnapshot_never_presumes_wifi_or_ethernet_for_unknown_adapter_and_clears_gateway()
    {
        var candidates = new[]
        {
            new NetworkAdapterCandidate("tap0", NetworkInterfaceType.Unknown, IsUp: true, GatewayIpv4: "10.8.0.1", LocalIpv4: "10.8.0.2"),
        };

        var snap = WindowsSystemEnvironmentMonitor.SelectSnapshot(candidates, preferredAdapterId: null, profileMetered: false, profileTransportOverride: null);

        Assert.Equal("unknown", snap.TransportType);
        Assert.Null(snap.GatewayAddress);
        Assert.Equal("10.8.0.2", snap.LocalIp);
    }

    [Fact]
    public void SelectSnapshot_returns_unknown_when_no_active_adapter_exists()
    {
        var snap = WindowsSystemEnvironmentMonitor.SelectSnapshot(Array.Empty<NetworkAdapterCandidate>(), preferredAdapterId: null, profileMetered: false, profileTransportOverride: null);

        Assert.Equal("unknown", snap.TransportType);
        Assert.False(snap.IsMetered);
        Assert.Null(snap.GatewayAddress);
        Assert.Null(snap.LocalIp);
    }

    [Fact]
    public void Reading_current_before_the_windows_event_does_not_hide_the_network_change()
    {
        var network = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        using var monitor = new WindowsSystemEnvironmentMonitor(() => network);
        monitor.Start();
        NetworkEnvironmentSnapshot? reported = null;
        monitor.NetworkChanged += (_, snapshot) => reported = snapshot;

        network = new NetworkEnvironmentSnapshot("wifi", false, "10.0.0.1", "10.0.0.5", "wifi0");
        Assert.Equal("wifi", monitor.Current.TransportType);
        monitor.EvaluateNetworkChange();

        Assert.Equal("wifi", reported?.TransportType);
    }

    [Fact]
    public void HasRouteChangedFrom_detects_interface_ip_gateway_or_transport_changes()
    {
        var baseline = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var same = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var ipChanged = baseline with { LocalIp = "192.168.0.50" };
        var gwChanged = baseline with { GatewayAddress = "192.168.1.1" };
        var switchedToWifi = new NetworkEnvironmentSnapshot("wifi", false, "10.0.0.1", "10.0.0.5", "wifi0");

        Assert.False(baseline.HasRouteChangedFrom(same));
        Assert.True(ipChanged.HasRouteChangedFrom(baseline));
        Assert.True(gwChanged.HasRouteChangedFrom(baseline));
        Assert.True(switchedToWifi.HasRouteChangedFrom(baseline));
    }
}
