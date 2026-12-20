using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Duel;
using LagCheck.WinUI.Notifications;

namespace LagCheck.WinUI.Protocol;

public enum ActivationIntentKind
{
    None,
    DuelUri,
    OpenReminder,
    InvalidUri,
}

public sealed record ActivationIntent(
    ActivationIntentKind Kind,
    string? DuelUri = null,
    string? GameId = null,
    DuelLinkParseError Error = DuelLinkParseError.None);

public sealed record ProtocolRegistryEntry(
    string SubKey,
    string ValueName,
    string ValueData);

public static class ProtocolActivationParser
{
    public static ActivationIntent ParseCommandLineArgs(IReadOnlyList<string>? args)
    {
        if (args is null || args.Count == 0)
        {
            return new ActivationIntent(ActivationIntentKind.None);
        }

        foreach (var raw in args)
        {
            if (string.IsNullOrWhiteSpace(raw)) continue;
            var candidate = raw.Trim().Trim('"');
            if (candidate.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)
                || candidate.EndsWith(".dll", StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }

            if (candidate.StartsWith("lagcheck:", StringComparison.OrdinalIgnoreCase)
                || candidate.StartsWith("https://lagcheck.signallq.com/", StringComparison.OrdinalIgnoreCase))
            {
                return ParseUriCandidate(candidate);
            }

            if (PreMatchReminderLogic.TryParseLaunchArgument(candidate, out var gameId))
            {
                return new ActivationIntent(ActivationIntentKind.OpenReminder, GameId: gameId);
            }
        }

        return new ActivationIntent(ActivationIntentKind.None);
    }

    public static ActivationIntent ParseRawArguments(string? rawArguments)
    {
        if (string.IsNullOrWhiteSpace(rawArguments))
        {
            return new ActivationIntent(ActivationIntentKind.None);
        }

        if (PreMatchReminderLogic.TryParseLaunchArgument(rawArguments.Trim(), out var reminderGameId))
        {
            return new ActivationIntent(ActivationIntentKind.OpenReminder, GameId: reminderGameId);
        }

        var tokens = SplitArguments(rawArguments);
        return ParseCommandLineArgs(tokens);
    }

    private static ActivationIntent ParseUriCandidate(string candidate)
    {
        if (DuelLinkValidator.TryParseStrict(candidate, out var parsed, out var err) && parsed is not null)
        {
            return new ActivationIntent(ActivationIntentKind.DuelUri, DuelUri: parsed.NormalizedUri);
        }

        return new ActivationIntent(ActivationIntentKind.InvalidUri, Error: err);
    }

    public static IReadOnlyList<string> SplitArguments(string raw)
    {
        var list = new List<string>();
        if (string.IsNullOrWhiteSpace(raw)) return list;

        var i = 0;
        while (i < raw.Length)
        {
            while (i < raw.Length && char.IsWhiteSpace(raw[i])) i++;
            if (i >= raw.Length) break;

            if (raw[i] == '"')
            {
                i++;
                var start = i;
                while (i < raw.Length && raw[i] != '"') i++;
                list.Add(raw[start..i]);
                if (i < raw.Length) i++;
            }
            else
            {
                var start = i;
                while (i < raw.Length && !char.IsWhiteSpace(raw[i])) i++;
                list.Add(raw[start..i]);
            }
        }
        return list;
    }
}

public static class ProtocolRegistrationBuilder
{
    public const string Scheme = "lagcheck";

    /// <summary>
    /// Monta apenas entradas por usuário (`HKCU\Software\Classes\lagcheck`), sem exigir administrador.
    /// </summary>
    public static IReadOnlyList<ProtocolRegistryEntry>? BuildPerUserEntries(string? executablePath)
    {
        if (string.IsNullOrWhiteSpace(executablePath)) return null;
        var trimmed = executablePath.Trim();
        if (!Path.IsPathRooted(trimmed)) return null;
        if (!trimmed.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) return null;

        foreach (var ch in trimmed)
        {
            if (char.IsControl(ch) || ch is '"' or '\'' or '<' or '>' or '|' or ';')
            {
                return null;
            }
        }

        var baseKey = $@"Software\Classes\{Scheme}";
        return new[]
        {
            new ProtocolRegistryEntry(baseKey, string.Empty, "URL:Lagcheck Protocol"),
            new ProtocolRegistryEntry(baseKey, "URL Protocol", string.Empty),
            new ProtocolRegistryEntry($@"{baseKey}\DefaultIcon", string.Empty, $"\"{trimmed}\",0"),
            new ProtocolRegistryEntry($@"{baseKey}\shell\open\command", string.Empty, $"\"{trimmed}\" \"%1\""),
        };
    }
}

public static class PipeActivationReader
{
    public static async Task<string?> ReadLineWithTimeoutAsync(Stream stream, TimeSpan timeout, CancellationToken cancellationToken)
    {
        using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        timeoutCts.CancelAfter(timeout);
        try
        {
            using var reader = new StreamReader(stream, Encoding.UTF8, detectEncodingFromByteOrderMarks: false, bufferSize: 1024, leaveOpen: true);
            return await reader.ReadLineAsync(timeoutCts.Token).ConfigureAwait(false);
        }
        catch (OperationCanceledException) when (!cancellationToken.IsCancellationRequested)
        {
            return null;
        }
    }
}
