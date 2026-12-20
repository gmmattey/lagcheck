using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Linq;
using System.Runtime.CompilerServices;
using System.Threading.Tasks;
using System.Windows.Input;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Library;

public sealed class LibraryViewModel : INotifyPropertyChanged, IDisposable
{
    private readonly ILibraryBridge _bridge;
    private readonly ILibraryDiagnosticNavigator _diagnosticNavigator;
    private bool _disposed;
    private IReadOnlyList<LibraryGame> _games = Array.Empty<LibraryGame>();
    private string _searchText = string.Empty;
    private LibraryFilter _selectedFilter = LibraryFilter.Installed;
    private LibrarySort _selectedSort = LibrarySort.Name;
    private LibraryGame? _heroGame;
    private LibraryGame? _selectedGame;
    private string? _notice;
    private bool _isScanning;
    private bool _hasScanned;

    public LibraryViewModel(ILibraryBridge bridge, ILibraryDiagnosticNavigator? diagnosticNavigator = null)
    {
        _bridge = bridge ?? throw new ArgumentNullException(nameof(bridge));
        _diagnosticNavigator = diagnosticNavigator ?? UnavailableLibraryDiagnosticNavigator.Instance;
        VisibleGames = new ObservableCollection<LibraryGame>();

        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
        RefreshCommand = new AsyncCommand(_ => RefreshAsync());
        SelectFilterCommand = new AsyncCommand(SetFilterAsync);
        SelectGameCommand = new AsyncCommand(SelectGameAsync);
        ToggleFavoriteCommand = new AsyncCommand(ToggleFavoriteAsync);
        LaunchCommand = new AsyncCommand(LaunchAsync, game => game is LibraryGame item && item.IsInstalled && item.IsLaunchable);
        TestConnectionCommand = new AsyncCommand(TestConnectionAsync, game => game is LibraryGame item && item.CanTestConnection);
        RefreshArtworkCommand = new AsyncCommand(RefreshArtworkAsync, game => game is LibraryGame item && item.IsInstalled);
    }

    public event PropertyChangedEventHandler? PropertyChanged;

    public ObservableCollection<LibraryGame> VisibleGames { get; }
    /// <summary>Jogos conhecidos pela biblioteca, inclusive os que não estão instalados no momento.</summary>
    public IReadOnlyList<LibraryGame> AllGames => _games;
    public ICommand RefreshCommand { get; }
    public ICommand SelectFilterCommand { get; }
    public ICommand SelectGameCommand { get; }
    public ICommand ToggleFavoriteCommand { get; }
    public ICommand LaunchCommand { get; }
    public ICommand TestConnectionCommand { get; }
    public ICommand RefreshArtworkCommand { get; }

    public string SearchText
    {
        get => _searchText;
        set
        {
            if (!Set(ref _searchText, value ?? string.Empty)) return;
            RefreshVisibleGames();
        }
    }

    public LibraryFilter SelectedFilter
    {
        get => _selectedFilter;
        private set
        {
            if (!Set(ref _selectedFilter, value)) return;
            OnPropertyChanged(nameof(SelectedFilterLabel));
            RefreshVisibleGames();
        }
    }

    public string SelectedFilterLabel => SelectedFilter switch
    {
        LibraryFilter.All => Strings.Tr("TODOS"),
        LibraryFilter.Installed => Strings.Tr("INSTALADOS"),
        LibraryFilter.Recent => Strings.Tr("RECENTES"),
        LibraryFilter.Favorites => Strings.Tr("FAVORITOS"),
        LibraryFilter.Steam => "STEAM",
        LibraryFilter.Epic => "EPIC GAMES",
        LibraryFilter.Xbox => "XBOX",
        LibraryFilter.Manual => Strings.Tr("PC LOCAL"),
        _ => Strings.Tr("TODOS"),
    };

    public LibrarySort SelectedSort
    {
        get => _selectedSort;
        set
        {
            if (!Set(ref _selectedSort, value)) return;
            RefreshVisibleGames();
        }
    }

    public void SetHeroGame(LibraryGame? game)
    {
        if (game is not null)
        {
            HeroGame = game;
            SelectedGame = game;
        }
    }

    public LibraryGame? HeroGame { get => _heroGame; private set => Set(ref _heroGame, value); }
    public LibraryGame? SelectedGame { get => _selectedGame; private set => Set(ref _selectedGame, value); }
    public string? Notice { get => _notice; private set => Set(ref _notice, value); }
    /// <summary>Resultado da última operação pedida ao host (lançar, favoritar, atualizar arte...).</summary>
    public bool LastOperationSucceeded { get; private set; } = true;
    public bool IsScanning { get => _isScanning; private set => Set(ref _isScanning, value); }
    public bool HasScanned { get => _hasScanned; private set => Set(ref _hasScanned, value); }
    public bool HasGames => _games.Count > 0;
    public bool HasVisibleGames => VisibleGames.Count > 0;
    public string GameCountLabel => VisibleGames.Count == 1
        ? Strings.Format("{0} JOGO", VisibleGames.Count)
        : Strings.Format("{0} JOGOS", VisibleGames.Count);

    public async Task LoadAsync()
    {
        try
        {
            ApplySnapshot(await _bridge.GetSnapshotAsync());
            // O host nasce sem scan automático para não bloquear a inicialização da janela.
            // A Biblioteca mantém a experiência anterior: a primeira abertura procura os launchers reais.
            if (!HasScanned && !IsScanning) await RefreshAsync();
            else if (IsScanning) await WaitForScanCompletionAsync();
        }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível ler a biblioteca local agora."); }
    }

    private async Task RefreshAsync()
    {
        try
        {
            // library.rescan confirma logo o início da varredura e entrega o snapshot final em
            // outro evento. Aplicar só a primeira resposta congelava a UI vazia para sempre.
            ApplyResult(await _bridge.RescanAsync());
            if (IsScanning) await WaitForScanCompletionAsync();
        }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível procurar os jogos agora."); }
    }

    private async Task WaitForScanCompletionAsync()
    {
        // Steam/Epic podem estar em disco lento. Consultamos o host canônico, sem repetir scan,
        // por até 30 s; o resultado continua sendo o LibraryRepository persistido no Kotlin.
        const int attempts = 150;
        for (var attempt = 0; attempt < attempts; attempt++)
        {
            await Task.Delay(TimeSpan.FromMilliseconds(200));
            var snapshot = await _bridge.GetSnapshotAsync();
            ApplySnapshot(snapshot);
            if (!snapshot.IsScanning) return;
        }

        Notice = Strings.Tr("A busca continua em segundo plano. Atualize a biblioteca em instantes.");
    }

    private Task SetFilterAsync(object? parameter)
    {
        if (parameter is string value && Enum.TryParse<LibraryFilter>(value, true, out var filter)) SelectedFilter = filter;
        return Task.CompletedTask;
    }

    private async Task SelectGameAsync(object? parameter)
    {
        if (parameter is not LibraryGame game) return;
        try { ApplyResult(await _bridge.SelectAsync(game.Id)); }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível selecionar esse jogo."); }
    }

    private async Task ToggleFavoriteAsync(object? parameter)
    {
        if (parameter is not LibraryGame game) return;
        try { ApplyResult(await _bridge.SetFavoriteAsync(game.Id, !game.IsFavorite)); }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível atualizar os favoritos."); }
    }

    public async Task LaunchAsync(object? parameter)
    {
        if (parameter is not LibraryGame game || !game.IsInstalled || !game.IsLaunchable) return;
        try { ApplyResult(await _bridge.LaunchAsync(game.Id)); }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível pedir a abertura do jogo."); }
    }

    private Task TestConnectionAsync(object? parameter)
    {
        if (parameter is not LibraryGame game || !game.IsInstalled || game.NetworkKind == GameNetworkKind.Offline) return Task.CompletedTask;
        if (game.NetworkKind == GameNetworkKind.Supported && string.IsNullOrWhiteSpace(game.DiagnosticGameId))
        {
            Notice = Strings.Tr("Este jogo não tem um mapeamento de diagnóstico homologado.");
            return Task.CompletedTask;
        }

        // A medição geral recebe null. Para homologados, somente o id canônico
        // emitido pelo host Kotlin pode cruzar a fronteira para o motor.
        var request = new ManualDiagnosticRequest(game.DiagnosticGameId, game.Title, game.NetworkKind);
        if (!_diagnosticNavigator.NavigateToManualDiagnostic(request))
        {
            Notice = Strings.Tr("O teste manual não está disponível neste momento.");
        }
        return Task.CompletedTask;
    }

    public async Task RefreshArtworkAsync(object? parameter)
    {
        if (parameter is not LibraryGame game || !game.IsInstalled) return;
        try { ApplyResult(await _bridge.RefreshArtworkAsync(game.Id)); }
        catch (Exception) { LastOperationSucceeded = false; Notice = Strings.Tr("Não foi possível atualizar a imagem agora."); }
    }

    /// <summary>Chamado pela viewport da Page, nunca por todos os jogos conhecidos.</summary>
    public async Task ResolveVisibleArtworkAsync(IReadOnlyList<string> gameIds)
    {
        var ids = gameIds.Where(id => !string.IsNullOrWhiteSpace(id))
            .Distinct(StringComparer.Ordinal)
            .Where(id => _games.Any(game => game.Id == id))
            .Take(LibraryArtworkMerger.MaxArtworkBatchSize)
            .ToArray();
        if (ids.Length == 0) return;

        try { ApplyResult(await _bridge.ResolveArtworkAsync(ids)); }
        // A imagem é complementar: o tile neutro continua correto se o host/cache estiver indisponível.
        catch (Exception) { }
    }

    private void ApplyResult(LibraryOperationResult result)
    {
        LastOperationSucceeded = result.Succeeded;
        Notice = result.Message;
        if (result.Snapshot is not null) ApplySnapshot(result.Snapshot);
    }

    private void ApplySnapshot(LibrarySnapshot snapshot)
    {
        _games = snapshot.Games ?? Array.Empty<LibraryGame>();
        IsScanning = snapshot.IsScanning;
        HasScanned = snapshot.HasScanned;
        Notice = snapshot.Notice ?? Notice;
        HeroGame = Find(snapshot.HeroGameId) ?? _games.FirstOrDefault(game => game.IsInstalled);
        SelectedGame = Find(snapshot.SelectedGameId) ?? HeroGame;
        OnPropertyChanged(nameof(HasGames));
        RefreshVisibleGames();
    }

    private LibraryGame? Find(string? id) => id is null ? null : _games.FirstOrDefault(game => game.Id == id);

    private void RefreshVisibleGames()
    {
        var query = _games.Where(MatchesFilter)
            .Where(MatchesSearch);

        var sorted = SelectedSort switch
        {
            LibrarySort.Recent => query.OrderByDescending(game => game.RecentActivityEpochMs ?? long.MinValue).ThenBy(game => game.Title, StringComparer.CurrentCultureIgnoreCase),
            LibrarySort.Platform => query.OrderBy(game => game.Platform.DisplayName()).ThenBy(game => game.Title, StringComparer.CurrentCultureIgnoreCase),
            LibrarySort.Favorites => query.OrderByDescending(game => game.IsFavorite).ThenBy(game => game.Title, StringComparer.CurrentCultureIgnoreCase),
            LibrarySort.Playtime => query.OrderByDescending(game => game.PlayTimeMinutes).ThenBy(game => game.Title, StringComparer.CurrentCultureIgnoreCase),
            _ => query.OrderBy(game => game.Title, StringComparer.CurrentCultureIgnoreCase),
        };

        VisibleGames.Clear();
        foreach (var game in sorted) VisibleGames.Add(game);
        OnPropertyChanged(nameof(HasVisibleGames));
        OnPropertyChanged(nameof(GameCountLabel));
    }

    private bool MatchesFilter(LibraryGame game) => SelectedFilter switch
    {
        LibraryFilter.Installed => game.IsInstalled,
        LibraryFilter.Recent => game.RecentActivityEpochMs.HasValue,
        LibraryFilter.Favorites => game.IsFavorite,
        LibraryFilter.Steam => game.Platform == GamePlatform.Steam,
        LibraryFilter.Epic => game.Platform == GamePlatform.EpicGames,
        LibraryFilter.Xbox => game.Platform == GamePlatform.Xbox,
        LibraryFilter.Manual => game.Platform == GamePlatform.Manual,
        _ => true,
    };

    private bool MatchesSearch(LibraryGame game)
    {
        if (string.IsNullOrWhiteSpace(SearchText)) return true;
        var search = SearchText.Trim();
        return game.Title.Contains(search, StringComparison.CurrentCultureIgnoreCase)
            || game.Tags.Any(tag => tag.Contains(search, StringComparison.CurrentCultureIgnoreCase));
    }

    private bool Set<T>(ref T field, T value, [CallerMemberName] string? propertyName = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        OnPropertyChanged(propertyName);
        return true;
    }

    private void OnLanguageChanged()
    {
        OnPropertyChanged(nameof(SelectedFilterLabel));
        OnPropertyChanged(nameof(GameCountLabel));
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    private void OnPropertyChanged([CallerMemberName] string? propertyName = null) => PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(propertyName));
}
