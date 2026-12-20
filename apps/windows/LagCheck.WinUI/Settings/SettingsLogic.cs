using System;
using System.Collections.Generic;
using System.Linq;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Settings;

public sealed record SettingsRegionOption(string? Id, string Label);

public sealed record SettingsReminderGameOption(string? Id, string Label);

/// <summary>
/// Regras puras da tela de Ajustes e sincronização com `settings.get` / `settings.set`.
/// </summary>
public static class SettingsLogic
{
    public const string PrivacyPolicyUrl = "https://lagcheck.signallq.com/privacidade";
    public const string SupportUrl = "https://lagcheck.signallq.com/suporte";

    /// <summary>Telemetria nasce ligada por padrão (Decisão 195); só o usuário desliga.</summary>
    public static WindowsPreferences DefaultPreferences { get; } = new(
        ReduceMotion: false,
        ArtworkDownloadEnabled: true,
        ApproximateLocationEnabled: true,
        AnalyticsEnabled: true,
        AutomaticUpdates: true,
        Language: "pt-BR",
        DefaultCheckMode: "complete",
        ManualRegionId: null,
        OnboardingCompleted: false,
        GamerNick: string.Empty,
        ReminderEnabled: false,
        ReminderHour: 20,
        ReminderMinute: 0,
        ReminderGameId: null);

    public static string EffectiveLanguageToWire(AppLanguage language) => language switch
    {
        AppLanguage.En => "en",
        AppLanguage.Es => "es",
        AppLanguage.PtBr => "pt-BR",
        _ => EffectiveLanguageToWire(LocalizationService.ResolveSystemLanguage()),
    };

    public static string NormalizeCheckMode(string? mode) =>
        string.Equals(mode?.Trim(), "quick", StringComparison.OrdinalIgnoreCase)
            ? "quick"
            : "complete";

    public static string? NormalizeManualRegionId(string? regionId)
    {
        var trimmed = regionId?.Trim();
        if (string.IsNullOrEmpty(trimmed) || string.Equals(trimmed, "automatic", StringComparison.OrdinalIgnoreCase))
        {
            return null;
        }
        return trimmed;
    }

    public static IReadOnlyList<SettingsRegionOption> BuildRegionOptions(IReadOnlyList<EngineCatalogRegion>? catalogRegions)
    {
        var list = new List<SettingsRegionOption>
        {
            new(null, Strings.Tr("Automático")),
        };

        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        if (catalogRegions is { Count: > 0 })
        {
            foreach (var region in catalogRegions.OrderBy(r => r.Label, StringComparer.CurrentCultureIgnoreCase))
            {
                if (!string.IsNullOrWhiteSpace(region.Id) && seen.Add(region.Id))
                {
                    list.Add(new SettingsRegionOption(region.Id, region.Label));
                }
            }
        }
        else
        {
            foreach (var region in RegionCatalog.All.OrderBy(r => r.Name, StringComparer.CurrentCultureIgnoreCase))
            {
                if (seen.Add(region.Id))
                {
                    list.Add(new SettingsRegionOption(region.Id, $"{region.Name} · {region.Id}"));
                }
            }
        }

        return list;
    }

    public static IReadOnlyList<SettingsReminderGameOption> BuildReminderGameOptions(IReadOnlyList<EngineCatalogGame>? catalogGames)
    {
        var list = new List<SettingsReminderGameOption>
        {
            new(null, Strings.Tr("Conexão geral")),
        };

        if (catalogGames is { Count: > 0 })
        {
            var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (var game in catalogGames.OrderBy(g => g.Name, StringComparer.CurrentCultureIgnoreCase))
            {
                if (!string.IsNullOrWhiteSpace(game.Id) && !string.IsNullOrWhiteSpace(game.Name) && seen.Add(game.Id))
                {
                    list.Add(new SettingsReminderGameOption(game.Id, game.Name));
                }
            }
        }

        return list;
    }

    public static string FormatVersionLabel(string? clientVersion)
    {
        var ver = string.IsNullOrWhiteSpace(clientVersion) ? "0.4.0" : clientVersion.Trim();
        return Strings.Format("Versão {0} · WinUI 3 (x64)", ver);
    }

    public static string FormatUpdateStatusDescription(EngineUpdateStatus update)
    {
        if (!update.Configured)
        {
            return Strings.Tr("Nenhuma fonte de atualização está configurada.");
        }

        var lastChecked = update.LastCheckedEpochMs is { } epoch && epoch > 0
            ? Strings.Format("Última verificação: {0}. ", DateTimeOffset.FromUnixTimeMilliseconds(epoch).ToLocalTime().ToString("g", LocalizationService.Instance.EffectiveCulture))
            : Strings.Tr("Ainda não verificado. ");

        return (update.State ?? string.Empty).ToLowerInvariant() switch
        {
            "available" => $"{lastChecked}{Strings.Format("Atualização {0} encontrada.", update.Version ?? Strings.Tr("disponível"))}",
            "downloading" => $"{lastChecked}{Strings.Tr("Baixando atualização…")}",
            "ready" => $"{lastChecked}{Strings.Tr("Atualização pronta no host local.")}",
            "failed" => $"{lastChecked}{Strings.Tr("Não foi possível verificar agora.")}",
            _ => $"{lastChecked}{Strings.Tr("Nenhuma atualização disponível.")}",
        };
    }
}
