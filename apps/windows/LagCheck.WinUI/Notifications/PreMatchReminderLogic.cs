using System;
using System.Collections.Generic;
using System.Globalization;
using LagCheck.WinUI.Duel;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Notifications;

public sealed record ReminderTimeOption(int Hour, int Minute, string Label);

public sealed record PreMatchReminderPayload(
    string Title,
    string Body,
    string ActionLabel,
    string LaunchArgument,
    string? GameId,
    string? GameTitle);

public static class PreMatchReminderLogic
{
    private const string ActionKey = "action=open_reminder";

    public static bool IsValidTime(int hour, int minute) =>
        hour is >= 0 and <= 23 && minute is >= 0 and <= 59;

    public static string FormatTime(int hour, int minute)
    {
        var h = Math.Clamp(hour, 0, 23);
        var m = Math.Clamp(minute, 0, 59);
        return $"{h:00}:{m:00}";
    }

    public static IReadOnlyList<ReminderTimeOption> BuildTimeSlotOptions(int currentHour, int currentMinute)
    {
        var list = new List<ReminderTimeOption>(49);
        var hasCustom = false;
        for (var h = 0; h < 24; h++)
        {
            foreach (var m in new[] { 0, 30 })
            {
                if (h == currentHour && m == currentMinute) hasCustom = true;
                list.Add(new ReminderTimeOption(h, m, FormatTime(h, m)));
            }
        }

        if (!hasCustom && IsValidTime(currentHour, currentMinute))
        {
            list.Add(new ReminderTimeOption(currentHour, currentMinute, FormatTime(currentHour, currentMinute)));
            list.Sort((a, b) => (a.Hour * 60 + a.Minute).CompareTo(b.Hour * 60 + b.Minute));
        }

        return list;
    }

    /// <summary>
    /// Dispara no máximo 1 vez por dia dentro da janela de 15 minutos após o horário configurado.
    /// Nunca inicia medição automaticamente.
    /// </summary>
    public static bool ShouldFireNow(
        DateTimeOffset nowLocal,
        bool enabled,
        int hour,
        int minute,
        DateOnly? lastFiredLocalDate)
    {
        if (!enabled || !IsValidTime(hour, minute)) return false;

        var localDateTime = nowLocal.LocalDateTime;
        var today = DateOnly.FromDateTime(localDateTime);
        if (lastFiredLocalDate == today) return false;

        var targetToday = new DateTime(localDateTime.Year, localDateTime.Month, localDateTime.Day, hour, minute, 0, localDateTime.Kind);
        var elapsed = localDateTime - targetToday;
        return elapsed >= TimeSpan.Zero && elapsed <= TimeSpan.FromMinutes(15);
    }

    public static PreMatchReminderPayload BuildPayload(
        string? gameId,
        string? gameTitle,
        int hour,
        int minute)
    {
        var safeGameId = !string.IsNullOrWhiteSpace(gameId) && DuelLinkValidator.IsSafeIdentifier(gameId.Trim())
            ? gameId.Trim()
            : null;

        var displayGame = safeGameId is null
            ? Strings.Tr("Conexão geral")
            : (!string.IsNullOrWhiteSpace(gameTitle) ? gameTitle.Trim() : safeGameId);

        var timeText = FormatTime(hour, minute);
        var launchArg = safeGameId is null
            ? ActionKey
            : $"{ActionKey}&gameId={Uri.EscapeDataString(safeGameId)}";

        return new PreMatchReminderPayload(
            Title: Strings.Tr("HORA DO TESTE"),
            Body: Strings.Format("{0} · lembrete das {1}", displayGame, timeText),
            ActionLabel: Strings.Tr("Abrir para testar"),
            LaunchArgument: launchArg,
            GameId: safeGameId,
            GameTitle: displayGame);
    }

    public static string BuildToastXml(PreMatchReminderPayload payload)
    {
        var launch = EscapeXml(payload.LaunchArgument);
        var title = EscapeXml(payload.Title);
        var body = EscapeXml(payload.Body);
        var action = EscapeXml(payload.ActionLabel);

        return "<toast launch=\"" + launch + "\">"
            + "<visual><binding template=\"ToastGeneric\">"
            + "<text>" + title + "</text>"
            + "<text>" + body + "</text>"
            + "</binding></visual>"
            + "<actions><action content=\"" + action + "\" arguments=\"" + launch + "\" activationType=\"foreground\"/></actions>"
            + "</toast>";
    }

    private static string EscapeXml(string? value)
    {
        if (string.IsNullOrEmpty(value)) return string.Empty;
        return value
            .Replace("&", "&amp;", StringComparison.Ordinal)
            .Replace("<", "&lt;", StringComparison.Ordinal)
            .Replace(">", "&gt;", StringComparison.Ordinal)
            .Replace("\"", "&quot;", StringComparison.Ordinal)
            .Replace("'", "&apos;", StringComparison.Ordinal);
    }

    public static bool TryParseLaunchArgument(string? argument, out string? gameId)
    {
        gameId = null;
        if (string.IsNullOrWhiteSpace(argument)) return false;

        var trimmed = argument.Trim();
        if (!trimmed.StartsWith(ActionKey, StringComparison.OrdinalIgnoreCase))
        {
            return false;
        }

        foreach (var part in trimmed.Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            var eq = part.IndexOf('=');
            if (eq <= 0) continue;
            var k = part[..eq];
            var v = part[(eq + 1)..];
            if (string.Equals(k, "gameId", StringComparison.OrdinalIgnoreCase))
            {
                string decoded;
                try { decoded = Uri.UnescapeDataString(v); }
                catch { return false; }

                if (DuelLinkValidator.IsSafeIdentifier(decoded))
                {
                    gameId = decoded;
                }
                else
                {
                    return false;
                }
            }
        }

        return true;
    }
}
