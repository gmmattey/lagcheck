using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Navigation;
using Windows.System;
using Windows.UI;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.GameDetails;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Home;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Pages;

/// <summary>
/// Tela do jogo (etapa 5): capa/arte IGDB com crédito, TESTAR AGORA, abrir jogo se instalado,
/// Acesso Rápido (3 vagas), testes do jogo (`history.snapshot`) e evolução do ping (`history.stability`).
/// </summary>
public sealed partial class GameDetailsPage : Page
{
    private readonly HashSet<string> _requestedCatalogArtworkIds = new(StringComparer.OrdinalIgnoreCase);
    private readonly HashSet<string> _requestedLibraryArtworkIds = new(StringComparer.OrdinalIgnoreCase);

    private GameDetailsTarget? _target;
    private EngineCatalogGame? _catalogGame;
    private LibraryGame? _installedGame;
    private QuickAccessList _quickAccess = new(3, Array.Empty<QuickAccessItem>());
    private IReadOnlyList<EngineHistoryEntry> _history = Array.Empty<EngineHistoryEntry>();
    private EngineStabilitySummary _stability = EngineStabilitySummary.Empty;
    private GameDetailsState? _state;

    private bool _historyLoading = true;
    private Exception? _historyError;
    private bool _wired;
    private int _loadGeneration;
    private Control? _lastFocusedBeforeInlineDetails;

    public GameDetailsPage()
    {
        InitializeComponent();
        Fluid.Feedback(BackBtn);
        Fluid.Feedback(TestNowBtn);
        Fluid.Feedback(LaunchBtn);
        Fluid.Feedback(QuickAccessBtn);

        InlineDetailsView.BackRequested += CloseInlineDetails;
        InlineDetailsView.CopyRequested += CopyDetailsToClipboard;

        var esc = new KeyboardAccelerator { Key = VirtualKey.Escape };
        esc.Invoked += (_, e) =>
        {
            if (DetailsScroll.Visibility == Visibility.Visible)
            {
                CloseInlineDetails();
                e.Handled = true;
            }
        };
        KeyboardAccelerators.Add(esc);
        // Sem isso o WinUI mostra um balão "Esc" solto sobre a tela.
        KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;

        Loaded += GameDetailsPage_Loaded;
        Unloaded += GameDetailsPage_Unloaded;
    }

    protected override void OnNavigatedTo(NavigationEventArgs e)
    {
        base.OnNavigatedTo(e);
        _target = e.Parameter switch
        {
            GameDetailsTarget target => target,
            LibraryGame libGame => GameDetailsTarget.FromLibraryGame(libGame),
            _ => null,
        };
        _installedGame = _target?.LibraryGame;
        _catalogGame = null;
        _history = Array.Empty<EngineHistoryEntry>();
        _stability = EngineStabilitySummary.Empty;
        _historyLoading = true;
        _historyError = null;

        LocalizeUI();
        ApplyResponsiveLayout();
        RebuildAndRender();
    }

    private void Wire()
    {
        if (_wired) return;
        _wired = true;
        var client = WinUiEngineComposition.Client;
        client.CatalogArtworkReceived += OnCatalogArtworkReceived;
        client.LibraryArtworkReceived += OnLibraryArtworkReceived;
        client.LibrarySnapshotUpdated += OnLibrarySnapshotUpdated;
        client.ResultReceived += OnDiagnosticResultReceived;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
    }

    private void Unwire()
    {
        if (!_wired) return;
        _wired = false;
        var client = WinUiEngineComposition.Client;
        client.CatalogArtworkReceived -= OnCatalogArtworkReceived;
        client.LibraryArtworkReceived -= OnLibraryArtworkReceived;
        client.LibrarySnapshotUpdated -= OnLibrarySnapshotUpdated;
        client.ResultReceived -= OnDiagnosticResultReceived;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(async () =>
    {
        if (!IsLoaded) return;
        var generation = _loadGeneration;
        try
        {
            LocalizeUI();
            await RefreshHistoryAndStabilityAsync(generation);
            if (IsCurrentLoad(generation)) RebuildAndRender();
        }
        catch
        {
            // Atualização de idioma nunca derruba a interface.
        }
    });

    private void OnCatalogArtworkReceived(object? sender, EngineCatalogArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded || _catalogGame is null) return;
        if (string.Equals(_catalogGame.Id, item.Id, StringComparison.OrdinalIgnoreCase))
        {
            _catalogGame = _catalogGame with
            {
                ArtworkResource = item.CoverPath ?? _catalogGame.ArtworkResource,
                WidePath = item.WidePath ?? _catalogGame.WidePath,
            };
            RebuildAndRender();
        }
    });

    private void OnLibraryArtworkReceived(object? sender, EngineLibraryArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded || _installedGame is null || !LibraryArtworkMerger.Matches(_installedGame, item.Id)) return;
        var updated = LibraryArtworkMerger.Apply(_installedGame, item);
        if (updated == _installedGame) return;
        _installedGame = updated;
        RebuildAndRender();
    });

    private void OnLibrarySnapshotUpdated(object? sender, LibrarySnapshot snapshot) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        MatchInstalledGame(snapshot.Games);
        RebuildAndRender();
    });

    private void OnDiagnosticResultReceived(object? sender, DiagnosticResult result) => DispatcherQueue.TryEnqueue(async () =>
    {
        if (!IsLoaded) return;
        var generation = _loadGeneration;
        try
        {
            await RefreshHistoryAndStabilityAsync(generation);
            if (IsCurrentLoad(generation)) RebuildAndRender();
        }
        catch
        {
            // Recarga de histórico nunca derruba a interface.
        }
    });

    private async void GameDetailsPage_Loaded(object sender, RoutedEventArgs e)
    {
        var generation = ++_loadGeneration;
        Wire();
        LocalizeUI();
        ApplyResponsiveLayout();
        RebuildAndRender();

        await Task.WhenAll(
            LoadCatalogMatchAsync(generation),
            LoadLibraryMatchAsync(generation),
            LoadQuickAccessAsync(generation));

        if (!IsCurrentLoad(generation)) return;
        await RefreshHistoryAndStabilityAsync(generation);
        if (!IsCurrentLoad(generation)) return;
        RebuildAndRender();
        _ = ResolveArtworkAsync(generation);
    }

    private void GameDetailsPage_Unloaded(object sender, RoutedEventArgs e)
    {
        ++_loadGeneration;
        Unwire();
    }

    private void GameDetailsPage_SizeChanged(object sender, SizeChangedEventArgs e) => ApplyResponsiveLayout();

    private bool IsCurrentLoad(int generation) => IsLoaded && generation == _loadGeneration;

    private void LocalizeUI()
    {
        AutomationProperties.SetName(BackBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(BackBtn, Strings.Tr("Voltar à tela anterior"));
        TestNowBtn.Content = Strings.Tr("TESTAR AGORA");
        LaunchBtnText.Text = Strings.Tr("Abrir jogo");
        TestsEyebrow.Text = Strings.Tr("SEUS TESTES NESTE JOGO").ToUpper(CultureInfo.CurrentCulture);
        EvolutionEyebrow.Text = Strings.Tr("EVOLUÇÃO DO PING").ToUpper(CultureInfo.CurrentCulture);
        TestsLoadingText.Text = Strings.Tr("Carregando testes…");
        TestsErrorTitle.Text = Strings.Tr("Não foi possível carregar os testes");
        TestsRetryBtn.Content = Strings.Tr("Tentar de novo");
        TestsEmptyText.Text = Strings.Tr("Sem testes neste jogo ainda.");
        OpenHistoryBtn.Content = Strings.Tr("Ver no Histórico");
        AutomationProperties.SetName(LaunchBtn, Strings.Tr("Abrir jogo"));
    }

    private void ApplyResponsiveLayout()
    {
        var width = ActualWidth > 0 ? ActualWidth : (ShellChrome.Shell?.ActualWidth ?? 1280);
        var height = ActualHeight > 0 ? ActualHeight : (ShellChrome.Shell?.ActualHeight ?? 800);

        HeroSection.Height = Math.Clamp(height * 0.50, 300, 440);
        GameTitleText.FontSize = height < 680 || width < 1040 ? 46 : 62;
        GameTitleText.LineHeight = height < 680 || width < 1040 ? 44 : 59;

        var stacked = width < 960;
        BodyGrid.ColumnSpacing = stacked ? 0 : 28;
        if (stacked)
        {
            TestsColDef.Width = new GridLength(1, GridUnitType.Star);
            EvolutionColDef.Width = new GridLength(0);
            Grid.SetColumn(TestsColumn, 0);
            Grid.SetRow(TestsColumn, 0);
            Grid.SetColumn(EvolutionColumn, 0);
            Grid.SetRow(EvolutionColumn, 1);
        }
        else
        {
            TestsColDef.Width = new GridLength(1, GridUnitType.Star);
            EvolutionColDef.Width = new GridLength(Math.Clamp(width * 0.39, 360, 520));
            Grid.SetColumn(TestsColumn, 0);
            Grid.SetRow(TestsColumn, 0);
            Grid.SetColumn(EvolutionColumn, 1);
            Grid.SetRow(EvolutionColumn, 0);
        }
    }

    private async Task LoadCatalogMatchAsync(int generation)
    {
        if (_target is null) return;
        var searchKey = !string.IsNullOrWhiteSpace(_target.CatalogGameId) ? _target.Title : _target.Title;
        try
        {
            var res = await CatalogPageServices.Bridge.SearchAsync(searchKey, offset: 0, limit: 25);
            if (!IsCurrentLoad(generation)) return;
            _catalogGame = res.Games.FirstOrDefault(g =>
                (!string.IsNullOrWhiteSpace(_target.CatalogGameId) && string.Equals(g.Id, _target.CatalogGameId, StringComparison.OrdinalIgnoreCase))
                || string.Equals(g.Name, _target.Title, StringComparison.OrdinalIgnoreCase));

            if (_catalogGame is null && !string.IsNullOrWhiteSpace(_target.CatalogGameId))
            {
                var snap = await CatalogPageServices.Bridge.LoadAllSnapshotV2Async();
                if (!IsCurrentLoad(generation)) return;
                _catalogGame = snap.Games.FirstOrDefault(g => string.Equals(g.Id, _target.CatalogGameId, StringComparison.OrdinalIgnoreCase));
            }
        }
        catch
        {
            // Mantém dados já conhecidos sem inventar jogo.
        }
    }

    private async Task LoadLibraryMatchAsync(int generation)
    {
        try
        {
            var snap = await LibraryPageServices.Bridge.GetSnapshotAsync();
            if (!IsCurrentLoad(generation)) return;
            MatchInstalledGame(snap.Games);
        }
        catch
        {
            // Biblioteca opcional caso ainda não tenha escaneado.
        }
    }

    private void MatchInstalledGame(IReadOnlyList<LibraryGame> games)
    {
        if (_target is null) return;
        _installedGame = games.FirstOrDefault(g =>
            (!string.IsNullOrWhiteSpace(_target.LibraryGameId) && string.Equals(g.Id, _target.LibraryGameId, StringComparison.OrdinalIgnoreCase))
            || (!string.IsNullOrWhiteSpace(_target.CatalogGameId) && string.Equals(g.DiagnosticGameId, _target.CatalogGameId, StringComparison.OrdinalIgnoreCase))
            || string.Equals(g.Title, _target.Title, StringComparison.OrdinalIgnoreCase))
            ?? _installedGame;
    }

    private async Task LoadQuickAccessAsync(int generation)
    {
        try
        {
            var list = await WinUiEngineComposition.Client.GetQuickAccessAsync();
            if (!IsCurrentLoad(generation)) return;
            _quickAccess = list;
        }
        catch
        {
            // Sem quick access agora, mantém estado vazio sem travar a tela.
        }
    }

    private async Task RefreshHistoryAndStabilityAsync(int generation)
    {
        _historyLoading = true;
        _historyError = null;
        if (IsCurrentLoad(generation)) RenderHistoryAndStability();

        try
        {
            var gameFilter = _catalogGame?.Id ?? _target?.CatalogGameId ?? _target?.Title;
            var client = WinUiEngineComposition.Client;
            var historyTask = client.GetHistorySnapshotAsync();
            var stabilityTask = !string.IsNullOrWhiteSpace(gameFilter)
                ? client.GetStabilitySummaryAsync(windowDays: 30, gameIdFilter: gameFilter, maxPoints: 16)
                : Task.FromResult<System.Text.Json.JsonElement?>(null);

            await Task.WhenAll(historyTask, stabilityTask);
            if (!IsCurrentLoad(generation)) return;

            _history = historyTask.Result;
            _stability = EngineStabilityParser.Parse(stabilityTask.Result);
            _historyLoading = false;
            _historyError = null;
        }
        catch (Exception ex)
        {
            if (!IsCurrentLoad(generation)) return;
            _historyLoading = false;
            _historyError = ex;
        }
    }

    private async Task ResolveArtworkAsync(int generation)
    {
        if (_catalogGame is { } catGame
            && Artwork.FirstExisting(catGame.WidePath) is null
            && _requestedCatalogArtworkIds.Add(catGame.Id))
        {
            try
            {
                await CatalogPageServices.Bridge.ResolveArtworkAsync(new[] { catGame.Id });
                if (!IsCurrentLoad(generation)) return;
                await LoadCatalogMatchAsync(generation);
                if (IsCurrentLoad(generation)) RebuildAndRender();
            }
            catch
            {
                // Sem rede/cache, mantém miniatura ou fundo neutro.
            }
        }

        if (_installedGame is { IsInstalled: true } libGame
            && (Artwork.FirstExisting(libGame.HeroArtworkPath) is null || Artwork.FirstExisting(libGame.CoverArtworkPath) is null)
            && _requestedLibraryArtworkIds.Add(libGame.Id))
        {
            try
            {
                var res = await LibraryPageServices.Bridge.ResolveArtworkAsync(new[] { libGame.Id });
                if (!IsCurrentLoad(generation)) return;
                if (res.Snapshot is not null) MatchInstalledGame(res.Snapshot.Games);
                RebuildAndRender();
            }
            catch
            {
                // Arte complementar.
            }
        }
    }

    private void RebuildAndRender()
    {
        if (_target is null) return;
        _state = GameDetailsLogic.BuildState(
            _target,
            _catalogGame,
            _installedGame,
            _quickAccess,
            _history,
            _stability,
            path => Artwork.FirstExisting(path) is not null);

        RenderHero(_state);
        RenderHistoryAndStability();
    }

    private void MainScroll_ViewChanged(object? sender, ScrollViewerViewChangedEventArgs e)
    {
        if (IsLoaded) ShellChrome.Shell?.ScrollBackdrop(MainScroll.VerticalOffset);
    }

    private void RenderHero(GameDetailsState state)
    {
        ContextLabelText.Text = state.ContextLabel.ToUpper(CultureInfo.CurrentCulture);
        GameTitleText.Text = state.Title;

        // Só a arte horizontal: capa esticada vira borrão atrás do título.
        var artPath = Artwork.FirstExisting(state.WidePath);
        ShellChrome.Shell?.SetBackdrop(artPath);
        ShellChrome.Shell?.ScrollBackdrop(MainScroll.VerticalOffset);

        IgdbCreditText.Visibility = state.HasIgdbCredit && artPath is not null
            ? Visibility.Visible
            : Visibility.Collapsed;

        LatestMarkerHost.Children.Clear();
        if (state.LatestTest is { } latest)
        {
            var tone = Verdicts.ToneOf(latest.Verdict);
            var headline = Verdicts.Headline(latest.Verdict, latest.Headline);
            LatestMarkerHost.Children.Add(Verdicts.Marker(tone, 10));

            var parts = new List<string> { headline };
            if (latest.CapturedAtEpochMs is { } ms && ms > 0)
            {
                parts.Add(HomeStateResolver.FormatRelativeAge(ms, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()));
            }
            if (tone != VerdictTone.Unknown && latest.PingMs is { } ping)
            {
                parts.Add(string.Format(LocalizationService.Instance.EffectiveCulture, "{0:0} ms", ping));
            }
            LatestStatusText.Text = string.Join(" · ", parts);
        }
        else
        {
            LatestMarkerHost.Children.Add(Verdicts.Marker(VerdictTone.Unknown, 10));
            LatestStatusText.Text = state.IsSolo
                ? Strings.Tr("Jogo solo · sem servidor para medir")
                : Strings.Tr("Sem testes neste jogo ainda");
        }

        TestNowBtn.Visibility = state.CanTest ? Visibility.Visible : Visibility.Collapsed;
        AutomationProperties.SetName(TestNowBtn, Strings.Format("Testar {0} agora", state.Title));

        LaunchBtn.Visibility = state.IsInstalled && state.IsLaunchable ? Visibility.Visible : Visibility.Collapsed;
        QuickAccessBtn.Visibility = state.CanAddToQuickAccess ? Visibility.Visible : Visibility.Collapsed;

        if (state.CanAddToQuickAccess)
        {
            QuickAccessIcon.Data = state.IsInQuickAccess ? GameCoverFactory.CheckIconPath : GameCoverFactory.PlusIconPath;
            QuickAccessBtnText.Text = state.IsInQuickAccess
                ? Strings.Tr("No Acesso Rápido")
                : Strings.Tr("Acesso Rápido");
            var qaLabel = state.IsInQuickAccess
                ? Strings.Format("Remover {0} do Acesso Rápido", state.Title)
                : Strings.Format("Adicionar {0} ao Acesso Rápido", state.Title);
            AutomationProperties.SetName(QuickAccessBtn, qaLabel);
        }
    }

    private void RenderHistoryAndStability()
    {
        TestsListPanel.Children.Clear();
        StabilityMarkerHost.Children.Clear();
        StabilityRingsHost.Children.Clear();

        TestsLoadingPanel.Visibility = _historyLoading ? Visibility.Visible : Visibility.Collapsed;
        if (_historyError is not null && !_historyLoading)
        {
            TestsErrorDesc.Text = EngineErrorFormatter.Format(_historyError, "Não foi possível consultar o histórico agora.");
            TestsErrorCard.Visibility = Visibility.Visible;
            TestsEmptyCard.Visibility = Visibility.Collapsed;
        }
        else
        {
            TestsErrorCard.Visibility = Visibility.Collapsed;
        }

        var tests = _state?.GameTests ?? Array.Empty<EngineHistoryEntry>();
        TestsEmptyCard.Visibility = !_historyLoading && _historyError is null && tests.Count == 0
            ? Visibility.Visible
            : Visibility.Collapsed;

        var culture = LocalizationService.Instance.EffectiveCulture;
        var surface = (Brush)Application.Current.Resources["SurfaceBrush"];
        var pri = (Brush)Application.Current.Resources["TextPrimaryBrush"];
        var sec = (Brush)Application.Current.Resources["TextSecondaryBrush"];
        var techFont = (FontFamily)Application.Current.Resources["TechnicalFont"];
        var bodySemi = (FontFamily)Application.Current.Resources["BodySemiBoldFont"];

        foreach (var entry in tests.Take(8))
        {
            var tone = Verdicts.ToneOf(entry.Verdict);
            var headline = Verdicts.Headline(entry.Verdict, entry.Headline);
            var timeLabel = entry.CapturedAtEpochMs is { } ms && ms > 0
                ? DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("dd/MM, HH:mm", culture)
                : "—";

            var metaParts = new List<string>();
            if (tone != VerdictTone.Unknown && entry.PingMs is { } ping)
            {
                metaParts.Add($"{ping.ToString("0.#", culture)} ms");
                if (entry.JitterMs is { } jitter) metaParts.Add($"{jitter.ToString("0.#", culture)} ms {Strings.Tr("jitter")}");
                if (entry.PacketLossPercentage is { } loss) metaParts.Add($"{loss.ToString("0.#", culture)}%");
            }
            else
            {
                metaParts.Add(Strings.Tr("Sem base suficiente"));
            }

            var rowGrid = new Grid { ColumnSpacing = 12 };
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            rowGrid.Children.Add(Verdicts.Marker(tone, 10));

            var textStack = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
            textStack.Children.Add(new TextBlock
            {
                Text = timeLabel,
                FontFamily = bodySemi,
                FontSize = 14,
                Foreground = pri,
            });
            textStack.Children.Add(new TextBlock
            {
                Text = headline.ToUpper(culture),
                FontFamily = techFont,
                FontSize = 11,
                Foreground = new SolidColorBrush(Verdicts.ColorOf(tone)),
            });
            textStack.Children.Add(new TextBlock
            {
                Text = string.Join(" · ", metaParts),
                FontFamily = techFont,
                FontSize = 11,
                Foreground = sec,
            });
            Grid.SetColumn(textStack, 1);
            rowGrid.Children.Add(textStack);

            var chev = new SvgIcon { Data = Glyphs.ChevronRight, Size = 16, Foreground = sec, VerticalAlignment = VerticalAlignment.Center };
            Grid.SetColumn(chev, 2);
            rowGrid.Children.Add(chev);

            var rowBtn = new Button
            {
                Content = rowGrid,
                Background = surface,
                CornerRadius = new CornerRadius(12),
                BorderThickness = new Thickness(0),
                Padding = new Thickness(16, 12, 16, 12),
                MinHeight = 56,
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Stretch,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(rowBtn, $"{timeLabel}, {headline}, {string.Join(", ", metaParts)}");
            var captured = entry;
            rowBtn.Click += (_, _) => OpenInlineDetails(captured);
            Fluid.Feedback(rowBtn, scale: 1.008f, lift: -1f);
            TestsListPanel.Children.Add(rowBtn);
        }

        // Evolução do ping (estritamente a partir de history.stability)
        var stability = _state?.Stability ?? EngineStabilitySummary.Empty;
        StabilityMarkerHost.Children.Add(Verdicts.Marker(stability.StabilityTone, 10));
        StabilityHeadlineText.Text = stability.Headline;

        if (stability.HasSummary && stability.StabilityPercentage is { } pct)
        {
            StabilityPctText.Text = string.Format(culture, "{0}%", pct);
            StabilityPctText.Foreground = new SolidColorBrush(Verdicts.ColorOf(stability.StabilityTone));
            StabilityPctText.Visibility = Visibility.Visible;
        }
        else
        {
            StabilityPctText.Visibility = Visibility.Collapsed;
        }

        if (stability.Points.Count > 0)
        {
            var chartColor = stability.HasMixedContexts
                ? Color.FromArgb(0xFF, 0x8A, 0x93, 0xA0)
                : Verdicts.ColorOf(stability.StabilityTone);
            StabilityChartHost.Child = TelemetryCharts.StabilityChart(stability.Points, chartColor);
            StabilityChartHost.Visibility = Visibility.Visible;
        }
        else
        {
            StabilityChartHost.Child = null;
            StabilityChartHost.Visibility = Visibility.Collapsed;
        }

        var hints = new List<string>();
        if (!stability.CanDrawCurve)
        {
            hints.Add(Strings.Tr("Faça pelo menos 3 testes na mesma rede para ver a evolução."));
        }
        if (stability.InconclusiveCount > 0)
        {
            hints.Add(stability.InconclusiveCount == 1
                ? Strings.Tr("1 inconclusivo")
                : Strings.Format("{0} inconclusivos", stability.InconclusiveCount));
        }
        if (hints.Count > 0)
        {
            StabilityHintText.Text = string.Join(" · ", hints);
            StabilityHintText.Visibility = Visibility.Visible;
        }
        else
        {
            StabilityHintText.Visibility = Visibility.Collapsed;
        }

        if (stability.HasSummary && stability.Rings is { } rings)
        {
            StabilityRingsHost.Visibility = Visibility.Visible;
            AddStabilityRing(Strings.Tr("PING MÉD"), rings.Ping, "ms", showPlus: false, culture);
            AddStabilityRing(Strings.Tr("JITTER"), rings.Jitter, "ms", showPlus: false, culture);
            AddStabilityRing(Strings.Tr("PERDA"), rings.Loss, "%", showPlus: false, culture);
            AddStabilityRing(Strings.Tr("SOB CARGA"), rings.Load, "ms", showPlus: true, culture);
        }
        else
        {
            StabilityRingsHost.Visibility = Visibility.Collapsed;
        }

        OpenHistoryBtn.Visibility = tests.Count > 0 || stability.HasData ? Visibility.Visible : Visibility.Collapsed;
    }

    private void AddStabilityRing(string label, EngineStabilityRingMetric metric, string unit, bool showPlus, CultureInfo culture)
    {
        var valueText = metric.Value is { } val
            ? (showPlus && val >= 0 ? $"+{val.ToString("0.#", culture)}" : val.ToString("0.#", culture))
            : "—";
        var gauge = TelemetryCharts.RingMetricGauge(
            label,
            valueText,
            metric.Value.HasValue ? unit : null,
            Verdicts.ColorOf(metric.Tone),
            metric.Tone,
            metric.FillRatio,
            ringSize: 48);
        StabilityRingsHost.Children.Add(gauge);
    }

    private void OpenInlineDetails(EngineHistoryEntry entry)
    {
        _lastFocusedBeforeInlineDetails = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;
        InlineDetailsView.Show(DiagnosticFlowLogic.BuildDetails(entry));
        MainScroll.Visibility = Visibility.Collapsed;
        DetailsScroll.Visibility = Visibility.Visible;
    }

    private void CloseInlineDetails()
    {
        DetailsScroll.Visibility = Visibility.Collapsed;
        MainScroll.Visibility = Visibility.Visible;
        var restore = _lastFocusedBeforeInlineDetails;
        _lastFocusedBeforeInlineDetails = null;
        if (restore is not null)
        {
            DispatcherQueue.TryEnqueue(() =>
            {
                if (IsLoaded && restore.IsLoaded && restore.IsEnabled)
                {
                    restore.Focus(FocusState.Keyboard);
                }
            });
        }
    }

    private void CopyDetailsToClipboard(string text)
    {
        if (string.IsNullOrWhiteSpace(text)) return;
        try
        {
            var pkg = new Windows.ApplicationModel.DataTransfer.DataPackage();
            pkg.SetText(text);
            Windows.ApplicationModel.DataTransfer.Clipboard.SetContent(pkg);
            ShellChrome.Shell?.ShowToast(Strings.Tr("Resultado copiado."));
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar agora."));
        }
    }

    private void GoBack_Click(object sender, RoutedEventArgs e)
    {
        if (DetailsScroll.Visibility == Visibility.Visible)
        {
            CloseInlineDetails();
            return;
        }
        if (ShellChrome.Shell is { } shell)
        {
            shell.NavigateBackFromOverlay();
        }
        else if (Frame.CanGoBack)
        {
            Frame.GoBack();
        }
        else
        {
            ShellNavigation.Navigate(NavigationRoute.Library);
        }
    }

    private void TestNow_Click(object sender, RoutedEventArgs e)
    {
        if (_state is null || !_state.CanTest) return;
        ShellNavigation.ConfirmDiagnostic(_state.DiagnosticGameId, _state.Title);
    }

    private async void Launch_Click(object sender, RoutedEventArgs e)
    {
        if (_state is null || !_state.IsInstalled || !_state.IsLaunchable || string.IsNullOrWhiteSpace(_state.LibraryGameId)) return;
        ShellChrome.Shell?.ShowToast(Strings.Format("Abrindo {0}…", _state.Title));
        try
        {
            var result = await LibraryPageServices.Bridge.LaunchAsync(_state.LibraryGameId);
            if (!result.Succeeded && !string.IsNullOrWhiteSpace(result.Message))
            {
                ShellChrome.Shell?.ShowToast(result.Message!);
            }
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível pedir a abertura do jogo."));
        }
    }

    private async void QuickAccess_Click(object sender, RoutedEventArgs e)
    {
        if (_state is null || !_state.CanAddToQuickAccess || string.IsNullOrWhiteSpace(_state.DiagnosticGameId)) return;

        var gateway = new EngineQuickAccessGateway(WinUiEngineComposition.Client);
        var outcome = await QuickAccessCoordinator.ToggleAsync(gateway, _state.DiagnosticGameId, _state.Title, _quickAccess.Items);

        if (outcome.Kind == QuickAccessOutcomeKind.Updated && outcome.List is not null)
        {
            _quickAccess = outcome.List;
            RebuildAndRender();
            return;
        }

        if (outcome.Kind == QuickAccessOutcomeKind.Full && XamlRoot is not null)
        {
            var removeId = await QuickAccessReplaceDialog.PickGameToReplaceAsync(XamlRoot, _state.Title, outcome.CurrentItems);
            if (string.IsNullOrWhiteSpace(removeId)) return;

            var replaced = await QuickAccessCoordinator.ReplaceAsync(gateway, removeId, _state.DiagnosticGameId);
            if (replaced.Kind == QuickAccessOutcomeKind.Updated && replaced.List is not null)
            {
                _quickAccess = replaced.List;
                RebuildAndRender();
            }
            else if (!string.IsNullOrWhiteSpace(replaced.ErrorMessage))
            {
                ShellChrome.Shell?.ShowToast(replaced.ErrorMessage);
            }
            return;
        }

        if (!string.IsNullOrWhiteSpace(outcome.ErrorMessage))
        {
            ShellChrome.Shell?.ShowToast(outcome.ErrorMessage);
        }
    }

    private void OpenHistory_Click(object sender, RoutedEventArgs e)
    {
        if (_state is not null)
        {
            ShellNavigation.OpenHistory(_state.DiagnosticGameId ?? _state.Title, _state.Title);
        }
    }

    private async void RetryHistory_Click(object sender, RoutedEventArgs e)
    {
        var generation = _loadGeneration;
        try
        {
            await RefreshHistoryAndStabilityAsync(generation);
            if (IsCurrentLoad(generation)) RebuildAndRender();
        }
        catch
        {
            // Erro já tratado por RefreshHistoryAndStabilityAsync.
        }
    }
}
