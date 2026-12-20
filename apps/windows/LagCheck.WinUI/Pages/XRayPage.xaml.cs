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
using Windows.ApplicationModel.DataTransfer;
using Windows.System;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Pages;

public sealed partial class XRayPage : Page
{
    private readonly DiagnosticEngineClient _client;
    private readonly XRayController _controller;
    private readonly RouteMapView _internetMap = new(animate: true) { CornerRadius = new CornerRadius(12) };
    private readonly Button[] _tabButtons;

    private IReadOnlyList<XRayRegionChoice> _regionChoices = Array.Empty<XRayRegionChoice>();
    private string _selectedInternetRegionId = XRayLogic.ClosestRegionId;
    private EngineCatalogSnapshot? _catalogSnapshot;
    private ApproximateLocation? _location;
    private bool _updatingRegionCombo;
    private bool _unloaded;
    private double _internetProgressRatio;
    private double _serverProgressRatio;
    private double _localProgressRatio;
    private bool _internetMapConverged;
    private string? _internetMapRegionId;
    private string _localCopyReportText = string.Empty;

    public XRayPage()
    {
        InitializeComponent();
        _client = WinUiEngineComposition.Client;
        _controller = new XRayController(new EngineClientXRayAdapter(_client));
        _tabButtons = [TabInternetBtn, TabServerBtn, TabLocalBtn];

        AutomationProperties.SetLandmarkType(TabSegmentedPanel, AutomationLandmarkType.Navigation);
        AutomationProperties.SetLiveSetting(SessionErrorBanner, AutomationLiveSetting.Assertive);
        AutomationProperties.SetLiveSetting(ServerValidationText, AutomationLiveSetting.Assertive);
        AutomationProperties.SetLiveSetting(InternetStatusHeadline, AutomationLiveSetting.Polite);
        AutomationProperties.SetLiveSetting(ServerStatusHeadline, AutomationLiveSetting.Polite);
        AutomationProperties.SetLiveSetting(LocalStatusHeadline, AutomationLiveSetting.Polite);

        _internetMap.SetInteractive(true);
        _internetMap.RegionClicked += OnInternetMapRegionClicked;
        InternetMapFrame.Child = _internetMap;

        InternetProgressTrack.SizeChanged += (_, _) => UpdateProgressFill(InternetProgressTrack, InternetProgressFill, _internetProgressRatio);
        ServerProgressTrack.SizeChanged += (_, _) => UpdateProgressFill(ServerProgressTrack, ServerProgressFill, _serverProgressRatio);
        LocalProgressTrack.SizeChanged += (_, _) => UpdateProgressFill(LocalProgressTrack, LocalProgressFill, _localProgressRatio);

        Fluid.Feedback(InternetMeasureBtn);
        Fluid.Feedback(InternetCancelBtn);
        Fluid.Feedback(ServerMeasureBtn);
        Fluid.Feedback(ServerCancelBtn);
        Fluid.Feedback(ServerSaveBtn);
        Fluid.Feedback(LocalMeasureBtn);
        Fluid.Feedback(LocalCancelBtn);
        Fluid.Feedback(LocalCopyBtn);

        LocalizeUI();
        UpdateTabSelection();
        UpdateLocalEnvironmentCard(_client.EnvironmentMonitor.Current);
        PopulateRegionCombo();
    }

    private async void XRayPage_Loaded(object sender, RoutedEventArgs e)
    {
        _unloaded = false;
        _client.DiagnosticsProgressChanged += OnDiagnosticsProgressChanged;
        _client.EnvironmentMonitor.NetworkChanged += OnEnvironmentNetworkChanged;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;

        UpdateResponsiveLayout(ActualWidth, ActualHeight);
        UpdateLocalEnvironmentCard(_client.EnvironmentMonitor.Current);
        Choreo.FadeSlideIn(TitleText, dy: 14, delayMs: 0);

        await Task.WhenAll(
            LoadCatalogAndLocationAsync(),
            LoadSavedServerDataAsync());
    }

    private void XRayPage_Unloaded(object sender, RoutedEventArgs e)
    {
        _unloaded = true;
        _client.DiagnosticsProgressChanged -= OnDiagnosticsProgressChanged;
        _client.EnvironmentMonitor.NetworkChanged -= OnEnvironmentNetworkChanged;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;

        if (_controller.IsRunning)
        {
            _ = _controller.CancelAsync("user_cancelled");
        }
    }

    private void XRayPage_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key != VirtualKey.Escape) return;
        if (_controller.IsRunning)
        {
            e.Handled = true;
            _ = CancelActiveSessionAsync();
        }
    }

    private void XRayPage_SizeChanged(object sender, SizeChangedEventArgs e) =>
        UpdateResponsiveLayout(e.NewSize.Width, e.NewSize.Height);

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        if (_unloaded) return;
        LocalizeUI();
        PopulateRegionCombo();
        UpdateLocalEnvironmentCard(_client.EnvironmentMonitor.Current);
        RefreshRenderedResults();
        RenderSavedTargets();
        RenderServerHistory();
    });

    private void OnEnvironmentNetworkChanged(object? sender, NetworkEnvironmentSnapshot snapshot) =>
        DispatcherQueue.TryEnqueue(() =>
        {
            if (_unloaded) return;
            UpdateLocalEnvironmentCard(snapshot);
        });

    private void OnDiagnosticsProgressChanged(object? sender, DiagnosticsProgress progress) =>
        DispatcherQueue.TryEnqueue(() =>
        {
            if (_unloaded || !_controller.IsRunning) return;
            _controller.RecordProgressSample(progress);
            ApplyProgressToUi(progress);
        });

    private async Task LoadCatalogAndLocationAsync()
    {
        try
        {
            var catTask = _client.GetCatalogSnapshotV2Async(0, 600);
            var locTask = LoadApproximateLocationAsync();
            await Task.WhenAll(catTask, locTask);
            if (_unloaded) return;
            _catalogSnapshot = catTask.Result;
            PopulateRegionCombo();
        }
        catch
        {
            if (!_unloaded) PopulateRegionCombo();
        }
    }

    private async Task LoadApproximateLocationAsync()
    {
        try
        {
            var loc = await _client.GetApproximateLocationAsync();
            if (loc is { Enabled: true, HasCoordinates: false })
            {
                loc = await _client.RefreshApproximateLocationAsync();
            }
            if (_unloaded) return;
            _location = loc;
            ApplyMapLocation(loc);
        }
        catch
        {
            _location = null;
        }
    }

    private async Task LoadSavedServerDataAsync()
    {
        try
        {
            await _controller.LoadSavedDataAsync();
            if (_unloaded) return;
            RenderSavedTargets();
            RenderServerHistory();
        }
        catch
        {
            if (!_unloaded)
            {
                RenderSavedTargets();
                RenderServerHistory();
            }
        }
    }

    // ------------------------------------------------------------------ localização e abas

    private void LocalizeUI()
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        TitleText.Text = Strings.Tr("RAIO-X DA CONEXÃO").ToUpper(culture);

        AutomationProperties.SetName(TabSegmentedPanel, Strings.Tr("Abas do Raio-X"));
        TabInternetLabel.Text = Strings.Tr("Internet");
        TabServerLabel.Text = Strings.Tr("Servidor");
        TabLocalLabel.Text = Strings.Tr("Minha rede");
        AutomationProperties.SetName(TabInternetBtn, Strings.Tr("Internet"));
        AutomationProperties.SetName(TabServerBtn, Strings.Tr("Servidor"));
        AutomationProperties.SetName(TabLocalBtn, Strings.Tr("Minha rede"));

        // Internet
        AutomationProperties.SetName(InternetRegionCombo, Strings.Tr("Selecionar região"));
        InternetMeasureBtn.Content = _controller.LastInternetResult is null ? Strings.Tr("MEDIR") : Strings.Tr("MEDIR DE NOVO");
        AutomationProperties.SetName(InternetMeasureBtn, InternetMeasureBtn.Content?.ToString() ?? Strings.Tr("MEDIR"));
        InternetCancelBtn.Content = Strings.Tr("Cancelar · Esc");
        AutomationProperties.SetName(InternetCancelBtn, Strings.Tr("Cancelar"));
        InternetEmptyText.Text = Strings.Tr("Escolha uma região ou deixe em Mais próxima (automático) e clique em MEDIR para medir a latência UDP até a infraestrutura de referência.");
        InternetComparisonHeader.Text = Strings.Tr("RESPOSTAS MEDIDAS NESTA SESSÃO").ToUpper(culture);
        InternetDisclaimerText.Text = Strings.Tr("Leitura sem nota e sem veredito de ranked. Não mede velocidade em Mbps.");

        // Servidor
        ServerHostBox.PlaceholderText = Strings.Tr("Endereço do servidor (IP ou domínio)");
        ServerPortBox.PlaceholderText = Strings.Tr("Porta");
        ServerLabelBox.PlaceholderText = Strings.Tr("Apelido (opcional)");
        AutomationProperties.SetName(ServerHostBox, Strings.Tr("Endereço do servidor (IP ou domínio)"));
        AutomationProperties.SetName(ServerPortBox, Strings.Tr("Porta"));
        AutomationProperties.SetName(ServerLabelBox, Strings.Tr("Apelido (opcional)"));

        ServerMeasureBtn.Content = Strings.Tr("MEDIR");
        AutomationProperties.SetName(ServerMeasureBtn, Strings.Tr("MEDIR"));
        ServerCancelBtn.Content = Strings.Tr("Cancelar · Esc");
        AutomationProperties.SetName(ServerCancelBtn, Strings.Tr("Cancelar"));
        ServerSaveBtn.Content = Strings.Tr("Salvar");
        AutomationProperties.SetName(ServerSaveBtn, Strings.Tr("Salvar servidor"));

        ServerEmptyText.Text = Strings.Tr("Informe o endereço e a porta do servidor (ex.: 27015) e clique em MEDIR. O app testa UDP (Steam A2S) primeiro e usa TCP se não houver resposta UDP.");
        ServerEmptyHint.Text = Strings.Tr("O protocolo usado, os IPs resolvidos e o motivo aparecem sempre no resultado.");
        ServerUsedIpLabel.Text = Strings.Tr("IP USADO").ToUpper(culture);
        ServerResolvedIpsLabel.Text = Strings.Tr("IPS RESOLVIDOS").ToUpper(culture);
        ServerTransportLabel.Text = Strings.Tr("CONEXÃO").ToUpper(culture);
        ServerResponseCountLabel.Text = Strings.Tr("Respostas").ToUpper(culture);
        ServerDisclaimerText.Text = Strings.Tr("Leitura direta até o destino informado. Sem nota, sem veredito e sem acusar roteador ou operadora.");

        ServerSavedHeader.Text = Strings.Tr("SEUS SERVIDORES").ToUpper(culture);
        ServerSavedEmptyText.Text = Strings.Tr("Nenhum servidor salvo ainda.");
        ServerHistoryHeader.Text = Strings.Tr("HISTÓRICO DO RAIO-X").ToUpper(culture);
        ServerHistoryClearBtn.Content = Strings.Tr("Limpar");
        AutomationProperties.SetName(ServerHistoryClearBtn, Strings.Tr("Limpar"));
        ServerHistoryEmptyText.Text = Strings.Tr("Nenhum teste de servidor registrado ainda.");

        // Minha rede
        LocalEnvEyebrow.Text = Strings.Tr("REDE OBSERVADA NESTE PC").ToUpper(culture);
        LocalMeasureBtn.Content = _controller.LastLocalResult is null ? Strings.Tr("MEDIR REDE LOCAL") : Strings.Tr("LER DE NOVO");
        AutomationProperties.SetName(LocalMeasureBtn, LocalMeasureBtn.Content?.ToString() ?? Strings.Tr("MEDIR REDE LOCAL"));
        LocalCancelBtn.Content = Strings.Tr("Cancelar · Esc");
        AutomationProperties.SetName(LocalCancelBtn, Strings.Tr("Cancelar"));
        LocalCopyBtn.Content = Strings.Tr("Copiar relatório");
        AutomationProperties.SetName(LocalCopyBtn, Strings.Tr("Copiar relatório"));
        LocalDisclaimerText.Text = Strings.Tr("Leitura observacional entre este PC e o gateway via DNS (UDP/53). Não mede Wi-Fi, sinal, NAT ou rota até o jogo.");

        LocalWhatMeasuredHeader.Text = Strings.Tr("O QUE É LIDO AQUI").ToUpper(culture);
        LocalWhatMeasured1.Text = Strings.Tr("Tipo de conexão observada pelo Windows (cabo, Wi-Fi, rede móvel ou desconhecida), IP local e gateway IPv4.");
        LocalWhatMeasured2.Text = Strings.Tr("Quando há cabo ou Wi-Fi com gateway IPv4 válido, envia 5 consultas DNS (UDP/53) até o gateway.");
        LocalWhatNotMeasuredHeader.Text = Strings.Tr("O QUE NÃO É MEDIDO").ToUpper(culture);
        LocalWhatNotMeasured1.Text = Strings.Tr("Não mede sinal, banda ou canal Wi-Fi, velocidade da porta de rede, NAT/CGNAT ou rota até o jogo.");
        LocalWhatNotMeasured2.Text = Strings.Tr("Ausência de resposta do gateway nunca é tratada como defeito do roteador.");
    }

    private void TabButton_Click(object sender, RoutedEventArgs e)
    {
        if (sender is not Button { Tag: string tag }) return;
        if (!Enum.TryParse<XRayTab>(tag, out var targetTab)) return;
        if (!_controller.TrySelectTab(targetTab)) return;
        ClearSessionBanner();
        UpdateTabSelection();
    }

    private void TabButton_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (sender is not Button current) return;
        var index = Array.IndexOf(_tabButtons, current);
        if (index < 0) return;

        int? nextIndex = e.Key switch
        {
            VirtualKey.Right => (index + 1) % _tabButtons.Length,
            VirtualKey.Left => (index - 1 + _tabButtons.Length) % _tabButtons.Length,
            VirtualKey.Home => 0,
            VirtualKey.End => _tabButtons.Length - 1,
            _ => null,
        };

        if (nextIndex is { } target)
        {
            _tabButtons[target].Focus(FocusState.Keyboard);
            e.Handled = true;
        }
    }

    private void UpdateTabSelection()
    {
        var active = _controller.ActiveTab;
        InternetPanel.Visibility = active == XRayTab.Internet ? Visibility.Visible : Visibility.Collapsed;
        ServerPanel.Visibility = active == XRayTab.Server ? Visibility.Visible : Visibility.Collapsed;
        LocalPanel.Visibility = active == XRayTab.Local ? Visibility.Visible : Visibility.Collapsed;

        var panelBrush = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var transparentBrush = new SolidColorBrush(Colors.Transparent);
        var activeFg = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        var normalFg = ResBrush("TextPrimaryBrush", Colors.White);

        var tabs = new (Button Btn, TextBlock Label, XRayTab Tab)[]
        {
            (TabInternetBtn, TabInternetLabel, XRayTab.Internet),
            (TabServerBtn, TabServerLabel, XRayTab.Server),
            (TabLocalBtn, TabLocalLabel, XRayTab.Local),
        };

        foreach (var (btn, label, tab) in tabs)
        {
            var isSelected = tab == active;
            btn.Background = isSelected ? panelBrush : transparentBrush;
            label.Foreground = isSelected ? activeFg : normalFg;
            AutomationProperties.SetItemStatus(btn, isSelected ? Strings.Tr("Selecionado") : string.Empty);
        }
    }

    // ------------------------------------------------------------------ Aba 1: Internet

    private void PopulateRegionCombo()
    {
        _updatingRegionCombo = true;
        try
        {
            _regionChoices = XRayLogic.BuildRegionChoices(_catalogSnapshot);
            InternetRegionCombo.ItemsSource = _regionChoices.Select(r => r.Label).ToArray();
            var idx = 0;
            for (var i = 0; i < _regionChoices.Count; i++)
            {
                if (string.Equals(_regionChoices[i].Id, _selectedInternetRegionId, StringComparison.OrdinalIgnoreCase))
                {
                    idx = i;
                    break;
                }
            }
            InternetRegionCombo.SelectedIndex = idx;
            _selectedInternetRegionId = _regionChoices[idx].Id;
        }
        finally
        {
            _updatingRegionCombo = false;
        }
    }

    private void InternetRegionCombo_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_updatingRegionCombo) return;
        var idx = InternetRegionCombo.SelectedIndex;
        if (idx < 0 || idx >= _regionChoices.Count) return;
        _selectedInternetRegionId = _regionChoices[idx].Id;
        SyncInternetMapToSelection();
    }

    private void OnInternetMapRegionClicked(object? sender, string regionId)
    {
        if (_controller.IsRunning) return;
        for (var i = 0; i < _regionChoices.Count; i++)
        {
            if (string.Equals(_regionChoices[i].Id, regionId, StringComparison.OrdinalIgnoreCase))
            {
                _selectedInternetRegionId = _regionChoices[i].Id;
                _updatingRegionCombo = true;
                InternetRegionCombo.SelectedIndex = i;
                _updatingRegionCombo = false;
                SyncInternetMapToSelection();
                break;
            }
        }
    }

    private void SyncInternetMapToSelection()
    {
        ApplyMapLocation(_location);
        if (string.Equals(_selectedInternetRegionId, XRayLogic.ClosestRegionId, StringComparison.OrdinalIgnoreCase))
        {
            if (_controller.LastInternetResult is { RegionId: { } measuredId } latest)
            {
                _internetMap.SelectRegion(measuredId, latest.Reading.P50Ms);
            }
            else
            {
                _internetMap.Reset();
            }
            return;
        }

        double? knownMs = _controller.InternetResultsByRegion.TryGetValue(_selectedInternetRegionId, out var existing)
            ? existing.Reading.P50Ms
            : null;
        _internetMap.SelectRegion(_selectedInternetRegionId, knownMs);
    }

    private void ApplyMapLocation(ApproximateLocation? loc)
    {
        if (loc is { Enabled: true, HasCoordinates: true })
        {
            _internetMap.SetUser(loc.Latitude, loc.Longitude, loc.City);
        }
        else
        {
            _internetMap.SetUser(null, null, null);
        }
    }

    private async void InternetMeasureBtn_Click(object sender, RoutedEventArgs e)
    {
        if (_controller.IsRunning)
        {
            ShowSessionError(Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra."), isSessionActive: true);
            return;
        }

        ClearSessionBanner();
        _internetMapConverged = false;
        _internetMapRegionId = null;
        _internetProgressRatio = 0;
        UpdateProgressFill(InternetProgressTrack, InternetProgressFill, 0);
        InternetProgressPing.Text = "—";
        InternetProgressStage.Text = XRayLogic.FormatStageText("internet",
            string.Equals(_selectedInternetRegionId, XRayLogic.ClosestRegionId, StringComparison.OrdinalIgnoreCase)
                ? "selecting_region"
                : "probing_gamelift");
        InternetProgressCount.Text = string.Empty;

        ApplyMapLocation(_location);
        _internetMap.Reset();
        if (string.Equals(_selectedInternetRegionId, XRayLogic.ClosestRegionId, StringComparison.OrdinalIgnoreCase))
        {
            _internetMap.BeginDiscovery();
        }
        else
        {
            _internetMapConverged = true;
            _internetMapRegionId = _selectedInternetRegionId;
            _internetMap.Converge(_selectedInternetRegionId);
        }

        SetRunningUiState(true, XRayTab.Internet);
        var ok = await _controller.StartInternetAsync(_selectedInternetRegionId);
        if (_unloaded) return;
        SetRunningUiState(false, XRayTab.Internet);

        if (ok && _controller.LastInternetResult is { } result)
        {
            RenderInternetResult(result);
            InternetMeasureBtn.Content = Strings.Tr("MEDIR DE NOVO");
            AutomationProperties.SetName(InternetMeasureBtn, Strings.Tr("MEDIR DE NOVO"));
        }
        else
        {
            SyncInternetMapToSelection();
            if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
            {
                ShowSessionError(_controller.LastErrorMessage!, _controller.LastErrorWasSessionActive, _controller.LastCancelReason);
            }
        }
    }

    private void RenderInternetResult(DiagnosticsResult result)
    {
        var model = XRayLogic.BuildInternetResult(result, _controller.InternetResultsByRegion, _controller.LastInternetLiveSeries);
        InternetEmptyText.Visibility = Visibility.Collapsed;
        InternetResultBody.Visibility = Visibility.Visible;

        InternetProtocolBadge.Text = Strings.Format("PROTOCOLO MEDIDO: {0}", model.ProtocolLabel).ToUpper(CultureInfo.CurrentCulture);
        InternetTransportBadge.Text = model.ObservedTransportLabel.ToUpper(CultureInfo.CurrentCulture);

        var verdictTone = ToVerdictTone(model.Tone);
        InternetStatusMarkerHost.Child = Verdicts.Marker(verdictTone, 14);
        InternetStatusHeadline.Text = model.Headline;
        InternetStatusHeadline.Foreground = model.Tone == XRayStatusTone.Neutral
            ? ResBrush("TextPrimaryBrush", Colors.White)
            : new SolidColorBrush(Verdicts.ColorOf(verdictTone));
        InternetStatusSubtitle.Text = model.Subtitle;

        RenderMetricItems(InternetMetricsWrap, model.Metrics);

        if (model.LiveSeries.Count >= 2)
        {
            InternetSeriesHost.Child = DiagnosticResultView.CreateLatencySparkline(model.LiveSeries, Verdicts.ColorOf(verdictTone));
            InternetSeriesHost.Visibility = Visibility.Visible;
        }
        else
        {
            InternetSeriesHost.Child = null;
            InternetSeriesHost.Visibility = Visibility.Collapsed;
        }

        InternetResponseCount.Text = model.ResponseCountText;
        RenderInternetComparisonBars(model.ComparisonBars);

        if (!string.IsNullOrWhiteSpace(model.RegionId))
        {
            _internetMap.SelectRegion(model.RegionId, model.RoutePingMs);
        }
        AnnounceForNarrator(InternetStatusHeadline, $"{model.Headline}. {model.Subtitle}");
    }

    private void RenderInternetComparisonBars(IReadOnlyList<XRayInternetRegionBar> bars)
    {
        InternetComparisonList.Children.Clear();
        if (bars.Count == 0)
        {
            InternetComparisonCard.Visibility = Visibility.Collapsed;
            return;
        }

        InternetComparisonCard.Visibility = Visibility.Visible;
        var culture = LocalizationService.Instance.EffectiveCulture;
        var panelBrush = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var barBrush = ResBrush("PurpleBrush", Color.FromArgb(255, 0x7C, 0x3A, 0xED));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        foreach (var bar in bars)
        {
            var row = new Grid { ColumnSpacing = 12 };
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(140) });
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(86) });

            row.Children.Add(new TextBlock
            {
                Text = bar.RegionLabel,
                FontFamily = bar.IsLatest ? ResFont("BodySemiBoldFont") : ResFont("BodyFont"),
                FontSize = 14,
                Foreground = priBrush,
                TextTrimming = TextTrimming.CharacterEllipsis,
                VerticalAlignment = VerticalAlignment.Center,
            });

            var track = new Grid
            {
                Height = 6,
                CornerRadius = new CornerRadius(3),
                Background = panelBrush,
                VerticalAlignment = VerticalAlignment.Center,
            };
            var fill = new Border
            {
                Height = 6,
                CornerRadius = new CornerRadius(3),
                HorizontalAlignment = HorizontalAlignment.Left,
                Background = barBrush,
                Width = 0,
            };
            var ratio = bar.FillRatio;
            track.SizeChanged += (_, _) => fill.Width = Math.Max(0, track.ActualWidth * ratio);
            track.Children.Add(fill);
            Grid.SetColumn(track, 1);
            row.Children.Add(track);

            var valueLabel = bar.P50Ms is { } p50
                ? $"{p50.ToString("0.#", culture)} ms"
                : bar.Status == XRayOutcomeStatus.NoResponse
                    ? Strings.Tr("Sem resposta")
                    : bar.Status == XRayOutcomeStatus.Inconclusive
                        ? Strings.Tr("Inconclusivo")
                        : Strings.Tr("Não observável");
            var valText = new TextBlock
            {
                Text = valueLabel,
                FontFamily = ResFont("MetricFont"),
                FontSize = 13,
                Foreground = bar.P50Ms.HasValue ? priBrush : secBrush,
                HorizontalAlignment = HorizontalAlignment.Right,
                VerticalAlignment = VerticalAlignment.Center,
            };
            Grid.SetColumn(valText, 2);
            row.Children.Add(valText);

            InternetComparisonList.Children.Add(row);
        }
    }

    // ------------------------------------------------------------------ Aba 2: Servidor

    private void ServerInput_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key == VirtualKey.Enter && !_controller.IsRunning)
        {
            e.Handled = true;
            _ = RunServerMeasurementAsync();
        }
    }

    private async void ServerMeasureBtn_Click(object sender, RoutedEventArgs e) =>
        await RunServerMeasurementAsync();

    private async Task RunServerMeasurementAsync()
    {
        if (_controller.IsRunning)
        {
            ShowSessionError(Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra."), isSessionActive: true);
            return;
        }

        ClearSessionBanner();
        var validation = XRayLogic.ValidateServerInput(ServerHostBox.Text, ServerPortBox.Text);
        if (!validation.IsValid)
        {
            ShowServerValidation(validation.ErrorMessage!);
            return;
        }
        HideServerValidation();

        _serverProgressRatio = 0;
        UpdateProgressFill(ServerProgressTrack, ServerProgressFill, 0);
        ServerProgressPing.Text = "—";
        ServerProgressStage.Text = XRayLogic.FormatStageText("server", "resolving_dns");
        ServerProgressCount.Text = string.Empty;
        ServerProgressIpsPanel.Children.Clear();

        SetRunningUiState(true, XRayTab.Server);
        var ok = await _controller.StartServerAsync(ServerHostBox.Text, ServerPortBox.Text);
        if (_unloaded) return;
        SetRunningUiState(false, XRayTab.Server);

        if (ok && _controller.LastServerResult is { } result)
        {
            RenderServerResult(result, _controller.LastServerLiveSeries);
            RenderServerHistory();
        }
        else if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
        {
            ShowSessionError(_controller.LastErrorMessage!, _controller.LastErrorWasSessionActive, _controller.LastCancelReason);
        }
    }

    private async void ServerSaveBtn_Click(object sender, RoutedEventArgs e)
    {
        ClearSessionBanner();
        var validation = XRayLogic.ValidateServerInput(ServerHostBox.Text, ServerPortBox.Text);
        if (!validation.IsValid)
        {
            ShowServerValidation(validation.ErrorMessage!);
            return;
        }
        HideServerValidation();

        var saved = await _controller.SaveTargetAsync(ServerHostBox.Text, ServerPortBox.Text, ServerLabelBox.Text);
        if (_unloaded) return;
        if (saved)
        {
            RenderSavedTargets();
            ShellChrome.Shell?.ShowToast(Strings.Tr("Servidor salvo."));
        }
        else if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
        {
            ShowServerValidation(_controller.LastErrorMessage!);
        }
    }

    private async void ServerHistoryClearBtn_Click(object sender, RoutedEventArgs e)
    {
        if (XamlRoot is null || _controller.History.Count == 0) return;

        var dialog = new ContentDialog
        {
            XamlRoot = XamlRoot,
            Title = Strings.Tr("Apagar histórico do Raio-X?"),
            Content = Strings.Tr("Todos os registros de servidores salvos no histórico do Raio-X serão removidos."),
            PrimaryButtonText = Strings.Tr("Apagar"),
            CloseButtonText = Strings.Tr("Cancelar"),
            DefaultButton = ContentDialogButton.Close,
        };

        if (await dialog.ShowAsync() != ContentDialogResult.Primary)
        {
            return;
        }

        var cleared = await _controller.ClearHistoryAsync();
        if (_unloaded) return;
        if (cleared)
        {
            RenderServerHistory();
            ShellChrome.Shell?.ShowToast(Strings.Tr("Histórico do Raio-X apagado."));
        }
        else if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
        {
            ShowSessionError(_controller.LastErrorMessage!, isSessionActive: false);
        }
    }

    private void RenderServerResult(DiagnosticsResult result, IReadOnlyList<double> liveSeries)
    {
        var model = XRayLogic.BuildServerResult(result, liveSeries);
        ServerEmptyPanel.Visibility = Visibility.Collapsed;
        ServerResultBody.Visibility = Visibility.Visible;

        ServerProtocolLabel.Text = Strings.Format("PROTOCOLO MEDIDO: {0}", model.ProtocolLabel).ToUpper(CultureInfo.CurrentCulture);
        ServerTargetText.Text = model.TargetDisplay;

        var verdictTone = ToVerdictTone(model.Tone);
        ServerStatusMarkerHost.Child = Verdicts.Marker(verdictTone, 14);
        ServerStatusHeadline.Text = model.Headline;
        ServerStatusHeadline.Foreground = model.Tone == XRayStatusTone.Neutral
            ? ResBrush("TextPrimaryBrush", Colors.White)
            : new SolidColorBrush(Verdicts.ColorOf(verdictTone));
        ServerStatusSubtitle.Text = model.Subtitle;

        if (model.IsTcpFallback && !string.IsNullOrWhiteSpace(model.TcpFallbackNotice))
        {
            ServerTcpNoticeText.Text = model.TcpFallbackNotice;
            ServerTcpNoticeBanner.Visibility = Visibility.Visible;
        }
        else
        {
            ServerTcpNoticeBanner.Visibility = Visibility.Collapsed;
        }

        if (model.TcpAbortedAfter5Failures && !string.IsNullOrWhiteSpace(model.TcpAbortedNotice))
        {
            ServerAbortedText.Text = model.TcpAbortedNotice;
            ServerAbortedBanner.Visibility = Visibility.Visible;
        }
        else
        {
            ServerAbortedBanner.Visibility = Visibility.Collapsed;
        }

        RenderMetricItems(ServerMetricsWrap, model.Metrics);

        if (model.LiveSeries.Count >= 2)
        {
            ServerSeriesHost.Child = DiagnosticResultView.CreateLatencySparkline(model.LiveSeries, Verdicts.ColorOf(verdictTone));
            ServerSeriesHost.Visibility = Visibility.Visible;
        }
        else
        {
            ServerSeriesHost.Child = null;
            ServerSeriesHost.Visibility = Visibility.Collapsed;
        }

        ServerUsedIpValue.Text = model.UsedIpText;
        RenderIpChips(ServerResolvedIpsPanel, model.ResolvedIpLabels);
        ServerTransportValue.Text = model.ObservedTransportLabel;
        ServerResponseCountValue.Text = model.ResponseCountText;

        AnnounceForNarrator(ServerStatusHeadline, $"{model.Headline}. {model.Subtitle}");
    }

    private void RenderIpChips(Panel host, IReadOnlyList<string> labels)
    {
        host.Children.Clear();
        if (labels.Count == 0)
        {
            host.Children.Add(new TextBlock
            {
                Text = "—",
                FontFamily = ResFont("MetricFont"),
                FontSize = 13,
                Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0)),
            });
            return;
        }

        var panelBrush = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        foreach (var label in labels)
        {
            host.Children.Add(new Border
            {
                Background = panelBrush,
                CornerRadius = new CornerRadius(8),
                Padding = new Thickness(10, 4, 10, 4),
                Child = new TextBlock
                {
                    Text = label,
                    FontFamily = ResFont("MetricFont"),
                    FontSize = 12,
                    Foreground = priBrush,
                },
            });
        }
    }

    private void RenderSavedTargets()
    {
        ServerSavedList.Children.Clear();
        var targets = _controller.SavedTargets;
        ServerSavedEmptyText.Visibility = targets.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        if (targets.Count == 0) return;

        var surfaceBrush = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var coralBrush = ResBrush("CoralBrush", Color.FromArgb(255, 0xFF, 0x5A, 0x36));

        foreach (var target in targets)
        {
            var captured = target;
            var rowGrid = new Grid
            {
                Background = surfaceBrush,
                CornerRadius = new CornerRadius(12),
                Padding = new Thickness(12, 8, 8, 8),
                ColumnSpacing = 8,
            };
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            var title = !string.IsNullOrWhiteSpace(captured.Label) ? captured.Label! : captured.TargetKey;
            var infoStack = new StackPanel { Spacing = 2, HorizontalAlignment = HorizontalAlignment.Left };
            infoStack.Children.Add(new TextBlock
            {
                Text = title,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontSize = 14,
                Foreground = priBrush,
                TextTrimming = TextTrimming.CharacterEllipsis,
            });
            infoStack.Children.Add(new TextBlock
            {
                Text = captured.TargetKey,
                FontFamily = ResFont("MetricFont"),
                FontSize = 12,
                Foreground = secBrush,
                TextTrimming = TextTrimming.CharacterEllipsis,
            });

            var selectBtn = new Button
            {
                Background = new SolidColorBrush(Colors.Transparent),
                BorderThickness = new Thickness(0),
                Padding = new Thickness(6, 4, 6, 4),
                MinHeight = 44,
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Left,
                UseSystemFocusVisuals = true,
                Content = infoStack,
            };
            AutomationProperties.SetName(selectBtn, Strings.Format("Usar {0}", title));
            selectBtn.Click += (_, _) =>
            {
                if (_controller.IsRunning) return;
                ServerHostBox.Text = captured.Host;
                ServerPortBox.Text = captured.Port.ToString(CultureInfo.InvariantCulture);
                ServerLabelBox.Text = captured.Label ?? string.Empty;
                HideServerValidation();
            };

            var removeBtn = new Button
            {
                Content = Strings.Tr("Remover"),
                MinHeight = 40,
                Height = 40,
                Padding = new Thickness(12, 0, 12, 0),
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Colors.Transparent),
                Foreground = coralBrush,
                FontSize = 12,
                VerticalAlignment = VerticalAlignment.Center,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(removeBtn, Strings.Format("Remover {0}", title));
            removeBtn.Click += async (_, _) =>
            {
                var ok = await _controller.RemoveTargetAsync(captured.TargetKey);
                if (_unloaded) return;
                if (ok)
                {
                    RenderSavedTargets();
                    ShellChrome.Shell?.ShowToast(Strings.Tr("Servidor removido."));
                }
                else if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
                {
                    ShowSessionError(_controller.LastErrorMessage!, isSessionActive: false);
                }
            };
            Grid.SetColumn(removeBtn, 1);

            rowGrid.Children.Add(selectBtn);
            rowGrid.Children.Add(removeBtn);
            ServerSavedList.Children.Add(rowGrid);
        }
    }

    private void RenderServerHistory()
    {
        ServerHistoryList.Children.Clear();
        var entries = _controller.History;
        ServerHistoryClearBtn.IsEnabled = !_controller.IsRunning && entries.Count > 0;
        ServerHistoryEmptyText.Visibility = entries.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        if (entries.Count == 0) return;

        var culture = LocalizationService.Instance.EffectiveCulture;
        var surfaceBrush = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        foreach (var entry in entries.Take(15))
        {
            var captured = entry;
            var status = XRayLogic.ParseOutcomeStatus(captured.Status);
            var verdictTone = ToVerdictTone(XRayLogic.ToneForStatus(status));
            var summary = XRayLogic.FormatHistoryEntrySummary(captured, culture);

            var rowStack = new StackPanel { Spacing = 4, HorizontalAlignment = HorizontalAlignment.Stretch };
            var topLine = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
            topLine.Children.Add(Verdicts.Marker(verdictTone, 8));
            topLine.Children.Add(new TextBlock
            {
                Text = captured.TargetKey,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontSize = 13,
                Foreground = priBrush,
                TextTrimming = TextTrimming.CharacterEllipsis,
            });
            rowStack.Children.Add(topLine);
            rowStack.Children.Add(new TextBlock
            {
                Text = summary,
                FontFamily = ResFont("MetricFont"),
                FontSize = 11,
                Foreground = secBrush,
                TextWrapping = TextWrapping.Wrap,
            });

            var btn = new Button
            {
                Background = surfaceBrush,
                BorderThickness = new Thickness(0),
                CornerRadius = new CornerRadius(12),
                Padding = new Thickness(14, 10, 14, 10),
                MinHeight = 48,
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Stretch,
                UseSystemFocusVisuals = true,
                Content = rowStack,
            };
            AutomationProperties.SetName(btn, $"{captured.TargetKey}. {summary}");
            btn.Click += (_, _) =>
            {
                if (_controller.IsRunning) return;
                ServerHostBox.Text = captured.Host;
                ServerPortBox.Text = captured.Port.ToString(CultureInfo.InvariantCulture);
                HideServerValidation();
                RenderServerHistoryEntryDetails(captured);
            };
            ServerHistoryList.Children.Add(btn);
        }
    }

    private void RenderServerHistoryEntryDetails(DiagnosticsHistoryEntry entry)
    {
        var usedIp = !string.IsNullOrWhiteSpace(entry.UsedIp)
            ? new ResolvedIpAddress(entry.UsedIp!, entry.Kind)
            : null;
        var resolved = entry.ResolvedIps
            .Select(ip => new ResolvedIpAddress(ip, entry.Kind))
            .ToArray();
        var synthetic = new DiagnosticsResult(
            SessionId: entry.Id,
            Tab: "server",
            TargetKey: entry.TargetKey,
            Host: entry.Host,
            Port: entry.Port,
            UsedIp: usedIp,
            ResolvedIps: resolved,
            RegionId: null,
            RegionLabel: null,
            ObservedTransport: entry.ObservedTransport,
            TcpAbortedAfter5Failures: entry.TcpAbortedAfter5Failures,
            Reading: new DiagnosticsReadingResult(
                RuleVersion: string.Empty,
                Protocol: entry.Protocol,
                Status: entry.Status,
                PlannedCount: entry.PlannedCount,
                ValidCount: entry.ValidCount,
                FailureCount: entry.FailureCount,
                TimeoutCount: entry.TimeoutCount,
                TransportErrorCount: entry.TransportErrorCount,
                InvalidResponseCount: entry.InvalidResponseCount,
                P50Ms: entry.P50Ms,
                P95Ms: entry.P95Ms,
                MinMs: entry.MinMs,
                MaxMs: entry.MaxMs,
                JitterMs: entry.JitterMs,
                PacketLossPercentage: entry.PacketLossPercentage));
        RenderServerResult(synthetic, Array.Empty<double>());
    }

    private void ShowServerValidation(string message)
    {
        ServerValidationText.Text = message;
        ServerValidationText.Visibility = Visibility.Visible;
        AnnounceForNarrator(ServerValidationText, message);
    }

    private void HideServerValidation()
    {
        ServerValidationText.Text = string.Empty;
        ServerValidationText.Visibility = Visibility.Collapsed;
    }

    // ------------------------------------------------------------------ Aba 3: Minha rede

    private void UpdateLocalEnvironmentCard(NetworkEnvironmentSnapshot env)
    {
        var display = XRayLogic.BuildLocalEnvironmentDisplay(env);
        LocalEnvMetricsWrap.Children.Clear();
        LocalEnvMetricsWrap.Children.Add(MakeEnvField(Strings.Tr("CONEXÃO"), display.TransportLabel));
        LocalEnvMetricsWrap.Children.Add(MakeEnvField(Strings.Tr("IP LOCAL"), display.LocalIpText));
        LocalEnvMetricsWrap.Children.Add(MakeEnvField(Strings.Tr("GATEWAY IPV4"), display.GatewayIpText));
        LocalEnvMetricsWrap.Children.Add(MakeEnvField(Strings.Tr("LIMITE DE DADOS"), display.MeteredText));

        if (!string.IsNullOrWhiteSpace(display.PreCheckNotice))
        {
            LocalPreCheckText.Text = display.PreCheckNotice;
            LocalPreCheckBanner.Visibility = Visibility.Visible;
        }
        else
        {
            LocalPreCheckBanner.Visibility = Visibility.Collapsed;
        }
    }

    private StackPanel MakeEnvField(string label, string value)
    {
        var stack = new StackPanel { Spacing = 4 };
        stack.Children.Add(new TextBlock
        {
            Text = label.ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });
        stack.Children.Add(new TextBlock
        {
            Text = value,
            FontFamily = ResFont("MetricFont"),
            FontSize = 18,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
        });
        return stack;
    }

    private async void LocalMeasureBtn_Click(object sender, RoutedEventArgs e)
    {
        if (_controller.IsRunning)
        {
            ShowSessionError(Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra."), isSessionActive: true);
            return;
        }

        ClearSessionBanner();
        _localProgressRatio = 0;
        UpdateProgressFill(LocalProgressTrack, LocalProgressFill, 0);
        LocalProgressStage.Text = XRayLogic.FormatStageText("local", "probing_gateway_dns");
        LocalProgressCount.Text = string.Empty;

        SetRunningUiState(true, XRayTab.Local);
        var ok = await _controller.StartLocalAsync();
        if (_unloaded) return;
        SetRunningUiState(false, XRayTab.Local);

        if (ok && _controller.LastLocalResult is { } result)
        {
            RenderLocalResult(result);
            LocalMeasureBtn.Content = Strings.Tr("LER DE NOVO");
            AutomationProperties.SetName(LocalMeasureBtn, Strings.Tr("LER DE NOVO"));
        }
        else if (!string.IsNullOrWhiteSpace(_controller.LastErrorMessage))
        {
            ShowSessionError(_controller.LastErrorMessage!, _controller.LastErrorWasSessionActive, _controller.LastCancelReason);
        }
    }

    private void RenderLocalResult(DiagnosticsResult result)
    {
        var model = XRayLogic.BuildLocalResult(result, _client.EnvironmentMonitor.Current);
        LocalResultCard.Visibility = Visibility.Visible;
        LocalCopyBtn.Visibility = Visibility.Visible;
        _localCopyReportText = model.CopyReportText;

        LocalProtocolLabel.Text = Strings.Format("PROTOCOLO MEDIDO: {0}", model.ProtocolLabel).ToUpper(CultureInfo.CurrentCulture);
        var verdictTone = ToVerdictTone(model.Tone);
        LocalStatusMarkerHost.Child = Verdicts.Marker(verdictTone, 14);
        LocalStatusHeadline.Text = model.Headline;
        LocalStatusHeadline.Foreground = model.Tone == XRayStatusTone.Neutral
            ? ResBrush("TextPrimaryBrush", Colors.White)
            : new SolidColorBrush(Verdicts.ColorOf(verdictTone));
        LocalStatusSubtitle.Text = model.Subtitle;

        RenderMetricItems(LocalMetricsWrap, model.Metrics);
        LocalResponseCount.Text = model.ResponseCountText;
        AnnounceForNarrator(LocalStatusHeadline, $"{model.Headline}. {model.Subtitle}");
    }

    private void LocalCopyBtn_Click(object sender, RoutedEventArgs e)
    {
        if (string.IsNullOrWhiteSpace(_localCopyReportText)) return;
        try
        {
            var pkg = new DataPackage();
            pkg.SetText(_localCopyReportText);
            Clipboard.SetContent(pkg);
            Clipboard.Flush();
            ShellChrome.Shell?.ShowToast(Strings.Tr("Relatório copiado."));
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar para a área de transferência."));
        }
    }

    // ------------------------------------------------------------------ Progresso, cancelamento e helpers

    private void ApplyProgressToUi(DiagnosticsProgress progress)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var ratio = progress.Planned > 0 ? Math.Clamp((double)progress.Completed / progress.Planned, 0.0, 1.0) : 0.05;
        var countText = progress.Planned > 0
            ? Strings.Format("Amostras ao vivo ({0} de {1})", progress.Completed, progress.Planned)
            : string.Empty;
        var pingText = progress.LatestPingMs is { } ms ? $"{ms.ToString("0.#", culture)} ms" : "—";

        switch (progress.Tab.ToLowerInvariant())
        {
            case "internet":
                _internetProgressRatio = ratio;
                InternetProgressStage.Text = XRayLogic.FormatStageText("internet", progress.Stage);
                InternetProgressPing.Text = pingText;
                InternetProgressCount.Text = countText;
                UpdateProgressFill(InternetProgressTrack, InternetProgressFill, ratio);

                if (!string.IsNullOrWhiteSpace(progress.RegionId)
                    && (!_internetMapConverged || !string.Equals(_internetMapRegionId, progress.RegionId, StringComparison.OrdinalIgnoreCase)))
                {
                    _internetMapConverged = true;
                    _internetMapRegionId = progress.RegionId;
                    _internetMap.Converge(progress.RegionId!);
                }
                if (progress.LatestPingMs is { } rtt)
                {
                    _internetMap.Probe(rtt);
                }
                break;

            case "server":
                _serverProgressRatio = ratio;
                ServerProgressStage.Text = XRayLogic.FormatStageText("server", progress.Stage);
                ServerProgressPing.Text = pingText;
                ServerProgressCount.Text = countText;
                UpdateProgressFill(ServerProgressTrack, ServerProgressFill, ratio);
                if (progress.ResolvedIps.Count > 0)
                {
                    RenderIpChips(ServerProgressIpsPanel, progress.ResolvedIps.Select(XRayLogic.FormatIpAddress).ToArray());
                }
                break;

            case "local":
                _localProgressRatio = ratio;
                LocalProgressStage.Text = XRayLogic.FormatStageText("local", progress.Stage);
                LocalProgressCount.Text = countText;
                UpdateProgressFill(LocalProgressTrack, LocalProgressFill, ratio);
                break;
        }
    }

    private async void CancelActive_Click(object sender, RoutedEventArgs e) =>
        await CancelActiveSessionAsync();

    private async Task CancelActiveSessionAsync()
    {
        if (!_controller.IsRunning) return;
        InternetCancelBtn.IsEnabled = false;
        ServerCancelBtn.IsEnabled = false;
        LocalCancelBtn.IsEnabled = false;
        try
        {
            await _controller.CancelAsync("user_cancelled");
        }
        catch
        {
            // O resultado da interrupção chega pela conclusão de Start*Async.
        }
    }

    private void SetRunningUiState(bool running, XRayTab tab)
    {
        foreach (var btn in _tabButtons) btn.IsEnabled = !running;

        InternetRegionCombo.IsEnabled = !running;
        InternetMeasureBtn.Visibility = running && tab == XRayTab.Internet ? Visibility.Collapsed : Visibility.Visible;
        InternetMeasureBtn.IsEnabled = !running;
        InternetCancelBtn.Visibility = running && tab == XRayTab.Internet ? Visibility.Visible : Visibility.Collapsed;
        InternetCancelBtn.IsEnabled = running && tab == XRayTab.Internet;
        InternetProgressCard.Visibility = running && tab == XRayTab.Internet ? Visibility.Visible : Visibility.Collapsed;

        ServerHostBox.IsEnabled = !running;
        ServerPortBox.IsEnabled = !running;
        ServerLabelBox.IsEnabled = !running;
        ServerMeasureBtn.Visibility = running && tab == XRayTab.Server ? Visibility.Collapsed : Visibility.Visible;
        ServerMeasureBtn.IsEnabled = !running;
        ServerSaveBtn.IsEnabled = !running;
        ServerCancelBtn.Visibility = running && tab == XRayTab.Server ? Visibility.Visible : Visibility.Collapsed;
        ServerCancelBtn.IsEnabled = running && tab == XRayTab.Server;
        ServerProgressCard.Visibility = running && tab == XRayTab.Server ? Visibility.Visible : Visibility.Collapsed;
        ServerHistoryClearBtn.IsEnabled = !running && _controller.History.Count > 0;

        LocalMeasureBtn.Visibility = running && tab == XRayTab.Local ? Visibility.Collapsed : Visibility.Visible;
        LocalMeasureBtn.IsEnabled = !running;
        LocalCancelBtn.Visibility = running && tab == XRayTab.Local ? Visibility.Visible : Visibility.Collapsed;
        LocalCancelBtn.IsEnabled = running && tab == XRayTab.Local;
        LocalProgressCard.Visibility = running && tab == XRayTab.Local ? Visibility.Visible : Visibility.Collapsed;

        if (running)
        {
            var cancelBtn = tab switch
            {
                XRayTab.Internet => InternetCancelBtn,
                XRayTab.Server => ServerCancelBtn,
                _ => LocalCancelBtn,
            };
            cancelBtn.Focus(FocusState.Programmatic);
        }
    }

    private void RefreshRenderedResults()
    {
        if (_controller.LastInternetResult is { } internetResult) RenderInternetResult(internetResult);
        if (_controller.LastServerResult is { } serverResult) RenderServerResult(serverResult, _controller.LastServerLiveSeries);
        if (_controller.LastLocalResult is { } localResult) RenderLocalResult(localResult);
    }

    private void RenderMetricItems(Panel host, IReadOnlyList<XRayMetricItem> metrics)
    {
        host.Children.Clear();
        host.Visibility = metrics.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        if (metrics.Count == 0) return;

        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        foreach (var metric in metrics)
        {
            var col = new StackPanel { Spacing = 4 };
            var valRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5 };
            valRow.Children.Add(new TextBlock
            {
                Text = metric.Value,
                FontFamily = ResFont("MetricFont"),
                FontSize = 36,
                LineHeight = 36,
                LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
                Foreground = priBrush,
            });
            if (!string.IsNullOrEmpty(metric.Unit))
            {
                valRow.Children.Add(new TextBlock
                {
                    Text = metric.Unit,
                    FontSize = 13,
                    Foreground = secBrush,
                    VerticalAlignment = VerticalAlignment.Bottom,
                    Margin = new Thickness(0, 0, 0, 4),
                });
            }
            col.Children.Add(valRow);
            col.Children.Add(new TextBlock
            {
                Text = metric.Label.ToUpper(CultureInfo.CurrentCulture),
                Style = ResStyle("TechLabelStyle"),
            });
            host.Children.Add(col);
        }
    }

    private void ShowSessionError(string message, bool isSessionActive, string? cancelReason = null)
    {
        var tag = isSessionActive
            ? Strings.Tr("SESSÃO ÚNICA")
            : !string.IsNullOrWhiteSpace(cancelReason)
                ? Strings.Tr("CANCELADO")
                : Strings.Tr("NÃO FOI POSSÍVEL CONCLUIR");

        SessionErrorTag.Text = tag.ToUpper(CultureInfo.CurrentCulture);
        SessionErrorTag.Foreground = isSessionActive || string.Equals(cancelReason, "network_changed", StringComparison.Ordinal)
            ? ResBrush("CautionBrush", Color.FromArgb(255, 0xF5, 0x9E, 0x0B))
            : ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        SessionErrorText.Text = message;
        SessionErrorBanner.Visibility = Visibility.Visible;
        AnnounceForNarrator(SessionErrorText, message);
    }

    private void ClearSessionBanner()
    {
        SessionErrorBanner.Visibility = Visibility.Collapsed;
        SessionErrorText.Text = string.Empty;
    }

    private void UpdateProgressFill(Grid track, Border fill, double ratio)
    {
        var clamped = Math.Clamp(ratio, 0.0, 1.0);
        fill.Width = Math.Max(0, track.ActualWidth * clamped);
    }

    private void UpdateResponsiveLayout(double width, double height)
    {
        if (width <= 0) return;
        var compact = width < 980;
        RootStage.Padding = compact ? new Thickness(24, 16, 24, 28) : new Thickness(48, 24, 48, 40);

        // Cabeçalho
        if (width < 760)
        {
            HeaderGrid.ColumnDefinitions[1].Width = new GridLength(0);
            HeaderGrid.ColumnSpacing = 0;
            Grid.SetColumn(TabSegmentedBorder, 0);
            Grid.SetRow(TabSegmentedBorder, 1);
            TabSegmentedBorder.HorizontalAlignment = HorizontalAlignment.Left;
        }
        else
        {
            HeaderGrid.ColumnDefinitions[1].Width = GridLength.Auto;
            HeaderGrid.ColumnSpacing = 16;
            Grid.SetColumn(TabSegmentedBorder, 1);
            Grid.SetRow(TabSegmentedBorder, 0);
            TabSegmentedBorder.HorizontalAlignment = HorizontalAlignment.Right;
        }

        // Internet: mapa + resultado
        var stackTwoCol = width < 860;
        if (stackTwoCol)
        {
            InternetLayoutGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            InternetLayoutGrid.ColumnDefinitions[1].Width = new GridLength(0);
            InternetLayoutGrid.ColumnSpacing = 0;
            Grid.SetColumn(InternetRightCol, 0);
            Grid.SetRow(InternetRightCol, 1);

            ServerBodyGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            ServerBodyGrid.ColumnDefinitions[1].Width = new GridLength(0);
            ServerBodyGrid.ColumnSpacing = 0;
            Grid.SetColumn(ServerRightCol, 0);
            Grid.SetRow(ServerRightCol, 1);

            LocalLayoutGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            LocalLayoutGrid.ColumnDefinitions[1].Width = new GridLength(0);
            LocalLayoutGrid.ColumnSpacing = 0;
            Grid.SetColumn(LocalRightCol, 0);
            Grid.SetRow(LocalRightCol, 1);
        }
        else
        {
            InternetLayoutGrid.ColumnDefinitions[0].Width = new GridLength(1.35, GridUnitType.Star);
            InternetLayoutGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            InternetLayoutGrid.ColumnSpacing = 24;
            Grid.SetColumn(InternetRightCol, 1);
            Grid.SetRow(InternetRightCol, 0);

            ServerBodyGrid.ColumnDefinitions[0].Width = new GridLength(1.4, GridUnitType.Star);
            ServerBodyGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            ServerBodyGrid.ColumnSpacing = 24;
            Grid.SetColumn(ServerRightCol, 1);
            Grid.SetRow(ServerRightCol, 0);

            LocalLayoutGrid.ColumnDefinitions[0].Width = new GridLength(1.25, GridUnitType.Star);
            LocalLayoutGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            LocalLayoutGrid.ColumnSpacing = 24;
            Grid.SetColumn(LocalRightCol, 1);
            Grid.SetRow(LocalRightCol, 0);
        }

        // Altura do mapa ajustada para janela mínima 960x640
        var mapH = height > 0 ? Math.Clamp(height * 0.44, 220, 380) : 340;
        InternetMapFrame.Height = mapH;

        // Barra de entrada do Servidor em janela estreita
        if (width < 860)
        {
            ServerInputGrid.ColumnDefinitions[2].Width = GridLength.Auto;
            ServerInputGrid.ColumnDefinitions[3].Width = new GridLength(0);
            ServerInputGrid.ColumnDefinitions[4].Width = new GridLength(0);
            Grid.SetColumn(ServerSaveBtn, 2);
            Grid.SetRow(ServerSaveBtn, 0);

            Grid.SetColumn(ServerLabelBox, 0);
            Grid.SetRow(ServerLabelBox, 1);
            Grid.SetColumn(ServerMeasureBtn, 1);
            Grid.SetRow(ServerMeasureBtn, 1);
            Grid.SetColumnSpan(ServerMeasureBtn, 2);
            Grid.SetColumn(ServerCancelBtn, 1);
            Grid.SetRow(ServerCancelBtn, 1);
            Grid.SetColumnSpan(ServerCancelBtn, 2);
        }
        else
        {
            ServerInputGrid.ColumnDefinitions[2].Width = new GridLength(1, GridUnitType.Star);
            ServerInputGrid.ColumnDefinitions[3].Width = GridLength.Auto;
            ServerInputGrid.ColumnDefinitions[4].Width = GridLength.Auto;
            Grid.SetColumn(ServerLabelBox, 2);
            Grid.SetRow(ServerLabelBox, 0);
            Grid.SetColumn(ServerMeasureBtn, 3);
            Grid.SetRow(ServerMeasureBtn, 0);
            Grid.SetColumnSpan(ServerMeasureBtn, 1);
            Grid.SetColumn(ServerCancelBtn, 3);
            Grid.SetRow(ServerCancelBtn, 0);
            Grid.SetColumnSpan(ServerCancelBtn, 1);
            Grid.SetColumn(ServerSaveBtn, 4);
            Grid.SetRow(ServerSaveBtn, 0);
        }
    }

    private static VerdictTone ToVerdictTone(XRayStatusTone tone) => tone switch
    {
        XRayStatusTone.Ok => VerdictTone.Ok,
        XRayStatusTone.Warn => VerdictTone.Warn,
        XRayStatusTone.Bad => VerdictTone.Bad,
        _ => VerdictTone.Unknown,
    };

    private static void AnnounceForNarrator(UIElement target, string message)
    {
        try
        {
            var peer = FrameworkElementAutomationPeer.FromElement(target);
            peer?.RaiseNotificationEvent(
                AutomationNotificationKind.Other,
                AutomationNotificationProcessing.ImportantMostRecent,
                message,
                "lagcheck-xray");
        }
        catch
        {
            // Ambiente sem cliente UIA conectado.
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
