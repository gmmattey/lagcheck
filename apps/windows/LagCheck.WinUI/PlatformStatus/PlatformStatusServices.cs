namespace LagCheck.WinUI.PlatformStatus;

/// <summary>Shared best-effort platform status reader for the WinUI shell.</summary>
public static class PlatformStatusServices
{
    public static PlatformStatusClient Client { get; } = new();
}
