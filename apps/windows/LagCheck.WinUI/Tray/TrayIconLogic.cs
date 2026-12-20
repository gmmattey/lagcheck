using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Tray;

public enum TrayVerdictKind
{
    None,
    Ready,
    Caution,
    NotReady,
    Inconclusive,
    Expired,
}

public sealed record TrayStatusModel(
    TrayVerdictKind VerdictKind,
    string TooltipText,
    string StatusMenuLabel,
    bool HasRecentResult);

public sealed record TrayMenuAction(
    uint CommandId,
    string Label,
    bool IsSeparator = false,
    bool IsEnabled = true,
    string? GameId = null,
    string? GameTitle = null,
    TrayMenuActionKind Kind = TrayMenuActionKind.Status);

public enum TrayMenuActionKind
{
    Status,
    OpenApp,
    QuickTest,
    GeneralTest,
    Exit,
}

public static class TrayStatusBuilder
{
    public const int MaxTooltipLength = 127; // NOTIFYICONDATAW.szTip[128]
    public const long ExpiryWindowMs = 4L * 60L * 60L * 1000L; // 4 horas

    public const uint CommandOpenApp = 1001;
    public const uint CommandGeneralTest = 1002;
    public const uint CommandExit = 1003;
    public const uint CommandQuickTestBase = 2000;

    public static TrayStatusModel BuildStatus(EngineHistoryEntry? latestEntry, long nowEpochMs)
    {
        if (latestEntry is null)
        {
            var emptyLabel = Strings.Tr("Sem teste recente");
            return new TrayStatusModel(
                TrayVerdictKind.None,
                TruncateTooltip($"Lagcheck — {emptyLabel}"),
                emptyLabel,
                HasRecentResult: false);
        }

        var capturedAt = latestEntry.CapturedAtEpochMs ?? 0;
        var isExpired = capturedAt <= 0 || (nowEpochMs - capturedAt) > ExpiryWindowMs;
        if (isExpired)
        {
            var expiredLabel = Strings.Tr("Teste expirado");
            return new TrayStatusModel(
                TrayVerdictKind.Expired,
                TruncateTooltip($"Lagcheck — {expiredLabel}"),
                expiredLabel,
                HasRecentResult: false);
        }

        var tone = Verdicts.ToneOf(latestEntry.Verdict);
        var kind = tone switch
        {
            VerdictTone.Ok => TrayVerdictKind.Ready,
            VerdictTone.Warn => TrayVerdictKind.Caution,
            VerdictTone.Bad => TrayVerdictKind.NotReady,
            _ => TrayVerdictKind.Inconclusive,
        };

        var verdictText = Verdicts.Headline(latestEntry.Verdict, latestEntry.Headline);
        var gameTitle = SessionHistoryStore.IsGeneralId(latestEntry.GameId)
            ? Strings.Tr("Conexão geral")
            : (!string.IsNullOrWhiteSpace(latestEntry.GameTitle) ? latestEntry.GameTitle! : latestEntry.GameId ?? Strings.Tr("Conexão geral"));

        var culture = LocalizationService.Instance.EffectiveCulture;
        var summary = tone != VerdictTone.Unknown && latestEntry.PingMs is { } ping
            ? $"{verdictText} · {gameTitle} · {ping.ToString("0", culture)} ms"
            : $"{verdictText} · {gameTitle}";

        return new TrayStatusModel(
            kind,
            TruncateTooltip($"Lagcheck — {summary}"),
            summary,
            HasRecentResult: true);
    }

    public static IReadOnlyList<TrayMenuAction> BuildMenuItems(
        TrayStatusModel status,
        QuickAccessList? quickAccess)
    {
        var items = new List<TrayMenuAction>
        {
            new(0, status.StatusMenuLabel, IsSeparator: false, IsEnabled: false, Kind: TrayMenuActionKind.Status),
            new(0, string.Empty, IsSeparator: true, IsEnabled: false, Kind: TrayMenuActionKind.Status),
            new(CommandOpenApp, Strings.Tr("Abrir Lagcheck"), IsEnabled: true, Kind: TrayMenuActionKind.OpenApp),
        };

        var quickItems = quickAccess?.Items?.Take(3).ToArray() ?? Array.Empty<QuickAccessItem>();
        if (quickItems.Length > 0)
        {
            for (var i = 0; i < quickItems.Length; i++)
            {
                var q = quickItems[i];
                items.Add(new TrayMenuAction(
                    CommandQuickTestBase + (uint)i,
                    Strings.Format("Testar {0}", q.Name),
                    IsEnabled: true,
                    GameId: q.GameId,
                    GameTitle: q.Name,
                    Kind: TrayMenuActionKind.QuickTest));
            }
        }
        else
        {
            items.Add(new TrayMenuAction(
                CommandGeneralTest,
                Strings.Tr("Testar conexão geral"),
                IsEnabled: true,
                Kind: TrayMenuActionKind.GeneralTest));
        }

        items.Add(new TrayMenuAction(0, string.Empty, IsSeparator: true, IsEnabled: false, Kind: TrayMenuActionKind.Status));
        items.Add(new TrayMenuAction(CommandExit, Strings.Tr("Sair"), IsEnabled: true, Kind: TrayMenuActionKind.Exit));

        return items;
    }

    public static uint? BadgeColorArgb(TrayVerdictKind kind) => kind switch
    {
        TrayVerdictKind.Ready => 0xFF22C55E,
        TrayVerdictKind.Caution => 0xFFF59E0B,
        TrayVerdictKind.NotReady => 0xFFFF5A36,
        _ => null,
    };

    public static string TruncateTooltip(string text)
    {
        if (string.IsNullOrEmpty(text)) return "Lagcheck";
        if (text.Length <= MaxTooltipLength) return text;
        return text[..(MaxTooltipLength - 1)] + "…";
    }
}

public static class TrayClosePolicy
{
    public static bool ShouldHideToTray(bool allowExit, bool minimizeToTrayOnClose, bool trayIconAvailable) =>
        !allowExit && minimizeToTrayOnClose && trayIconAvailable;
}
