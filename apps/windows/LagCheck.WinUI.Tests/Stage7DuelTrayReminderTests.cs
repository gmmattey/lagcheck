using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Duel;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Notifications;
using LagCheck.WinUI.Protocol;
using LagCheck.WinUI.Settings;
using LagCheck.WinUI.Tray;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class Stage7DuelTrayReminderTests : IDisposable
{
    private readonly AppLanguage _prevLang = LocalizationService.Instance.SelectedLanguage;

    public Stage7DuelTrayReminderTests()
    {
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
    }

    public void Dispose()
    {
        LocalizationService.Instance.SelectedLanguage = _prevLang;
    }

    // ------------------------------------------------------------------ Duelo: parser de links e entradas hostis

    [Fact]
    public void DuelLinkValidator_accepts_valid_custom_scheme_and_https_links_and_discord_share_text()
    {
        const string custom = "lagcheck://vs?g=fortnite&r=sa-east-1&p=17.2&l=0&j=2.1&v=ready&t=1765000000&n=Luiz";
        Assert.True(DuelLinkValidator.TryParseStrict(custom, out var parsedCustom, out var errCustom));
        Assert.Equal(DuelLinkParseError.None, errCustom);
        Assert.NotNull(parsedCustom);
        Assert.Equal("fortnite", parsedCustom!.GameId);
        Assert.Equal("sa-east-1", parsedCustom.RegionId);
        Assert.Equal(17.2, parsedCustom.P50Ms);
        Assert.Equal(0.0, parsedCustom.PacketLossPercent);
        Assert.Equal(2.1, parsedCustom.JitterMs);
        Assert.Equal("ready", parsedCustom.Verdict);
        Assert.Equal(1765000000L, parsedCustom.TimestampSeconds);
        Assert.Equal("Luiz", parsedCustom.ChallengerNick);

        const string discordMsg = "[DUELO DE HOST] Duo cravou 22ms no Fortnite (0% perda).\nAceita:\nhttps://lagcheck.signallq.com/vs?g=fortnite&r=sa-east-1&p=22&l=0&j=3&v=ready&t=1765000000";
        Assert.True(DuelLinkValidator.TryExtractAndValidate(discordMsg, out var parsedDiscord, out var errDiscord));
        Assert.Equal(DuelLinkParseError.None, errDiscord);
        Assert.NotNull(parsedDiscord);
        Assert.Equal("https", parsedDiscord!.Scheme);
        Assert.Equal("fortnite", parsedDiscord.GameId);
    }

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("   ")]
    [InlineData("javascript:alert(1)")]
    [InlineData("file:///C:/Windows/System32/calc.exe")]
    [InlineData(@"\\evil-server\share\payload.exe")]
    [InlineData("http://lagcheck.signallq.com/vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("https://evil.example.com/vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("https://user@lagcheck.signallq.com/vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("https://lagcheck.signallq.com:8443/vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://check?game=fortnite")]
    [InlineData("lagcheck://vs?g=../windows/system32&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite;calc.exe&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=NaN&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=Infinity&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=-5&l=0&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=150&j=2&v=ready&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=bogus&t=1765000000")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=0")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=-100")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000&n=abc\ncalc")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000#frag")]
    [InlineData("lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000&x=$(whoami)")]
    public void DuelLinkValidator_rejects_hostile_and_malformed_inputs(string? hostile)
    {
        Assert.False(DuelLinkValidator.TryParseStrict(hostile, out var parsed, out var error));
        Assert.Null(parsed);
        Assert.NotEqual(DuelLinkParseError.None, error);
    }

    [Fact]
    public void DuelLinkValidator_rejects_overlong_input_and_strips_bidi_or_control_from_nick()
    {
        var tooLong = "lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000&n=" + new string('a', 2100);
        Assert.False(DuelLinkValidator.TryParseStrict(tooLong, out var parsedLong, out var errLong));
        Assert.Null(parsedLong);
        Assert.Equal(DuelLinkParseError.TooLong, errLong);

        var encodedBidi = "lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000&n=Luiz%E2%80%AEAdmin";
        Assert.False(DuelLinkValidator.TryParseStrict(encodedBidi, out _, out var errBidi));
        Assert.Equal(DuelLinkParseError.InvalidCharacters, errBidi);
    }

    // ------------------------------------------------------------------ Duelo: expiração 30 min e comparação

    [Fact]
    public void DuelTimingLogic_enforces_30_minute_expiration_boundary()
    {
        const long createdSec = 1_765_000_000L;
        var atExact30MinMs = (createdSec + 1800L) * 1000L;
        var after30MinMs = (createdSec + 1801L) * 1000L;

        Assert.False(DuelTimingLogic.IsExpired(createdSec, atExact30MinMs));
        Assert.Equal(0L, DuelTimingLogic.RemainingSeconds(createdSec, atExact30MinMs));

        Assert.True(DuelTimingLogic.IsExpired(createdSec, after30MinMs));
        Assert.Equal(0L, DuelTimingLogic.RemainingSeconds(createdSec, after30MinMs));

        var after10MinMs = (createdSec + 600L) * 1000L;
        Assert.False(DuelTimingLogic.IsExpired(createdSec, after10MinMs));
        Assert.Equal(1200L, DuelTimingLogic.RemainingSeconds(createdSec, after10MinMs));
    }

    [Fact]
    public void DuelComparisonLogic_never_declares_winner_when_either_side_is_inconclusive_or_expired()
    {
        var valid = Participant("ready", 18.0, 0.0, 2.0, "Duo");
        var inconclusive = Participant("inconclusive", -1, -1, -1, "");

        var oppInconclusive = DuelComparisonLogic.Compare(valid, inconclusive, expired: false);
        Assert.Equal(DuelOutcomeKind.Inconclusive, oppInconclusive.Outcome);
        Assert.False(oppInconclusive.CanDeclareWinner);
        Assert.False(oppInconclusive.ChallengerLead);
        Assert.False(oppInconclusive.OpponentLead);
        Assert.Equal(string.Empty, DuelComparisonLogic.BuildDiscordVerdictText(valid, inconclusive, oppInconclusive));

        var challInconclusive = DuelComparisonLogic.Compare(inconclusive, valid, expired: false);
        Assert.Equal(DuelOutcomeKind.Inconclusive, challInconclusive.Outcome);
        Assert.False(challInconclusive.CanDeclareWinner);
        Assert.False(challInconclusive.ChallengerLead);
        Assert.False(challInconclusive.OpponentLead);

        var expired = DuelComparisonLogic.Compare(valid, valid, expired: true);
        Assert.Equal(DuelOutcomeKind.Expired, expired.Outcome);
        Assert.False(expired.CanDeclareWinner);
        Assert.False(expired.ChallengerLead);
        Assert.False(expired.OpponentLead);
    }

    [Fact]
    public void DuelComparisonLogic_ranks_by_verdict_loss_ping_and_tie_in_all_languages()
    {
        var readyFast = Participant("ready", 17.0, 0.0, 2.0, "Duo");
        var readySlow = Participant("ready", 31.0, 0.0, 3.0, "");
        var caution = Participant("caution", 12.0, 0.0, 5.0, "");

        // Veredito vence ping menor
        var byVerdict = DuelComparisonLogic.Compare(caution, readySlow, expired: false);
        Assert.Equal(DuelOutcomeKind.OpponentWins, byVerdict.Outcome);
        Assert.True(byVerdict.OpponentLead);
        Assert.False(byVerdict.ChallengerLead);

        // Mesmo veredito e perda -> menor ping vence
        var byPing = DuelComparisonLogic.Compare(readyFast, readySlow, expired: false);
        Assert.Equal(DuelOutcomeKind.ChallengerWins, byPing.Outcome);
        Assert.True(byPing.ChallengerLead);

        // Empate técnico (< 1 ms)
        var almostEqual = Participant("ready", 17.4, 0.0, 2.0, "");
        var tie = DuelComparisonLogic.Compare(readyFast, almostEqual, expired: false);
        Assert.Equal(DuelOutcomeKind.Tie, tie.Outcome);
        Assert.False(tie.CanDeclareWinner);
        Assert.False(tie.ChallengerLead);
        Assert.False(tie.OpponentLead);

        // Idiomas EN e ES
        LocalizationService.Instance.SelectedLanguage = AppLanguage.En;
        Assert.Equal("LOBBY TIE", DuelComparisonLogic.Compare(readyFast, almostEqual, expired: false).Headline);

        LocalizationService.Instance.SelectedLanguage = AppLanguage.Es;
        Assert.Equal("EMPATE EN EL LOBBY", DuelComparisonLogic.Compare(readyFast, almostEqual, expired: false).Headline);
    }

    // ------------------------------------------------------------------ Protocolo por usuário e ativação

    [Fact]
    public void ProtocolActivationParser_parses_duel_and_reminder_and_rejects_hostile_args()
    {
        const string validUri = "lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000";
        var intent = ProtocolActivationParser.ParseCommandLineArgs(new[]
        {
            @"C:\Users\Player\AppData\Local\Programs\LagCheck\LagCheck.WinUI.exe",
            validUri,
        });
        Assert.Equal(ActivationIntentKind.DuelUri, intent.Kind);
        Assert.NotNull(intent.DuelUri);

        var hostileIntent = ProtocolActivationParser.ParseCommandLineArgs(new[]
        {
            @"C:\LagCheck\LagCheck.WinUI.exe",
            "lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000&x=$(calc)",
        });
        Assert.Equal(ActivationIntentKind.InvalidUri, hostileIntent.Kind);
        Assert.Null(hostileIntent.DuelUri);

        var reminderIntent = ProtocolActivationParser.ParseRawArguments("action=open_reminder&gameId=fortnite");
        Assert.Equal(ActivationIntentKind.OpenReminder, reminderIntent.Kind);
        Assert.Equal("fortnite", reminderIntent.GameId);
    }

    [Fact]
    public void ProtocolRegistrationBuilder_creates_per_user_entries_and_rejects_unsafe_paths()
    {
        var entries = ProtocolRegistrationBuilder.BuildPerUserEntries(@"C:\Users\Luiz\AppData\Local\LagCheck\LagCheck.WinUI.exe");
        Assert.NotNull(entries);
        Assert.Equal(4, entries!.Count);
        Assert.All(entries, e => Assert.StartsWith(@"Software\Classes\lagcheck", e.SubKey));
        Assert.Contains(entries, e => e.SubKey.EndsWith(@"shell\open\command") && e.ValueData.Contains("\"%1\""));

        Assert.Null(ProtocolRegistrationBuilder.BuildPerUserEntries("relative/LagCheck.WinUI.exe"));
        Assert.Null(ProtocolRegistrationBuilder.BuildPerUserEntries(@"C:\temp\not-an-exe.bat"));
        Assert.Null(ProtocolRegistrationBuilder.BuildPerUserEntries("C:\\LagCheck\\LagCheck.WinUI.exe\" & calc.exe"));
    }

    // ------------------------------------------------------------------ Bandeja

    [Fact]
    public void TrayStatusBuilder_reflects_latest_verdict_4h_expiry_and_quick_access_menu()
    {
        const long nowMs = 1_765_020_000_000L;
        var recentEntry = new EngineHistoryEntry(
            SessionId: "s1",
            Verdict: "ready",
            PingMs: 17.0,
            JitterMs: 2.0,
            PacketLossPercentage: 0.0,
            RegionId: "sa-east-1",
            ProfileId: "BattleRoyaleCompetitive",
            GameId: "fortnite",
            CapturedAtEpochMs: nowMs - (12L * 60_000L),
            GameTitle: "Fortnite");

        var readyStatus = TrayStatusBuilder.BuildStatus(recentEntry, nowMs);
        Assert.Equal(TrayVerdictKind.Ready, readyStatus.VerdictKind);
        Assert.True(readyStatus.HasRecentResult);
        Assert.True(readyStatus.TooltipText.Length <= TrayStatusBuilder.MaxTooltipLength);
        Assert.Contains("Fortnite", readyStatus.TooltipText);

        var expiredEntry = recentEntry with { CapturedAtEpochMs = nowMs - (5L * 3600_000L) };
        var expiredStatus = TrayStatusBuilder.BuildStatus(expiredEntry, nowMs);
        Assert.Equal(TrayVerdictKind.Expired, expiredStatus.VerdictKind);
        Assert.False(expiredStatus.HasRecentResult);

        var quickAccess = new QuickAccessList(3, new[]
        {
            new QuickAccessItem("fortnite", "Fortnite", null, "ready", 17.0, nowMs),
            new QuickAccessItem("valorant", "Valorant", null, "caution", 31.0, nowMs),
        });
        var menu = TrayStatusBuilder.BuildMenuItems(readyStatus, quickAccess);
        Assert.Contains(menu, m => m.Kind == TrayMenuActionKind.OpenApp);
        Assert.Contains(menu, m => m.Kind == TrayMenuActionKind.QuickTest && m.GameId == "fortnite");
        Assert.Contains(menu, m => m.Kind == TrayMenuActionKind.QuickTest && m.GameId == "valorant");
        Assert.Contains(menu, m => m.Kind == TrayMenuActionKind.Exit);

        var emptyMenu = TrayStatusBuilder.BuildMenuItems(TrayStatusBuilder.BuildStatus(null, nowMs), new QuickAccessList(3, Array.Empty<QuickAccessItem>()));
        Assert.Contains(emptyMenu, m => m.Kind == TrayMenuActionKind.GeneralTest);
    }

    // ------------------------------------------------------------------ Lembrete pré-partida

    [Fact]
    public void PreMatchReminderLogic_defaults_off_fires_once_per_day_and_escapes_xml_without_auto_start()
    {
        Assert.False(SettingsLogic.DefaultPreferences.ReminderEnabled);

        var now = new DateTimeOffset(2026, 12, 20, 20, 5, 0, TimeSpan.FromHours(-3));
        Assert.False(PreMatchReminderLogic.ShouldFireNow(now, enabled: false, hour: 20, minute: 0, lastFiredLocalDate: null));
        Assert.True(PreMatchReminderLogic.ShouldFireNow(now, enabled: true, hour: 20, minute: 0, lastFiredLocalDate: null));
        Assert.False(PreMatchReminderLogic.ShouldFireNow(now, enabled: true, hour: 20, minute: 0, lastFiredLocalDate: new DateOnly(2026, 12, 20)));

        var late = new DateTimeOffset(2026, 12, 20, 21, 0, 0, TimeSpan.FromHours(-3));
        Assert.False(PreMatchReminderLogic.ShouldFireNow(late, enabled: true, hour: 20, minute: 0, lastFiredLocalDate: null));

        var payload = PreMatchReminderLogic.BuildPayload("fortnite", "Fortnite & Friends <Pro>", 20, 0);
        Assert.Equal("action=open_reminder&gameId=fortnite", payload.LaunchArgument);
        var xml = PreMatchReminderLogic.BuildToastXml(payload);
        Assert.Contains("Fortnite &amp; Friends &lt;Pro&gt;", xml);
        Assert.DoesNotContain("autoStart", xml, StringComparison.OrdinalIgnoreCase);

        Assert.True(PreMatchReminderLogic.TryParseLaunchArgument(payload.LaunchArgument, out var parsedGameId));
        Assert.Equal("fortnite", parsedGameId);
        Assert.False(PreMatchReminderLogic.TryParseLaunchArgument("action=open_reminder&gameId=../bad", out _));
    }

    [Theory]
    [InlineData(false, true, true, true)]
    [InlineData(false, true, false, false)]
    [InlineData(false, false, true, false)]
    [InlineData(true, true, true, false)]
    public void TrayClosePolicy_never_hides_window_when_tray_icon_is_unavailable(
        bool allowExit,
        bool minimizeToTrayOnClose,
        bool trayIconAvailable,
        bool expectedHide)
    {
        Assert.Equal(expectedHide, TrayClosePolicy.ShouldHideToTray(allowExit, minimizeToTrayOnClose, trayIconAvailable));
    }

    [Fact]
    public async Task PipeActivationReader_drops_stalled_connection_on_timeout_and_reads_next_message()
    {
        using var stalled = new StalledReadStream();
        var stalledLine = await PipeActivationReader.ReadLineWithTimeoutAsync(
            stalled,
            TimeSpan.FromMilliseconds(40),
            CancellationToken.None);
        Assert.Null(stalledLine);

        const string validLine = "lagcheck://vs?g=fortnite&r=sa-east-1&p=17&l=0&j=2&v=ready&t=1765000000";
        using var validStream = new MemoryStream(Encoding.UTF8.GetBytes(validLine + "\n"));
        var line = await PipeActivationReader.ReadLineWithTimeoutAsync(
            validStream,
            TimeSpan.FromSeconds(1),
            CancellationToken.None);
        Assert.Equal(validLine, line);
    }

    private sealed class StalledReadStream : Stream
    {
        public override bool CanRead => true;
        public override bool CanSeek => false;
        public override bool CanWrite => false;
        public override long Length => 0;
        public override long Position { get => 0; set { } }
        public override void Flush() { }
        public override int Read(byte[] buffer, int offset, int count) => 0;
        public override long Seek(long offset, SeekOrigin origin) => 0;
        public override void SetLength(long value) { }
        public override void Write(byte[] buffer, int offset, int count) { }

        public override async ValueTask<int> ReadAsync(Memory<byte> buffer, CancellationToken cancellationToken = default)
        {
            await Task.Delay(Timeout.Infinite, cancellationToken).ConfigureAwait(false);
            return 0;
        }

        public override Task<int> ReadAsync(byte[] buffer, int offset, int count, CancellationToken cancellationToken) =>
            ReadAsync(buffer.AsMemory(offset, count), cancellationToken).AsTask();
    }

    private static DuelParticipant Participant(string verdict, double p50, double loss, double jitter, string nick) =>
        new("fortnite", "Fortnite", "sa-east-1", "São Paulo", p50, loss, jitter, verdict, 1765000000L, nick);
}
