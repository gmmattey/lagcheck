using System;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.System;
using Windows.UI;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Diagnostic;

public sealed record ConfirmTestResult(
    DiagnosticCheckMode Mode,
    string? RegionChoice,
    bool RememberChoice,
    bool ConsentGiven,
    RegionDecision? Decision);

/// <summary>
/// Diálogo sobre a tela atual para confirmar o teste (modo Completo/Rápido, servidor atual, "Mudar", "TESTAR")
/// e exibir o consentimento de até 50 MB em conexão limitada ou desconhecida.
/// </summary>
public sealed class ConfirmTestDialog : Grid
{
    private readonly Border _card = new();
    private readonly Grid _dialogFrame = new();
    private readonly StackPanel _confirmBody = new() { Spacing = 16 };
    private readonly StackPanel _consentBody = new() { Spacing = 16, Visibility = Visibility.Collapsed };

    private readonly Grid _coverHost = new() { Width = 92, Height = 122 };
    private readonly TextBlock _igdbCredit = new() { FontSize = 10, Visibility = Visibility.Collapsed };
    private readonly TextBlock _titleText = new();
    private readonly TextBlock _subtitleText = new();
    private readonly TextBlock _estimateNote = new() { Visibility = Visibility.Collapsed };

    private readonly Button _completeModeBtn = new();
    private readonly Button _quickModeBtn = new();
    private readonly TextBlock _serverValueText = new();
    private readonly Button _changeServerBtn = new();
    private readonly TextBlock _errorText = new() { Visibility = Visibility.Collapsed };
    private readonly Button _cancelBtn = new();
    private readonly Button _testBtn = new();
    private readonly Button _detailsLinkBtn = new() { Visibility = Visibility.Collapsed };

    private readonly TextBlock _consentTitle = new();
    private readonly TextBlock _consentDesc = new();
    private readonly TextBlock _consentHint = new();
    private readonly Button _consentCancelBtn = new();
    private readonly Button _consentQuickBtn = new();
    private readonly Button _consentContinueBtn = new();

    private readonly string? _gameId;
    private readonly string _gameTitle;
    private readonly DiagnosticEngineClient _client;
    private DiagnosticCheckMode _selectedMode = DiagnosticCheckMode.Complete;
    private RegionDecision? _decision;
    private string? _overrideRegionId;
    private bool _isInstalled;
    private bool _isEstimate;
    private string? _coverPath;
    private bool _hasIgdbCover;
    private bool _consentModeOnly;
    private bool _disposed;

    public event Action<ConfirmTestResult>? TestConfirmed;
    public event Action<DiagnosticCheckMode, RegionDecision?, string?>? ChangeServerRequested;
    public event Action? GameDetailsRequested;
    public event Action? Cancelled;

    public ConfirmTestDialog(
        string? gameId,
        string? gameTitle,
        DiagnosticEngineClient client,
        DiagnosticCheckMode? initialMode = null,
        RegionDecision? initialDecision = null,
        string? overrideRegionId = null,
        bool consentModeOnly = false)
    {
        _gameId = DiagnosticFlowLogic.IsGenericGameId(gameId) ? null : gameId?.Trim();
        _gameTitle = !string.IsNullOrWhiteSpace(gameTitle)
            ? gameTitle.Trim()
            : Strings.Tr("Conexão geral");
        _client = client ?? throw new ArgumentNullException(nameof(client));
        _selectedMode = initialMode ?? DiagnosticCheckMode.Complete;
        _decision = initialDecision;
        _overrideRegionId = overrideRegionId;
        _consentModeOnly = consentModeOnly;

        BuildLayout();
        LocalizeUI();
        UpdateModeButtons();

        var esc = new KeyboardAccelerator { Key = VirtualKey.Escape };
        esc.Invoked += (_, e) =>
        {
            e.Handled = true;
            HandleEscape();
        };
        KeyboardAccelerators.Add(esc);

        Loaded += OnLoaded;
        Unloaded += (_, _) => _disposed = true;
    }

    private void BuildLayout()
    {
        Background = new SolidColorBrush(Color.FromArgb(0xC7, 0x06, 0x07, 0x09));
        HorizontalAlignment = HorizontalAlignment.Stretch;
        VerticalAlignment = VerticalAlignment.Stretch;

        // Clicar no scrim fora do diálogo fecha sem medir.
        PointerPressed += (_, e) =>
        {
            if (ReferenceEquals(e.OriginalSource, this))
            {
                Cancelled?.Invoke();
                e.Handled = true;
            }
        };

        _card.CornerRadius = new CornerRadius(26);
        _card.Padding = new Thickness(26);
        _card.Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        // A sombra só se anexa a um Rectangle: ele fica atrás do cartão e acompanha o tamanho dele.
        var shadow = new Microsoft.UI.Xaml.Shapes.Rectangle { RadiusX = 26, RadiusY = 26, Fill = _card.Background };
        _dialogFrame.Width = 480;
        _dialogFrame.MaxWidth = 520;
        _dialogFrame.Margin = new Thickness(20);
        _dialogFrame.HorizontalAlignment = HorizontalAlignment.Center;
        _dialogFrame.VerticalAlignment = VerticalAlignment.Center;
        GlowEffect.AttachShadow(shadow, Color.FromArgb(0x99, 0, 0, 0), blur: 32f, offsetY: 12f);

        BuildConfirmBody();
        BuildConsentBody();

        var container = new Grid();
        container.Children.Add(_confirmBody);
        container.Children.Add(_consentBody);
        var cardScroll = new ScrollViewer
        {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Content = container,
        };
        _card.Child = cardScroll;
        _dialogFrame.Children.Add(shadow);
        _dialogFrame.Children.Add(_card);
        Children.Add(_dialogFrame);

        SizeChanged += (_, e) =>
        {
            if (e.NewSize.Width > 0) _dialogFrame.Width = Math.Clamp(e.NewSize.Width - 40, 280, 480);
            if (e.NewSize.Height > 0) _dialogFrame.MaxHeight = Math.Max(300, e.NewSize.Height - 40);
        };

        if (_consentModeOnly)
        {
            ShowConsentStep();
        }
    }

    private void BuildConfirmBody()
    {
        var headerRow = new Grid { ColumnSpacing = 16 };
        headerRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        headerRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        var coverWrap = new Grid();
        coverWrap.Children.Add(_coverHost);
        _igdbCredit.FontFamily = ResFont("BodySemiBoldFont");
        _igdbCredit.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _igdbCredit.HorizontalAlignment = HorizontalAlignment.Right;
        _igdbCredit.VerticalAlignment = VerticalAlignment.Bottom;
        _igdbCredit.Margin = new Thickness(0, 0, 6, 4);
        _igdbCredit.Text = "IGDB";
        coverWrap.Children.Add(_igdbCredit);
        _coverHost.Children.Add(GameCoverFactory.CreateThumbnailBox(92, 122, null, _gameTitle, 184));
        headerRow.Children.Add(coverWrap);

        var titleCol = new StackPanel
        {
            VerticalAlignment = VerticalAlignment.Center,
            Spacing = 6,
        };
        Grid.SetColumn(titleCol, 1);
        _titleText.Text = _gameTitle;
        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 30;
        _titleText.LineHeight = 32;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _titleText.TextWrapping = TextWrapping.Wrap;
        _titleText.MaxLines = 2;
        _titleText.TextTrimming = TextTrimming.CharacterEllipsis;
        titleCol.Children.Add(_titleText);

        _subtitleText.FontSize = 14;
        _subtitleText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _subtitleText.TextWrapping = TextWrapping.Wrap;
        titleCol.Children.Add(_subtitleText);

        _estimateNote.FontSize = 12;
        _estimateNote.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _estimateNote.TextWrapping = TextWrapping.Wrap;
        titleCol.Children.Add(_estimateNote);

        headerRow.Children.Add(titleCol);
        _confirmBody.Children.Add(headerRow);

        // Modo: Completo / Rápido
        var modeSection = new StackPanel { Spacing = 6 };
        var modeLabel = new TextBlock
        {
            Text = Strings.Tr("MODO").ToUpperInvariant(),
            Style = ResStyle("TechLabelStyle"),
        };
        modeSection.Children.Add(modeLabel);

        var segBox = new Border
        {
            Background = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10)),
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(4),
        };
        var segGrid = new Grid { ColumnSpacing = 4 };
        segGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        segGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        ConfigureSegmentButton(_completeModeBtn);
        ConfigureSegmentButton(_quickModeBtn);
        _completeModeBtn.Click += (_, _) => SelectMode(DiagnosticCheckMode.Complete);
        _quickModeBtn.Click += (_, _) => SelectMode(DiagnosticCheckMode.Quick);
        Grid.SetColumn(_completeModeBtn, 0);
        Grid.SetColumn(_quickModeBtn, 1);
        segGrid.Children.Add(_completeModeBtn);
        segGrid.Children.Add(_quickModeBtn);
        segBox.Child = segGrid;
        modeSection.Children.Add(segBox);
        _confirmBody.Children.Add(modeSection);

        // Servidor atual + Mudar
        var serverCard = new Border
        {
            Background = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10)),
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(14, 10, 10, 10),
        };
        var serverGrid = new Grid { ColumnSpacing = 12 };
        serverGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        serverGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        var serverInfo = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 3 };
        serverInfo.Children.Add(new TextBlock
        {
            Text = Strings.Tr("SERVIDOR").ToUpperInvariant(),
            Style = ResStyle("TechLabelStyle"),
        });
        _serverValueText.FontFamily = ResFont("BodySemiBoldFont");
        _serverValueText.FontWeight = FontWeights.Normal;
        _serverValueText.FontSize = 14;
        _serverValueText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _serverValueText.TextWrapping = TextWrapping.Wrap;
        serverInfo.Children.Add(_serverValueText);
        serverGrid.Children.Add(serverInfo);

        if (ResStyle("TextLinkButtonStyle") is { } linkStyle) _changeServerBtn.Style = linkStyle;
        _changeServerBtn.MinHeight = 44;
        _changeServerBtn.Height = 44;
        _changeServerBtn.Padding = new Thickness(14, 0, 14, 0);
        _changeServerBtn.VerticalAlignment = VerticalAlignment.Center;
        _changeServerBtn.UseSystemFocusVisuals = true;
        _changeServerBtn.Click += (_, _) => ChangeServerRequested?.Invoke(_selectedMode, _decision, _overrideRegionId);
        Fluid.Feedback(_changeServerBtn);
        Grid.SetColumn(_changeServerBtn, 1);
        serverGrid.Children.Add(_changeServerBtn);
        serverCard.Child = serverGrid;
        _confirmBody.Children.Add(serverCard);

        _errorText.FontSize = 13;
        _errorText.Foreground = ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36));
        _errorText.TextWrapping = TextWrapping.Wrap;
        _confirmBody.Children.Add(_errorText);

        var buttonsGrid = new Grid { ColumnSpacing = 10, Margin = new Thickness(0, 4, 0, 0) };
        buttonsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(136) });
        buttonsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        if (ResStyle("SecondaryButtonStyle") is { } secStyle) _cancelBtn.Style = secStyle;
        _cancelBtn.Height = 48;
        _cancelBtn.MinHeight = 48;
        _cancelBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _cancelBtn.UseSystemFocusVisuals = true;
        _cancelBtn.Click += (_, _) => Cancelled?.Invoke();
        Fluid.Feedback(_cancelBtn);
        Grid.SetColumn(_cancelBtn, 0);
        buttonsGrid.Children.Add(_cancelBtn);

        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _testBtn.Style = priStyle;
        _testBtn.Height = 48;
        _testBtn.MinHeight = 48;
        _testBtn.Padding = new Thickness(20, 0, 20, 0);
        _testBtn.FontSize = 14;
        _testBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _testBtn.UseSystemFocusVisuals = true;
        _testBtn.Click += (_, _) => HandleTestClick();
        Fluid.Feedback(_testBtn);
        Grid.SetColumn(_testBtn, 1);
        buttonsGrid.Children.Add(_testBtn);

        _confirmBody.Children.Add(buttonsGrid);

        if (_gameId is not null)
        {
            if (ResStyle("TextLinkButtonStyle") is { } detLinkStyle) _detailsLinkBtn.Style = detLinkStyle;
            _detailsLinkBtn.MinHeight = 40;
            _detailsLinkBtn.Height = 40;
            _detailsLinkBtn.HorizontalAlignment = HorizontalAlignment.Center;
            _detailsLinkBtn.UseSystemFocusVisuals = true;
            _detailsLinkBtn.Visibility = Visibility.Visible;
            _detailsLinkBtn.Click += (_, _) => GameDetailsRequested?.Invoke();
            Fluid.Feedback(_detailsLinkBtn);
            _confirmBody.Children.Add(_detailsLinkBtn);
        }
    }

    private void BuildConsentBody()
    {
        var tag = new TextBlock
        {
            Text = Strings.Tr("CONEXÃO LIMITADA OU DESCONHECIDA").ToUpperInvariant(),
            Style = ResStyle("TechLabelStyle"),
            Foreground = ResBrush("CautionBrush", Color.FromArgb(255, 0xF5, 0x9E, 0x0B)),
        };
        _consentBody.Children.Add(tag);

        _consentTitle.FontFamily = ResFont("HeadingFont");
        _consentTitle.FontWeight = FontWeights.Normal;
        _consentTitle.FontSize = 28;
        _consentTitle.LineHeight = 30;
        _consentTitle.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _consentTitle.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _consentTitle.TextWrapping = TextWrapping.Wrap;
        _consentBody.Children.Add(_consentTitle);

        _consentDesc.FontSize = 14;
        _consentDesc.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _consentDesc.TextWrapping = TextWrapping.Wrap;
        _consentBody.Children.Add(_consentDesc);

        _consentHint.FontSize = 13;
        _consentHint.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _consentHint.TextWrapping = TextWrapping.Wrap;
        _consentBody.Children.Add(_consentHint);

        var actions = new StackPanel { Spacing = 8, Margin = new Thickness(0, 8, 0, 0) };
        var row = new Grid { ColumnSpacing = 10 };
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(136) });
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        if (ResStyle("SecondaryButtonStyle") is { } secStyle) _consentCancelBtn.Style = secStyle;
        _consentCancelBtn.Height = 48;
        _consentCancelBtn.MinHeight = 48;
        _consentCancelBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _consentCancelBtn.UseSystemFocusVisuals = true;
        _consentCancelBtn.Click += (_, _) => HandleConsentCancel();
        Fluid.Feedback(_consentCancelBtn);
        Grid.SetColumn(_consentCancelBtn, 0);
        row.Children.Add(_consentCancelBtn);

        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _consentContinueBtn.Style = priStyle;
        _consentContinueBtn.Height = 48;
        _consentContinueBtn.MinHeight = 48;
        _consentContinueBtn.Padding = new Thickness(20, 0, 20, 0);
        _consentContinueBtn.FontSize = 14;
        _consentContinueBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _consentContinueBtn.UseSystemFocusVisuals = true;
        _consentContinueBtn.Click += (_, _) =>
        {
            TestConfirmed?.Invoke(new ConfirmTestResult(
                DiagnosticCheckMode.Complete,
                _overrideRegionId,
                RememberChoice: !string.IsNullOrWhiteSpace(_overrideRegionId) && _gameId is not null,
                ConsentGiven: true,
                Decision: _decision));
        };
        Fluid.Feedback(_consentContinueBtn);
        Grid.SetColumn(_consentContinueBtn, 1);
        row.Children.Add(_consentContinueBtn);
        actions.Children.Add(row);

        if (ResStyle("TextLinkButtonStyle") is { } linkStyle) _consentQuickBtn.Style = linkStyle;
        _consentQuickBtn.HorizontalAlignment = HorizontalAlignment.Center;
        _consentQuickBtn.MinHeight = 40;
        _consentQuickBtn.UseSystemFocusVisuals = true;
        _consentQuickBtn.Click += (_, _) =>
        {
            TestConfirmed?.Invoke(new ConfirmTestResult(
                DiagnosticCheckMode.Quick,
                _overrideRegionId,
                RememberChoice: !string.IsNullOrWhiteSpace(_overrideRegionId) && _gameId is not null,
                ConsentGiven: false,
                Decision: _decision));
        };
        Fluid.Feedback(_consentQuickBtn);
        actions.Children.Add(_consentQuickBtn);

        _consentBody.Children.Add(actions);
    }

    private static void ConfigureSegmentButton(Button button)
    {
        button.Height = 44;
        button.MinHeight = 44;
        button.Padding = new Thickness(12, 0, 12, 0);
        button.CornerRadius = new CornerRadius(8);
        button.BorderThickness = new Thickness(0);
        button.HorizontalAlignment = HorizontalAlignment.Stretch;
        button.FontFamily = ResFont("BodySemiBoldFont");
        button.FontWeight = FontWeights.Normal;
        button.FontSize = 13;
        button.UseSystemFocusVisuals = true;
    }

    private void LocalizeUI()
    {
        _completeModeBtn.Content = Strings.Tr("Completo · até 35 s");
        _quickModeBtn.Content = Strings.Tr("Rápido · 20 s");
        _changeServerBtn.Content = Strings.Tr("Mudar");
        _cancelBtn.Content = Strings.Tr("Cancelar");
        _testBtn.Content = Strings.Tr("TESTAR");
        _detailsLinkBtn.Content = Strings.Tr("Ver página do jogo");
        _estimateNote.Text = Strings.Tr("Estimativa regional medida pelo PC");

        AutomationProperties.SetName(_changeServerBtn, Strings.Tr("Mudar servidor"));
        AutomationProperties.SetName(_cancelBtn, Strings.Tr("Cancelar"));
        AutomationProperties.SetName(_testBtn, Strings.Format("Testar {0}", _gameTitle));
        AutomationProperties.SetName(_detailsLinkBtn, Strings.Format("Ver página de {0}", _gameTitle));

        _consentTitle.Text = Strings.Tr("Uso de dados");
        _consentDesc.Text = Strings.Tr("O teste completo usa até 50 MB para testar a conexão sob carga. Deseja continuar?");
        _consentHint.Text = Strings.Tr("No Teste Rápido (20 s) não há download de carga.");
        _consentCancelBtn.Content = Strings.Tr("Cancelar");
        _consentContinueBtn.Content = Strings.Tr("Continuar");
        _consentQuickBtn.Content = Strings.Tr("Usar Teste Rápido (20 s)");

        AutomationProperties.SetName(_consentCancelBtn, Strings.Tr("Cancelar"));
        AutomationProperties.SetName(_consentContinueBtn, Strings.Tr("Continuar"));
        AutomationProperties.SetName(_consentQuickBtn, Strings.Tr("Usar Teste Rápido (20 s)"));

        UpdateSubtitle();
        UpdateServerText();
    }

    private async void OnLoaded(object sender, RoutedEventArgs e)
    {
        Loaded -= OnLoaded;
        if (_consentModeOnly)
        {
            _consentContinueBtn.Focus(FocusState.Programmatic);
            return;
        }

        _testBtn.Focus(FocusState.Programmatic);
        await LoadMetadataAsync();
    }

    private async Task LoadMetadataAsync()
    {
        _serverValueText.Text = _decision is null ? Strings.Tr("Carregando…") : DiagnosticFlowLogic.ServerSummaryText(_decision, _overrideRegionId);
        _errorText.Visibility = Visibility.Collapsed;

        var settingsTask = LoadDefaultModeAsync();
        var contextTask = LoadGameContextAsync();
        var regionTask = _decision is null ? LoadDecisionAsync() : Task.CompletedTask;

        await Task.WhenAll(settingsTask, contextTask, regionTask);
        if (_disposed) return;

        UpdateModeButtons();
        UpdateCover();
        UpdateSubtitle();
        UpdateServerText();
    }

    private async Task LoadDefaultModeAsync()
    {
        try
        {
            var settings = await _client.GetSettingsAsync();
            if (!_disposed && _overrideRegionId is null && _decision is null)
            {
                _selectedMode = DiagnosticFlowLogic.ParseMode(settings.DefaultCheckMode);
            }
        }
        catch
        {
            // Mantém o padrão atual.
        }
    }

    private async Task LoadGameContextAsync()
    {
        if (_gameId is null) return;

        try
        {
            var libTask = LibraryPageServices.Bridge.GetSnapshotAsync();
            var catTask = CatalogPageServices.Bridge.SearchAsync(_gameTitle, offset: 0, limit: 20);
            await Task.WhenAll(libTask, catTask);

            var libMatch = libTask.Result.Games.FirstOrDefault(g =>
                string.Equals(g.DiagnosticGameId, _gameId, StringComparison.OrdinalIgnoreCase)
                || string.Equals(g.Title, _gameTitle, StringComparison.OrdinalIgnoreCase));
            var catMatch = catTask.Result.Games.FirstOrDefault(g =>
                string.Equals(g.Id, _gameId, StringComparison.OrdinalIgnoreCase));

            _isInstalled = libMatch?.IsInstalled ?? false;
            _isEstimate = catMatch is not null ? !catMatch.IsPcNative : (libMatch?.IsEstimate ?? false);

            var igdbCover = Artwork.FirstExisting(catMatch?.CoverPath);
            if (igdbCover is not null)
            {
                _coverPath = igdbCover;
                _hasIgdbCover = true;
            }
            else
            {
                _coverPath = Artwork.FirstExisting(libMatch?.CoverArtworkPath);
                _hasIgdbCover = _coverPath is not null && string.Equals(libMatch?.CoverCredit, "IGDB", StringComparison.OrdinalIgnoreCase);
            }
        }
        catch
        {
            // Contexto opcional: mantém título e miniatura neutra.
        }
    }

    private async Task LoadDecisionAsync()
    {
        try
        {
            _decision = await _client.DecideRegionAsync(_gameId);
            if (!_disposed)
            {
                _errorText.Visibility = Visibility.Collapsed;
                _testBtn.IsEnabled = true;
            }
        }
        catch (DiagnosticEngineException ex)
        {
            if (!_disposed)
            {
                _errorText.Text = ex.Message;
                _errorText.Visibility = Visibility.Visible;
            }
        }
        catch
        {
            if (!_disposed)
            {
                _errorText.Text = Strings.Tr("Não foi possível consultar os servidores agora.");
                _errorText.Visibility = Visibility.Visible;
            }
        }
    }

    private void SelectMode(DiagnosticCheckMode mode)
    {
        _selectedMode = mode;
        UpdateModeButtons();
    }

    private void UpdateModeButtons()
    {
        var activeBg = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var activeFg = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        var idleBg = new SolidColorBrush(Colors.Transparent);
        var idleFg = ResBrush("TextPrimaryBrush", Colors.White);

        var isComplete = _selectedMode == DiagnosticCheckMode.Complete;
        _completeModeBtn.Background = isComplete ? activeBg : idleBg;
        _completeModeBtn.Foreground = isComplete ? activeFg : idleFg;
        _quickModeBtn.Background = !isComplete ? activeBg : idleBg;
        _quickModeBtn.Foreground = !isComplete ? activeFg : idleFg;

        AutomationProperties.SetItemStatus(_completeModeBtn, isComplete ? Strings.Tr("Selecionado") : string.Empty);
        AutomationProperties.SetItemStatus(_quickModeBtn, !isComplete ? Strings.Tr("Selecionado") : string.Empty);
    }

    private void UpdateCover()
    {
        _coverHost.Children.Clear();
        _coverHost.Children.Add(GameCoverFactory.CreateThumbnailBox(92, 122, _coverPath, _gameTitle, 184));
        _igdbCredit.Visibility = _hasIgdbCover ? Visibility.Visible : Visibility.Collapsed;
    }

    private void UpdateSubtitle()
    {
        var env = _client.EnvironmentMonitor.Current;
        _subtitleText.Text = DiagnosticFlowLogic.ConnectionSubtitle(_isInstalled, _gameId is not null, env.TransportType, isEstimate: false);
        _estimateNote.Visibility = _isEstimate ? Visibility.Visible : Visibility.Collapsed;
    }

    private void UpdateServerText()
    {
        _serverValueText.Text = DiagnosticFlowLogic.ServerSummaryText(_decision, _overrideRegionId);
    }

    private void HandleTestClick()
    {
        if (_decision is { Ask: true } && string.IsNullOrWhiteSpace(_overrideRegionId))
        {
            ChangeServerRequested?.Invoke(_selectedMode, _decision, _overrideRegionId);
            return;
        }

        var env = _client.EnvironmentMonitor.Current;
        if (DiagnosticFlowLogic.RequiresMeteredConsent(_selectedMode, env))
        {
            ShowConsentStep();
            return;
        }

        TestConfirmed?.Invoke(new ConfirmTestResult(
            _selectedMode,
            _overrideRegionId,
            RememberChoice: !string.IsNullOrWhiteSpace(_overrideRegionId) && _gameId is not null,
            ConsentGiven: false,
            Decision: _decision));
    }

    private void ShowConsentStep()
    {
        _confirmBody.Visibility = Visibility.Collapsed;
        _consentBody.Visibility = Visibility.Visible;
        _consentContinueBtn.Focus(FocusState.Programmatic);
    }

    private void HandleConsentCancel()
    {
        if (_consentModeOnly)
        {
            Cancelled?.Invoke();
            return;
        }
        _consentBody.Visibility = Visibility.Collapsed;
        _confirmBody.Visibility = Visibility.Visible;
        _testBtn.Focus(FocusState.Programmatic);
    }

    private void HandleEscape()
    {
        if (_consentBody.Visibility == Visibility.Visible && !_consentModeOnly)
        {
            HandleConsentCancel();
            return;
        }
        Cancelled?.Invoke();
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
