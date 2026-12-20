using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Duel;

public sealed record DuelNavigationArgs(
    string? InitialUri = null,
    DiagnosticResult? CompletedOpponentResult = null);

public enum DuelLinkParseError
{
    None,
    Empty,
    TooLong,
    InvalidCharacters,
    InvalidScheme,
    InvalidHostOrPath,
    MissingParameters,
    InvalidGameId,
    InvalidRegionId,
    InvalidNumbers,
    InvalidVerdict,
    InvalidTimestamp,
}

public sealed record ParsedDuelUri(
    string NormalizedUri,
    string Scheme,
    string GameId,
    string RegionId,
    double P50Ms,
    double PacketLossPercent,
    double JitterMs,
    string Verdict,
    long TimestampSeconds,
    string ChallengerNick);

public enum DuelOutcomeKind
{
    ChallengerWins,
    OpponentWins,
    Tie,
    Inconclusive,
    Expired,
}

public sealed record DuelComparisonSummary(
    DuelOutcomeKind Outcome,
    bool ChallengerLead,
    bool OpponentLead,
    bool CanDeclareWinner,
    double DeltaMs,
    string Headline,
    string Subheadline);

public static class DuelLinkValidator
{
    public const int MaxInputLength = 2048;
    public const int MaxNickLength = 16;

    private static readonly HashSet<string> ValidVerdicts = new(StringComparer.OrdinalIgnoreCase)
    {
        "ready",
        "caution",
        "not_ready",
        "notready",
        "inconclusive",
    };

    /// <summary>
    /// Extrai e valida estritamente um link de duelo (`lagcheck://vs?...` ou `https://lagcheck.signallq.com/vs?...`).
    /// Rejeita entradas hostis (caracteres de controle, shell, traversal, userinfo, portas inválidas, NaN/Inf).
    /// </summary>
    public static bool TryExtractAndValidate(
        string? rawInput,
        out ParsedDuelUri? parsed,
        out DuelLinkParseError error)
    {
        parsed = null;
        if (string.IsNullOrWhiteSpace(rawInput))
        {
            error = DuelLinkParseError.Empty;
            return false;
        }

        if (rawInput.Length > MaxInputLength)
        {
            error = DuelLinkParseError.TooLong;
            return false;
        }

        var trimmed = rawInput.Trim();
        if (TryParseStrict(trimmed, out parsed, out error))
        {
            return true;
        }

        // Caso o jogador cole a mensagem inteira do Discord, aceita somente se houver um token claro com o link.
        if (error is DuelLinkParseError.InvalidScheme or DuelLinkParseError.InvalidCharacters)
        {
            var tokens = trimmed.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries);
            foreach (var token in tokens)
            {
                var candidate = token.Trim('<', '>', '"', '\'', '(', ')', '.', ',', ';');
                if (candidate.StartsWith("lagcheck://", StringComparison.OrdinalIgnoreCase)
                    || candidate.StartsWith("https://lagcheck.signallq.com/", StringComparison.OrdinalIgnoreCase))
                {
                    return TryParseStrict(candidate, out parsed, out error);
                }
            }
        }

        return false;
    }

    /// <summary>
    /// Validação estrita de URI sem tolerância a espaços, quebras de linha, caminhos locais ou comandos.
    /// </summary>
    public static bool TryParseStrict(
        string? uriString,
        out ParsedDuelUri? parsed,
        out DuelLinkParseError error)
    {
        parsed = null;

        if (string.IsNullOrWhiteSpace(uriString))
        {
            error = DuelLinkParseError.Empty;
            return false;
        }

        var trimmed = uriString.Trim();
        if (trimmed.Length > MaxInputLength)
        {
            error = DuelLinkParseError.TooLong;
            return false;
        }

        if (ContainsHostileCharacters(trimmed))
        {
            error = DuelLinkParseError.InvalidCharacters;
            return false;
        }

        if (!Uri.TryCreate(trimmed, UriKind.Absolute, out var uri))
        {
            error = DuelLinkParseError.InvalidScheme;
            return false;
        }

        if (!string.IsNullOrEmpty(uri.UserInfo) || !string.IsNullOrEmpty(uri.Fragment))
        {
            error = DuelLinkParseError.InvalidHostOrPath;
            return false;
        }

        var scheme = uri.Scheme.ToLowerInvariant();
        if (scheme is not ("lagcheck" or "https"))
        {
            error = DuelLinkParseError.InvalidScheme;
            return false;
        }

        var host = uri.Host.ToLowerInvariant();
        var path = uri.AbsolutePath.ToLowerInvariant();

        if (scheme == "https")
        {
            if (host != "lagcheck.signallq.com"
                || (!uri.IsDefaultPort && uri.Port != 443)
                || path is not ("/vs" or "/vs/"))
            {
                error = DuelLinkParseError.InvalidHostOrPath;
                return false;
            }
        }
        else
        {
            // lagcheck://vs?... (ou lagcheck:///vs?...)
            var validCustomRoute = (host == "vs" && path is "" or "/")
                || (string.IsNullOrEmpty(host) && path is "/vs" or "/vs/");
            if (!validCustomRoute || !uri.IsDefaultPort)
            {
                error = DuelLinkParseError.InvalidHostOrPath;
                return false;
            }
        }

        var rawQuery = uri.Query;
        if (string.IsNullOrWhiteSpace(rawQuery) || rawQuery.Length <= 1)
        {
            error = DuelLinkParseError.MissingParameters;
            return false;
        }

        var queryBody = rawQuery.StartsWith('?') ? rawQuery[1..] : rawQuery;
        var parameters = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (var pair in queryBody.Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            var eqIdx = pair.IndexOf('=');
            if (eqIdx <= 0) continue;
            var key = SafeDecodeQueryPart(pair[..eqIdx]);
            var val = SafeDecodeQueryPart(pair[(eqIdx + 1)..]);
            if (key is null || val is null)
            {
                error = DuelLinkParseError.InvalidCharacters;
                return false;
            }
            parameters[key.ToLowerInvariant()] = val;
        }

        var rawGame = FirstValue(parameters, "g", "game", "gameid");
        var rawRegion = FirstValue(parameters, "r", "region", "reg");
        var rawP50 = FirstValue(parameters, "p", "ping", "p50");
        var rawLoss = FirstValue(parameters, "l", "loss");
        var rawJitter = FirstValue(parameters, "j", "jitter");
        var rawVerdict = FirstValue(parameters, "v", "verdict");
        var rawTs = FirstValue(parameters, "t", "ts", "timestamp");
        var rawNick = FirstValue(parameters, "n", "nick", "name");

        if (rawGame is null || rawRegion is null || rawP50 is null || rawLoss is null
            || rawJitter is null || rawVerdict is null || rawTs is null)
        {
            error = DuelLinkParseError.MissingParameters;
            return false;
        }

        var gameId = rawGame.Trim().ToLowerInvariant();
        if (!IsSafeIdentifier(gameId))
        {
            error = DuelLinkParseError.InvalidGameId;
            return false;
        }

        var regionId = rawRegion.Trim().ToLowerInvariant();
        if (!IsSafeIdentifier(regionId))
        {
            error = DuelLinkParseError.InvalidRegionId;
            return false;
        }

        if (!TryParseFiniteDouble(rawP50, out var p50) || p50 < 0 || p50 > 60_000
            || !TryParseFiniteDouble(rawLoss, out var loss) || loss < 0 || loss > 100
            || !TryParseFiniteDouble(rawJitter, out var jitter) || jitter < 0 || jitter > 60_000)
        {
            error = DuelLinkParseError.InvalidNumbers;
            return false;
        }

        var normalizedVerdict = rawVerdict.Trim().ToLowerInvariant();
        if (!ValidVerdicts.Contains(normalizedVerdict))
        {
            error = DuelLinkParseError.InvalidVerdict;
            return false;
        }
        if (normalizedVerdict == "notready")
        {
            normalizedVerdict = "not_ready";
        }

        if (!long.TryParse(rawTs.Trim(), NumberStyles.Integer, CultureInfo.InvariantCulture, out var ts) || ts <= 0)
        {
            error = DuelLinkParseError.InvalidTimestamp;
            return false;
        }

        var safeNick = SanitizeNick(rawNick);
        var normalizedUri = BuildCanonicalUri(scheme, gameId, regionId, p50, loss, jitter, normalizedVerdict, ts, safeNick);

        parsed = new ParsedDuelUri(
            NormalizedUri: normalizedUri,
            Scheme: scheme,
            GameId: gameId,
            RegionId: regionId,
            P50Ms: p50,
            PacketLossPercent: loss,
            JitterMs: jitter,
            Verdict: normalizedVerdict,
            TimestampSeconds: ts,
            ChallengerNick: safeNick);
        error = DuelLinkParseError.None;
        return true;
    }

    public static bool IsSafeIdentifier(string? value)
    {
        if (string.IsNullOrWhiteSpace(value) || value.Length > 128) return false;
        if (value.Contains("..", StringComparison.Ordinal)) return false;

        foreach (var ch in value)
        {
            var allowed = (ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9')
                || ch is '.' or '_' or '-';
            if (!allowed) return false;
        }
        return true;
    }

    private static bool ContainsHostileCharacters(string value)
    {
        foreach (var ch in value)
        {
            if (char.IsControl(ch) || char.IsWhiteSpace(ch)) return true;
            if (ch is '"' or '\'' or '`' or '<' or '>' or '|' or ';' or '$' or '(' or ')' or '{' or '}' or '\\')
                return true;
            if (IsBidiControl(ch)) return true;
        }
        return false;
    }

    private static bool IsBidiControl(char ch) =>
        ch is '\u200E' or '\u200F' or >= '\u202A' and <= '\u202E' or >= '\u2066' and <= '\u2069';

    private static string? SafeDecodeQueryPart(string raw)
    {
        string decoded;
        try
        {
            decoded = Uri.UnescapeDataString(raw.Replace('+', ' '));
        }
        catch
        {
            return null;
        }

        foreach (var ch in decoded)
        {
            if (char.IsControl(ch) || IsBidiControl(ch)) return null;
        }
        return decoded;
    }

    private static string? FirstValue(IReadOnlyDictionary<string, string> parameters, params string[] keys)
    {
        foreach (var key in keys)
        {
            if (parameters.TryGetValue(key, out var val) && !string.IsNullOrWhiteSpace(val))
            {
                return val;
            }
        }
        return null;
    }

    private static bool TryParseFiniteDouble(string raw, out double value)
    {
        var normalized = raw.Trim().Replace(',', '.');
        if (!double.TryParse(normalized, NumberStyles.Float, CultureInfo.InvariantCulture, out value))
        {
            value = 0;
            return false;
        }
        return double.IsFinite(value);
    }

    private static string SanitizeNick(string? rawNick)
    {
        if (string.IsNullOrWhiteSpace(rawNick)) return string.Empty;
        var sb = new StringBuilder(MaxNickLength);
        foreach (var ch in rawNick.Trim())
        {
            if (char.IsControl(ch) || IsBidiControl(ch)) continue;
            sb.Append(ch);
            if (sb.Length >= MaxNickLength) break;
        }
        return sb.ToString().Trim();
    }

    private static string BuildCanonicalUri(
        string scheme,
        string gameId,
        string regionId,
        double p50,
        double loss,
        double jitter,
        string verdict,
        long timestamp,
        string nick)
    {
        var baseUrl = scheme == "lagcheck"
            ? "lagcheck://vs"
            : "https://lagcheck.signallq.com/vs";

        var sb = new StringBuilder();
        sb.Append(baseUrl);
        sb.Append("?g=").Append(Uri.EscapeDataString(gameId));
        sb.Append("&r=").Append(Uri.EscapeDataString(regionId));
        sb.Append("&p=").Append(p50.ToString("0.#", CultureInfo.InvariantCulture));
        sb.Append("&l=").Append(loss.ToString("0.#", CultureInfo.InvariantCulture));
        sb.Append("&j=").Append(jitter.ToString("0.#", CultureInfo.InvariantCulture));
        sb.Append("&v=").Append(Uri.EscapeDataString(verdict));
        sb.Append("&t=").Append(timestamp.ToString(CultureInfo.InvariantCulture));
        if (!string.IsNullOrWhiteSpace(nick))
        {
            sb.Append("&n=").Append(Uri.EscapeDataString(nick));
        }
        return sb.ToString();
    }

    public static string FormatParseError(DuelLinkParseError error) => error switch
    {
        DuelLinkParseError.Empty => Strings.Tr("Cole um link de duelo para começar."),
        _ => Strings.Tr("Link de duelo inválido. Peça um novo link pelo Lagcheck."),
    };
}

public static class DuelTimingLogic
{
    public const long StandardTtlSeconds = 1800L; // 30 minutos

    public static bool IsExpired(long timestampSeconds, long nowEpochMs, long ttlSeconds = StandardTtlSeconds)
    {
        if (timestampSeconds <= 0) return true;
        var nowSeconds = nowEpochMs / 1000L;
        return (nowSeconds - timestampSeconds) > ttlSeconds;
    }

    public static long RemainingSeconds(long timestampSeconds, long nowEpochMs, long ttlSeconds = StandardTtlSeconds)
    {
        if (timestampSeconds <= 0) return 0L;
        var nowSeconds = nowEpochMs / 1000L;
        return Math.Max(0L, (timestampSeconds + ttlSeconds) - nowSeconds);
    }

    public static string FormatExpirySubtitle(bool expired, long remainingSeconds)
    {
        if (expired || remainingSeconds <= 0)
        {
            return Strings.Tr("Duelo de host · expirado (limite de 30 min)");
        }
        var mins = Math.Max(1, (int)Math.Ceiling(remainingSeconds / 60.0));
        return Strings.Format("Duelo de host · expira em {0} min", mins);
    }
}

public static class DuelComparisonLogic
{
    private static int VerdictRank(string? verdict) => Verdicts.ToneOf(verdict) switch
    {
        VerdictTone.Ok => 3,
        VerdictTone.Warn => 2,
        VerdictTone.Bad => 1,
        _ => 0,
    };

    public static bool IsParticipantValid(DuelParticipant? participant)
    {
        if (participant is null) return false;
        if (VerdictRank(participant.Verdict) <= 0) return false;
        if (!double.IsFinite(participant.P50Ms) || participant.P50Ms < 0) return false;
        if (!double.IsFinite(participant.PacketLossPercent) || participant.PacketLossPercent < 0) return false;
        if (!double.IsFinite(participant.JitterMs) || participant.JitterMs < 0) return false;
        return true;
    }

    /// <summary>
    /// Compara desafiante e convidado sem declarar vencedor quando algum lado é inconclusivo ou o convite expirou.
    /// Espelha a ordem do motor KMP (`HostDuelResolver`): veredito -> perda (> 0,5%) -> ping (>= 1 ms) -> empate.
    /// </summary>
    public static DuelComparisonSummary Compare(
        DuelParticipant challenger,
        DuelParticipant opponent,
        bool expired)
    {
        if (expired)
        {
            return new DuelComparisonSummary(
                Outcome: DuelOutcomeKind.Expired,
                ChallengerLead: false,
                OpponentLead: false,
                CanDeclareWinner: false,
                DeltaMs: 0,
                Headline: Strings.Tr("CONVITE EXPIRADO"),
                Subheadline: Strings.Tr("Este duelo passou do limite de 30 minutos. Gere um novo link para comparar."));
        }

        var cValid = IsParticipantValid(challenger);
        var oValid = IsParticipantValid(opponent);
        if (!cValid || !oValid)
        {
            var reason = !cValid && !oValid
                ? Strings.Tr("As duas medições foram inconclusivas. Não há vencedor.")
                : !oValid
                    ? Strings.Tr("Sua medição foi inconclusiva. Teste de novo para comparar.")
                    : Strings.Tr("A medição do desafiante foi inconclusiva. Não há vencedor.");

            return new DuelComparisonSummary(
                Outcome: DuelOutcomeKind.Inconclusive,
                ChallengerLead: false,
                OpponentLead: false,
                CanDeclareWinner: false,
                DeltaMs: 0,
                Headline: Strings.Tr("SEM VENCEDOR · INCONCLUSIVO"),
                Subheadline: reason);
        }

        var cName = string.IsNullOrWhiteSpace(challenger.ChallengerNick)
            ? Strings.Tr("Seu duo")
            : challenger.ChallengerNick.Trim();
        var oName = string.IsNullOrWhiteSpace(opponent.ChallengerNick)
            ? Strings.Tr("Você")
            : opponent.ChallengerNick.Trim();
        var oIsSecondPerson = string.IsNullOrWhiteSpace(opponent.ChallengerNick);

        var cRank = VerdictRank(challenger.Verdict);
        var oRank = VerdictRank(opponent.Verdict);
        var deltaMs = Math.Abs(challenger.P50Ms - opponent.P50Ms);
        var deltaRounded = (int)Math.Round(deltaMs);

        if (cRank != oRank)
        {
            var challengerWins = cRank > oRank;
            return new DuelComparisonSummary(
                Outcome: challengerWins ? DuelOutcomeKind.ChallengerWins : DuelOutcomeKind.OpponentWins,
                ChallengerLead: challengerWins,
                OpponentLead: !challengerWins,
                CanDeclareWinner: true,
                DeltaMs: deltaMs,
                Headline: challengerWins
                    ? Strings.Format("{0} PUXA A RANKED", cName.ToUpperInvariant())
                    : (oIsSecondPerson ? Strings.Tr("VOCÊ PUXA A RANKED") : Strings.Format("{0} PUXA A RANKED", oName.ToUpperInvariant())),
                Subheadline: challengerWins
                    ? Strings.Format("{0} tem rota mais estável sob carga.", cName)
                    : (oIsSecondPerson ? Strings.Tr("Você tem rota mais estável sob carga.") : Strings.Format("{0} tem rota mais estável sob carga.", oName)));
        }

        var lossDiff = challenger.PacketLossPercent - opponent.PacketLossPercent;
        if (Math.Abs(lossDiff) > 0.5)
        {
            var challengerWins = lossDiff < 0;
            var winLoss = (int)Math.Round(challengerWins ? challenger.PacketLossPercent : opponent.PacketLossPercent);
            var loseLoss = (int)Math.Round(challengerWins ? opponent.PacketLossPercent : challenger.PacketLossPercent);
            return new DuelComparisonSummary(
                Outcome: challengerWins ? DuelOutcomeKind.ChallengerWins : DuelOutcomeKind.OpponentWins,
                ChallengerLead: challengerWins,
                OpponentLead: !challengerWins,
                CanDeclareWinner: true,
                DeltaMs: deltaMs,
                Headline: challengerWins
                    ? Strings.Format("{0} PUXA A RANKED", cName.ToUpperInvariant())
                    : (oIsSecondPerson ? Strings.Tr("VOCÊ PUXA A RANKED") : Strings.Format("{0} PUXA A RANKED", oName.ToUpperInvariant())),
                Subheadline: challengerWins
                    ? Strings.Format("{0} sofreu menos perda de pacotes ({1}% vs {2}%).", cName, winLoss, loseLoss)
                    : (oIsSecondPerson
                        ? Strings.Format("Você sofreu menos perda de pacotes ({0}% vs {1}%).", winLoss, loseLoss)
                        : Strings.Format("{0} sofreu menos perda de pacotes ({1}% vs {2}%).", oName, winLoss, loseLoss)));
        }

        if (deltaMs >= 1.0)
        {
            var challengerWins = challenger.P50Ms < opponent.P50Ms;
            return new DuelComparisonSummary(
                Outcome: challengerWins ? DuelOutcomeKind.ChallengerWins : DuelOutcomeKind.OpponentWins,
                ChallengerLead: challengerWins,
                OpponentLead: !challengerWins,
                CanDeclareWinner: true,
                DeltaMs: deltaMs,
                Headline: challengerWins
                    ? Strings.Format("{0} PUXA A RANKED", cName.ToUpperInvariant())
                    : (oIsSecondPerson ? Strings.Tr("VOCÊ PUXA A RANKED") : Strings.Format("{0} PUXA A RANKED", oName.ToUpperInvariant())),
                Subheadline: Strings.Format("Rota {0} ms mais rápida e estável sob carga.", deltaRounded));
        }

        return new DuelComparisonSummary(
            Outcome: DuelOutcomeKind.Tie,
            ChallengerLead: false,
            OpponentLead: false,
            CanDeclareWinner: false,
            DeltaMs: deltaMs,
            Headline: Strings.Tr("EMPATE NO LOBBY"),
            Subheadline: Strings.Tr("Ambas as conexões têm a mesma qualidade e latência."));
    }

    public static DuelComparisonSummary FromEngineResolve(DuelResolveResult resolve)
    {
        if (!IsParticipantValid(resolve.Challenger) || !IsParticipantValid(resolve.Opponent))
        {
            return Compare(resolve.Challenger, resolve.Opponent, expired: false);
        }

        var outcome = (resolve.Winner ?? string.Empty).Trim().ToUpperInvariant() switch
        {
            "CHALLENGER" => DuelOutcomeKind.ChallengerWins,
            "OPPONENT" => DuelOutcomeKind.OpponentWins,
            _ => DuelOutcomeKind.Tie,
        };

        return new DuelComparisonSummary(
            Outcome: outcome,
            ChallengerLead: outcome == DuelOutcomeKind.ChallengerWins,
            OpponentLead: outcome == DuelOutcomeKind.OpponentWins,
            CanDeclareWinner: outcome is DuelOutcomeKind.ChallengerWins or DuelOutcomeKind.OpponentWins,
            DeltaMs: resolve.DeltaMs,
            Headline: resolve.Headline,
            Subheadline: resolve.Subheadline);
    }

    public static string BuildDiscordVerdictText(
        DuelParticipant challenger,
        DuelParticipant opponent,
        DuelComparisonSummary summary)
    {
        if (!summary.CanDeclareWinner && summary.Outcome != DuelOutcomeKind.Tie)
        {
            return string.Empty;
        }

        var culture = LocalizationService.Instance.EffectiveCulture;
        var cName = string.IsNullOrWhiteSpace(challenger.ChallengerNick)
            ? Strings.Tr("Seu duo")
            : challenger.ChallengerNick.Trim();
        var oName = string.IsNullOrWhiteSpace(opponent.ChallengerNick)
            ? Strings.Tr("Você")
            : opponent.ChallengerNick.Trim();
        var gameName = string.IsNullOrWhiteSpace(challenger.GameName) ? Strings.Tr("Conexão geral") : challenger.GameName;

        return Strings.Format(
            "[DUELO DE HOST · {0}] {1} ({2} ms) vs {3} ({4} ms) — {5}",
            gameName,
            oName,
            opponent.P50Ms.ToString("0", culture),
            cName,
            challenger.P50Ms.ToString("0", culture),
            summary.Headline);
    }
}

public static class DuelErrorFormatter
{
    public static string Format(Exception? error)
    {
        if (error is DiagnosticEngineException diag)
        {
            return diag.Code switch
            {
                "DUEL_INVALID_URI" => Strings.Tr("Link de duelo inválido. Peça um novo link pelo Lagcheck."),
                "DUEL_EXPIRED" => Strings.Tr("Este duelo expirou (limite de 30 minutos)."),
                "DUEL_UNSUPPORTED_GAME" => Strings.Tr("Só jogos do catálogo ou o teste geral podem participar do duelo."),
                "DUEL_INCONCLUSIVE_SOURCE" => Strings.Tr("Medição inconclusiva não permite declarar vencedor."),
                _ => EngineErrorFormatter.Format(error, "Não foi possível validar o convite de duelo agora."),
            };
        }

        return Strings.Tr("Não foi possível validar o convite de duelo agora.");
    }
}
