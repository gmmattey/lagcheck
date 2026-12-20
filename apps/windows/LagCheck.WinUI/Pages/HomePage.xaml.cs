using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.UI;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Home;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.PlatformStatus;

namespace LagCheck.WinUI.Pages;

/// <summary>
/// Início: herói do último jogo testado (ou estado vazio honesto), Acesso Rápido (3 vagas),
/// Populares (6 primeiros do servidor), cartão do último teste e status das plataformas.
/// </summary>
public sealed partial class HomePage : Page
{
    private readonly List<EngineCatalogGame> _catalogGames = new();
    private readonly HashSet<string> _requestedArtworkIds = new(StringComparer.OrdinalIgnoreCase);
    private IReadOnlyList<EngineHistoryEntry> _history = Array.Empty<EngineHistoryEntry>();
    private IReadOnlyList<LibraryGame> _libraryGames = Array.Empty<LibraryGame>();
    private QuickAccessList _quickAccess = new(3, Array.Empty<QuickAccessItem>());
    private PlatformStatusSnapshot? _platformSnapshot;
    private EngineCatalogSnapshot? _catalogSnapshot;
    private bool _catalogLoading = true;
    private bool _catalogFailed;
    private Exception? _catalogError;
    private bool _wired;
    private int _loadGeneration;
    private HomeHeroModel _currentHero = HomeStateResolver.ResolveHero(null, null, null);

    public HomePage()
    {
        InitializeComponent();
        LocalizeUI();
        Fluid.Feedback(HeroPrimaryBtn);
        Fluid.Feedback(HeroLaunchBtn);
        Fluid.Feedback(HeroSwitchBtn);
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

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        LocalizeUI();
        RenderAll();
    });

    private void OnCatalogArtworkReceived(object? sender, EngineCatalogArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        var updated = false;
        for (var i = 0; i < _catalogGames.Count; i++)
        {
            if (string.Equals(_catalogGames[i].Id, item.Id, StringComparison.OrdinalIgnoreCase))
            {
                _catalogGames[i] = _catalogGames[i] with
                {
                    ArtworkResource = item.CoverPath ?? _catalogGames[i].ArtworkResource,
                    WidePath = item.WidePath ?? _catalogGames[i].WidePath,
                };
                updated = true;
            }
        }
        if (updated) RenderAll();
    });

    private void OnLibraryArtworkReceived(object? sender, EngineLibraryArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        var (updated, changed) = LibraryArtworkMerger.Apply(_libraryGames, item);
        if (!changed) return;
        _libraryGames = updated;
        RenderAll();
    });

    private void OnLibrarySnapshotUpdated(object? sender, LibrarySnapshot snapshot) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        _libraryGames = snapshot.Games;
        RenderAll();
    });

    private void OnDiagnosticResultReceived(object? sender, DiagnosticResult result) => DispatcherQueue.TryEnqueue(async () =>
    {
        if (!IsLoaded) return;
        var generation = _loadGeneration;
        try
        {
            await LoadHistoryAndQuickAccessAsync(generation);
            if (IsCurrentLoad(generation)) RenderAll();
        }
        catch
        {
            // Atualização em segundo plano nunca derruba a interface.
        }
    });

    private void LocalizeUI()
    {
        HeroLaunchText.Text = Strings.Tr("Abrir jogo");
        HeroSwitchBtn.Content = Strings.Tr("Trocar jogo");
        QuickAccessHeader.Text = Strings.Tr("ACESSO RÁPIDO · TESTA EM 1 CLIQUE");
        PopularHeader.Text = Strings.Tr("POPULARES");
        PopularStaleText.Text = Strings.Tr("Catálogo salvo no PC");
        PopularRefreshBtn.Content = Strings.Tr("Atualizar");
        PopularLoadingText.Text = Strings.Tr("Carregando jogos…");
        PopularErrorTitle.Text = Strings.Tr("Não deu pra carregar os jogos");
        PopularErrorDesc.Text = Strings.Tr("Conecte à internet uma vez. Depois a lista fica salva neste PC.");
        PopularRetryBtn.Content = Strings.Tr("TENTAR DE NOVO");
        LastTestLabel.Text = Strings.Tr("ÚLTIMO TESTE");

        AutomationProperties.SetName(HeroLaunchBtn, Strings.Tr("Abrir jogo"));
        AutomationProperties.SetName(HeroSwitchBtn, Strings.Tr("Trocar jogo"));
        AutomationProperties.SetName(PopularRetryBtn, Strings.Tr("TENTAR DE NOVO"));
    }

    private async void HomePage_Loaded(object sender, RoutedEventArgs e)
    {
        var generation = ++_loadGeneration;
        Wire();
        LocalizeUI();
        ApplyResponsiveSizing();
        RenderAll();

        await Task.WhenAll(
            LoadCatalogAsync(generation, forceRefresh: false),
            LoadHistoryAndQuickAccessAsync(generation),
            LoadLibraryAsync(generation),
            LoadPlatformStatusAsync(generation));

        if (!IsCurrentLoad(generation)) return;
        RenderAll();
        _ = ResolveVisibleArtworkAsync(generation);
    }

    private void HomePage_Unloaded(object sender, RoutedEventArgs e)
    {
        ++_loadGeneration;
        Unwire();
    }

    private void HomePage_SizeChanged(object sender, SizeChangedEventArgs e)
    {
        ApplyResponsiveSizing();
        RenderAll();
    }

    private void PageScroll_ViewChanged(object? sender, ScrollViewerViewChangedEventArgs e)
    {
        if (IsLoaded) ShellChrome.Shell?.ScrollBackdrop(PageScroll.VerticalOffset);
    }

    private bool IsCurrentLoad(int generation) => IsLoaded && generation == _loadGeneration;

    private async Task LoadCatalogAsync(int generation, bool forceRefresh)
    {
        _catalogLoading = true;
        _catalogFailed = false;
        _catalogError = null;
        try
        {
            var bridge = CatalogPageServices.Bridge;
            var snapshot = forceRefresh
                ? await bridge.RefreshAllV2Async(force: true)
                : await bridge.LoadAllSnapshotV2Async();

            if (!IsCurrentLoad(generation)) return;
            _catalogSnapshot = snapshot;
            _catalogGames.Clear();
            _catalogGames.AddRange(snapshot.Games);
            _catalogFailed = string.Equals(snapshot.Status, "missing", StringComparison.OrdinalIgnoreCase) && snapshot.Games.Count == 0;
        }
        catch (DiagnosticEngineException ex)
        {
            if (!IsCurrentLoad(generation)) return;
            _catalogError = ex;
            _catalogFailed = true;
        }
        catch (Exception ex)
        {
            if (!IsCurrentLoad(generation)) return;
            _catalogError = ex;
            _catalogFailed = true;
        }
        finally
        {
            if (IsCurrentLoad(generation)) _catalogLoading = false;
        }
    }

    private async Task LoadHistoryAndQuickAccessAsync(int generation)
    {
        var client = WinUiEngineComposition.Client;
        try
        {
            var historyTask = client.GetHistorySnapshotAsync();
            var quickTask = client.GetQuickAccessAsync();
            await Task.WhenAll(historyTask, quickTask);
            if (!IsCurrentLoad(generation)) return;
            _history = historyTask.Result;
            _quickAccess = quickTask.Result;
        }
        catch
        {
            // Mantém estado atual sem inventar dados.
        }
    }

    private async Task LoadLibraryAsync(int generation)
    {
        try
        {
            var snapshot = await LibraryPageServices.Bridge.GetSnapshotAsync();
            if (!IsCurrentLoad(generation)) return;
            _libraryGames = snapshot.Games;
        }
        catch
        {
            // Biblioteca opcional para badge "NO PC" e botão "Abrir jogo".
        }
    }

    private async Task LoadPlatformStatusAsync(int generation)
    {
        try
        {
            var snapshot = await PlatformStatusServices.Client.GetSnapshotAsync();
            if (!IsCurrentLoad(generation)) return;
            _platformSnapshot = snapshot;
        }
        catch
        {
            // PlatformStatusClient já devolve snapshot seguro sem exceção em rede falha.
        }
    }

    private async Task ResolveVisibleArtworkAsync(int generation)
    {
        var visibleIds = new List<string>();
        if (_currentHero.GameId is { } heroId) visibleIds.Add(heroId);
        foreach (var item in _quickAccess.Items.Take(3)) visibleIds.Add(item.GameId);
        foreach (var pop in CatalogLogic.PickPopularGames(_catalogGames)) visibleIds.Add(pop.Id);
        var latest = HomeStateResolver.ResolveLatestTest(_history, _catalogGames, _libraryGames);
        if (latest.GameId is { } latestId) visibleIds.Add(latestId);

        var catalogById = _catalogGames.ToDictionary(g => g.Id, StringComparer.OrdinalIgnoreCase);
        var batch = CatalogLogic.TakeArtworkBatch(
            visibleIds,
            id => catalogById.TryGetValue(id, out var g)
                && Artwork.FirstExisting(g.CoverPath) is not null
                && (id != _currentHero.GameId || Artwork.FirstExisting(g.WidePath) is not null),
            _requestedArtworkIds,
            CatalogLogic.MaxArtworkBatchSize);

        if (batch.Count == 0) return;

        try
        {
            await CatalogPageServices.Bridge.ResolveArtworkAsync(batch);
            if (!IsCurrentLoad(generation)) return;
            // Atualiza o snapshot local para refletir widePath/coverPath gravados.
            var refreshed = await CatalogPageServices.Bridge.LoadAllSnapshotV2Async();
            if (!IsCurrentLoad(generation)) return;
            _catalogSnapshot = refreshed;
            _catalogGames.Clear();
            _catalogGames.AddRange(refreshed.Games);
            RenderAll();
        }
        catch
        {
            // Sem capa na rede/cache, as miniaturas neutras continuam visíveis.
        }
    }

    private bool IsCompactLayout => (ActualHeight > 0 && ActualHeight < 660) || (ActualWidth > 0 && ActualWidth < 1100);

    private void ApplyResponsiveSizing()
    {
        var compact = IsCompactLayout;
        Stage.MinHeight = Math.Max(0, ActualHeight);
        var art = Math.Clamp((ActualHeight + 64) * 0.545, 320, 640);
        HeroContainer.MinHeight = Math.Max(compact ? 185 : 250, Math.Min(art - 72, ActualHeight - 372));
        HeroTitleText.FontSize = compact ? 44 : 62;
        HeroTitleText.LineHeight = compact ? 42 : 59;
        HeroActionsRow.Orientation = ActualWidth > 0 && ActualWidth < 680 ? Orientation.Vertical : Orientation.Horizontal;

        if (ActualWidth > 0 && ActualWidth < 1080)
        {
            LastTestCardBtn.MinWidth = 280;
            LastTestCardBtn.MaxWidth = ActualWidth < 1000 ? 440 : 560;
            Grid.SetColumn(FooterRightPanel, 0);
            Grid.SetRow(FooterRightPanel, 1);
            FooterRightPanel.HorizontalAlignment = HorizontalAlignment.Left;
            if (FooterGrid.RowDefinitions.Count < 2)
            {
                FooterGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
                FooterGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            }
        }
        else
        {
            LastTestCardBtn.MinWidth = 340;
            LastTestCardBtn.MaxWidth = 560;
            FooterGrid.RowDefinitions.Clear();
            Grid.SetColumn(FooterRightPanel, 1);
            Grid.SetRow(FooterRightPanel, 0);
            FooterRightPanel.HorizontalAlignment = HorizontalAlignment.Right;
        }
    }

    private void RenderAll()
    {
        var nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var hasIgdbArt = false;

        RenderHero(nowMs, ref hasIgdbArt);
        RenderQuickAccess(ref hasIgdbArt);
        RenderPopular(ref hasIgdbArt);
        RenderLatestTest(nowMs, ref hasIgdbArt);
        RenderPlatformStatus();

        IgdbCreditText.Visibility = hasIgdbArt ? Visibility.Visible : Visibility.Collapsed;
    }

    private void RenderHero(long nowMs, ref bool hasIgdbArt)
    {
        _currentHero = HomeStateResolver.ResolveHero(_history, _catalogGames, _libraryGames);
        HeroContextText.Text = _currentHero.ContextLine.ToUpperInvariant();
        HeroTitleText.Text = _currentHero.Title;

        var widePath = Artwork.FirstExisting(_currentHero.WideArtworkPath);
        if (widePath is not null)
        {
            hasIgdbArt = true;
            if (IsLoaded)
            {
                ShellChrome.Shell?.SetBackdrop(widePath);
                ShellChrome.Shell?.ScrollBackdrop(PageScroll.VerticalOffset);
            }
        }
        else if (IsLoaded)
        {
            ShellChrome.Shell?.ClearBackdrop();
        }

        if (_currentHero.Kind == HomeHeroKind.Empty)
        {
            HeroEmptySubtitle.Text = Strings.Tr("Faça um teste geral ou escolha um jogo para ver como está sua rota.");
            HeroEmptySubtitle.Visibility = Visibility.Visible;
            HeroVerdictRow.Visibility = Visibility.Collapsed;
            HeroPrimaryBtn.Content = Strings.Tr("TESTAR AGORA");
            AutomationProperties.SetName(HeroPrimaryBtn, Strings.Tr("Testar conexão geral"));
            HeroLaunchBtn.Visibility = Visibility.Collapsed;
            HeroSwitchBtn.Content = Strings.Tr("Escolher jogo");
            AutomationProperties.SetName(HeroSwitchBtn, Strings.Tr("Escolher jogo"));
            return;
        }

        HeroEmptySubtitle.Visibility = Visibility.Collapsed;
        HeroVerdictRow.Visibility = Visibility.Visible;
        HeroVerdictMarkerHost.Children.Clear();
        var tone = Verdicts.ToneOf(_currentHero.Verdict);
        HeroVerdictMarkerHost.Children.Add(Verdicts.Marker(tone, 10));
        HeroVerdictText.Text = HomeStateResolver.FormatHeroStatusLine(_currentHero, nowMs);

        HeroPrimaryBtn.Content = Strings.Tr("TESTAR AGORA");
        AutomationProperties.SetName(HeroPrimaryBtn, Strings.Format("Testar {0} agora", _currentHero.Title));
        HeroLaunchBtn.Visibility = _currentHero.CanLaunch ? Visibility.Visible : Visibility.Collapsed;
        HeroSwitchBtn.Content = Strings.Tr("Trocar jogo");
        AutomationProperties.SetName(HeroSwitchBtn, Strings.Tr("Trocar jogo"));
    }

    private void RenderQuickAccess(ref bool hasIgdbArt)
    {
        QuickAccessPanel.Children.Clear();
        var compact = IsCompactLayout;
        var cardW = compact ? 92d : 108d;
        var cardH = compact ? 123d : 144d;

        var slots = HomeStateResolver.BuildQuickAccessSlots(_quickAccess, _libraryGames, _catalogGames);
        var maxSlots = Math.Max(3, _quickAccess.MaxSlots);

        foreach (var slot in slots.Take(maxSlots))
        {
            if (Artwork.FirstExisting(slot.CoverPath) is not null) hasIgdbArt = true;
            var handles = GameCoverFactory.CreateCard(cardW, cardH, showTitle: true, titleFontSize: 13, includeQuickAccessButton: false);
            GameCoverFactory.BindCard(handles, slot.Name, slot.CoverPath, slot.IsInstalled, isInQuickAccess: true, decodeWidth: 216, accessibleHint: Strings.Tr("Acesso rápido"));
            var captured = slot;
            handles.MainButton.Click += (_, _) => ShellNavigation.NavigateToDiagnostic(captured.GameId, captured.Name);
            QuickAccessPanel.Children.Add(handles.Root);
        }

        for (var i = slots.Count; i < maxSlots; i++)
        {
            var emptyStack = new StackPanel
            {
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
                Spacing = 6,
            };
            emptyStack.Children.Add(new SvgIcon
            {
                Data = GameCoverFactory.PlusIconPath,
                Size = 20,
                Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
                HorizontalAlignment = HorizontalAlignment.Center,
            });
            emptyStack.Children.Add(new TextBlock
            {
                Text = Strings.Tr("Adicionar"),
                FontSize = 12,
                Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
                HorizontalAlignment = HorizontalAlignment.Center,
            });

            var emptyBtn = new Button
            {
                Width = cardW,
                Height = cardH,
                MinHeight = 40,
                CornerRadius = new CornerRadius(8),
                BorderThickness = new Thickness(0),
                Padding = new Thickness(8),
                Background = (Brush)Application.Current.Resources["SurfaceBrush"],
                UseSystemFocusVisuals = true,
                Content = emptyStack,
            };
            AutomationProperties.SetName(emptyBtn, Strings.Tr("Adicionar jogo ao Acesso Rápido"));
            emptyBtn.Click += (_, _) => ShellNavigation.Navigate(NavigationRoute.Library);
            QuickAccessPanel.Children.Add(emptyBtn);
        }
    }

    private void RenderPopular(ref bool hasIgdbArt)
    {
        PopularPanel.Children.Clear();
        var state = CatalogLogic.ResolveLoadState(_catalogSnapshot, _catalogLoading, _catalogFailed);

        PopularLoadingPanel.Visibility = state == CatalogLoadState.Loading ? Visibility.Visible : Visibility.Collapsed;
        PopularErrorPanel.Visibility = state == CatalogLoadState.Unavailable ? Visibility.Visible : Visibility.Collapsed;
        PopularStaleBadge.Visibility = state == CatalogLoadState.Stale ? Visibility.Visible : Visibility.Collapsed;
        PopularRefreshBtn.Visibility = state == CatalogLoadState.Stale ? Visibility.Visible : Visibility.Collapsed;

        if (state == CatalogLoadState.Unavailable)
        {
            PopularErrorTitle.Text = Strings.Tr("Não deu pra carregar os jogos");
            PopularErrorDesc.Text = _catalogError is not null && !EngineErrorFormatter.IsCatalogConnectivityError(_catalogError)
                ? EngineErrorFormatter.Format(_catalogError, "O serviço local de medição não respondeu. Tente de novo.")
                : Strings.Tr("Conecte à internet uma vez. Depois a lista fica salva neste PC.");
        }

        if (state is CatalogLoadState.Loading or CatalogLoadState.Unavailable)
        {
            PopularPanel.Visibility = Visibility.Collapsed;
            return;
        }

        PopularPanel.Visibility = Visibility.Visible;
        var compact = IsCompactLayout;
        var cardW = compact ? 92d : 108d;
        var cardH = compact ? 123d : 144d;
        var maxPopular = CatalogLogic.MaxPopularCount;

        var installedIds = HomeStateResolver.BuildInstalledCatalogIds(_libraryGames);
        var popular = CatalogLogic.PickPopularGames(_catalogGames, maxPopular);

        foreach (var game in popular)
        {
            if (Artwork.FirstExisting(game.CoverPath) is not null) hasIgdbArt = true;
            var handles = GameCoverFactory.CreateCard(cardW, cardH, showTitle: true, titleFontSize: 13, includeQuickAccessButton: false);
            var isInstalled = installedIds.Contains(game.Id);
            GameCoverFactory.BindCard(handles, game.Name, game.CoverPath, isInstalled, isInQuickAccess: false, decodeWidth: 216);
            var captured = game;
            handles.MainButton.Click += (_, _) => ShellNavigation.ConfirmDiagnostic(captured.Id, captured.Name);
            PopularPanel.Children.Add(handles.Root);
        }
    }

    private void RenderLatestTest(long nowMs, ref bool hasIgdbArt)
    {
        var latest = HomeStateResolver.ResolveLatestTest(_history, _catalogGames, _libraryGames);
        LastTestThumbHost.Children.Clear();
        LastTestMarkerHost.Children.Clear();

        if (!latest.HasEntry)
        {
            LastTestCardBtn.Visibility = Visibility.Collapsed;
            return;
        }
        LastTestCardBtn.Visibility = Visibility.Visible;

        if (Artwork.FirstExisting(latest.CoverArtworkPath) is not null) hasIgdbArt = true;
        LastTestThumbHost.Children.Add(GameCoverFactory.CreateThumbnailBox(36, 48, latest.CoverArtworkPath, latest.Title, 72));
        LastTestGameText.Text = latest.Title;

        var tone = Verdicts.ToneOf(latest.Verdict);
        var verdictHeadline = Verdicts.Headline(latest.Verdict, latest.Headline);
        LastTestVerdictRow.Visibility = Visibility.Visible;
        LastTestMarkerHost.Children.Add(Verdicts.Marker(tone, 8));
        LastTestVerdictText.Text = verdictHeadline;
        LastTestVerdictText.Foreground = new SolidColorBrush(Verdicts.ColorOf(tone));

        var timeLabel = latest.CapturedAtEpochMs is { } ms && ms > 0
            ? HomeStateResolver.FormatTimestampLabel(ms, nowMs)
            : string.Empty;
        LastTestTimeText.Text = timeLabel;
        AutomationProperties.SetName(LastTestCardBtn, $"{Strings.Tr("Último teste")}: {latest.Title}, {verdictHeadline}, {timeLabel}");
    }

    private void RenderPlatformStatus()
    {
        PlatformStatusPanel.Children.Clear();
        var items = HomeStateResolver.BuildPlatformItems(_platformSnapshot);
        if (items.Count == 0 || items.All(item => item.State == PlatformServiceState.Unknown))
        {
            var unavailableText = Strings.Tr("Status das plataformas indisponível");
            var unavailableNote = Strings.Tr("Consulta do site; não cobre todos os serviços da plataforma.");
            var unavailableBtn = new Button
            {
                Background = new SolidColorBrush(Color.FromArgb(0, 0, 0, 0)),
                BorderThickness = new Thickness(0),
                MinHeight = 40,
                Padding = new Thickness(6, 0, 6, 0),
                CornerRadius = new CornerRadius(8),
                UseSystemFocusVisuals = true,
                Content = new TextBlock
                {
                    Text = unavailableText,
                    FontSize = 12,
                    Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
                    VerticalAlignment = VerticalAlignment.Center,
                },
            };
            AutomationProperties.SetName(unavailableBtn, $"{unavailableText}. {unavailableNote}");
            ToolTipService.SetToolTip(unavailableBtn, unavailableNote);
            unavailableBtn.Click += (_, _) => ShellChrome.Shell?.ShowToast(unavailableNote);
            PlatformStatusPanel.Children.Add(unavailableBtn);
            return;
        }

        foreach (var item in items)
        {
            var color = item.State switch
            {
                PlatformServiceState.Operational => Color.FromArgb(255, 0x22, 0xC5, 0x5E),
                PlatformServiceState.Degraded => Color.FromArgb(255, 0xF5, 0x9E, 0x0B),
                PlatformServiceState.Outage => Color.FromArgb(255, 0xFF, 0x5A, 0x36),
                _ => Color.FromArgb(255, 0x8A, 0x93, 0xA0),
            };

            var row = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 7,
                VerticalAlignment = VerticalAlignment.Center,
            };
            row.Children.Add(new Ellipse
            {
                Width = 7,
                Height = 7,
                Fill = new SolidColorBrush(color),
                VerticalAlignment = VerticalAlignment.Center,
            });
            row.Children.Add(new TextBlock
            {
                Text = item.StatusText,
                FontSize = 12,
                Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
                VerticalAlignment = VerticalAlignment.Center,
            });

            var accessibleLabel = item.AccessibleLabel;
            var btn = new Button
            {
                Background = new SolidColorBrush(Color.FromArgb(0, 0, 0, 0)),
                BorderThickness = new Thickness(0),
                MinHeight = 40,
                Padding = new Thickness(6, 0, 6, 0),
                CornerRadius = new CornerRadius(8),
                UseSystemFocusVisuals = true,
                Content = row,
            };
            AutomationProperties.SetName(btn, accessibleLabel);
            ToolTipService.SetToolTip(btn, accessibleLabel);
            btn.Click += (_, _) => ShellChrome.Shell?.ShowToast(accessibleLabel);
            PlatformStatusPanel.Children.Add(btn);
        }
    }

    private void HeroPrimary_Click(object sender, RoutedEventArgs e)
    {
        if (_currentHero.Kind == HomeHeroKind.Game && !string.IsNullOrWhiteSpace(_currentHero.GameId))
        {
            ShellNavigation.NavigateToDiagnostic(_currentHero.GameId, _currentHero.Title);
            return;
        }
        ShellNavigation.NavigateToDiagnostic(null, null);
    }

    private async void HeroLaunch_Click(object sender, RoutedEventArgs e)
    {
        if (!_currentHero.CanLaunch || string.IsNullOrWhiteSpace(_currentHero.InstalledLibraryGameId)) return;
        ShellChrome.Shell?.ShowToast(Strings.Format("Abrindo {0}…", _currentHero.Title));
        try
        {
            var result = await LibraryPageServices.Bridge.LaunchAsync(_currentHero.InstalledLibraryGameId);
            if (!result.Succeeded && !string.IsNullOrWhiteSpace(result.Message))
            {
                ShellChrome.Shell?.ShowToast(result.Message);
            }
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível pedir a abertura do jogo."));
        }
    }

    private void HeroSwitch_Click(object sender, RoutedEventArgs e) => ShellNavigation.Navigate(NavigationRoute.Library);

    private void LastTest_Click(object sender, RoutedEventArgs e) => ShellNavigation.OpenHistory();

    private async void RetryCatalog_Click(object sender, RoutedEventArgs e)
    {
        var generation = _loadGeneration;
        await LoadCatalogAsync(generation, forceRefresh: true);
        if (!IsCurrentLoad(generation)) return;
        RenderAll();
        _ = ResolveVisibleArtworkAsync(generation);
    }
}
