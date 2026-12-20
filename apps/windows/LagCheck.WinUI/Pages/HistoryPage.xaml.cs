using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.ApplicationModel.DataTransfer;
using Windows.System;
using Windows.UI;

namespace LagCheck.WinUI.Pages;

/// <summary>Linha já formatada do histórico: jogo medido, região, resultado e as três medições.</summary>
public sealed record HistoryRow(
    EngineHistoryEntry Entry,
    string Game,
    string Verdict,
    VerdictTone Tone,
    Brush ToneBrush,
    string Region,
    string Ping,
    string Jitter,
    string Loss,
    string Time,
    string AccessibleSummary);

public sealed partial class HistoryPage : Page
{
    private enum HistorySubView
    {
        Main,
        Details,
        Compare,
        Share,
    }

    private static readonly Brush RowHoverBrush = new SolidColorBrush(Color.FromArgb(0x0D, 0xFF, 0xFF, 0xFF));
    private static readonly Brush RowNormalBrush = new SolidColorBrush(Colors.Transparent);

    private readonly Dictionary<string, EngineCatalogGame> _catalogById = new(StringComparer.OrdinalIgnoreCase);
    private readonly Dictionary<string, string> _gameNames = new(StringComparer.OrdinalIgnoreCase);
    private IReadOnlyList<EngineHistoryEntry> _allEntries = Array.Empty<EngineHistoryEntry>();
    private IReadOnlyList<HistoryRow> _visibleRows = Array.Empty<HistoryRow>();
    private EngineStabilitySummary _stabilitySummary = EngineStabilitySummary.Empty;
    private EngineHistoryEntry? _selectedEntry;
    private HistorySubView _subView = HistorySubView.Main;
    private HistorySubView _shareBackTarget = HistorySubView.Details;
    private Control? _lastFocusedBeforeMainSubView;
    private Control? _lastFocusedBeforeShare;

    private string? _selectedGameId;
    private string? _selectedGameTitle;
    private int _selectedWindowDays = 14;
    private string? _selectedNetworkFilter;
    private string? _lastChipsSignature;
    private bool _loading;
    private bool _hasError;
    private string _errorDescription = string.Empty;
    private bool _isPageLoaded;
    private int _loadTicket;
    private bool _analyticsTracked;

    public HistoryPage()
    {
        InitializeComponent();
        WireSubViews();
        LocalizeUI();
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
        Loaded += HistoryPage_Loaded;
        Unloaded += HistoryPage_Unloaded;
    }

    private void WireSubViews()
    {
        DetailsView.BackRequested += () => SetSubView(HistorySubView.Main, restoreMainFocus: true);
        DetailsView.CopyRequested += text => CopyTextToClipboard(text, Strings.Tr("Detalhes copiados."));
        DetailsView.ShareRequested += async () =>
        {
            if (_selectedEntry is not null)
            {
                await OpenShareAsync(_selectedEntry, HistorySubView.Details);
            }
        };

        CompareView.BackRequested += () => SetSubView(HistorySubView.Main, restoreMainFocus: true);

        ShareView.BackRequested += () => SetSubView(_shareBackTarget, restoreShareFocus: true);
        ShareView.CopyRequested += (text, channel) =>
        {
            CopyTextToClipboard(text, toast: null);
            _ = TryTrackShareAnalyticsAsync(_selectedEntry?.GameId, _selectedEntry?.Verdict, channel);
        };
    }

    private async void HistoryPage_Loaded(object sender, RoutedEventArgs e)
    {
        _isPageLoaded = true;
        UpdateResponsiveLayout(ActualWidth);
        Choreo.FadeSlideIn(TitleText, dy: 14, delayMs: 0);
        Choreo.FadeSlideIn(ScopeChipsScroll, dy: 12, delayMs: 20);
        Choreo.FadeSlideIn(SearchBox, dy: 14, delayMs: 40);
        await LoadCatalogMetadataAsync();
        await RefreshFromEngineAsync();
        if (!_analyticsTracked)
        {
            _analyticsTracked = true;
            _ = TryTrackAnalyticsAsync("history_viewed");
        }
    }

    private void HistoryPage_Unloaded(object sender, RoutedEventArgs e)
    {
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    protected override void OnNavigatedTo(Microsoft.UI.Xaml.Navigation.NavigationEventArgs e)
    {
        base.OnNavigatedTo(e);
        var filter = e.Parameter as HistoryNavigationFilter;
        var key = filter is not null ? SessionHistoryStore.EffectiveGameKey(filter.GameId, filter.GameTitle) : null;
        if (!string.IsNullOrWhiteSpace(key))
        {
            _selectedGameId = key;
            _selectedGameTitle = !string.IsNullOrWhiteSpace(filter?.GameTitle) ? filter!.GameTitle : key;
        }
        else
        {
            _selectedGameId = null;
            _selectedGameTitle = null;
        }

        _lastChipsSignature = null;
        SetSubView(HistorySubView.Main);
        if (_isPageLoaded)
        {
            _ = RefreshFromEngineAsync();
        }
    }

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        _lastChipsSignature = null;
        LocalizeUI();
        RenderViewState();
    });

    private void LocalizeUI()
    {
        TitleText.Text = Strings.Tr("HISTÓRICO").ToUpper(CultureInfo.CurrentCulture);
        DuelBtn.Content = Strings.Tr("Duelo de host");
        CompareBtn.Content = Strings.Tr("Comparar testes");
        ClearHistoryBtn.Content = Strings.Tr("Apagar");
        SearchBox.PlaceholderText = Strings.Tr("Buscar por jogo, região ou resultado");
        LoadingText.Text = Strings.Tr("Carregando histórico…");
        ErrorTitle.Text = Strings.Tr("Não deu pra carregar o histórico");
        RetryBtn.Content = Strings.Tr("Tentar de novo");
        HGame.Text = Strings.Tr("JOGO");
        HRegion.Text = Strings.Tr("REGIÃO");
        HResult.Text = Strings.Tr("RESULTADO");
        HLoss.Text = Strings.Tr("PERDA");
        HTime.Text = Strings.Tr("HORA");
        EmptyTitle.Text = Strings.Tr("Seus testes aparecerão aqui");
        EmptyDescription.Text = Strings.Tr("O primeiro teste completo já aparece na lista.");
        StartCheckButton.Content = Strings.Tr("FAZER PRIMEIRO TESTE");
        NoResultsText.Text = Strings.Tr("Nenhuma medição corresponde à busca.");
        ClearFiltersBtn.Content = Strings.Tr("Limpar filtros");

        AutomationProperties.SetName(DuelBtn, Strings.Tr("Duelo de host"));
        AutomationProperties.SetName(CompareBtn, Strings.Tr("Comparar testes"));
        AutomationProperties.SetName(ClearHistoryBtn, Strings.Tr("Apagar histórico"));
        AutomationProperties.SetName(SearchBox, Strings.Tr("Buscar no histórico"));
    }

    private async Task LoadCatalogMetadataAsync()
    {
        try
        {
            var cat = await CatalogPageServices.Bridge.LoadAllSnapshotV2Async();
            foreach (var g in cat.Games)
            {
                _catalogById[g.Id] = g;
                _gameNames[g.Id] = g.Name;
            }
        }
        catch
        {
            // Usa títulos já registrados nas próprias entradas do histórico.
        }
    }

    private async Task RefreshFromEngineAsync()
    {
        var ticket = ++_loadTicket;
        _loading = true;
        _hasError = false;
        _errorDescription = string.Empty;
        RenderViewState();

        try
        {
            var entriesTask = WinUiEngineComposition.Client.GetHistorySnapshotAsync();
            var normalizedNetwork = HistoryFilterLogic.NormalizeTransportFilterForEngine(_selectedNetworkFilter);
            var stabilityTask = WinUiEngineComposition.Client.GetStabilitySummaryAsync(
                windowDays: _selectedWindowDays,
                gameIdFilter: _selectedGameId,
                networkFilter: normalizedNetwork,
                maxPoints: 30);

            await Task.WhenAll(entriesTask, stabilityTask);
            if (ticket != _loadTicket) return;

            _allEntries = await entriesTask;
            _stabilitySummary = EngineStabilityParser.Parse(await stabilityTask);
            SessionHistoryServices.Store.ReplaceWithEngineSnapshot(_allEntries);
        }
        catch (OperationCanceledException)
        {
            return;
        }
        catch (Exception ex)
        {
            if (ticket != _loadTicket) return;
            _hasError = true;
            _errorDescription = EngineErrorFormatter.Format(
                ex,
                "O serviço local de medição não respondeu. Tente de novo.");
        }
        finally
        {
            if (ticket == _loadTicket)
            {
                _loading = false;
                RenderViewState();
            }
        }
    }

    private void RenderViewState()
    {
        var comparableCount = HistoryFilterLogic.CollectComparableCandidates(_allEntries).Count;
        CompareBtn.IsEnabled = !_loading && !_hasError && comparableCount >= 2;
        ClearHistoryBtn.IsEnabled = !_loading && !_hasError && _allEntries.Count > 0;

        BuildScopeChips(_allEntries);

        if (_loading)
        {
            LoadingPanel.Visibility = Visibility.Visible;
            ErrorCard.Visibility = Visibility.Collapsed;
            StabilityCard.Visibility = Visibility.Collapsed;
            TableCard.Visibility = Visibility.Collapsed;
            EmptyState.Visibility = Visibility.Collapsed;
            NoResultsPanel.Visibility = Visibility.Collapsed;
            return;
        }

        LoadingPanel.Visibility = Visibility.Collapsed;

        if (_hasError)
        {
            ErrorDesc.Text = _errorDescription;
            ErrorCard.Visibility = Visibility.Visible;
            StabilityCard.Visibility = Visibility.Collapsed;
            TableCard.Visibility = Visibility.Collapsed;
            EmptyState.Visibility = Visibility.Collapsed;
            NoResultsPanel.Visibility = Visibility.Collapsed;
            return;
        }

        ErrorCard.Visibility = Visibility.Collapsed;

        if (_allEntries.Count == 0)
        {
            StabilityCard.Visibility = Visibility.Collapsed;
            TableCard.Visibility = Visibility.Collapsed;
            NoResultsPanel.Visibility = Visibility.Collapsed;
            EmptyState.Visibility = Visibility.Visible;
            return;
        }

        EmptyState.Visibility = Visibility.Collapsed;
        UpdateStabilitySection();

        var filtered = HistoryFilterLogic.FilterEntries(
            _allEntries,
            _selectedGameId,
            _selectedGameTitle,
            _selectedNetworkFilter,
            SearchBox.Text,
            ResolveGameName);

        if (filtered.Count == 0)
        {
            TableCard.Visibility = Visibility.Collapsed;
            NoResultsPanel.Visibility = Visibility.Visible;
            _visibleRows = Array.Empty<HistoryRow>();
            HistoryList.ItemsSource = null;
            return;
        }

        NoResultsPanel.Visibility = Visibility.Collapsed;
        TableCard.Visibility = Visibility.Visible;

        var culture = LocalizationService.Instance.EffectiveCulture;
        _visibleRows = filtered.Select(entry => BuildRow(entry, culture)).ToArray();
        HistoryList.ItemsSource = _visibleRows;
    }

    private HistoryRow BuildRow(EngineHistoryEntry entry, CultureInfo culture)
    {
        var game = SessionHistoryStore.IsGeneralId(entry.GameId)
            ? Strings.Tr("Conexão geral")
            : (ResolveGameName(entry.GameId, entry.GameTitle) ?? Strings.Tr("Conexão geral"));
        var region = !string.IsNullOrWhiteSpace(entry.RegionLabel)
            ? entry.RegionLabel!
            : RegionCatalog.Label(entry.RegionId);
        if (string.IsNullOrWhiteSpace(region)) region = "—";

        var tone = Verdicts.ToneOf(entry.Verdict);
        var verdictText = Verdicts.Headline(entry.Verdict, entry.Headline);
        var toneBrush = new SolidColorBrush(Verdicts.ColorOf(tone));
        var ping = entry.PingMs is { } p ? $"{p.ToString("0", culture)} ms" : "—";
        var jitter = entry.JitterMs is { } j ? $"{j.ToString("0", culture)} ms" : "—";
        var loss = entry.PacketLossPercentage is { } l ? $"{l.ToString("0", culture)}%" : "—";
        var time = entry.CapturedAtEpochMs is { } ms && ms > 0
            ? DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("dd/MM HH:mm", culture)
            : "—";

        var summary = $"{game}. {verdictText}. {ping}, {Strings.Tr("REGIÃO")}: {region}, {time}";
        return new HistoryRow(entry, game, verdictText, tone, toneBrush, region, ping, jitter, loss, time, summary);
    }

    private string? ResolveGameName(string? gameId, string? gameTitle)
    {
        if (!string.IsNullOrWhiteSpace(gameId) && _gameNames.TryGetValue(gameId.Trim(), out var mapped))
            return mapped;
        if (!string.IsNullOrWhiteSpace(gameTitle))
            return gameTitle.Trim();
        if (!SessionHistoryStore.IsGeneralId(gameId))
            return gameId?.Trim();
        return null;
    }

    private void BuildScopeChips(IReadOnlyList<EngineHistoryEntry> entries)
    {
        var scopes = HistoryFilterLogic.ExtractScopeOptions(entries, _selectedGameId, _selectedGameTitle, ResolveGameName);
        var networks = _stabilitySummary.AvailableNetworks;
        var sig = string.Join("|", scopes.Select(s => $"{s.Id}:{s.Title}"))
            + "::" + (_selectedGameId ?? "")
            + "::" + _selectedWindowDays
            + "::" + string.Join("|", networks)
            + "::" + (_selectedNetworkFilter ?? "")
            + "::" + LocalizationService.Instance.EffectiveLanguage;
        if (sig == _lastChipsSignature) return;
        _lastChipsSignature = sig;

        ScopeChips.Children.Clear();
        ScopeChips.Children.Add(MakeChip(
            Strings.Tr("Todos"),
            selected: string.IsNullOrWhiteSpace(_selectedGameId),
            onClick: async () =>
            {
                _selectedGameId = null;
                _selectedGameTitle = null;
                _lastChipsSignature = null;
                await RefreshFromEngineAsync();
            }));

        foreach (var scope in scopes)
        {
            var captured = scope;
            ScopeChips.Children.Add(MakeChip(
                captured.Title,
                selected: string.Equals(_selectedGameId, captured.Id, StringComparison.OrdinalIgnoreCase),
                onClick: async () =>
                {
                    _selectedGameId = captured.Id;
                    _selectedGameTitle = captured.Title;
                    _lastChipsSignature = null;
                    await RefreshFromEngineAsync();
                }));
        }

        WindowChips.Children.Clear();
        foreach (var days in new[] { 7, 14, 30 })
        {
            var capturedDays = days;
            WindowChips.Children.Add(MakeChip(
                Strings.Format("{0} dias", capturedDays),
                selected: _selectedWindowDays == capturedDays,
                onClick: async () =>
                {
                    _selectedWindowDays = capturedDays;
                    _lastChipsSignature = null;
                    await RefreshFromEngineAsync();
                }));
        }

        NetworkChips.Children.Clear();
        if (networks.Count > 1 || !string.IsNullOrWhiteSpace(_selectedNetworkFilter))
        {
            NetworkChipsScroll.Visibility = Visibility.Visible;
            NetworkChips.Children.Add(MakeChip(
                Strings.Tr("Todas as redes"),
                selected: string.IsNullOrWhiteSpace(_selectedNetworkFilter),
                onClick: async () =>
                {
                    _selectedNetworkFilter = null;
                    _lastChipsSignature = null;
                    await RefreshFromEngineAsync();
                }));

            foreach (var net in networks)
            {
                var capturedNet = net;
                NetworkChips.Children.Add(MakeChip(
                    EngineStabilityParser.LocalizedNetworkLabel(capturedNet),
                    selected: string.Equals(_selectedNetworkFilter, capturedNet, StringComparison.OrdinalIgnoreCase),
                    onClick: async () =>
                    {
                        _selectedNetworkFilter = capturedNet;
                        _lastChipsSignature = null;
                        await RefreshFromEngineAsync();
                    }));
            }
        }
        else
        {
            NetworkChipsScroll.Visibility = Visibility.Collapsed;
        }
    }

    private Button MakeChip(string label, bool selected, Action onClick)
    {
        var btn = new Button { Content = label, Tag = selected };
        if (TryGetStyle(selected ? "FilterChipSelectedStyle" : "FilterChipStyle", out var style))
        {
            btn.Style = style;
        }
        btn.UseSystemFocusVisuals = true;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        return btn;
    }

    private void UpdateStabilitySection()
    {
        var summary = _stabilitySummary;
        if (!summary.HasData)
        {
            StabilityCard.Visibility = Visibility.Collapsed;
            return;
        }

        StabilityCard.Visibility = Visibility.Visible;
        var culture = LocalizationService.Instance.EffectiveCulture;
        var scopeTitle = string.IsNullOrWhiteSpace(_selectedGameTitle)
            ? Strings.Tr("CONEXÃO GERAL")
            : _selectedGameTitle!.ToUpper(culture);
        StabilityTitle.Text = $"{scopeTitle} · {Strings.Format("{0} DIAS", summary.WindowDays).ToUpper(culture)}";

        var toneColor = Verdicts.ColorOf(summary.StabilityTone);
        StabilityDotHost.Child = Verdicts.Marker(summary.StabilityTone, 9);
        StabilityHeadline.Text = summary.Headline;
        StabilityPercent.Foreground = new SolidColorBrush(toneColor);
        StabilityPercent.Text = summary.StabilityPercentage is { } pct
            ? $"{pct}%"
            : "—";

        var subtitleParts = new List<string>();
        if (summary.MinPingMs is { } min && summary.MaxPingMs is { } max)
        {
            subtitleParts.Add($"{min:0}–{max:0} ms");
        }
        if (summary.TotalComparableCount > 0)
        {
            subtitleParts.Add(Strings.Format("{0} de {1} prontos", summary.ReadyCount, summary.TotalComparableCount));
        }
        StabilitySubtitle.Text = string.Join(" · ", subtitleParts);

        if (summary.CanDrawCurve && summary.Points.Count > 0)
        {
            StabilityChartHost.Child = TelemetryCharts.StabilityChart(summary.Points, toneColor);
            StabilityChartHost.Visibility = Visibility.Visible;
            StabilityHint.Visibility = Visibility.Collapsed;
        }
        else
        {
            StabilityChartHost.Child = null;
            StabilityChartHost.Visibility = Visibility.Collapsed;
            StabilityHint.Text = summary.HasMixedContexts
                ? Strings.Tr("Filtre por uma rede para ver o gráfico completo da rota.")
                : Strings.Tr("Poucas medições ainda para desenhar a curva.");
            StabilityHint.Visibility = Visibility.Visible;
        }

        StabilityGaugesHost.Children.Clear();
        if (summary.Rings is { } rings)
        {
            StabilityGaugesHost.Children.Add(TelemetryCharts.RingMetricGauge(
                Strings.Tr("Ping"),
                rings.Ping.Value is { } p ? p.ToString("0", culture) : "—",
                rings.Ping.Value.HasValue ? "ms" : null,
                Verdicts.ColorOf(rings.Ping.Tone),
                rings.Ping.Tone,
                rings.Ping.FillRatio,
                ringSize: 56));

            StabilityGaugesHost.Children.Add(TelemetryCharts.RingMetricGauge(
                Strings.Tr("Jitter"),
                rings.Jitter.Value is { } j ? j.ToString("0", culture) : "—",
                rings.Jitter.Value.HasValue ? "ms" : null,
                Verdicts.ColorOf(rings.Jitter.Tone),
                rings.Jitter.Tone,
                rings.Jitter.FillRatio,
                ringSize: 56));

            StabilityGaugesHost.Children.Add(TelemetryCharts.RingMetricGauge(
                Strings.Tr("Perda"),
                rings.Loss.Value is { } l ? l.ToString("0.#", culture) : "—",
                rings.Loss.Value.HasValue ? "%" : null,
                Verdicts.ColorOf(rings.Loss.Tone),
                rings.Loss.Tone,
                rings.Loss.FillRatio,
                ringSize: 56));

            StabilityGaugesHost.Children.Add(TelemetryCharts.RingMetricGauge(
                Strings.Tr("Ocupada"),
                rings.Load.Value is { } ld ? $"{(ld >= 0 ? "+" : "")}{ld.ToString("0.#", culture)}" : "—",
                rings.Load.Value.HasValue ? "ms" : null,
                Verdicts.ColorOf(rings.Load.Tone),
                rings.Load.Tone,
                rings.Load.FillRatio,
                ringSize: 56));
        }

        if (_isPageLoaded)
        {
            Choreo.FadeSlideIn(StabilityCard, dy: 12, delayMs: 20);
        }
    }

    private void SearchBox_TextChanged(object sender, TextChangedEventArgs e)
    {
        if (_loading || _hasError || _allEntries.Count == 0) return;
        RenderViewState();
    }

    private void ClearFiltersBtn_Click(object sender, RoutedEventArgs e)
    {
        SearchBox.Text = string.Empty;
        _selectedGameId = null;
        _selectedGameTitle = null;
        _selectedNetworkFilter = null;
        _lastChipsSignature = null;
        _ = RefreshFromEngineAsync();
    }

    private async void RetryBtn_Click(object sender, RoutedEventArgs e) => await RefreshFromEngineAsync();

    private void StartCheck_Click(object sender, RoutedEventArgs e) => ShellNavigation.ConfirmDiagnostic(null, null);

    private void DuelBtn_Click(object sender, RoutedEventArgs e) => ShellNavigation.OpenDuel();

    private async void CompareBtn_Click(object sender, RoutedEventArgs e)
    {
        _lastFocusedBeforeMainSubView = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;
        SetSubView(HistorySubView.Compare);
        await CompareView.LoadAsync(_allEntries, _selectedGameId, ResolveGameName);
    }

    private async void ClearHistoryBtn_Click(object sender, RoutedEventArgs e)
    {
        if (XamlRoot is null) return;

        var dialog = new ContentDialog
        {
            XamlRoot = XamlRoot,
            Title = Strings.Tr("Apagar histórico?"),
            Content = Strings.Tr("Todas as medições salvas neste PC serão removidas."),
            PrimaryButtonText = Strings.Tr("Apagar"),
            CloseButtonText = Strings.Tr("Cancelar"),
            DefaultButton = ContentDialogButton.Close,
        };

        if (await dialog.ShowAsync() != ContentDialogResult.Primary)
        {
            return;
        }

        try
        {
            await SessionHistoryServices.Store.ClearAsync(WinUiEngineComposition.Client);
            _selectedGameId = null;
            _selectedGameTitle = null;
            _selectedNetworkFilter = null;
            _lastChipsSignature = null;
            await RefreshFromEngineAsync();
            ShellChrome.Shell?.ShowToast(Strings.Tr("Histórico apagado."));
        }
        catch (Exception ex)
        {
            ShellChrome.Shell?.ShowToast(EngineErrorFormatter.Format(
                ex,
                "Não foi possível apagar o histórico agora."));
        }
    }

    private void HistoryList_ElementPrepared(ItemsRepeater sender, ItemsRepeaterElementPreparedEventArgs args)
    {
        if (args.Element is not Button rowBtn) return;
        rowBtn.Background = RowNormalBrush;
        if (args.Index < 0 || args.Index >= _visibleRows.Count) return;

        var row = _visibleRows[args.Index];
        rowBtn.Tag = row;
        rowBtn.IsTabStop = true;
        rowBtn.UseSystemFocusVisuals = true;
        AutomationProperties.SetName(rowBtn, row.AccessibleSummary);

        if (rowBtn.FindName("MarkerSlot") is Border slot)
        {
            slot.Child = Verdicts.Marker(row.Tone, 9);
        }

        rowBtn.Click += RowButton_Click;
    }

    private void HistoryList_ElementClearing(ItemsRepeater sender, ItemsRepeaterElementClearingEventArgs args)
    {
        if (args.Element is not Button rowBtn) return;
        rowBtn.Background = RowNormalBrush;
        rowBtn.Tag = null;
        if (rowBtn.FindName("MarkerSlot") is Border slot)
        {
            slot.Child = null;
        }

        rowBtn.Click -= RowButton_Click;
    }

    private void RowButton_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button { Tag: HistoryRow row } btn)
        {
            _lastFocusedBeforeMainSubView = btn;
            OpenEntryDetails(row.Entry);
        }
    }

    private void OpenEntryDetails(EngineHistoryEntry entry)
    {
        _selectedEntry = entry;
        var model = DiagnosticFlowLogic.BuildDetails(entry);
        var catalogGames = _catalogById.Count > 0 ? _catalogById.Values.ToArray() : null;
        var canShare = ShareSquadLogic.IsShareEligible(entry.GameId, entry.Verdict, catalogGames);
        DetailsView.Show(model, canShare);
        SetSubView(HistorySubView.Details);
    }

    private async Task OpenShareAsync(EngineHistoryEntry entry, HistorySubView backTarget)
    {
        _lastFocusedBeforeShare = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;
        _shareBackTarget = backTarget;
        SetSubView(HistorySubView.Share);

        string? widePath = null;
        var hasCredit = false;
        if (!SessionHistoryStore.IsGeneralId(entry.GameId)
            && _catalogById.TryGetValue(entry.GameId!.Trim(), out var catalogGame))
        {
            widePath = Artwork.FirstExisting(catalogGame.WidePath);
            hasCredit = !string.IsNullOrWhiteSpace(widePath)
                && !string.IsNullOrWhiteSpace(catalogGame.CoverCredit);
        }

        await ShareView.ShowAsync(entry, widePath, hasCredit);
    }

    private void SetSubView(HistorySubView view, bool restoreMainFocus = false, bool restoreShareFocus = false)
    {
        _subView = view;
        MainScroll.Visibility = view == HistorySubView.Main ? Visibility.Visible : Visibility.Collapsed;
        DetailsScrollHost.Visibility = view == HistorySubView.Details ? Visibility.Visible : Visibility.Collapsed;
        CompareHost.Visibility = view == HistorySubView.Compare ? Visibility.Visible : Visibility.Collapsed;
        ShareScrollHost.Visibility = view == HistorySubView.Share ? Visibility.Visible : Visibility.Collapsed;

        Control? restoreTarget = null;
        if (restoreMainFocus && view == HistorySubView.Main)
        {
            restoreTarget = _lastFocusedBeforeMainSubView;
            _lastFocusedBeforeMainSubView = null;
        }
        else if (restoreShareFocus)
        {
            restoreTarget = _lastFocusedBeforeShare;
            _lastFocusedBeforeShare = null;
        }

        if (restoreTarget is not null)
        {
            DispatcherQueue.TryEnqueue(() =>
            {
                if (_isPageLoaded && restoreTarget.IsLoaded && restoreTarget.IsEnabled)
                {
                    restoreTarget.Focus(FocusState.Keyboard);
                }
            });
        }
    }

    private void HistoryPage_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key != VirtualKey.Escape) return;
        if (_subView == HistorySubView.Share)
        {
            e.Handled = true;
            SetSubView(_shareBackTarget, restoreShareFocus: true);
        }
        else if (_subView is HistorySubView.Details or HistorySubView.Compare)
        {
            e.Handled = true;
            SetSubView(HistorySubView.Main, restoreMainFocus: true);
        }
    }

    private void HistoryPage_SizeChanged(object sender, SizeChangedEventArgs e) =>
        UpdateResponsiveLayout(e.NewSize.Width);

    private void UpdateResponsiveLayout(double width)
    {
        if (width <= 0) return;

        var compactHeader = width < 760;
        if (compactHeader)
        {
            HeaderGrid.ColumnDefinitions[1].Width = new GridLength(0);
            HeaderGrid.ColumnSpacing = 0;
            Grid.SetColumn(HeaderActions, 0);
            Grid.SetRow(HeaderActions, 1);
        }
        else
        {
            HeaderGrid.ColumnDefinitions[1].Width = GridLength.Auto;
            HeaderGrid.ColumnSpacing = 16;
            Grid.SetColumn(HeaderActions, 1);
            Grid.SetRow(HeaderActions, 0);
        }

        var stackStability = width < 1040;
        if (stackStability)
        {
            StabilityLayoutGrid.ColumnDefinitions[1].Width = new GridLength(0);
            StabilityLayoutGrid.ColumnDefinitions[2].Width = new GridLength(0);
            StabilityLayoutGrid.ColumnSpacing = 0;
            StabilityLayoutGrid.RowSpacing = 14;
            StabilityDivider.Visibility = Visibility.Collapsed;
            Grid.SetColumn(StabilityGaugesHost, 0);
            Grid.SetRow(StabilityGaugesHost, 1);
            StabilityGaugesHost.HorizontalAlignment = HorizontalAlignment.Left;
        }
        else
        {
            StabilityLayoutGrid.ColumnDefinitions[1].Width = GridLength.Auto;
            StabilityLayoutGrid.ColumnDefinitions[2].Width = GridLength.Auto;
            StabilityLayoutGrid.ColumnSpacing = 20;
            StabilityLayoutGrid.RowSpacing = 0;
            StabilityDivider.Visibility = Visibility.Visible;
            Grid.SetColumn(StabilityGaugesHost, 2);
            Grid.SetRow(StabilityGaugesHost, 0);
            StabilityGaugesHost.HorizontalAlignment = HorizontalAlignment.Right;
        }
    }

    private void CopyTextToClipboard(string text, string? toast)
    {
        try
        {
            var pkg = new DataPackage();
            pkg.SetText(text);
            Clipboard.SetContent(pkg);
            Clipboard.Flush();
            if (!string.IsNullOrWhiteSpace(toast))
            {
                ShellChrome.Shell?.ShowToast(toast);
            }
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar para a área de transferência."));
        }
    }

    private static async Task TryTrackShareAnalyticsAsync(string? gameId, string? verdict, string channel)
    {
        try
        {
            await WinUiEngineComposition.Client.TrackAnalyticsAsync("result_shared", gameId, verdict, channel);
        }
        catch
        {
            // Telemetria nunca bloqueia a interface.
        }
    }

    private static async Task TryTrackAnalyticsAsync(string eventName)
    {
        try
        {
            await WinUiEngineComposition.Client.TrackAnalyticsAsync(eventName);
        }
        catch
        {
            // Telemetria nunca bloqueia a interface.
        }
    }

    private static bool TryGetStyle(string key, out Style style)
    {
        if (Application.Current?.Resources.TryGetValue(key, out var val) == true && val is Style s)
        {
            style = s;
            return true;
        }
        style = null!;
        return false;
    }
}
