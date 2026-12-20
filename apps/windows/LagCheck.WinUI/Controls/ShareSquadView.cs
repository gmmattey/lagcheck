using System;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Text;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.ApplicationModel.DataTransfer;
using Windows.Graphics.Imaging;
using Windows.Storage;
using Windows.Storage.Pickers;
using Windows.Storage.Streams;
using Windows.UI;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Windowing;

namespace LagCheck.WinUI.Controls;

/// <summary>
/// Tela "Mandar pro squad" (etapa 5): gera texto para Discord e link via `duel.create`
/// para jogos do catálogo ou teste geral, com confirmação visível de cópia. Sem exportar PDF.
/// </summary>
public sealed class ShareSquadView : Grid
{
    private readonly Button _backBtn = new();
    private readonly TextBlock _titleText = new();
    private readonly Grid _bodyGrid = new() { ColumnSpacing = 28, RowSpacing = 20 };

    private readonly Grid _previewCard = new() { CornerRadius = new CornerRadius(12), MinHeight = 320 };
    private readonly Image _previewBgImage = new() { Stretch = Stretch.UniformToFill, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock _previewContext = new();
    private readonly Grid _previewMarkerHost = new() { HorizontalAlignment = HorizontalAlignment.Left };
    private readonly TextBlock _previewVerdict = new();
    private readonly StackPanel _previewMetrics = new() { Orientation = Orientation.Horizontal, Spacing = 32 };
    private readonly TextBlock _previewFooter = new();
    private readonly QrCodeVisual _previewQrVisual = new()
    {
        ModuleAreaSize = 68,
        QuietZonePadding = new Thickness(6),
        FrameCornerRadius = new CornerRadius(8),
        HorizontalAlignment = HorizontalAlignment.Right,
        VerticalAlignment = VerticalAlignment.Bottom,
        Visibility = Visibility.Collapsed,
    };
    private readonly TextBlock _previewIgdbCredit = new() { Text = "IGDB", Visibility = Visibility.Collapsed };

    private readonly StackPanel _rightCol = new() { Spacing = 12 };
    private readonly StackPanel _loadingPanel = new() { Orientation = Orientation.Horizontal, Spacing = 10, Visibility = Visibility.Collapsed };
    private readonly TextBlock _loadingText = new();
    private readonly Border _errorCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20), Visibility = Visibility.Collapsed };
    private readonly TextBlock _errorTitle = new();
    private readonly TextBlock _errorDesc = new();
    private readonly Button _retryBtn = new();

    private readonly StackPanel _contentStack = new() { Spacing = 12, Visibility = Visibility.Collapsed };
    private readonly Button _copyImageBtn = new();
    private readonly Button _saveImageBtn = new();
    private readonly Button _copyDiscordBtn = new();
    private readonly Button _copyLinkBtn = new();
    private readonly Button _duelBtn = new();
    private readonly Border _copiedBanner = new() { CornerRadius = new CornerRadius(10), Padding = new Thickness(14, 10, 14, 10), Visibility = Visibility.Collapsed };
    private readonly TextBlock _copiedBannerText = new();
    private readonly TextBlock _discordCardTitle = new();
    private readonly TextBlock _discordTextBlock = new();
    private readonly TextBlock _linkCardTitle = new();
    private readonly TextBlock _linkTextBlock = new();
    private readonly TextBlock _linkExpiryText = new();

    private string _sessionId = string.Empty;
    private string? _gameId;
    private string? _gameTitle;
    private string? _verdict;
    private string? _headline;
    private double _pingMs;
    private double? _jitterMs;
    private double? _lossPct;
    private string? _regionId;
    private string? _regionLabel;
    private string? _wideArtworkPath;
    private bool _hasIgdbCredit;
    private ShareSquadPresentation? _presentation;
    private int _loadTicket;

    public event Action? BackRequested;
    public event Action<string, string>? CopyRequested;

    public ShareSquadView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowSpacing = 20;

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
        _backBtn.Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        _backBtn.UseSystemFocusVisuals = true;
        _backBtn.Content = new SvgIcon
        {
            Data = Glyphs.ChevronLeft,
            Size = 18,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
        };
        _backBtn.Click += (_, _) => BackRequested?.Invoke();
        Fluid.Feedback(_backBtn);
        header.Children.Add(_backBtn);

        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 34;
        _titleText.LineHeight = 34;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _titleText.VerticalAlignment = VerticalAlignment.Center;
        header.Children.Add(_titleText);

        Grid.SetRow(header, 0);
        Children.Add(header);

        // Corpo
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.45, GridUnitType.Star) });
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.0, GridUnitType.Star), MinWidth = 320 });

        BuildPreviewCard();
        Grid.SetColumn(_previewCard, 0);
        _bodyGrid.Children.Add(_previewCard);

        BuildActionsColumn();
        Grid.SetColumn(_rightCol, 1);
        _bodyGrid.Children.Add(_rightCol);

        Grid.SetRow(_bodyGrid, 1);
        Children.Add(_bodyGrid);
    }

    private void BuildPreviewCard()
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        _previewCard.Background = surface;

        _previewCard.Children.Add(_previewBgImage);

        var gradientOverlay = new Microsoft.UI.Xaml.Shapes.Rectangle
        {
            IsHitTestVisible = false,
            Fill = new LinearGradientBrush
            {
                StartPoint = new Windows.Foundation.Point(0, 0.5),
                EndPoint = new Windows.Foundation.Point(1, 0.5),
                GradientStops =
                {
                    new GradientStop { Color = Color.FromArgb(0x55, 0x0B, 0x0D, 0x10), Offset = 0.0 },
                    new GradientStop { Color = Color.FromArgb(0xE8, 0x0B, 0x0D, 0x10), Offset = 0.44 },
                    new GradientStop { Color = Color.FromArgb(0xFA, 0x0B, 0x0D, 0x10), Offset = 1.0 },
                },
            },
        };
        _previewCard.Children.Add(gradientOverlay);

        var wordmark = new Image
        {
            Source = new BitmapImage(new Uri("ms-appx:///Assets/wordmark-primary.svg")),
            Height = 20,
            Stretch = Stretch.Uniform,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 22, 24, 0),
        };
        AutomationProperties.SetName(wordmark, "Lagcheck");
        _previewCard.Children.Add(wordmark);

        var infoStack = new StackPanel
        {
            VerticalAlignment = VerticalAlignment.Center,
            Spacing = 12,
            Margin = new Thickness(32, 64, 28, 36),
        };

        _previewContext.Style = ResStyle("TechLabelStyle");
        _previewContext.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        infoStack.Children.Add(_previewContext);

        var verdictRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 12, VerticalAlignment = VerticalAlignment.Center };
        verdictRow.Children.Add(_previewMarkerHost);
        _previewVerdict.FontFamily = ResFont("HeadingFont");
        _previewVerdict.FontWeight = FontWeights.Normal;
        _previewVerdict.FontSize = 36;
        _previewVerdict.LineHeight = 36;
        _previewVerdict.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _previewVerdict.TextWrapping = TextWrapping.Wrap;
        verdictRow.Children.Add(_previewVerdict);
        infoStack.Children.Add(verdictRow);

        infoStack.Children.Add(_previewMetrics);

        var footerGrid = new Grid { ColumnSpacing = 16, Margin = new Thickness(0, 8, 0, 0) };
        footerGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        footerGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        _previewFooter.FontSize = 13;
        _previewFooter.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _previewFooter.TextWrapping = TextWrapping.Wrap;
        _previewFooter.VerticalAlignment = VerticalAlignment.Bottom;
        Grid.SetColumn(_previewFooter, 0);
        footerGrid.Children.Add(_previewFooter);

        Grid.SetColumn(_previewQrVisual, 1);
        footerGrid.Children.Add(_previewQrVisual);

        infoStack.Children.Add(footerGrid);

        _previewCard.Children.Add(infoStack);

        _previewIgdbCredit.FontFamily = ResFont("BodySemiBoldFont");
        _previewIgdbCredit.FontSize = 11;
        _previewIgdbCredit.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _previewIgdbCredit.HorizontalAlignment = HorizontalAlignment.Left;
        _previewIgdbCredit.VerticalAlignment = VerticalAlignment.Bottom;
        _previewIgdbCredit.Margin = new Thickness(14, 0, 0, 10);
        _previewCard.Children.Add(_previewIgdbCredit);
    }

    private void BuildActionsColumn()
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        _loadingPanel.Children.Add(new ProgressRing
        {
            IsActive = true,
            Width = 20,
            Height = 20,
            Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA)),
        });
        _loadingText.FontSize = 14;
        _loadingText.Foreground = sec;
        _loadingText.VerticalAlignment = VerticalAlignment.Center;
        _loadingPanel.Children.Add(_loadingText);
        _rightCol.Children.Add(_loadingPanel);

        _errorCard.Background = surface;
        var errStack = new StackPanel { Spacing = 8 };
        _errorTitle.FontFamily = ResFont("HeadingBoldFont");
        _errorTitle.FontSize = 20;
        _errorTitle.Foreground = ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36));
        _errorTitle.TextWrapping = TextWrapping.Wrap;
        errStack.Children.Add(_errorTitle);

        _errorDesc.FontSize = 13;
        _errorDesc.Foreground = sec;
        _errorDesc.TextWrapping = TextWrapping.Wrap;
        errStack.Children.Add(_errorDesc);

        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _retryBtn.Style = priStyle;
        _retryBtn.Height = 44;
        _retryBtn.MinHeight = 44;
        _retryBtn.Padding = new Thickness(20, 0, 20, 0);
        _retryBtn.FontSize = 14;
        _retryBtn.HorizontalAlignment = HorizontalAlignment.Left;
        _retryBtn.Margin = new Thickness(0, 4, 0, 0);
        _retryBtn.UseSystemFocusVisuals = true;
        _retryBtn.Click += (_, _) => _ = LoadShareDataAsync();
        Fluid.Feedback(_retryBtn);
        errStack.Children.Add(_retryBtn);
        _errorCard.Child = errStack;
        _rightCol.Children.Add(_errorCard);

        if (ResStyle("PillPrimaryButtonStyle") is { } priBtnStyle) _copyImageBtn.Style = priBtnStyle;
        _copyImageBtn.Height = 48;
        _copyImageBtn.MinHeight = 48;
        _copyImageBtn.Padding = new Thickness(20, 0, 20, 0);
        _copyImageBtn.FontSize = 14;
        _copyImageBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _copyImageBtn.UseSystemFocusVisuals = true;
        _copyImageBtn.Click += (sender, args) => _ = CopyImageAsync();
        Fluid.Feedback(_copyImageBtn);
        _contentStack.Children.Add(_copyImageBtn);

        if (ResStyle("SecondaryButtonStyle") is { } saveBtnStyle) _saveImageBtn.Style = saveBtnStyle;
        _saveImageBtn.Height = 46;
        _saveImageBtn.MinHeight = 46;
        _saveImageBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _saveImageBtn.UseSystemFocusVisuals = true;
        _saveImageBtn.Click += (sender, args) => _ = SaveImageAsync();
        Fluid.Feedback(_saveImageBtn);
        _contentStack.Children.Add(_saveImageBtn);

        if (ResStyle("SecondaryButtonStyle") is { } discordBtnStyle) _copyDiscordBtn.Style = discordBtnStyle;
        _copyDiscordBtn.Height = 46;
        _copyDiscordBtn.MinHeight = 46;
        _copyDiscordBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _copyDiscordBtn.UseSystemFocusVisuals = true;
        _copyDiscordBtn.Click += (_, _) => CopyChannel("discord");
        Fluid.Feedback(_copyDiscordBtn);
        _contentStack.Children.Add(_copyDiscordBtn);

        if (ResStyle("SecondaryButtonStyle") is { } secBtnStyle) _copyLinkBtn.Style = secBtnStyle;
        _copyLinkBtn.Height = 46;
        _copyLinkBtn.MinHeight = 46;
        _copyLinkBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _copyLinkBtn.UseSystemFocusVisuals = true;
        _copyLinkBtn.Click += (_, _) => CopyChannel("link");
        Fluid.Feedback(_copyLinkBtn);
        _contentStack.Children.Add(_copyLinkBtn);

        if (ResStyle("SecondaryButtonStyle") is { } duelBtnStyle) _duelBtn.Style = duelBtnStyle;
        _duelBtn.Height = 46;
        _duelBtn.MinHeight = 46;
        _duelBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _duelBtn.UseSystemFocusVisuals = true;
        _duelBtn.Click += (_, _) => ShellNavigation.OpenDuel(_presentation?.WebUrl ?? _presentation?.CustomSchemeUrl);
        Fluid.Feedback(_duelBtn);
        _contentStack.Children.Add(_duelBtn);

        _copiedBanner.Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var copiedRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        copiedRow.Children.Add(Verdicts.Marker(VerdictTone.Ok, 10));
        _copiedBannerText.FontFamily = ResFont("BodySemiBoldFont");
        _copiedBannerText.FontSize = 13;
        _copiedBannerText.Foreground = ResBrush("ReadyBrush", Color.FromArgb(255, 0x22, 0xC5, 0x5E));
        _copiedBannerText.TextWrapping = TextWrapping.Wrap;
        AutomationProperties.SetLiveSetting(_copiedBannerText, AutomationLiveSetting.Polite);
        copiedRow.Children.Add(_copiedBannerText);
        _copiedBanner.Child = copiedRow;
        _contentStack.Children.Add(_copiedBanner);

        // Card de texto para o Discord
        var discordCard = new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(18, 16, 18, 16),
        };
        var discordStack = new StackPanel { Spacing = 8 };
        _discordCardTitle.Style = ResStyle("TechLabelStyle");
        discordStack.Children.Add(_discordCardTitle);
        _discordTextBlock.FontSize = 14;
        _discordTextBlock.Foreground = pri;
        _discordTextBlock.TextWrapping = TextWrapping.Wrap;
        _discordTextBlock.IsTextSelectionEnabled = true;
        discordStack.Children.Add(_discordTextBlock);
        discordCard.Child = discordStack;
        _contentStack.Children.Add(discordCard);

        // Card de link
        var linkCard = new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(18, 16, 18, 16),
        };
        var linkStack = new StackPanel { Spacing = 6 };
        _linkCardTitle.Style = ResStyle("TechLabelStyle");
        linkStack.Children.Add(_linkCardTitle);
        _linkTextBlock.FontFamily = ResFont("TechnicalFont");
        _linkTextBlock.FontSize = 12;
        _linkTextBlock.Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        _linkTextBlock.TextWrapping = TextWrapping.Wrap;
        _linkTextBlock.IsTextSelectionEnabled = true;
        linkStack.Children.Add(_linkTextBlock);
        _linkExpiryText.FontSize = 12;
        _linkExpiryText.Foreground = sec;
        _linkExpiryText.TextWrapping = TextWrapping.Wrap;
        linkStack.Children.Add(_linkExpiryText);
        linkCard.Child = linkStack;
        _contentStack.Children.Add(linkCard);

        _rightCol.Children.Add(_contentStack);
    }

    public Task ShowAsync(DiagnosticResult result, string? wideArtworkPath, bool hasIgdbCredit) =>
        ShowCoreAsync(
            result.SessionId,
            result.GameId,
            result.GameTitle,
            result.Verdict,
            result.Headline,
            result.PingMs ?? 0,
            result.JitterMs,
            result.PacketLossPercentage,
            result.RegionId,
            result.RegionLabel,
            wideArtworkPath,
            hasIgdbCredit);

    public Task ShowAsync(EngineHistoryEntry entry, string? wideArtworkPath, bool hasIgdbCredit) =>
        ShowCoreAsync(
            entry.SessionId,
            entry.GameId,
            entry.GameTitle,
            entry.Verdict,
            entry.Headline,
            entry.PingMs ?? 0,
            entry.JitterMs,
            entry.PacketLossPercentage,
            entry.RegionId,
            entry.RegionLabel,
            wideArtworkPath,
            hasIgdbCredit);

    private async Task ShowCoreAsync(
        string sessionId,
        string? gameId,
        string? gameTitle,
        string? verdict,
        string? headline,
        double pingMs,
        double? jitterMs,
        double? lossPct,
        string? regionId,
        string? regionLabel,
        string? wideArtworkPath,
        bool hasIgdbCredit)
    {
        _sessionId = sessionId;
        _gameId = gameId;
        _gameTitle = gameTitle;
        _verdict = verdict;
        _headline = headline;
        _pingMs = pingMs;
        _jitterMs = jitterMs;
        _lossPct = lossPct;
        _regionId = regionId;
        _regionLabel = regionLabel;
        _wideArtworkPath = wideArtworkPath;
        _hasIgdbCredit = hasIgdbCredit;
        _presentation = null;
        _copiedBanner.Visibility = Visibility.Collapsed;

        LocalizeUI();
        RenderPreviewHeader();
        await LoadShareDataAsync();
    }

    public void LocalizeUI()
    {
        _titleText.Text = Strings.Tr("MANDAR PRO SQUAD").ToUpper(CultureInfo.CurrentCulture);
        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar"));

        _loadingText.Text = Strings.Tr("Preparando texto e link…");
        _errorTitle.Text = Strings.Tr("Não deu pra preparar o envio");
        _retryBtn.Content = Strings.Tr("Tentar de novo");

        _copyImageBtn.Content = Strings.Tr("COPIAR IMAGEM");
        _saveImageBtn.Content = Strings.Tr("Salvar imagem");
        _copyDiscordBtn.Content = Strings.Tr("Copiar texto pro Discord");
        _copyLinkBtn.Content = Strings.Tr("Copiar link");
        _duelBtn.Content = Strings.Tr("Desafiar o duo");
        AutomationProperties.SetName(_copyImageBtn, Strings.Tr("Copiar imagem"));
        AutomationProperties.SetName(_saveImageBtn, Strings.Tr("Salvar imagem"));
        AutomationProperties.SetName(_copyDiscordBtn, Strings.Tr("Copiar texto pro Discord"));
        AutomationProperties.SetName(_copyLinkBtn, Strings.Tr("Copiar link"));
        AutomationProperties.SetName(_duelBtn, Strings.Tr("Desafiar o duo"));
        AutomationProperties.SetName(_previewQrVisual, Strings.Tr("QR Code do resultado"));

        _discordCardTitle.Text = Strings.Tr("TEXTO QUE VAI PRA CALL").ToUpper(CultureInfo.CurrentCulture);
        _linkCardTitle.Text = Strings.Tr("LINK DO RESULTADO").ToUpper(CultureInfo.CurrentCulture);
        _linkExpiryText.Text = Strings.Tr("Válido por 30 min · sem conta e sem placar salvo em servidor.");
        _previewFooter.Text = Strings.Tr("Medido com pacotes UDP reais. Teste a sua conexão no Lagcheck.");
    }

    private void RenderPreviewHeader()
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var resolvedTitle = SessionHistoryStore.IsGeneralId(_gameId)
            ? Strings.Tr("Conexão geral")
            : (!string.IsNullOrWhiteSpace(_gameTitle) ? _gameTitle! : _gameId ?? Strings.Tr("Conexão geral"));
        var tone = Verdicts.ToneOf(_verdict);
        var headline = Verdicts.Headline(_verdict, _headline);

        var existingArt = Artwork.FirstExisting(_wideArtworkPath);
        _previewBgImage.Source = Artwork.Load(existingArt, decodeWidth: 900);
        _previewIgdbCredit.Visibility = existingArt is not null && _hasIgdbCredit ? Visibility.Visible : Visibility.Collapsed;

        _previewContext.Text = Strings.Format("TESTE · {0}", resolvedTitle).ToUpper(CultureInfo.CurrentCulture);
        _previewMarkerHost.Children.Clear();
        _previewMarkerHost.Children.Add(Verdicts.Marker(tone, 18));
        _previewVerdict.Text = headline.ToUpper(CultureInfo.CurrentCulture);
        _previewVerdict.Foreground = new SolidColorBrush(Verdicts.ColorOf(tone));

        _previewMetrics.Children.Clear();
        AddPreviewMetric(Strings.Tr("Ping"), _pingMs.ToString("0", culture), "ms");
        AddPreviewMetric(Strings.Tr("Jitter"), _jitterMs is { } j ? j.ToString("0.#", culture) : "—", _jitterMs.HasValue ? "ms" : string.Empty);
        AddPreviewMetric(Strings.Tr("Perda"), _lossPct is { } l ? l.ToString("0.#", culture) : "—", _lossPct.HasValue ? "%" : string.Empty);
    }

    private void AddPreviewMetric(string label, string value, string unit)
    {
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var col = new StackPanel { Spacing = 2 };
        var valRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
        valRow.Children.Add(new TextBlock
        {
            Text = value,
            FontFamily = ResFont("MetricFont"),
            FontSize = 32,
            LineHeight = 34,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = pri,
        });
        if (!string.IsNullOrEmpty(unit))
        {
            valRow.Children.Add(new TextBlock
            {
                Text = unit,
                FontSize = 12,
                Foreground = sec,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 4),
            });
        }
        col.Children.Add(valRow);
        col.Children.Add(new TextBlock
        {
            Text = label.ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });
        _previewMetrics.Children.Add(col);
    }

    private async Task LoadShareDataAsync()
    {
        var ticket = ++_loadTicket;
        _loadingPanel.Visibility = Visibility.Visible;
        _errorCard.Visibility = Visibility.Collapsed;
        _contentStack.Visibility = Visibility.Collapsed;
        _copiedBanner.Visibility = Visibility.Collapsed;

        try
        {
            var duel = await WinUiEngineComposition.Client.CreateDuelAsync(_sessionId);
            if (ticket != _loadTicket) return;

            _presentation = ShareSquadLogic.Build(
                _sessionId,
                _gameId,
                _gameTitle,
                _verdict,
                _headline,
                _pingMs,
                _jitterMs,
                _lossPct,
                _regionId,
                _regionLabel,
                _wideArtworkPath,
                _hasIgdbCredit,
                duel);

            _discordTextBlock.Text = _presentation.DiscordText;
            _linkTextBlock.Text = _presentation.WebUrl;
            _previewQrVisual.SetMatrix(_presentation.Qr);
            _previewQrVisual.Visibility = _presentation.Qr is { IsValid: true } ? Visibility.Visible : Visibility.Collapsed;

            _loadingPanel.Visibility = Visibility.Collapsed;
            _contentStack.Visibility = Visibility.Visible;
            _copyImageBtn.Focus(FocusState.Programmatic);
        }
        catch (Exception ex)
        {
            if (ticket != _loadTicket) return;
            _loadingPanel.Visibility = Visibility.Collapsed;
            _errorDesc.Text = EngineErrorFormatter.Format(ex, "Não foi possível gerar o link agora.");
            _errorCard.Visibility = Visibility.Visible;
        }
    }

    private void CopyChannel(string channel)
    {
        if (_presentation is null) return;
        var text = channel == "link" ? _presentation.WebUrl : _presentation.DiscordText;
        if (string.IsNullOrWhiteSpace(text)) return;

        CopyRequested?.Invoke(text, channel);
        _copiedBannerText.Text = channel == "link"
            ? Strings.Tr("Link copiado para a área de transferência.")
            : Strings.Tr("Texto copiado para a área de transferência.");
        _copiedBanner.Visibility = Visibility.Visible;
        ShellChrome.Shell?.ShowToast(channel == "link"
            ? Strings.Tr("Link copiado.")
            : Strings.Tr("Texto pro Discord copiado."));
    }

    private async Task CopyImageAsync()
    {
        if (_presentation is null) return;
        _copyImageBtn.IsEnabled = false;
        try
        {
            var pngBytes = await RenderPreviewPngBytesAsync();
            if (pngBytes is null || pngBytes.Length == 0)
            {
                ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível gerar a imagem agora."));
                return;
            }

            var stream = new InMemoryRandomAccessStream();
            using (var writer = new DataWriter(stream.GetOutputStreamAt(0)))
            {
                writer.WriteBytes(pngBytes);
                await writer.StoreAsync();
                await writer.FlushAsync();
            }
            stream.Seek(0);

            var package = new DataPackage();
            package.SetBitmap(RandomAccessStreamReference.CreateFromStream(stream));
            Clipboard.SetContent(package);
            Clipboard.Flush();

            _copiedBannerText.Text = Strings.Tr("Imagem copiada para a área de transferência.");
            _copiedBanner.Visibility = Visibility.Visible;
            ShellChrome.Shell?.ShowToast(Strings.Tr("Imagem copiada."));
            _ = WinUiEngineComposition.Client.TrackAnalyticsAsync("result_shared", _gameId, _verdict, "image_clipboard");
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar a imagem agora."));
        }
        finally
        {
            _copyImageBtn.IsEnabled = true;
        }
    }

    private async Task SaveImageAsync()
    {
        if (_presentation is null) return;
        _saveImageBtn.IsEnabled = false;
        try
        {
            var pngBytes = await RenderPreviewPngBytesAsync();
            if (pngBytes is null || pngBytes.Length == 0)
            {
                ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível gerar a imagem agora."));
                return;
            }

            var picker = new FileSavePicker
            {
                SuggestedStartLocation = PickerLocationId.PicturesLibrary,
                SuggestedFileName = BuildImageFileName(),
            };
            picker.FileTypeChoices.Add("PNG", new[] { ".png" });

            var hwnd = WindowMode.WindowHandle;
            if (hwnd != nint.Zero)
            {
                WinRT.Interop.InitializeWithWindow.Initialize(picker, hwnd);
            }

            var file = await picker.PickSaveFileAsync();
            if (file is null) return;

            await FileIO.WriteBytesAsync(file, pngBytes);
            _copiedBannerText.Text = Strings.Tr("Imagem salva.");
            _copiedBanner.Visibility = Visibility.Visible;
            ShellChrome.Shell?.ShowToast(Strings.Tr("Imagem salva."));
            _ = WinUiEngineComposition.Client.TrackAnalyticsAsync("result_shared", _gameId, _verdict, "image_file");
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível salvar a imagem agora."));
        }
        finally
        {
            _saveImageBtn.IsEnabled = true;
        }
    }

    private async Task<byte[]?> RenderPreviewPngBytesAsync()
    {
        _previewCard.UpdateLayout();
        var rtb = new RenderTargetBitmap();
        await rtb.RenderAsync(_previewCard);
        if (rtb.PixelWidth <= 0 || rtb.PixelHeight <= 0)
        {
            return null;
        }

        var pixelBuffer = await rtb.GetPixelsAsync();
        var pixels = pixelBuffer.ToArray();
        if (pixels.Length == 0)
        {
            return null;
        }

        using var stream = new InMemoryRandomAccessStream();
        var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.PngEncoderId, stream);
        encoder.SetPixelData(
            BitmapPixelFormat.Bgra8,
            BitmapAlphaMode.Premultiplied,
            (uint)rtb.PixelWidth,
            (uint)rtb.PixelHeight,
            96,
            96,
            pixels);
        await encoder.FlushAsync();

        stream.Seek(0);
        var byteCount = checked((uint)stream.Size);
        if (byteCount == 0)
        {
            return null;
        }

        var bytes = new byte[byteCount];
        using (var reader = new DataReader(stream.GetInputStreamAt(0)))
        {
            await reader.LoadAsync(byteCount);
            reader.ReadBytes(bytes);
        }
        return bytes;
    }

    private string BuildImageFileName()
    {
        var raw = string.IsNullOrWhiteSpace(_gameTitle) ? "lagcheck" : $"lagcheck-{_gameTitle}";
        var sb = new StringBuilder(raw.Length);
        foreach (var ch in raw)
        {
            sb.Append(char.IsLetterOrDigit(ch) || ch is '-' or '_' ? char.ToLowerInvariant(ch) : '-');
        }
        return sb.ToString().Trim('-');
    }

    private void UpdateResponsive(double width)
    {
        if (width <= 0) return;
        var stacked = width < 900;
        _bodyGrid.RowDefinitions.Clear();
        if (stacked)
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 0;
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            Grid.SetColumn(_rightCol, 0);
            Grid.SetRow(_rightCol, 1);
            _bodyGrid.ColumnSpacing = 0;
        }
        else
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1.45, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(1.0, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 320;
            Grid.SetColumn(_rightCol, 1);
            Grid.SetRow(_rightCol, 0);
            _bodyGrid.ColumnSpacing = 28;
        }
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
