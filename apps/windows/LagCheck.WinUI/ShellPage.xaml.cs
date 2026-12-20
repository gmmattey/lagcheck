using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Animation;
using Microsoft.UI.Xaml.Media.Imaging;
using Microsoft.UI.Xaml.Navigation;
using Windows.System;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Duel;
using LagCheck.WinUI.GameDetails;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Pages;
using LagCheck.WinUI.Protocol;
using LagCheck.WinUI.Settings;
using LagCheck.WinUI.Windowing;

namespace LagCheck.WinUI;

/// <summary>Estilo da arte atrás da janela: capa em destaque do Início ou véu escuro do resultado.</summary>
/// <summary>Acesso das páginas à moldura do shell (arte de fundo, toast); o shell continua dono do Frame.</summary>
public static class ShellChrome
{
    private static WeakReference<ShellPage>? _shell;
    internal static void Register(ShellPage shell) => _shell = new WeakReference<ShellPage>(shell);
    public static ShellPage? Shell => _shell is not null && _shell.TryGetTarget(out var shell) ? shell : null;
}

public sealed partial class ShellPage : Page
{
    private bool _navigationLocked;
    private Control? _lastFocusedBeforeModal;
    private double _stageTop = 64;
    private DispatcherTimer? _toastTimer;
    private NavigationRoute _currentRoute = NavigationRoute.Home;
    private NavigationRoute _returnRoute = NavigationRoute.Home;
    private NavigationRoute _detailsBackRoute = NavigationRoute.Home;
    private object? _detailsArg;
    private string? _currentGameTitle;
    private bool _onboardingDismissed;
    private readonly Button[] _navButtons;

    public ShellPage()
    {
        InitializeComponent();
        _navButtons = [NavHomeBtn, NavGamesBtn, NavXRayBtn, NavSettingsBtn];
        GlowEffect.AttachShadow(TopNavShadow, Windows.UI.Color.FromArgb(0x73, 0, 0, 0), blur: 24f, offsetY: 8f);
        AutomationProperties.SetLandmarkType(TopNavPanel, AutomationLandmarkType.Navigation);

        ShellChrome.Register(this);
        ShellNavigation.Configure(
            NavigateToDiagnostic,
            Navigate,
            OpenGameDetails,
            OpenHistory,
            ConfirmDiagnostic,
            OpenCatalogGameDetails,
            OpenDuel,
            StartDuelMeasurement);
        LocalizeUI();
        ContentFrame.Navigated += ContentFrame_Navigated;
        ContentFrame.NavigationFailed += (_, e) =>
        {
            e.Handled = true;
            ShowToast(Strings.Tr("Não foi possível abrir esta tela agora."));
        };
        RootGrid.SizeChanged += (_, _) =>
        {
            LayoutBackdrop();
            UpdateTopBarLayout(RootGrid.ActualWidth);
        };
        Navigate(NavigationRoute.Home);

        WinUiEngineComposition.Client.EnvironmentMonitor.Start();
        UpdateNetworkPill(WinUiEngineComposition.Client.EnvironmentMonitor.Current);
        WinUiEngineComposition.Client.EnvironmentMonitor.NetworkChanged += OnNetworkEnvironmentChanged;
        WinUiEngineComposition.Client.SessionActivityChanged += OnSessionActivityChanged;
        WinUiEngineComposition.Client.EngineFaulted += OnEngineFaulted;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
        Unloaded += (_, _) =>
        {
            WinUiEngineComposition.Client.EnvironmentMonitor.NetworkChanged -= OnNetworkEnvironmentChanged;
            WinUiEngineComposition.Client.SessionActivityChanged -= OnSessionActivityChanged;
            WinUiEngineComposition.Client.EngineFaulted -= OnEngineFaulted;
            LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
        };

        // Atalhos globais de navegação e acessibilidade por teclado.
        AddAccelerator(VirtualKey.F, VirtualKeyModifiers.Control, OpenQuickSearch);
        AddAccelerator(VirtualKey.H, VirtualKeyModifiers.Control, () => Navigate(NavigationRoute.History));
        AddAccelerator(VirtualKey.Number1, VirtualKeyModifiers.Control, () => Navigate(NavigationRoute.Home));
        AddAccelerator(VirtualKey.Number2, VirtualKeyModifiers.Control, () => Navigate(NavigationRoute.Library));
        AddAccelerator(VirtualKey.Number3, VirtualKeyModifiers.Control, () => Navigate(NavigationRoute.XRay));
        AddAccelerator(VirtualKey.Number4, VirtualKeyModifiers.Control, () => Navigate(NavigationRoute.Settings));

        var escape = new KeyboardAccelerator { Key = VirtualKey.Escape };
        escape.Invoked += (_, e) =>
        {
            if (ModalOverlayHost.Visibility == Visibility.Visible)
            {
                if (ModalOverlayHost.Children.FirstOrDefault() is OnboardingView)
                {
                    DismissOnboarding();
                }
                else
                {
                    CloseModalOverlay();
                }
                e.Handled = true;
                return;
            }
            if (_currentRoute == NavigationRoute.Home || _navigationLocked) return;
            if (FocusManager.GetFocusedElement(XamlRoot) is TextBox) return;
            NavigateBackFromOverlay();
            e.Handled = true;
        };
        KeyboardAccelerators.Add(escape);
        // Sem isso o WinUI mostra um balão "Esc" solto sobre a tela.
        KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;

        var altLeft = new KeyboardAccelerator { Key = VirtualKey.Left, Modifiers = VirtualKeyModifiers.Menu };
        altLeft.Invoked += (_, e) =>
        {
            if (_currentRoute != NavigationRoute.Home && !_navigationLocked)
            {
                NavigateBackFromOverlay();
                e.Handled = true;
            }
        };
        KeyboardAccelerators.Add(altLeft);

        var f11 = new KeyboardAccelerator { Key = VirtualKey.F11, Modifiers = VirtualKeyModifiers.None };
        f11.Invoked += (_, e) =>
        {
            var targetFullScreen = !WindowMode.IsFullScreen;
            WindowMode.SetFullScreen(targetFullScreen);
            ShowToast(targetFullScreen ? Strings.Tr("Tela cheia") : Strings.Tr("Modo janela"));
            e.Handled = true;
        };
        KeyboardAccelerators.Add(f11);

        RootGrid.PointerPressed += (_, e) =>
        {
            if (e.GetCurrentPoint(RootGrid).Properties.IsXButton1Pressed && _currentRoute != NavigationRoute.Home && !_navigationLocked)
            {
                NavigateBackFromOverlay();
                e.Handled = true;
            }
        };
        _ = InitializeStartupPreferencesAsync();
    }

    private void AddAccelerator(VirtualKey key, VirtualKeyModifiers modifiers, Action action)
    {
        var acc = new KeyboardAccelerator { Key = key, Modifiers = modifiers };
        acc.Invoked += (_, e) =>
        {
            if (_navigationLocked) return;
            action();
            e.Handled = true;
        };
        KeyboardAccelerators.Add(acc);
    }

    /// <summary>Elemento que a janela registra como região arrastável da barra de título.</summary>
    public UIElement TitleBarDragRegion => DragRegion;

    private async System.Threading.Tasks.Task InitializeStartupPreferencesAsync()
    {
        try
        {
            var prefs = await Settings.SettingsPageServices.Bridge.GetAsync();
            Motion.Reduced = prefs.ReduceMotion;

            var wireLang = SettingsLogic.EffectiveLanguageToWire(LocalizationService.Instance.SelectedLanguage);
            if (!string.Equals(prefs.Language, wireLang, StringComparison.OrdinalIgnoreCase))
            {
                try
                {
                    await WinUiEngineComposition.Client.PatchSettingsAsync(new EngineSettingsPatch { Language = wireLang });
                }
                catch
                {
                    // Sincronização de idioma é melhor esforço.
                }
            }

            if (!prefs.OnboardingCompleted && !_onboardingDismissed)
            {
                DispatcherQueue.TryEnqueue(ShowOnboardingOverlay);
            }
        }
        catch
        {
            // Sem host de ajustes: mantém as animações padrão.
        }
    }

    private void ShowOnboardingOverlay()
    {
        if (_onboardingDismissed || _navigationLocked) return;
        CloseModalOverlay();

        var onboarding = new OnboardingView();
        onboarding.Completed += DismissOnboarding;
        ModalOverlayHost.Children.Add(onboarding);
        ModalOverlayHost.Visibility = Visibility.Visible;
    }

    private void DismissOnboarding()
    {
        _onboardingDismissed = true;
        CloseModalOverlay();
        _ = CompleteOnboardingAsync();
    }

    private static async System.Threading.Tasks.Task CompleteOnboardingAsync()
    {
        try
        {
            await WinUiEngineComposition.Client.PatchSettingsAsync(new EngineSettingsPatch
            {
                OnboardingCompleted = true,
            });
        }
        catch
        {
            // Não bloqueia o uso se o host estiver indisponível.
        }
    }

    private void OnLanguageChanged()
    {
        DispatcherQueue.TryEnqueue(() =>
        {
            LocalizeUI();
            UpdateNetworkPill(WinUiEngineComposition.Client.EnvironmentMonitor.Current);
        });
        _ = SyncLanguageToEngineAsync();
    }

    private static async System.Threading.Tasks.Task SyncLanguageToEngineAsync()
    {
        try
        {
            var wireLang = SettingsLogic.EffectiveLanguageToWire(LocalizationService.Instance.SelectedLanguage);
            await WinUiEngineComposition.Client.PatchSettingsAsync(new EngineSettingsPatch { Language = wireLang });
        }
        catch
        {
            // Melhor esforço.
        }
    }

    private void OnEngineFaulted(object? sender, DiagnosticEngineException error) =>
        DispatcherQueue.TryEnqueue(() =>
            ShowToast(EngineErrorFormatter.Format(error, "O serviço local de medição não respondeu. Tente de novo.")));

    private void OnNetworkEnvironmentChanged(object? sender, NetworkEnvironmentSnapshot snapshot) =>
        DispatcherQueue.TryEnqueue(() => UpdateNetworkPill(snapshot));

    private void LocalizeUI()
    {
        AutomationProperties.SetName(TopNavPanel, Strings.Tr("Navegação principal"));
        AutomationProperties.SetName(TopBrandButton, "Lagcheck");
        ToolTipService.SetToolTip(TopBrandButton, Strings.Tr("Início"));

        NavHomeLabel.Text = Strings.Tr("Início");
        NavGamesLabel.Text = Strings.Tr("Jogos");
        NavXRayLabel.Text = Strings.Tr("Raio-X");
        NavSettingsLabel.Text = Strings.Tr("Ajustes");

        AutomationProperties.SetName(NavHomeBtn, Strings.Tr("Início"));
        AutomationProperties.SetName(NavGamesBtn, Strings.Tr("Jogos"));
        AutomationProperties.SetName(NavXRayBtn, Strings.Tr("Raio-X"));
        AutomationProperties.SetName(NavSettingsBtn, Strings.Tr("Ajustes"));

        ToolTipService.SetToolTip(NavHomeBtn, $"{Strings.Tr("Início")} (Ctrl+1)");
        ToolTipService.SetToolTip(NavGamesBtn, $"{Strings.Tr("Jogos")} (Ctrl+2)");
        ToolTipService.SetToolTip(NavXRayBtn, $"{Strings.Tr("Raio-X")} (Ctrl+3)");
        ToolTipService.SetToolTip(NavSettingsBtn, $"{Strings.Tr("Ajustes")} (Ctrl+4)");

        UpdateTopNavigation();
    }

    private void UpdateNetworkPill(NetworkEnvironmentSnapshot snapshot)
    {
        var (label, brushKey) = snapshot.TransportType switch
        {
            "ethernet" => (Strings.Tr("Cabo"), "ReadyBrush"),
            "wifi" => (Strings.Tr("Wi-Fi"), "ReadyBrush"),
            "cellular" => (Strings.Tr("Rede móvel"), "CautionBrush"),
            _ => (Strings.Tr("Sem rede"), "TextSecondaryBrush"),
        };
        NetworkStatusText.Text = label;
        if (Application.Current.Resources.TryGetValue(brushKey, out var brushObj) && brushObj is Brush brush)
        {
            NetworkStatusDot.Fill = brush;
        }
        AutomationProperties.SetName(NetworkStatusPill, Strings.Format("Conexão: {0}", label));
    }

    // ------------------------------------------------------------------ navegação

    public void Navigate(NavigationRoute route)
    {
        CloseModalOverlay();
        if (route == NavigationRoute.Settings && _currentRoute != NavigationRoute.Settings)
            _returnRoute = _currentRoute;
        _currentRoute = route;
        _currentGameTitle = null;

        if (route == NavigationRoute.GeneralCheck)
        {
            NavigateToDiagnostic(null, null);
            return;
        }

        var pageType = route switch
        {
            NavigationRoute.Home => typeof(HomePage),
            NavigationRoute.Library => typeof(LibraryPage),
            NavigationRoute.XRay => typeof(XRayPage),
            NavigationRoute.History => typeof(HistoryPage),
            NavigationRoute.Settings => typeof(SettingsPage),
            NavigationRoute.Duel => typeof(DuelPage),
            _ => typeof(HomePage),
        };

        if (route != NavigationRoute.Home) ClearBackdrop();
        NavigateFrame(pageType, null);
        UpdateTopNavigation();
    }

    public void OpenGameDetails(LibraryGame game, NavigationRoute backRoute)
    {
        _detailsBackRoute = backRoute == NavigationRoute.Library ? NavigationRoute.Library : NavigationRoute.Home;
        _detailsArg = game;
        _currentRoute = NavigationRoute.GameDetails;
        NavigateFrame(typeof(GameDetailsPage), game);
        UpdateTopNavigation();
    }

    public void OpenCatalogGameDetails(GameDetailsTarget target, NavigationRoute backRoute)
    {
        _detailsBackRoute = backRoute == NavigationRoute.Library ? NavigationRoute.Library : NavigationRoute.Home;
        _detailsArg = target;
        _currentRoute = NavigationRoute.GameDetails;
        NavigateFrame(typeof(GameDetailsPage), target);
        UpdateTopNavigation();
    }

    public void OpenHistory(string? gameId = null, string? gameTitle = null)
    {
        _currentRoute = NavigationRoute.History;
        _currentGameTitle = null;
        ClearBackdrop();
        NavigateFrame(typeof(HistoryPage), new HistoryNavigationFilter(gameId, gameTitle));
        UpdateTopNavigation();
    }

    public void OpenDuel(DuelNavigationArgs args)
    {
        CloseModalOverlay();
        if (_currentRoute != NavigationRoute.Duel)
            _returnRoute = _currentRoute;
        _currentRoute = NavigationRoute.Duel;
        _currentGameTitle = null;
        ClearBackdrop();
        NavigateFrame(typeof(DuelPage), args);
        UpdateTopNavigation();
    }

    public void StartDuelMeasurement(string challengerUri, string? gameId, string? gameTitle, string? regionChoice)
    {
        NavigateToDiagnosticRequest(new DiagnosticStartRequest(
            GameId: gameId,
            GameTitle: gameTitle,
            AutoStart: true,
            RegionChoice: regionChoice,
            DuelChallengeUri: challengerUri));
    }

    public async void HandleActivationIntent(ActivationIntent intent)
    {
        if (intent.Kind == ActivationIntentKind.None) return;

        try
        {
            if (_navigationLocked)
            {
                ShowToast(Strings.Tr("Aguarde ou cancele a medição atual antes de abrir outro fluxo."));
                return;
            }

            switch (intent.Kind)
            {
                case ActivationIntentKind.DuelUri:
                    OpenDuel(new DuelNavigationArgs(intent.DuelUri));
                    break;

                case ActivationIntentKind.InvalidUri:
                    OpenDuel(new DuelNavigationArgs());
                    ShowToast(DuelLinkValidator.FormatParseError(intent.Error));
                    break;

                case ActivationIntentKind.OpenReminder:
                {
                    string? gameTitle = null;
                    if (!string.IsNullOrWhiteSpace(intent.GameId))
                    {
                        try
                        {
                            var catalog = await CatalogPageServices.Bridge.LoadAllSnapshotV2Async();
                            gameTitle = catalog.Games
                                .FirstOrDefault(g => string.Equals(g.Id, intent.GameId, StringComparison.OrdinalIgnoreCase))
                                ?.Name ?? intent.GameId;
                        }
                        catch
                        {
                            gameTitle = intent.GameId;
                        }
                    }
                    if (!IsLoaded) return;
                    if (_navigationLocked)
                    {
                        ShowToast(Strings.Tr("Aguarde ou cancele a medição atual antes de abrir outro fluxo."));
                        return;
                    }
                    ConfirmDiagnostic(intent.GameId, gameTitle);
                    break;
                }
            }
        }
        catch
        {
            if (IsLoaded)
            {
                ShowToast(Strings.Tr("Não foi possível abrir esta tela agora."));
            }
        }
    }

    /// <summary>Abre o diálogo "Confirmar teste" sobre a tela atual (Jogos, Populares, Neste PC).</summary>
    public void ConfirmDiagnostic(string? gameId, string? gameTitle)
    {
        if (_navigationLocked) return;
        CloseModalOverlay(restoreFocus: false);
        var artBeforeDialog = BackdropPath;
        if (artBeforeDialog is not null) _ = FollowGameArtAsync(gameId);
        _lastFocusedBeforeModal = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;

        var dialog = new ConfirmTestDialog(gameId, gameTitle, WinUiEngineComposition.Client);
        dialog.Cancelled += () =>
        {
            CloseModalOverlay(restoreFocus: true);
            if (artBeforeDialog is not null) SetBackdrop(artBeforeDialog);
        };
        dialog.GameDetailsRequested += () =>
        {
            CloseModalOverlay(restoreFocus: false);
            if (!string.IsNullOrWhiteSpace(gameId))
            {
                OpenCatalogGameDetails(
                    new GameDetailsTarget(CatalogGameId: gameId!, LibraryGameId: null, Title: gameTitle ?? gameId!),
                    _currentRoute == NavigationRoute.Library ? NavigationRoute.Library : NavigationRoute.Home);
            }
        };
        dialog.ChangeServerRequested += (mode, decision, overrideRegionId) =>
        {
            CloseModalOverlay(restoreFocus: false);
            NavigateToDiagnosticRequest(new DiagnosticStartRequest(
                GameId: gameId,
                GameTitle: gameTitle,
                AutoStart: false,
                InitialMode: mode,
                RegionChoice: overrideRegionId,
                OpenRegionPickerFirst: true,
                InitialDecision: decision,
                ReturnToConfirmOnPickerBack: true));
        };
        dialog.TestConfirmed += result =>
        {
            CloseModalOverlay(restoreFocus: false);
            NavigateToDiagnosticRequest(new DiagnosticStartRequest(
                GameId: gameId,
                GameTitle: gameTitle,
                AutoStart: true,
                InitialMode: result.Mode,
                RegionChoice: result.RegionChoice,
                RememberChoice: result.RememberChoice,
                ConsentGiven: result.ConsentGiven,
                InitialDecision: result.Decision));
        };

        ModalOverlayHost.Children.Add(dialog);
        ModalOverlayHost.Visibility = Visibility.Visible;
    }

    private async Task FollowGameArtAsync(string? gameId)
    {
        if (string.IsNullOrWhiteSpace(gameId)) return;
        try
        {
            var bridge = CatalogPageServices.Bridge;
            var snapshot = await bridge.LoadAllSnapshotV2Async();
            var path = Artwork.FirstExisting(snapshot.Games.FirstOrDefault(g => string.Equals(g.Id, gameId, StringComparison.OrdinalIgnoreCase))?.WidePath);
            if (path is null)
            {
                await bridge.ResolveArtworkAsync(new[] { gameId });
                snapshot = await bridge.LoadAllSnapshotV2Async();
                path = Artwork.FirstExisting(snapshot.Games.FirstOrDefault(g => string.Equals(g.Id, gameId, StringComparison.OrdinalIgnoreCase))?.WidePath);
            }
            if (path is not null && ModalOverlayHost.Visibility == Visibility.Visible) SetBackdrop(path);
        }
        catch
        {
            // Sem arte do jogo, a atual continua atrás do diálogo.
        }
    }

    private void CloseModalOverlay(bool restoreFocus = true)
    {
        if (ModalOverlayHost.Visibility == Visibility.Collapsed && ModalOverlayHost.Children.Count == 0)
        {
            if (!restoreFocus) _lastFocusedBeforeModal = null;
            return;
        }
        ModalOverlayHost.Children.Clear();
        ModalOverlayHost.Visibility = Visibility.Collapsed;
        var target = _lastFocusedBeforeModal;
        _lastFocusedBeforeModal = null;
        if (restoreFocus && target is not null)
        {
            DispatcherQueue.TryEnqueue(() =>
            {
                if (target.IsLoaded && target.IsEnabled)
                {
                    target.Focus(FocusState.Keyboard);
                }
            });
        }
    }

    /// <summary>Medição de rede contextual (com gameId) ou genérica de referência (sem gameId).</summary>
    public void NavigateToDiagnostic(string? gameId = null, string? gameTitle = null) =>
        NavigateToDiagnosticRequest(new DiagnosticStartRequest(
            GameId: gameId,
            GameTitle: gameTitle,
            AutoStart: true));

    /// <summary>Atalho da bandeja: não derruba uma medição que já está rodando.</summary>
    public void QuickTestFromTray(string? gameId, string? gameTitle)
    {
        if (_navigationLocked)
        {
            ShowToast(Strings.Tr("Aguarde ou cancele a medição atual antes de abrir outro fluxo."));
            return;
        }
        NavigateToDiagnostic(gameId, gameTitle);
    }

    private void NavigateToDiagnosticRequest(DiagnosticStartRequest request)
    {
        CloseModalOverlay();
        _currentRoute = NavigationRoute.GeneralCheck;
        _currentGameTitle = request.GameTitle;
        ClearBackdrop();
        SwapContent(() =>
        {
            try
            {
                ContentFrame.Content = WinUiEngineComposition.CreateDiagnosticPage(request);
            }
            catch (Exception)
            {
                ShowToast(Strings.Tr("Não foi possível abrir esta tela agora."));
                return;
            }
            ApplyStageMargins(typeof(DiagnosticPage));
        });
        UpdateTopNavigation();
    }

    private int _swapTicket;

    private void SwapContent(Action swap)
    {
        var ticket = ++_swapTicket;
        void Go()
        {
            if (ticket != _swapTicket) return;
            swap();
            Choreo.FadeSlideIn(ContentFrame, Choreo.Base, 14);
        }
        if (Motion.Reduced || ContentFrame.Content is null) { Go(); return; }
        Choreo.FadeOut(ContentFrame, Choreo.Exit, 0, Go);
    }

    private void NavigateFrame(Type pageType, object? parameter)
    {
        SwapContent(() =>
        {
            try
            {
                ContentFrame.Navigate(pageType, parameter, new SuppressNavigationTransitionInfo());
            }
            catch (Exception)
            {
                ShowToast(Strings.Tr("Não foi possível abrir esta tela agora."));
                return;
            }
            ApplyStageMargins(pageType);
        });
    }

    private void ContentFrame_Navigated(object sender, NavigationEventArgs e)
    {
        ApplyStageMargins(e.SourcePageType);
        NavigationRoute? route = e.SourcePageType == typeof(HomePage) ? NavigationRoute.Home
            : e.SourcePageType == typeof(LibraryPage) ? NavigationRoute.Library
            : e.SourcePageType == typeof(XRayPage) ? NavigationRoute.XRay
            : e.SourcePageType == typeof(HistoryPage) ? NavigationRoute.History
            : e.SourcePageType == typeof(SettingsPage) ? NavigationRoute.Settings
            : e.SourcePageType == typeof(DuelPage) ? NavigationRoute.Duel
            : null;
        if (route is { } active)
        {
            _currentRoute = active;
            UpdateTopNavigation();
        }
    }

    /// <summary>Faixa de 64 px da barra de topo; só o banner de Detalhes sobe por baixo dela.</summary>
    private void ApplyStageMargins(Type? pageType)
    {
        _stageTop = pageType == typeof(GameDetailsPage) ? 0 : 64;
        ContentFrame.Margin = new Thickness(0, _stageTop, 0, 0);
    }

    // ------------------------------------------------------------------ arte de fundo

    private string? _backdropPath;
    private int _backdropRevision;
    private readonly Dictionary<string, BitmapImage> _imageCache = new(StringComparer.OrdinalIgnoreCase);

    /// <summary>Mostra a arte do jogo, trocando em fusão. A anterior só sai quando a nova já está pintada.</summary>
    public void SetBackdrop(string? imagePath)
    {
        if (string.IsNullOrWhiteSpace(imagePath))
        {
            ClearBackdrop();
            return;
        }
        if (string.Equals(imagePath, _backdropPath, StringComparison.OrdinalIgnoreCase)) return;
        if (TryCreateImage(imagePath) is not { } source)
        {
            ClearBackdrop();
            return;
        }

        var revision = ++_backdropRevision;
        _backdropPath = imagePath;

        var image = new Image { Source = source, Stretch = Stretch.Fill };
        var layer = new Canvas { Opacity = 0 };
        layer.Children.Add(image);
        layer.SizeChanged += (_, _) => PlaceArt(layer, image);
        BackdropArt.Children.Add(layer);
        BackdropHost.Visibility = Visibility.Visible;
        LayoutBackdrop();

        var started = false;
        void Start()
        {
            if (started || revision != _backdropRevision) return;
            started = true;
            PlaceArt(layer, image);
            FadeTo(BackdropHost, 1);
            FadeTo(layer, 1, () =>
            {
                if (revision != _backdropRevision) return;
                while (BackdropArt.Children.Count > 1) BackdropArt.Children.RemoveAt(0);
            });
        }

        if (source.PixelWidth > 0)
        {
            Start();
            return;
        }
        image.ImageOpened += (_, _) => Start();
        image.ImageFailed += (_, _) =>
        {
            if (revision != _backdropRevision) return;
            _imageCache.Remove(imagePath);
            ClearBackdrop();
        };
    }

    public string? BackdropPath => _backdropPath;

    /// <summary>A arte sobe junto com a página; parada, as capas passariam por cima dela.</summary>
    public void ScrollBackdrop(double offset) => BackdropScroll.Y = -offset;

    public void ClearBackdrop()
    {
        if (_backdropPath is null) return;
        var revision = ++_backdropRevision;
        _backdropPath = null;
        FadeTo(BackdropHost, 0, () =>
        {
            if (revision != _backdropRevision) return;
            BackdropHost.Visibility = Visibility.Collapsed;
            BackdropArt.Children.Clear();
        });
    }

    private static void FadeTo(UIElement target, double opacity, Action? completed = null)
    {
        if (Motion.Reduced)
        {
            target.Opacity = opacity;
            completed?.Invoke();
            return;
        }
        var fade = new DoubleAnimation
        {
            To = opacity,
            Duration = TimeSpan.FromMilliseconds(420),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseInOut },
        };
        Storyboard.SetTarget(fade, target);
        Storyboard.SetTargetProperty(fade, "Opacity");
        var storyboard = new Storyboard();
        storyboard.Children.Add(fade);
        if (completed is not null) storyboard.Completed += (_, _) => completed();
        storyboard.Begin();
    }

    // Faixa do desenho: 436 de 800 px de altura da janela.
    private void LayoutBackdrop()
    {
        if (RootGrid.ActualHeight <= 0) return;
        BackdropHost.Height = Math.Clamp(RootGrid.ActualHeight * 0.545, 320, 640);
        foreach (var layer in BackdropArt.Children.OfType<Canvas>())
        {
            if (layer.Children.FirstOrDefault() is Image image) PlaceArt(layer, image);
        }
    }

    // Cobre a faixa sem distorcer, com o enquadramento a 25% do topo.
    private static void PlaceArt(Canvas layer, Image image)
    {
        if (image.Source is not BitmapImage { PixelWidth: > 0, PixelHeight: > 0 } bitmap) return;
        var width = layer.ActualWidth;
        var height = layer.ActualHeight;
        if (width <= 0 || height <= 0) return;
        var scale = Math.Max(width / bitmap.PixelWidth, height / bitmap.PixelHeight);
        image.Width = bitmap.PixelWidth * scale;
        image.Height = bitmap.PixelHeight * scale;
        Canvas.SetLeft(image, (width - image.Width) / 2);
        Canvas.SetTop(image, (height - image.Height) * 0.25);
        layer.Clip = new RectangleGeometry { Rect = new Windows.Foundation.Rect(0, 0, width, height) };
    }

    private BitmapImage? TryCreateImage(string path)
    {
        try
        {
            if (_imageCache.TryGetValue(path, out var cached)) return cached;
            var scale = XamlRoot?.RasterizationScale ?? 1;
            var image = new BitmapImage
            {
                DecodePixelWidth = (int)Math.Clamp(RootGrid.ActualWidth * scale, 1920, 3840),
                UriSource = new Uri(path),
            };
            if (_imageCache.Count >= 10) _imageCache.Clear();
            _imageCache[path] = image;
            return image;
        }
        catch
        {
            return null;
        }
    }

    // ------------------------------------------------------------------ toast

    public void ShowToast(string message)
    {
        ToastText.Text = message;
        ToastBorder.Visibility = Visibility.Visible;
        ToastBorder.Opacity = 1;
        Choreo.FadeSlideIn(ToastBorder, Choreo.Base, 14);
        _toastTimer?.Stop();
        _toastTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(2.6) };
        _toastTimer.Tick += (_, _) =>
        {
            _toastTimer.Stop();
            Choreo.FadeOut(ToastBorder, Choreo.Exit, 8, () => ToastBorder.Visibility = Visibility.Collapsed);
        };
        _toastTimer.Start();
    }

    // ------------------------------------------------------------------ navegação do topo

    public void OpenQuickSearch()
    {
        if (_navigationLocked) return;
        if (ContentFrame.Content is not LibraryPage) Navigate(NavigationRoute.Library);
        DispatcherQueue.TryEnqueue(Microsoft.UI.Dispatching.DispatcherQueuePriority.Low, () =>
        {
            if (ContentFrame.Content is LibraryPage libraryPage) libraryPage.FocusSearch();
        });
    }

    /// <summary>Fecha uma tela auxiliar voltando ao contexto que a abriu.</summary>
    public void NavigateBackFromOverlay()
    {
        // Detalhes e compartilhar são passos dentro do teste: voltar retorna ao resultado, não à Início.
        if (ContentFrame.Content is DiagnosticPage diagnostic && diagnostic.TryStepBack()) return;
        if (_navigationLocked || _currentRoute == NavigationRoute.Home) return;
        var destination = _currentRoute switch
        {
            NavigationRoute.Settings => _returnRoute,
            NavigationRoute.GameDetails => _detailsBackRoute,
            _ => NavigationRoute.Home,
        };
        ReturnToRoute(destination);
    }

    private void OnSessionActivityChanged(object? sender, bool active) => DispatcherQueue.TryEnqueue(() => UpdateNavigationLock(active));

    private void UpdateNavigationLock(bool locked)
    {
        if (locked == _navigationLocked) return;
        _navigationLocked = locked;
        TopBrandButton.IsEnabled = !locked;
        foreach (var btn in _navButtons) btn.IsEnabled = !locked;
    }

    private void UpdateTopNavigation()
    {
        var activeNav = _currentRoute switch
        {
            NavigationRoute.Library or NavigationRoute.GameDetails => NavigationRoute.Library,
            NavigationRoute.XRay => NavigationRoute.XRay,
            NavigationRoute.Settings => NavigationRoute.Settings,
            _ => NavigationRoute.Home,
        };

        var panelBrush = (Brush)Application.Current.Resources["PanelBrush"];
        var transparentBrush = new SolidColorBrush(Colors.Transparent);
        var activeFg = (Brush)Application.Current.Resources["PurpleLightBrush"];
        var normalFg = (Brush)Application.Current.Resources["TextPrimaryBrush"];

        var items = new (Button Btn, SvgIcon Icon, TextBlock Label, NavigationRoute Route)[]
        {
            (NavHomeBtn, NavHomeIcon, NavHomeLabel, NavigationRoute.Home),
            (NavGamesBtn, NavGamesIcon, NavGamesLabel, NavigationRoute.Library),
            (NavXRayBtn, NavXRayIcon, NavXRayLabel, NavigationRoute.XRay),
            (NavSettingsBtn, NavSettingsIcon, NavSettingsLabel, NavigationRoute.Settings),
        };

        foreach (var (btn, icon, label, route) in items)
        {
            var isActive = route == activeNav;
            btn.Background = isActive ? panelBrush : transparentBrush;
            var fg = isActive ? activeFg : normalFg;
            btn.Foreground = fg;
            icon.Foreground = fg;
            label.Foreground = fg;
            AutomationProperties.SetItemStatus(btn, isActive ? Strings.Tr("Selecionado") : string.Empty);
        }
    }

    private void TopBrand_Click(object sender, RoutedEventArgs e)
    {
        if (_navigationLocked) return;
        Navigate(NavigationRoute.Home);
    }

    private void TopNavButton_Click(object sender, RoutedEventArgs e)
    {
        if (_navigationLocked || sender is not Button { Tag: string tag }) return;
        if (Enum.TryParse<NavigationRoute>(tag, out var route))
        {
            Navigate(route);
        }
    }

    private void TopNavButton_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (sender is not Button current) return;
        var index = Array.IndexOf(_navButtons, current);
        if (index < 0) return;

        int? nextIndex = e.Key switch
        {
            VirtualKey.Right => (index + 1) % _navButtons.Length,
            VirtualKey.Left => (index - 1 + _navButtons.Length) % _navButtons.Length,
            VirtualKey.Home => 0,
            VirtualKey.End => _navButtons.Length - 1,
            _ => null,
        };

        if (nextIndex is { } target)
        {
            _navButtons[target].Focus(FocusState.Keyboard);
            e.Handled = true;
        }
    }

    private void UpdateTopBarLayout(double width)
    {
        if (width <= 0) return;
        var compact = width < 1080;
        TopBrandButton.Margin = compact ? new Thickness(16, 0, 0, 0) : new Thickness(32, 0, 0, 0);
        NetworkStatusPill.Margin = compact ? new Thickness(0, 0, 144, 0) : new Thickness(0, 0, 152, 0);
        var pad = compact ? new Thickness(12, 0, 12, 0) : new Thickness(18, 0, 18, 0);
        foreach (var btn in _navButtons)
        {
            btn.Padding = pad;
        }
    }

    private void ReturnToRoute(NavigationRoute destination)
    {
        if (destination == NavigationRoute.GameDetails)
        {
            if (_detailsArg is GameDetailsTarget target)
            {
                OpenCatalogGameDetails(target, _detailsBackRoute);
                return;
            }
            if (_detailsArg is LibraryGame game)
            {
                OpenGameDetails(game, _detailsBackRoute);
                return;
            }
        }
        Navigate(destination is NavigationRoute.GameDetails ? NavigationRoute.Home : destination);
    }
}
