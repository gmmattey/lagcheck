using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Navigation;
using Windows.ApplicationModel.DataTransfer;
using Windows.System;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Duel;

/// <summary>
/// Tela "Duelo de Host" (etapa 7): recebe ou cola `lagcheck://vs?...`, valida pelo motor,
/// mostra o convite (só mede quando o jogador tocar) e compara sem declarar vencedor
/// quando qualquer lado for inconclusivo ou expirado.
/// </summary>
public sealed class DuelPage : Page
{
    private readonly ScrollViewer _scroller = new()
    {
        VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
        HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
    };
    private readonly Border _stagePad = new();
    private readonly StackPanel _stage = new() { MaxWidth = 1180, HorizontalAlignment = HorizontalAlignment.Stretch, Spacing = 20 };

    private readonly Button _backBtn = new();
    private readonly TextBlock _titleText = new();
    private readonly TextBlock _subtitleText = new();

    private readonly Border _inputCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20) };
    private readonly TextBlock _inputLabel = new();
    private readonly Grid _inputRow = new() { ColumnSpacing = 10, RowSpacing = 10 };
    private readonly TextBox _linkInputBox = new();
    private readonly StackPanel _inputActions = new() { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Right };
    private readonly Button _pasteBtn = new();
    private readonly Button _validateBtn = new();

    private readonly StackPanel _loadingPanel = new() { Orientation = Orientation.Horizontal, Spacing = 10, Visibility = Visibility.Collapsed };
    private readonly TextBlock _loadingText = new();

    private readonly Border _errorCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(22), Visibility = Visibility.Collapsed };
    private readonly TextBlock _errorTitle = new();
    private readonly TextBlock _errorDesc = new();

    private readonly Border _inviteCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(24), Visibility = Visibility.Collapsed };
    private readonly StackPanel _inviteBody = new() { Spacing = 16 };

    private readonly StackPanel _versusPanel = new() { Spacing = 20, Visibility = Visibility.Collapsed };
    private readonly Border _outcomeBanner = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20, 16, 20, 16) };
    private readonly TextBlock _outcomeHeadline = new();
    private readonly TextBlock _outcomeSubheadline = new();
    private readonly Grid _versusGrid = new() { ColumnSpacing = 20, RowSpacing = 16 };
    private readonly StackPanel _versusActions = new() { Orientation = Orientation.Horizontal, Spacing = 12, HorizontalAlignment = HorizontalAlignment.Center };
    private readonly Border _copiedBanner = new() { CornerRadius = new CornerRadius(10), Padding = new Thickness(14, 10, 14, 10), HorizontalAlignment = HorizontalAlignment.Center, Visibility = Visibility.Collapsed };
    private readonly TextBlock _copiedBannerText = new();
    private readonly TextBlock _footnoteText = new();

    private string? _activeChallengerUri;
    private DuelParseResult? _parsedDuel;
    private DiagnosticResult? _pendingOpponentResult;
    private int _ticket;
    private bool _loaded;

    public DuelPage()
    {
        Background = new SolidColorBrush(Color.FromArgb(0, 0, 0, 0));
        BuildLayout();
        LocalizeStatic();

        var esc = new KeyboardAccelerator { Key = VirtualKey.Escape };
        esc.Invoked += (_, e) =>
        {
            e.Handled = true;
            ShellChrome.Shell?.NavigateBackFromOverlay();
        };
        KeyboardAccelerators.Add(esc);

        Loaded += OnLoaded;
        Unloaded += OnUnloaded;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
    }

    protected override void OnNavigatedTo(NavigationEventArgs e)
    {
        base.OnNavigatedTo(e);
        if (e.Parameter is DuelNavigationArgs args)
        {
            _activeChallengerUri = args.InitialUri;
            _pendingOpponentResult = args.CompletedOpponentResult;
        }
        else if (e.Parameter is string rawUri)
        {
            _activeChallengerUri = rawUri;
            _pendingOpponentResult = null;
        }
        else
        {
            _activeChallengerUri = null;
            _pendingOpponentResult = null;
        }

        if (_loaded)
        {
            _ = ProcessNavigationPayloadAsync();
        }
    }

    private async void OnLoaded(object sender, RoutedEventArgs e)
    {
        _loaded = true;
        UpdateResponsiveLayout(ActualWidth);
        await ProcessNavigationPayloadAsync();
    }

    private void OnUnloaded(object sender, RoutedEventArgs e)
    {
        _loaded = false;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        if (!_loaded) return;
        LocalizeStatic();
        if (!string.IsNullOrWhiteSpace(_activeChallengerUri) && _parsedDuel is not null)
        {
            _ = ProcessNavigationPayloadAsync();
        }
    });

    private void BuildLayout()
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        // Cabeçalho
        var header = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 16,
            VerticalAlignment = VerticalAlignment.Center,
        };

        _backBtn.Width = 44;
        _backBtn.Height = 44;
        _backBtn.MinWidth = 44;
        _backBtn.MinHeight = 44;
        _backBtn.Padding = new Thickness(0);
        _backBtn.CornerRadius = new CornerRadius(12);
        _backBtn.BorderThickness = new Thickness(0);
        _backBtn.Background = surface;
        _backBtn.UseSystemFocusVisuals = true;
        _backBtn.Content = new SvgIcon { Data = Glyphs.ChevronLeft, Size = 18, Foreground = pri };
        _backBtn.Click += (_, _) => ShellChrome.Shell?.NavigateBackFromOverlay();
        Fluid.Feedback(_backBtn);
        header.Children.Add(_backBtn);

        var titleStack = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 34;
        _titleText.LineHeight = 34;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = pri;
        titleStack.Children.Add(_titleText);

        _subtitleText.FontSize = 14;
        _subtitleText.Foreground = sec;
        titleStack.Children.Add(_subtitleText);
        header.Children.Add(titleStack);
        _stage.Children.Add(header);

        // Barra para colar o link
        _inputCard.Background = surface;
        var inputStack = new StackPanel { Spacing = 10 };
        _inputLabel.Style = ResStyle("TechLabelStyle");
        inputStack.Children.Add(_inputLabel);

        _inputRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _inputRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        _inputRow.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _inputRow.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

        _linkInputBox.Height = 46;
        _linkInputBox.MinHeight = 46;
        _linkInputBox.UseSystemFocusVisuals = true;
        _linkInputBox.KeyDown += (_, e) =>
        {
            if (e.Key == VirtualKey.Enter)
            {
                e.Handled = true;
                _ = ValidateInputLinkAsync();
            }
        };
        Grid.SetColumn(_linkInputBox, 0);
        Grid.SetRow(_linkInputBox, 0);
        _inputRow.Children.Add(_linkInputBox);

        if (ResStyle("SecondaryButtonStyle") is { } secBtnStyle) _pasteBtn.Style = secBtnStyle;
        _pasteBtn.Height = 46;
        _pasteBtn.MinHeight = 46;
        _pasteBtn.Padding = new Thickness(18, 0, 18, 0);
        _pasteBtn.UseSystemFocusVisuals = true;
        _pasteBtn.Click += async (_, _) => await PasteAndValidateAsync();
        Fluid.Feedback(_pasteBtn);
        _inputActions.Children.Add(_pasteBtn);

        if (ResStyle("PillPrimaryButtonStyle") is { } priBtnStyle) _validateBtn.Style = priBtnStyle;
        _validateBtn.Height = 46;
        _validateBtn.MinHeight = 46;
        _validateBtn.Padding = new Thickness(22, 0, 22, 0);
        _validateBtn.FontSize = 14;
        _validateBtn.UseSystemFocusVisuals = true;
        _validateBtn.Click += async (_, _) => await ValidateInputLinkAsync();
        Fluid.Feedback(_validateBtn);
        _inputActions.Children.Add(_validateBtn);

        Grid.SetColumn(_inputActions, 1);
        Grid.SetRow(_inputActions, 0);
        _inputRow.Children.Add(_inputActions);

        inputStack.Children.Add(_inputRow);
        _inputCard.Child = inputStack;
        _stage.Children.Add(_inputCard);

        // Carregando
        _loadingPanel.Children.Add(new ProgressRing
        {
            IsActive = true,
            Width = 22,
            Height = 22,
            Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA)),
        });
        _loadingText.FontSize = 14;
        _loadingText.Foreground = sec;
        _loadingText.VerticalAlignment = VerticalAlignment.Center;
        _loadingPanel.Children.Add(_loadingText);
        _stage.Children.Add(_loadingPanel);

        // Erro
        _errorCard.Background = surface;
        var errStack = new StackPanel { Spacing = 8 };
        _errorTitle.FontFamily = ResFont("HeadingBoldFont");
        _errorTitle.FontWeight = FontWeights.Normal;
        _errorTitle.FontSize = 22;
        _errorTitle.Foreground = ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36));
        _errorTitle.TextWrapping = TextWrapping.Wrap;
        errStack.Children.Add(_errorTitle);
        _errorDesc.FontSize = 14;
        _errorDesc.Foreground = sec;
        _errorDesc.TextWrapping = TextWrapping.Wrap;
        errStack.Children.Add(_errorDesc);
        _errorCard.Child = errStack;
        _stage.Children.Add(_errorCard);

        // Convite (antes da medição)
        _inviteCard.Background = surface;
        _inviteCard.Child = _inviteBody;
        _stage.Children.Add(_inviteCard);

        // Placar VS
        _outcomeBanner.Background = surface;
        var outcomeStack = new StackPanel { Spacing = 4 };
        _outcomeHeadline.FontFamily = ResFont("HeadingFont");
        _outcomeHeadline.FontWeight = FontWeights.Normal;
        _outcomeHeadline.FontSize = 28;
        _outcomeHeadline.Foreground = pri;
        _outcomeHeadline.TextWrapping = TextWrapping.Wrap;
        AutomationProperties.SetLiveSetting(_outcomeHeadline, AutomationLiveSetting.Assertive);
        outcomeStack.Children.Add(_outcomeHeadline);

        _outcomeSubheadline.FontSize = 14;
        _outcomeSubheadline.Foreground = sec;
        _outcomeSubheadline.TextWrapping = TextWrapping.Wrap;
        outcomeStack.Children.Add(_outcomeSubheadline);
        _outcomeBanner.Child = outcomeStack;
        _versusPanel.Children.Add(_outcomeBanner);

        _versusGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _versusGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        _versusGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _versusGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _versusGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _versusGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _versusPanel.Children.Add(_versusGrid);

        _versusPanel.Children.Add(_versusActions);

        _copiedBanner.Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var copiedRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        copiedRow.Children.Add(Verdicts.Marker(VerdictTone.Ok, 10));
        _copiedBannerText.FontFamily = ResFont("BodySemiBoldFont");
        _copiedBannerText.FontSize = 13;
        _copiedBannerText.Foreground = ResBrush("ReadyBrush", Color.FromArgb(255, 0x22, 0xC5, 0x5E));
        AutomationProperties.SetLiveSetting(_copiedBannerText, AutomationLiveSetting.Polite);
        copiedRow.Children.Add(_copiedBannerText);
        _copiedBanner.Child = copiedRow;
        _versusPanel.Children.Add(_copiedBanner);

        _stage.Children.Add(_versusPanel);

        // Rodapé informativo
        _footnoteText.FontSize = 13;
        _footnoteText.Foreground = sec;
        _footnoteText.HorizontalAlignment = HorizontalAlignment.Center;
        _footnoteText.TextAlignment = TextAlignment.Center;
        _footnoteText.TextWrapping = TextWrapping.Wrap;
        _stage.Children.Add(_footnoteText);

        _stagePad.Padding = new Thickness(32, 16, 32, 32);
        _stagePad.Child = _stage;
        _scroller.Content = _stagePad;
        _scroller.SizeChanged += (_, e) => UpdateResponsiveLayout(e.NewSize.Width);
        Content = _scroller;
    }

    private void LocalizeStatic()
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar"));

        _titleText.Text = Strings.Tr("QUEM PUXA A RANKED?").ToUpper(culture);
        _subtitleText.Text = Strings.Tr("Duelo de host · expira em 30 min");

        _inputLabel.Text = Strings.Tr("CONVITE DE DUELO").ToUpper(culture);
        _linkInputBox.PlaceholderText = Strings.Tr("Cole o link lagcheck://vs?... ou https://lagcheck.signallq.com/vs?...");
        AutomationProperties.SetName(_linkInputBox, Strings.Tr("Link do duelo de host"));
        _pasteBtn.Content = Strings.Tr("Colar");
        AutomationProperties.SetName(_pasteBtn, Strings.Tr("Colar link da área de transferência"));
        _validateBtn.Content = Strings.Tr("Abrir convite");
        AutomationProperties.SetName(_validateBtn, Strings.Tr("Validar e abrir convite"));

        _loadingText.Text = Strings.Tr("Validando convite…");
        _footnoteText.Text = Strings.Tr("O convite é um link. Sem conta e sem servidor nosso guardando o placar.");
    }

    private async Task PasteAndValidateAsync()
    {
        try
        {
            var data = Clipboard.GetContent();
            if (data.Contains(StandardDataFormats.Text))
            {
                var text = await data.GetTextAsync();
                if (!string.IsNullOrWhiteSpace(text))
                {
                    _linkInputBox.Text = text.Trim();
                    await ValidateInputLinkAsync();
                    return;
                }
            }
            ShowError(Strings.Tr("Área de transferência vazia"), Strings.Tr("Copie um link de duelo do Lagcheck e cole aqui."));
        }
        catch
        {
            ShowError(Strings.Tr("Não foi possível ler a área de transferência"), Strings.Tr("Cole o link manualmente no campo acima."));
        }
    }

    private async Task ValidateInputLinkAsync()
    {
        _pendingOpponentResult = null;
        _activeChallengerUri = _linkInputBox.Text;
        await ProcessNavigationPayloadAsync();
    }

    private async Task ProcessNavigationPayloadAsync()
    {
        var ticket = ++_ticket;
        _copiedBanner.Visibility = Visibility.Collapsed;

        if (string.IsNullOrWhiteSpace(_activeChallengerUri))
        {
            _parsedDuel = null;
            _loadingPanel.Visibility = Visibility.Collapsed;
            _errorCard.Visibility = Visibility.Collapsed;
            _inviteCard.Visibility = Visibility.Collapsed;
            _versusPanel.Visibility = Visibility.Collapsed;
            _subtitleText.Text = Strings.Tr("Duelo de host · expira em 30 min");
            return;
        }

        _linkInputBox.Text = _activeChallengerUri;

        if (!DuelLinkValidator.TryExtractAndValidate(_activeChallengerUri, out var parsedUri, out var parseError)
            || parsedUri is null)
        {
            _parsedDuel = null;
            ShowError(
                Strings.Tr("Link de duelo inválido"),
                DuelLinkValidator.FormatParseError(parseError));
            return;
        }

        _loadingPanel.Visibility = Visibility.Visible;
        _errorCard.Visibility = Visibility.Collapsed;
        _inviteCard.Visibility = Visibility.Collapsed;
        _versusPanel.Visibility = Visibility.Collapsed;

        try
        {
            var parsed = await WinUiEngineComposition.Client.ParseDuelAsync(parsedUri.NormalizedUri);
            if (ticket != _ticket) return;

            _activeChallengerUri = parsedUri.NormalizedUri;
            _parsedDuel = parsed;
            _subtitleText.Text = DuelTimingLogic.FormatExpirySubtitle(parsed.Expired, parsed.RemainingSeconds);

            if (_pendingOpponentResult is { } opponentResult)
            {
                await RenderVersusFromResultAsync(parsed, opponentResult, ticket);
                return;
            }

            await RenderInvitationAsync(parsed, ticket);
        }
        catch (Exception ex)
        {
            if (ticket != _ticket) return;
            _parsedDuel = null;
            ShowError(Strings.Tr("Não deu pra abrir o duelo"), DuelErrorFormatter.Format(ex));
        }
        finally
        {
            if (ticket == _ticket)
            {
                _loadingPanel.Visibility = Visibility.Collapsed;
            }
        }
    }

    private async Task RenderInvitationAsync(DuelParseResult parsed, int ticket)
    {
        var challenger = parsed.Challenger;
        var challengerInconclusive = !DuelComparisonLogic.IsParticipantValid(challenger);

        EngineHistoryEntry? matchingHistory = null;
        if (!parsed.Expired && !challengerInconclusive)
        {
            try
            {
                var history = await WinUiEngineComposition.Client.GetHistorySnapshotAsync();
                if (ticket != _ticket) return;
                matchingHistory = history.FirstOrDefault(e =>
                    Verdicts.ToneOf(e.Verdict) != VerdictTone.Unknown
                    && e.PingMs is not null
                    && string.Equals(NormalizeGameId(e.GameId), NormalizeGameId(challenger.GameId), StringComparison.OrdinalIgnoreCase));
            }
            catch
            {
                // Histórico é opcional aqui.
            }
        }

        _inviteBody.Children.Clear();
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var culture = LocalizationService.Instance.EffectiveCulture;

        var challengerLabel = string.IsNullOrWhiteSpace(challenger.ChallengerNick)
            ? Strings.Tr("Seu duo")
            : challenger.ChallengerNick;

        var gameLabel = DiagnosticFlowLogic.IsGenericGameId(challenger.GameId)
            ? Strings.Tr("Conexão geral")
            : challenger.GameName;

        _inviteBody.Children.Add(new TextBlock
        {
            Text = Strings.Format("CONVITE DE {0}", challengerLabel).ToUpper(culture),
            Style = ResStyle("TechLabelStyle"),
            Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA)),
        });

        _inviteBody.Children.Add(new TextBlock
        {
            Text = $"{gameLabel} · {challenger.RegionLabel}",
            FontFamily = ResFont("HeadingBoldFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 26,
            Foreground = pri,
            TextWrapping = TextWrapping.Wrap,
        });

        var cTone = Verdicts.ToneOf(challenger.Verdict);
        var verdictRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        verdictRow.Children.Add(Verdicts.Marker(cTone, 10));
        verdictRow.Children.Add(new TextBlock
        {
            Text = challengerInconclusive
                ? Strings.Tr("— INCONCLUSIVO")
                : $"{Verdicts.Headline(challenger.Verdict)} · {challenger.P50Ms.ToString("0", culture)} ms · {challenger.PacketLossPercent.ToString("0.#", culture)}% {Strings.Tr("PERDA").ToLower(culture)}",
            FontSize = 15,
            FontFamily = ResFont("BodySemiBoldFont"),
            Foreground = new SolidColorBrush(Verdicts.ColorOf(cTone)),
            TextWrapping = TextWrapping.Wrap,
        });
        _inviteBody.Children.Add(verdictRow);

        if (parsed.Expired)
        {
            _inviteBody.Children.Add(new TextBlock
            {
                Text = Strings.Tr("Este duelo expirou (limite de 30 minutos). Peça um novo convite antes de testar."),
                FontSize = 14,
                Foreground = ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36)),
                TextWrapping = TextWrapping.Wrap,
            });
        }
        else if (challengerInconclusive)
        {
            _inviteBody.Children.Add(new TextBlock
            {
                Text = Strings.Tr("O resultado do desafiante é inconclusivo. Não é possível declarar vencedor neste convite."),
                FontSize = 14,
                Foreground = sec,
                TextWrapping = TextWrapping.Wrap,
            });
        }
        else
        {
            _inviteBody.Children.Add(new TextBlock
            {
                Text = Strings.Tr("O teste só começa quando você tocar abaixo."),
                FontSize = 14,
                Foreground = sec,
                TextWrapping = TextWrapping.Wrap,
            });

            var actions = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 12 };
            var measureBtn = PrimaryButton(Strings.Tr("MEDIR MINHA ROTA"), () => StartOpponentMeasurement(challenger));
            actions.Children.Add(measureBtn);

            if (matchingHistory is { } recent)
            {
                var useLastBtn = SecondaryButton(Strings.Tr("Usar meu último teste"), () =>
                    _ = ResolveWithExistingSessionAsync(recent.SessionId));
                actions.Children.Add(useLastBtn);
            }

            _inviteBody.Children.Add(actions);
        }

        _errorCard.Visibility = Visibility.Collapsed;
        _versusPanel.Visibility = Visibility.Collapsed;
        _inviteCard.Visibility = Visibility.Visible;
    }

    private void StartOpponentMeasurement(DuelParticipant challenger)
    {
        if (string.IsNullOrWhiteSpace(_activeChallengerUri)) return;
        var isGeneric = DiagnosticFlowLogic.IsGenericGameId(challenger.GameId);
        var gameId = isGeneric ? null : challenger.GameId;
        var gameTitle = isGeneric ? Strings.Tr("Conexão geral") : challenger.GameName;
        ShellNavigation.StartDuelMeasurement(_activeChallengerUri!, gameId, gameTitle, challenger.RegionId);
    }

    private async Task ResolveWithExistingSessionAsync(string sessionId)
    {
        if (string.IsNullOrWhiteSpace(_activeChallengerUri) || _parsedDuel is null) return;
        var ticket = ++_ticket;

        _loadingPanel.Visibility = Visibility.Visible;
        _errorCard.Visibility = Visibility.Collapsed;
        _inviteCard.Visibility = Visibility.Collapsed;

        try
        {
            var resolved = await WinUiEngineComposition.Client.ResolveDuelAsync(_activeChallengerUri, sessionId);
            if (ticket != _ticket) return;
            var summary = DuelComparisonLogic.FromEngineResolve(resolved);
            RenderVersusCards(resolved.Challenger, resolved.Opponent, summary);
        }
        catch (Exception ex)
        {
            if (ticket != _ticket) return;
            ShowError(Strings.Tr("Não deu pra comparar o duelo"), DuelErrorFormatter.Format(ex));
        }
        finally
        {
            if (ticket == _ticket) _loadingPanel.Visibility = Visibility.Collapsed;
        }
    }

    private async Task RenderVersusFromResultAsync(
        DuelParseResult parsed,
        DiagnosticResult opponentResult,
        int ticket)
    {
        var challenger = parsed.Challenger;
        var opponentIsInconclusive = DiagnosticFlowLogic.IsInconclusive(opponentResult);
        var challengerIsInconclusive = !DuelComparisonLogic.IsParticipantValid(challenger);

        if (parsed.Expired || opponentIsInconclusive || challengerIsInconclusive)
        {
            var localNick = await TryReadGamerNickAsync();
            if (ticket != _ticket) return;

            var opponentParticipant = new DuelParticipant(
                GameId: NormalizeGameId(opponentResult.GameId),
                GameName: string.IsNullOrWhiteSpace(opponentResult.GameTitle) ? challenger.GameName : opponentResult.GameTitle!,
                RegionId: opponentResult.RegionId ?? challenger.RegionId,
                RegionLabel: opponentResult.RegionLabel ?? challenger.RegionLabel,
                P50Ms: opponentResult.PingMs ?? -1,
                PacketLossPercent: opponentResult.PacketLossPercentage ?? -1,
                JitterMs: opponentResult.JitterMs ?? -1,
                Verdict: opponentIsInconclusive ? "inconclusive" : (opponentResult.Verdict ?? "inconclusive"),
                Timestamp: (opponentResult.CapturedAtEpochMs ?? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()) / 1000L,
                ChallengerNick: localNick);

            var summary = DuelComparisonLogic.Compare(challenger, opponentParticipant, parsed.Expired);
            RenderVersusCards(challenger, opponentParticipant, summary);
            return;
        }

        try
        {
            var resolved = await WinUiEngineComposition.Client.ResolveDuelAsync(_activeChallengerUri!, opponentResult.SessionId);
            if (ticket != _ticket) return;
            var summary = DuelComparisonLogic.FromEngineResolve(resolved);
            RenderVersusCards(resolved.Challenger, resolved.Opponent, summary);
        }
        catch (Exception ex)
        {
            if (ticket != _ticket) return;
            ShowError(Strings.Tr("Não deu pra comparar o duelo"), DuelErrorFormatter.Format(ex));
        }
    }

    private void RenderVersusCards(
        DuelParticipant challenger,
        DuelParticipant opponent,
        DuelComparisonSummary summary)
    {
        _errorCard.Visibility = Visibility.Collapsed;
        _inviteCard.Visibility = Visibility.Collapsed;
        _copiedBanner.Visibility = Visibility.Collapsed;

        _outcomeHeadline.Text = summary.Headline;
        _outcomeHeadline.Foreground = summary.Outcome switch
        {
            DuelOutcomeKind.Expired => ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36)),
            DuelOutcomeKind.Inconclusive => ResBrush("TextPrimaryBrush", Colors.White),
            DuelOutcomeKind.OpponentWins => ResBrush("ReadyBrush", Color.FromArgb(255, 0x22, 0xC5, 0x5E)),
            _ => ResBrush("TextPrimaryBrush", Colors.White),
        };
        _outcomeSubheadline.Text = summary.Subheadline;

        _versusGrid.Children.Clear();
        var opponentName = string.IsNullOrWhiteSpace(opponent.ChallengerNick)
            ? Strings.Tr("VOCÊ")
            : opponent.ChallengerNick.ToUpper(CultureInfo.CurrentCulture);
        var challengerName = string.IsNullOrWhiteSpace(challenger.ChallengerNick)
            ? Strings.Tr("SEU DUO")
            : challenger.ChallengerNick.ToUpper(CultureInfo.CurrentCulture);

        var leftCard = BuildParticipantCard(opponentName, opponent, isHostWinner: summary.CanDeclareWinner && summary.OpponentLead);
        var vsLabel = new TextBlock
        {
            Text = "VS",
            FontFamily = ResFont("HeadingFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 36,
            Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0)),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var rightCard = BuildParticipantCard(challengerName, challenger, isHostWinner: summary.CanDeclareWinner && summary.ChallengerLead);

        _versusGrid.Children.Add(leftCard);
        _versusGrid.Children.Add(vsLabel);
        _versusGrid.Children.Add(rightCard);

        _versusActions.Children.Clear();
        if (summary.Outcome is DuelOutcomeKind.ChallengerWins or DuelOutcomeKind.OpponentWins or DuelOutcomeKind.Tie)
        {
            var discordText = DuelComparisonLogic.BuildDiscordVerdictText(challenger, opponent, summary);
            var copyBtn = PrimaryButton(Strings.Tr("COPIAR VEREDITO PRO DISCORD"), () => CopyVerdictToClipboard(discordText));
            _versusActions.Children.Add(copyBtn);
            _versusActions.Children.Add(SecondaryButton(Strings.Tr("Testar de novo"), () => StartOpponentMeasurement(challenger)));
        }
        else if (summary.Outcome == DuelOutcomeKind.Inconclusive && !(_parsedDuel?.Expired ?? false))
        {
            _versusActions.Children.Add(PrimaryButton(Strings.Tr("TESTAR DE NOVO"), () => StartOpponentMeasurement(challenger)));
        }

        _versusActions.Children.Add(SecondaryButton(Strings.Tr("Colar outro link"), () =>
        {
            _linkInputBox.Text = string.Empty;
            _activeChallengerUri = null;
            _pendingOpponentResult = null;
            _parsedDuel = null;
            _versusPanel.Visibility = Visibility.Collapsed;
            _linkInputBox.Focus(FocusState.Programmatic);
        }));

        _versusPanel.Visibility = Visibility.Visible;
        UpdateResponsiveLayout(ActualWidth);
        AnnounceOutcome($"{summary.Headline}. {summary.Subheadline}");
    }

    private Border BuildParticipantCard(string title, DuelParticipant participant, bool isHostWinner)
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var panel = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var lilac = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        var culture = LocalizationService.Instance.EffectiveCulture;

        var valid = DuelComparisonLogic.IsParticipantValid(participant);
        var tone = valid ? Verdicts.ToneOf(participant.Verdict) : VerdictTone.Unknown;

        var stack = new StackPanel { Spacing = 14 };

        var topRow = new Grid { ColumnSpacing = 12 };
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        var nameText = new TextBlock
        {
            Text = title,
            FontFamily = ResFont("HeadingFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 28,
            Foreground = pri,
            TextTrimming = TextTrimming.CharacterEllipsis,
            VerticalAlignment = VerticalAlignment.Center,
        };
        topRow.Children.Add(nameText);

        if (isHostWinner)
        {
            var hostBadge = new Border
            {
                Background = panel,
                CornerRadius = new CornerRadius(999),
                Padding = new Thickness(12, 5, 12, 5),
                VerticalAlignment = VerticalAlignment.Center,
                Child = new TextBlock
                {
                    Text = Strings.Tr("HOST DA SALA").ToUpper(culture),
                    Style = ResStyle("TechLabelStyle"),
                    Foreground = lilac,
                },
            };
            Grid.SetColumn(hostBadge, 1);
            topRow.Children.Add(hostBadge);
        }
        stack.Children.Add(topRow);

        var verdictRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        verdictRow.Children.Add(Verdicts.Marker(tone, 10));
        verdictRow.Children.Add(new TextBlock
        {
            Text = valid ? Verdicts.Headline(participant.Verdict).ToUpper(culture) : Strings.Tr("— INCONCLUSIVO"),
            FontFamily = ResFont("BodySemiBoldFont"),
            FontSize = 14,
            Foreground = new SolidColorBrush(Verdicts.ColorOf(tone)),
            TextWrapping = TextWrapping.Wrap,
        });
        stack.Children.Add(verdictRow);

        var pingValue = valid ? participant.P50Ms.ToString("0", culture) : "—";
        var pingRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        pingRow.Children.Add(new TextBlock
        {
            Text = pingValue,
            FontFamily = ResFont("MetricFont"),
            FontSize = 72,
            LineHeight = 72,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = pri,
        });
        if (valid)
        {
            pingRow.Children.Add(new TextBlock
            {
                Text = "ms",
                FontSize = 15,
                Foreground = sec,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 10),
            });
        }
        stack.Children.Add(pingRow);

        stack.Children.Add(new TextBlock
        {
            Text = Strings.Tr("PING").ToUpper(culture),
            Style = ResStyle("TechLabelStyle"),
        });

        var subLine = valid
            ? Strings.Format("{0}% de perda · {1} ms jitter",
                participant.PacketLossPercent.ToString("0.#", culture),
                participant.JitterMs.ToString("0.#", culture))
            : Strings.Tr("Faltaram respostas suficientes para comparar.");

        stack.Children.Add(new TextBlock
        {
            Text = subLine,
            FontSize = 14,
            Foreground = sec,
            TextWrapping = TextWrapping.Wrap,
        });

        return new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(24),
            Child = stack,
        };
    }

    private void CopyVerdictToClipboard(string text)
    {
        if (string.IsNullOrWhiteSpace(text)) return;
        try
        {
            var pkg = new DataPackage();
            pkg.SetText(text);
            Clipboard.SetContent(pkg);
            Clipboard.Flush();
            _copiedBannerText.Text = Strings.Tr("Texto copiado para a área de transferência.");
            _copiedBanner.Visibility = Visibility.Visible;
            ShellChrome.Shell?.ShowToast(Strings.Tr("Texto pro Discord copiado."));
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar para a área de transferência."));
        }
    }

    private void ShowError(string title, string description)
    {
        _loadingPanel.Visibility = Visibility.Collapsed;
        _inviteCard.Visibility = Visibility.Collapsed;
        _versusPanel.Visibility = Visibility.Collapsed;
        _errorTitle.Text = title;
        _errorDesc.Text = description;
        _errorCard.Visibility = Visibility.Visible;
    }

    private void UpdateResponsiveLayout(double width)
    {
        if (width <= 0) return;
        var side = width < 760 ? 20 : 32;
        _stagePad.Padding = new Thickness(side, 16, side, 32);

        if (_inputRow.Children.Count >= 2)
        {
            var narrowInput = width < 720;
            if (narrowInput)
            {
                _inputRow.ColumnDefinitions[1].Width = new GridLength(0);
                Grid.SetColumn(_linkInputBox, 0);
                Grid.SetRow(_linkInputBox, 0);
                Grid.SetColumn(_inputActions, 0);
                Grid.SetRow(_inputActions, 1);
            }
            else
            {
                _inputRow.ColumnDefinitions[1].Width = GridLength.Auto;
                Grid.SetColumn(_linkInputBox, 0);
                Grid.SetRow(_linkInputBox, 0);
                Grid.SetColumn(_inputActions, 1);
                Grid.SetRow(_inputActions, 0);
            }
        }

        if (_versusGrid.Children.Count >= 3)
        {
            var stacked = width < 860;
            if (stacked)
            {
                _versusGrid.ColumnDefinitions[1].Width = new GridLength(0);
                _versusGrid.ColumnDefinitions[2].Width = new GridLength(0);
                _versusGrid.ColumnSpacing = 0;
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[0], 0);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[0], 0);
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[1], 0);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[1], 1);
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[2], 0);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[2], 2);
            }
            else
            {
                _versusGrid.ColumnDefinitions[1].Width = GridLength.Auto;
                _versusGrid.ColumnDefinitions[2].Width = new GridLength(1, GridUnitType.Star);
                _versusGrid.ColumnSpacing = 20;
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[0], 0);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[0], 0);
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[1], 1);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[1], 0);
                Grid.SetColumn((FrameworkElement)_versusGrid.Children[2], 2);
                Grid.SetRow((FrameworkElement)_versusGrid.Children[2], 0);
            }
        }
    }

    private static async Task<string> TryReadGamerNickAsync()
    {
        try
        {
            var prefs = await Settings.SettingsPageServices.Bridge.GetAsync();
            return prefs.GamerNick;
        }
        catch
        {
            return string.Empty;
        }
    }

    private static string NormalizeGameId(string? gameId) =>
        DiagnosticFlowLogic.IsGenericGameId(gameId) ? "generic-gaming" : gameId!.Trim();

    private void AnnounceOutcome(string message)
    {
        try
        {
            var peer = FrameworkElementAutomationPeer.FromElement(_outcomeHeadline);
            peer?.RaiseNotificationEvent(
                AutomationNotificationKind.Other,
                AutomationNotificationProcessing.ImportantMostRecent,
                message,
                "lagcheck-duel-outcome");
        }
        catch
        {
            // Ambiente sem cliente UIA conectado.
        }
    }

    private Button PrimaryButton(string label, Action onClick)
    {
        var btn = new Button
        {
            Content = label,
            Height = 46,
            MinHeight = 46,
            Padding = new Thickness(24, 0, 24, 0),
            UseSystemFocusVisuals = true,
        };
        if (ResStyle("PillPrimaryButtonStyle") is { } style) btn.Style = style;
        btn.Height = 46;
        btn.MinHeight = 46;
        btn.FontSize = 14;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        Fluid.Feedback(btn);
        return btn;
    }

    private Button SecondaryButton(string label, Action onClick)
    {
        var btn = new Button
        {
            Content = label,
            Height = 46,
            MinHeight = 46,
            Padding = new Thickness(20, 0, 20, 0),
            UseSystemFocusVisuals = true,
        };
        if (ResStyle("SecondaryButtonStyle") is { } style) btn.Style = style;
        btn.Height = 46;
        btn.MinHeight = 46;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        Fluid.Feedback(btn);
        return btn;
    }

    private static Brush ResBrush(string key, Color fallback) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is Brush b
            ? b
            : new SolidColorBrush(fallback);

    private static FontFamily ResFont(string key) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is FontFamily f
            ? f
            : new FontFamily("Segoe UI");

    private static Style? ResStyle(string key) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is Style s
            ? s
            : null;
}
