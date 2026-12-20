using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Library;

/// <summary>
/// Tela Jogos (catálogo remoto virtualizado, busca Ctrl+F, filtros, Acesso Rápido e Recentes)
/// e visão Neste PC (os 3 casos: catalog, general e solo).
/// </summary>
public sealed partial class LibraryPage : Page
{
    private sealed class CardSlot
    {
        public required GameCoverFactory.CoverCardHandles Handles { get; init; }
        public EngineCatalogGame? Game { get; set; }
    }

    private readonly List<EngineCatalogGame> _allCatalogGames = new();
    private readonly ObservableCollection<EngineCatalogGame> _visibleCatalogGames = new();
    private readonly Dictionary<string, CardSlot> _realizedByGameId = new(StringComparer.OrdinalIgnoreCase);
    private readonly HashSet<string> _requestedArtworkIds = new(StringComparer.OrdinalIgnoreCase);
    private readonly HashSet<string> _pendingArtworkIds = new(StringComparer.OrdinalIgnoreCase);
    private readonly HashSet<string> _requestedLibraryArtworkIds = new(StringComparer.OrdinalIgnoreCase);
    private readonly List<(CatalogPlatformFilter Filter, string Label, Button Chip)> _filterChips = new();

    private IReadOnlyList<LibraryGame> _libraryGames = Array.Empty<LibraryGame>();
    private IReadOnlyList<EngineHistoryEntry> _history = Array.Empty<EngineHistoryEntry>();
    private QuickAccessList _quickAccess = new(3, Array.Empty<QuickAccessItem>());
    private EngineCatalogSnapshot? _catalogSnapshot;

    private CatalogPlatformFilter _selectedFilter = CatalogPlatformFilter.All;
    private CatalogSortOrder _selectedSort = CatalogSortOrder.NameAsc;
    private string _searchText = string.Empty;
    private bool _catalogLoading = true;
    private bool _catalogFailed;
    private Exception? _catalogError;
    private bool _libraryScanning;
    private bool _libraryScanned;
    private bool _libraryArtworkResolving;
    private bool _wired;
    private bool _suppressSortEvent;
    private int _loadGeneration;
    private int _searchGeneration;

    private readonly DispatcherTimer _searchDebounceTimer;
    private readonly DispatcherTimer _artworkBatchTimer;

    public LibraryPage()
    {
        InitializeComponent();
        NavigationCacheMode = Microsoft.UI.Xaml.Navigation.NavigationCacheMode.Disabled;

        CatalogGrid.ItemsSource = _visibleCatalogGames;
        CatalogGrid.ElementPrepared += CatalogGrid_ElementPrepared;
        CatalogGrid.ElementClearing += CatalogGrid_ElementClearing;

        _searchDebounceTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(220) };
        _searchDebounceTimer.Tick += async (_, _) =>
        {
            _searchDebounceTimer.Stop();
            if (!IsLoaded) return;
            try
            {
                await ExecuteCatalogSearchAsync();
            }
            catch
            {
                // Falha na busca não pode derrubar a tela.
            }
        };

        _artworkBatchTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(80) };
        _artworkBatchTimer.Tick += async (_, _) =>
        {
            _artworkBatchTimer.Stop();
            if (!IsLoaded) return;
            try
            {
                await FlushArtworkBatchAsync();
            }
            catch
            {
                // Capa é complementar; falha silenciosa mantém miniaturas neutras.
            }
        };

        InstalledPcView.LaunchRequested += game => _ = LaunchInstalledGameAsync(game);
        InstalledPcView.TestCatalogRequested += game => ShellNavigation.ConfirmDiagnostic(game.DiagnosticGameId, game.Title);
        InstalledPcView.TestGeneralRequested += () => ShellNavigation.ConfirmDiagnostic(null, null);
        InstalledPcView.DetailsRequested += game => ShellNavigation.OpenGameDetails(game, NavigationRoute.Library);
        InstalledPcView.PickFromCatalogRequested += () => SetFilter(CatalogPlatformFilter.All);
        InstalledPcView.RescanRequested += () => _ = RescanInstalledAsync();

        BuildFilterChips();
        LocalizeUI();
    }

    public void FocusSearch() => SearchBox?.Focus(FocusState.Programmatic);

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
        InstalledPcView.LocalizeUI();
        RenderCurrentView();
    });

    private void OnCatalogArtworkReceived(object? sender, EngineCatalogArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded || string.IsNullOrWhiteSpace(item.Id)) return;

        UpdateCatalogGameArtwork(_allCatalogGames, item);
        for (var i = 0; i < _visibleCatalogGames.Count; i++)
        {
            if (string.Equals(_visibleCatalogGames[i].Id, item.Id, StringComparison.OrdinalIgnoreCase))
            {
                _visibleCatalogGames[i] = _visibleCatalogGames[i] with
                {
                    ArtworkResource = item.CoverPath ?? _visibleCatalogGames[i].ArtworkResource,
                    WidePath = item.WidePath ?? _visibleCatalogGames[i].WidePath,
                };
            }
        }

        if (_realizedByGameId.TryGetValue(item.Id, out var slot) && slot.Game is not null)
        {
            var installedIds = InstalledCatalogIds();
            var quickIds = QuickAccessIdSet();
            GameCoverFactory.BindCard(
                slot.Handles,
                slot.Game.Name,
                item.CoverPath ?? slot.Game.CoverPath,
                installedIds.Contains(slot.Game.Id),
                quickIds.Contains(slot.Game.Id),
                decodeWidth: 244);
        }

        RenderHighlights();
        UpdateIgdbCredit();
    });

    private static void UpdateCatalogGameArtwork(List<EngineCatalogGame> list, EngineCatalogArtworkItem item)
    {
        for (var i = 0; i < list.Count; i++)
        {
            if (string.Equals(list[i].Id, item.Id, StringComparison.OrdinalIgnoreCase))
            {
                list[i] = list[i] with
                {
                    ArtworkResource = item.CoverPath ?? list[i].ArtworkResource,
                    WidePath = item.WidePath ?? list[i].WidePath,
                };
            }
        }
    }

    private void OnLibraryArtworkReceived(object? sender, EngineLibraryArtworkItem item) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded || string.IsNullOrWhiteSpace(item.Id)) return;
        var (updated, changed) = LibraryArtworkMerger.Apply(_libraryGames, item);
        if (!changed) return;
        _libraryGames = updated;
        if (_selectedFilter == CatalogPlatformFilter.InstalledPc)
        {
            RenderCurrentView();
        }
        else
        {
            RenderHighlights();
        }
    });

    private void OnLibrarySnapshotUpdated(object? sender, LibrarySnapshot snapshot) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!IsLoaded) return;
        ApplyLibrarySnapshot(snapshot);
        RenderCurrentView();
    });

    private void OnDiagnosticResultReceived(object? sender, DiagnosticResult result) => DispatcherQueue.TryEnqueue(async () =>
    {
        if (!IsLoaded) return;
        var generation = _loadGeneration;
        try
        {
            await LoadHistoryAndQuickAccessAsync(generation);
            if (IsCurrentLoad(generation)) RenderCurrentView();
        }
        catch
        {
            // Atualização em segundo plano nunca derruba a interface.
        }
    });

    private void BuildFilterChips()
    {
        var defs = new (CatalogPlatformFilter Filter, string Label)[]
        {
            (CatalogPlatformFilter.All, "Todos"),
            (CatalogPlatformFilter.InstalledPc, "Neste PC"),
            (CatalogPlatformFilter.PcAndConsole, "PC e console"),
            (CatalogPlatformFilter.Mobile, "Mobile"),
        };

        foreach (var (filter, label) in defs)
        {
            var chip = new Button
            {
                Height = 40,
                MinHeight = 40,
                MinWidth = 40,
                CornerRadius = new CornerRadius(20),
                BorderThickness = new Thickness(0),
                Padding = new Thickness(16, 0, 16, 0),
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                UseSystemFocusVisuals = true,
                Tag = filter,
            };
            chip.Click += (_, _) => SetFilter(filter);
            _filterChips.Add((filter, label, chip));
            FilterChips.Children.Add(chip);
        }
    }

    private void LocalizeUI()
    {
        TitleText.Text = Strings.Tr("JOGOS");
        AutomationProperties.SetName(HistoryBtn, Strings.Tr("Histórico"));
        ToolTipService.SetToolTip(HistoryBtn, $"{Strings.Tr("Histórico")} (Ctrl+H)");
        SearchBox.PlaceholderText = Strings.Tr("Buscar jogo");
        AutomationProperties.SetName(SearchBox, Strings.Tr("Buscar jogo"));

        _suppressSortEvent = true;
        SortAzItem.Content = Strings.Tr("Nome A–Z");
        SortZaItem.Content = Strings.Tr("Nome Z–A");
        SortLastTestedItem.Content = Strings.Tr("Último teste");
        _suppressSortEvent = false;

        StaleBannerText.Text = Strings.Tr("Catálogo salvo no PC · sem atualização agora");
        StaleRefreshBtn.Content = Strings.Tr("Atualizar");
        LoadingText.Text = Strings.Tr("Carregando jogos…");
        CatalogErrorTag.Text = Strings.Tr("PRIMEIRA ABERTURA SEM INTERNET");
        CatalogErrorTitle.Text = Strings.Tr("Não deu pra carregar os jogos");
        CatalogErrorDesc.Text = Strings.Tr("Conecte à internet uma vez. Depois a lista fica salva neste PC.");
        CatalogRetryBtn.Content = Strings.Tr("TENTAR DE NOVO");
        RecentsLabel.Text = Strings.Tr("RECENTES");
        EmptySearchText.Text = Strings.Tr("Nenhum jogo corresponde à busca ou ao filtro atual.");

        UpdateFilterChipsAppearance();
        UpdateToolbarMode();
    }

    private async void LibraryPage_Loaded(object sender, RoutedEventArgs e)
    {
        var generation = ++_loadGeneration;
        Wire();
        LocalizeUI();
        UpdateLayoutForWidth(ActualWidth);

        await Task.WhenAll(
            LoadCatalogAsync(generation, forceRefresh: false),
            LoadLibraryAsync(generation),
            LoadHistoryAndQuickAccessAsync(generation));

        if (!IsCurrentLoad(generation)) return;
        await ExecuteCatalogSearchAsync();
        if (!IsCurrentLoad(generation)) return;
        RenderCurrentView();
    }

    private void LibraryPage_Unloaded(object sender, RoutedEventArgs e)
    {
        ++_loadGeneration;
        _searchDebounceTimer.Stop();
        _artworkBatchTimer.Stop();
        _realizedByGameId.Clear();
        Unwire();
    }

    private void LibraryPage_SizeChanged(object sender, SizeChangedEventArgs e) => UpdateLayoutForWidth(e.NewSize.Width);

    private void UpdateLayoutForWidth(double width)
    {
        if (width <= 0) return;
        var compact = width < 1040;
        SearchContainer.Width = compact ? Math.Clamp(width * 0.38, 220, 380) : Math.Clamp(width * 0.34, 240, 420);
        if (compact)
        {
            Grid.SetColumn(FilterChips, 0);
            Grid.SetRow(FilterChips, 1);
            Grid.SetColumnSpan(FilterChips, 3);
        }
        else
        {
            Grid.SetColumn(FilterChips, 1);
            Grid.SetRow(FilterChips, 0);
            Grid.SetColumnSpan(FilterChips, 1);
        }
    }

    private bool IsCurrentLoad(int generation) => IsLoaded && generation == _loadGeneration;

    private async Task LoadCatalogAsync(int generation, bool forceRefresh)
    {
        _catalogLoading = true;
        _catalogFailed = false;
        _catalogError = null;
        UpdateCatalogStatusPanels();

        try
        {
            var bridge = CatalogPageServices.Bridge;
            var snapshot = forceRefresh
                ? await bridge.RefreshAllV2Async(force: true)
                : await bridge.LoadAllSnapshotV2Async();

            if (!IsCurrentLoad(generation)) return;
            _catalogSnapshot = snapshot;
            _allCatalogGames.Clear();
            _allCatalogGames.AddRange(snapshot.Games);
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
            if (IsCurrentLoad(generation))
            {
                _catalogLoading = false;
                UpdateCatalogStatusPanels();
            }
        }
    }

    private async Task LoadLibraryAsync(int generation)
    {
        try
        {
            var snapshot = await LibraryPageServices.Bridge.GetSnapshotAsync();
            if (!IsCurrentLoad(generation)) return;
            ApplyLibrarySnapshot(snapshot);
        }
        catch
        {
            // Biblioteca indisponível mantém lista vazia.
        }
    }

    private void ApplyLibrarySnapshot(LibrarySnapshot snapshot)
    {
        _libraryGames = snapshot.Games;
        _libraryScanning = snapshot.IsScanning;
        _libraryScanned = snapshot.HasScanned;
        UpdateToolbarMode();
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
            // Mantém o que já estiver em memória sem inventar dados.
        }
    }

    private void SetFilter(CatalogPlatformFilter filter)
    {
        if (_selectedFilter == filter) return;
        _selectedFilter = filter;
        UpdateFilterChipsAppearance();
        UpdateToolbarMode();

        if (_selectedFilter == CatalogPlatformFilter.InstalledPc)
        {
            RenderCurrentView();
        }
        else
        {
            _ = ExecuteCatalogSearchAndRenderAsync();
        }
    }

    private async Task ExecuteCatalogSearchAndRenderAsync()
    {
        await ExecuteCatalogSearchAsync();
        if (IsLoaded) RenderCurrentView();
    }

    private async Task ExecuteCatalogSearchAsync()
    {
        if (_selectedFilter == CatalogPlatformFilter.InstalledPc) return;

        var searchGen = ++_searchGeneration;
        var loadState = CatalogLogic.ResolveLoadState(_catalogSnapshot, _catalogLoading, _catalogFailed);
        if (loadState is CatalogLoadState.Loading or CatalogLoadState.Unavailable)
        {
            _visibleCatalogGames.Clear();
            return;
        }

        var (platformKey, onlyInstalled) = CatalogLogic.MapFilterToEngineArgs(_selectedFilter);
        var sort = CatalogLogic.MapSortToEngineArg(_selectedSort);

        IReadOnlyList<EngineCatalogGame> matched;
        try
        {
            var response = await CatalogPageServices.Bridge.SearchAllAsync(
                _searchText,
                platformKey,
                onlyInstalled,
                sort);

            if (!IsLoaded || searchGen != _searchGeneration) return;
            matched = response.Games;
        }
        catch
        {
            if (!IsLoaded || searchGen != _searchGeneration) return;
            matched = CatalogLogic.FilterAndSortLocal(
                _allCatalogGames,
                _searchText,
                _selectedFilter,
                _selectedSort,
                InstalledCatalogIds(),
                BuildLastTestedMap());
        }

        _visibleCatalogGames.Clear();
        foreach (var game in matched)
        {
            _visibleCatalogGames.Add(game);
        }
        RefreshRealizedCards();
    }

    private void RenderCurrentView()
    {
        var isPcMode = _selectedFilter == CatalogPlatformFilter.InstalledPc;
        CatalogViewPanel.Visibility = isPcMode ? Visibility.Collapsed : Visibility.Visible;
        InstalledPcView.Visibility = isPcMode ? Visibility.Visible : Visibility.Collapsed;

        if (isPcMode)
        {
            var groups = InstalledPcGrouper.Group(_libraryGames, _searchText);
            InstalledPcView.Update(groups, _libraryScanned, _libraryScanning, !string.IsNullOrWhiteSpace(_searchText));
            QueueInstalledPcArtwork(groups);
        }
        else
        {
            UpdateCatalogStatusPanels();
            RenderHighlights();
            RenderAllGamesSection();
        }

        UpdateIgdbCredit();
    }

    private void UpdateCatalogStatusPanels()
    {
        var state = CatalogLogic.ResolveLoadState(_catalogSnapshot, _catalogLoading, _catalogFailed);
        LoadingPanel.Visibility = state == CatalogLoadState.Loading ? Visibility.Visible : Visibility.Collapsed;
        CatalogErrorPanel.Visibility = state == CatalogLoadState.Unavailable ? Visibility.Visible : Visibility.Collapsed;
        StaleBanner.Visibility = state == CatalogLoadState.Stale ? Visibility.Visible : Visibility.Collapsed;

        if (state == CatalogLoadState.Unavailable)
        {
            var isConn = _catalogError is null || EngineErrorFormatter.IsCatalogConnectivityError(_catalogError);
            CatalogErrorTag.Text = isConn
                ? Strings.Tr("PRIMEIRA ABERTURA SEM INTERNET")
                : Strings.Tr("ERRO NO MOTOR LOCAL");
            CatalogErrorTitle.Text = Strings.Tr("Não deu pra carregar os jogos");
            CatalogErrorDesc.Text = isConn
                ? Strings.Tr("Conecte à internet uma vez. Depois a lista fica salva neste PC.")
                : EngineErrorFormatter.Format(_catalogError, "O serviço local de medição não respondeu. Tente de novo.");
        }
    }

    private void RenderHighlights()
    {
        var state = CatalogLogic.ResolveLoadState(_catalogSnapshot, _catalogLoading, _catalogFailed);
        var showHighlights = state is CatalogLoadState.Ready or CatalogLoadState.Stale
            && _selectedFilter == CatalogPlatformFilter.All
            && string.IsNullOrWhiteSpace(_searchText);

        HighlightsWrap.Visibility = showHighlights ? Visibility.Visible : Visibility.Collapsed;
        if (!showHighlights) return;

        var installedIds = InstalledCatalogIds();
        var quickIds = QuickAccessIdSet();
        var maxSlots = Math.Max(3, _quickAccess.MaxSlots);
        QuickAccessLabel.Text = Strings.Format("ACESSO RÁPIDO {0}/{1}", _quickAccess.Items.Count, maxSlots).ToUpperInvariant();

        QuickAccessRow.Children.Clear();
        var catalogById = _allCatalogGames.ToDictionary(g => g.Id, StringComparer.OrdinalIgnoreCase);

        foreach (var item in _quickAccess.Items.Take(maxSlots))
        {
            catalogById.TryGetValue(item.GameId, out var catGame);
            var coverPath = item.CoverPath ?? catGame?.CoverPath;
            var handles = GameCoverFactory.CreateCard(108, 144, showTitle: true, titleFontSize: 13, includeQuickAccessButton: true);
            GameCoverFactory.BindCard(handles, catGame?.Name ?? item.Name, coverPath, installedIds.Contains(item.GameId), isInQuickAccess: true, decodeWidth: 216);

            var capturedId = item.GameId;
            var capturedName = catGame?.Name ?? item.Name;
            handles.MainButton.Click += (_, _) => ShellNavigation.ConfirmDiagnostic(capturedId, capturedName);
            handles.QuickAccessButton!.Click += (_, _) => _ = RemoveQuickAccessAsync(capturedId);
            QuickAccessRow.Children.Add(handles.Root);
            QueueArtworkIfMissing(capturedId, coverPath);
        }

        for (var i = _quickAccess.Items.Count; i < maxSlots; i++)
        {
            var emptySlot = new Border
            {
                Width = 108,
                Height = 144,
                CornerRadius = new CornerRadius(8),
                Background = (Brush)Application.Current.Resources["SurfaceBrush"],
                Child = new TextBlock
                {
                    Text = Strings.Tr("Vazio"),
                    FontSize = 12,
                    Foreground = (Brush)Application.Current.Resources["TextTertiaryBrush"],
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center,
                },
            };
            QuickAccessRow.Children.Add(emptySlot);
        }

        var recents = InstalledPcGrouper.ExtractRecentGames(_history, _allCatalogGames, _libraryGames, maxCount: 4);
        RecentsRow.Children.Clear();
        RecentsSection.Visibility = recents.Count > 0 ? Visibility.Visible : Visibility.Collapsed;

        foreach (var recent in recents)
        {
            var inQuick = quickIds.Contains(recent.GameId);
            var handles = GameCoverFactory.CreateCard(108, 144, showTitle: true, titleFontSize: 13, includeQuickAccessButton: true);
            GameCoverFactory.BindCard(handles, recent.Name, recent.CoverPath, recent.IsInstalled, inQuick, decodeWidth: 216);

            var capturedRecent = recent;
            handles.MainButton.Click += (_, _) => ShellNavigation.ConfirmDiagnostic(capturedRecent.GameId, capturedRecent.Name);
            handles.QuickAccessButton!.Click += (_, _) => _ = ToggleQuickAccessByIdAsync(capturedRecent.GameId, capturedRecent.Name);
            RecentsRow.Children.Add(handles.Root);
            QueueArtworkIfMissing(capturedRecent.GameId, capturedRecent.CoverPath);
        }
    }

    private void RenderAllGamesSection()
    {
        var state = CatalogLogic.ResolveLoadState(_catalogSnapshot, _catalogLoading, _catalogFailed);
        var showGrid = state is CatalogLoadState.Ready or CatalogLoadState.Stale;
        AllGamesSection.Visibility = showGrid ? Visibility.Visible : Visibility.Collapsed;
        if (!showGrid) return;

        var sortLabel = _selectedSort switch
        {
            CatalogSortOrder.NameDesc => Strings.Tr("Z–A"),
            CatalogSortOrder.LastTested => Strings.Tr("Último teste"),
            _ => Strings.Tr("A–Z"),
        };
        AllGamesHeader.Text = Strings.Format("TODOS OS JOGOS · {0} · {1}", sortLabel, _visibleCatalogGames.Count).ToUpperInvariant();

        var hasGames = _visibleCatalogGames.Count > 0;
        EmptySearchPanel.Visibility = hasGames ? Visibility.Collapsed : Visibility.Visible;
        CatalogGrid.Visibility = hasGames ? Visibility.Visible : Visibility.Collapsed;
    }

    private void CatalogGrid_ElementPrepared(ItemsRepeater sender, ItemsRepeaterElementPreparedEventArgs args)
    {
        if (args.Element is not Grid slotGrid) return;
        var game = args.Index >= 0 && args.Index < _visibleCatalogGames.Count ? _visibleCatalogGames[args.Index] : null;
        if (game is null) return;

        if (slotGrid.Tag is not CardSlot slot)
        {
            var handles = GameCoverFactory.CreateCard(122, 163, showTitle: true, titleFontSize: 13, includeQuickAccessButton: true);
            slot = new CardSlot { Handles = handles };
            handles.MainButton.Click += (_, _) =>
            {
                if (slot.Game is { } g) ShellNavigation.ConfirmDiagnostic(g.Id, g.Name);
            };
            handles.QuickAccessButton!.Click += (_, _) =>
            {
                if (slot.Game is { } g) _ = ToggleQuickAccessByIdAsync(g.Id, g.Name);
            };
            slotGrid.Children.Add(handles.Root);
            slotGrid.Tag = slot;
        }

        if (slot.Game is { } prev && _realizedByGameId.TryGetValue(prev.Id, out var existing) && ReferenceEquals(existing, slot))
        {
            _realizedByGameId.Remove(prev.Id);
        }

        slot.Game = game;
        _realizedByGameId[game.Id] = slot;

        var installedIds = InstalledCatalogIds();
        var quickIds = QuickAccessIdSet();
        GameCoverFactory.BindCard(
            slot.Handles,
            game.Name,
            game.CoverPath,
            installedIds.Contains(game.Id),
            quickIds.Contains(game.Id),
            decodeWidth: 244);

        QueueArtworkIfMissing(game.Id, game.CoverPath);
    }

    private void CatalogGrid_ElementClearing(ItemsRepeater sender, ItemsRepeaterElementClearingEventArgs args)
    {
        if (args.Element is Grid { Tag: CardSlot slot })
        {
            if (slot.Game is { } prev && _realizedByGameId.TryGetValue(prev.Id, out var existing) && ReferenceEquals(existing, slot))
            {
                _realizedByGameId.Remove(prev.Id);
            }
            slot.Game = null;
        }
    }

    private void RefreshRealizedCards()
    {
        var installedIds = InstalledCatalogIds();
        var quickIds = QuickAccessIdSet();
        foreach (var slot in _realizedByGameId.Values)
        {
            if (slot.Game is not { } g) continue;
            GameCoverFactory.BindCard(
                slot.Handles,
                g.Name,
                g.CoverPath,
                installedIds.Contains(g.Id),
                quickIds.Contains(g.Id),
                decodeWidth: 244);
        }
    }

    private void QueueArtworkIfMissing(string gameId, string? coverPath)
    {
        if (string.IsNullOrWhiteSpace(gameId)) return;
        if (Artwork.FirstExisting(coverPath) is not null) return;
        if (_requestedArtworkIds.Contains(gameId)) return;

        _pendingArtworkIds.Add(gameId);
        _artworkBatchTimer.Start();
    }

    private async Task FlushArtworkBatchAsync()
    {
        if (!IsLoaded || _pendingArtworkIds.Count == 0) return;

        var catalogById = _allCatalogGames.ToDictionary(g => g.Id, StringComparer.OrdinalIgnoreCase);
        var visiblePending = _pendingArtworkIds
            .Where(id => _realizedByGameId.ContainsKey(id)
                || _quickAccess.Items.Any(q => string.Equals(q.GameId, id, StringComparison.OrdinalIgnoreCase))
                || _history.Any(h => string.Equals(h.GameId, id, StringComparison.OrdinalIgnoreCase)))
            .ToArray();
        _pendingArtworkIds.Clear();

        while (visiblePending.Length > 0)
        {
            var batch = CatalogLogic.TakeArtworkBatch(
                visiblePending,
                id => catalogById.TryGetValue(id, out var g) && Artwork.FirstExisting(g.CoverPath) is not null,
                _requestedArtworkIds,
                CatalogLogic.MaxArtworkBatchSize);

            if (batch.Count == 0) break;

            try
            {
                await CatalogPageServices.Bridge.ResolveArtworkAsync(batch);
            }
            catch
            {
                break;
            }

            visiblePending = visiblePending.Where(id => !_requestedArtworkIds.Contains(id)).ToArray();
        }
    }

    private void QueueInstalledPcArtwork(InstalledPcGroups groups)
    {
        if (_libraryArtworkResolving) return;

        var pending = groups.Catalog
            .Concat(groups.General)
            .Concat(groups.Solo)
            .Where(g => (Artwork.FirstExisting(g.CoverArtworkPath) is null
                    // Capa da loja já visível, mas o jogo do catálogo ainda sem a arte IGDB.
                    || (g.DiagnosticGameId is not null && g.CoverCredit is null))
                && !_requestedLibraryArtworkIds.Contains(g.Id))
            .Select(g => g.Id)
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .ToArray();

        if (pending.Length == 0) return;
        _ = FlushInstalledPcArtworkAsync(pending);
    }

    private async Task FlushInstalledPcArtworkAsync(IReadOnlyList<string> pendingIds)
    {
        if (_libraryArtworkResolving) return;
        _libraryArtworkResolving = true;
        try
        {
            while (IsLoaded)
            {
                var batch = LibraryArtworkMerger.TakeArtworkBatch(
                    pendingIds,
                    _requestedLibraryArtworkIds,
                    LibraryArtworkMerger.MaxArtworkBatchSize);

                if (batch.Count == 0) break;

                try
                {
                    var result = await LibraryPageServices.Bridge.ResolveArtworkAsync(batch);
                    // A capa IGDB e o crédito só vêm neste snapshot; o evento leva apenas a arte da loja.
                    if (IsLoaded && result.Snapshot is { } updated)
                    {
                        ApplyLibrarySnapshot(updated);
                        RenderCurrentView();
                    }
                }
                catch
                {
                    break;
                }
            }
        }
        finally
        {
            _libraryArtworkResolving = false;
        }
    }

    private async Task ToggleQuickAccessByIdAsync(string gameId, string gameName)
    {
        var gateway = new EngineQuickAccessGateway(WinUiEngineComposition.Client);
        var outcome = await QuickAccessCoordinator.ToggleAsync(gateway, gameId, gameName, _quickAccess.Items);

        if (outcome.Kind == QuickAccessOutcomeKind.Updated && outcome.List is not null)
        {
            _quickAccess = outcome.List;
            RefreshRealizedCards();
            RenderHighlights();
            return;
        }

        if (outcome.Kind == QuickAccessOutcomeKind.Full && XamlRoot is not null)
        {
            var removeId = await QuickAccessReplaceDialog.PickGameToReplaceAsync(XamlRoot, gameName, outcome.CurrentItems);
            if (string.IsNullOrWhiteSpace(removeId)) return;

            var replaced = await QuickAccessCoordinator.ReplaceAsync(gateway, removeId, gameId);
            if (replaced.Kind == QuickAccessOutcomeKind.Updated && replaced.List is not null)
            {
                _quickAccess = replaced.List;
                RefreshRealizedCards();
                RenderHighlights();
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

    private async Task RemoveQuickAccessAsync(string gameId)
    {
        try
        {
            _quickAccess = await WinUiEngineComposition.Client.RemoveQuickAccessAsync(gameId);
            RefreshRealizedCards();
            RenderHighlights();
        }
        catch (DiagnosticEngineException ex)
        {
            ShellChrome.Shell?.ShowToast(ex.Message);
        }
    }

    private async Task LaunchInstalledGameAsync(LibraryGame game)
    {
        ShellChrome.Shell?.ShowToast(Strings.Format("Abrindo {0}…", game.Title));
        try
        {
            var result = await LibraryPageServices.Bridge.LaunchAsync(game.Id);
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

    private async Task RescanInstalledAsync()
    {
        if (_libraryScanning) return;
        _libraryScanning = true;
        UpdateToolbarMode();
        try
        {
            var result = await LibraryPageServices.Bridge.RescanAsync();
            if (result.Snapshot is not null)
            {
                ApplyLibrarySnapshot(result.Snapshot);
            }
            else
            {
                ApplyLibrarySnapshot(await LibraryPageServices.Bridge.GetSnapshotAsync());
            }
            if (IsLoaded) RenderCurrentView();
        }
        catch
        {
            _libraryScanning = false;
            UpdateToolbarMode();
        }
    }

    private void UpdateFilterChipsAppearance()
    {
        var activeBg = (Brush)Application.Current.Resources["TextPrimaryBrush"];
        var activeFg = (Brush)Application.Current.Resources["DeepBrush"];
        var idleBg = (Brush)Application.Current.Resources["SurfaceBrush"];
        var idleFg = (Brush)Application.Current.Resources["TextPrimaryBrush"];

        foreach (var (filter, label, chip) in _filterChips)
        {
            var isSelected = _selectedFilter == filter;
            var text = Strings.Tr(label);
            chip.Content = text;
            chip.Background = isSelected ? activeBg : idleBg;
            chip.Foreground = isSelected ? activeFg : idleFg;
            AutomationProperties.SetName(chip, isSelected ? $"{text}, {Strings.Tr("Selecionado")}" : text);
        }
    }

    private void UpdateToolbarMode()
    {
        var isPcMode = _selectedFilter == CatalogPlatformFilter.InstalledPc;
        SortBox.Visibility = isPcMode ? Visibility.Collapsed : Visibility.Visible;
        RescanBtn.Visibility = isPcMode ? Visibility.Visible : Visibility.Collapsed;
        RescanBtn.Content = _libraryScanning ? Strings.Tr("Procurando…") : Strings.Tr("Procurar de novo");
        RescanBtn.IsEnabled = !_libraryScanning;
        AutomationProperties.SetName(RescanBtn, Strings.Tr("Procurar de novo"));
    }

    private void UpdateIgdbCredit()
    {
        var showCredit = _selectedFilter == CatalogPlatformFilter.InstalledPc
            ? InstalledPcView.HasAnyIgdbCover
            : _visibleCatalogGames.Any(g => Artwork.FirstExisting(g.CoverPath) is not null)
                || _quickAccess.Items.Any(q => Artwork.FirstExisting(q.CoverPath) is not null);

        IgdbCreditText.Visibility = showCredit ? Visibility.Visible : Visibility.Collapsed;
    }

    private HashSet<string> InstalledCatalogIds()
    {
        var set = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var game in _libraryGames)
        {
            if (game.IsInstalled && !string.IsNullOrWhiteSpace(game.DiagnosticGameId))
            {
                set.Add(game.DiagnosticGameId);
            }
        }
        return set;
    }

    private HashSet<string> QuickAccessIdSet() =>
        _quickAccess.Items.Select(i => i.GameId).ToHashSet(StringComparer.OrdinalIgnoreCase);

    private Dictionary<string, long> BuildLastTestedMap()
    {
        var map = new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase);
        foreach (var entry in _history)
        {
            if (string.IsNullOrWhiteSpace(entry.GameId) || entry.CapturedAtEpochMs is not { } ms) continue;
            if (!map.TryGetValue(entry.GameId, out var existing) || ms > existing)
            {
                map[entry.GameId] = ms;
            }
        }
        return map;
    }

    private void SearchBox_TextChanged(object sender, TextChangedEventArgs e)
    {
        _searchText = SearchBox.Text ?? string.Empty;
        if (_selectedFilter == CatalogPlatformFilter.InstalledPc)
        {
            RenderCurrentView();
            return;
        }
        _searchDebounceTimer.Stop();
        _searchDebounceTimer.Start();
    }

    private void Sort_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_suppressSortEvent) return;
        if (sender is ComboBox { SelectedItem: ComboBoxItem { Tag: string tag } }
            && Enum.TryParse<CatalogSortOrder>(tag, ignoreCase: true, out var sort))
        {
            _selectedSort = sort;
            _ = ExecuteCatalogSearchAndRenderAsync();
        }
    }

    private void History_Click(object sender, RoutedEventArgs e) => ShellNavigation.OpenHistory();

    private void Rescan_Click(object sender, RoutedEventArgs e) => _ = RescanInstalledAsync();

    private async void RetryCatalog_Click(object sender, RoutedEventArgs e)
    {
        var generation = _loadGeneration;
        await LoadCatalogAsync(generation, forceRefresh: true);
        if (!IsCurrentLoad(generation)) return;
        await ExecuteCatalogSearchAsync();
        if (!IsCurrentLoad(generation)) return;
        RenderCurrentView();
    }
}
