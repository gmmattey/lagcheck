using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading;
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
using LagCheck.WinUI.GameDetails;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Diagnostic;

/// <summary>
/// Coordenador do fluxo de teste (etapa 4C): Escolha o servidor, Testando (Rápido 20 s / Completo),
/// Consentimento de 50 MB, Resultado e Detalhes técnicos vindos do motor compartilhado.
/// </summary>
public sealed class DiagnosticPage : Page
{
    private readonly DiagnosticEngineClient _client;
    private readonly DiagnosticFlowController _controller;
    private readonly DiagnosticStartRequest _initialRequest;

    private readonly Grid _rootGrid = new();
    private readonly ScrollViewer _scroller = new()
    {
        VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
        HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
    };
    private readonly Border _stagePad = new();
    private readonly Grid _stageHost = new() { MaxWidth = 1220, HorizontalAlignment = HorizontalAlignment.Stretch };

    private readonly RegionPickerView _regionPickerView = new() { Visibility = Visibility.Collapsed };
    private readonly TestingProgressView _testingView = new() { Visibility = Visibility.Collapsed };
    private readonly DiagnosticResultView _resultView = new() { Visibility = Visibility.Collapsed };
    private readonly TechnicalDetailsView _detailsView = new() { Visibility = Visibility.Collapsed };
    private readonly ShareSquadView _shareView = new() { Visibility = Visibility.Collapsed };
    private readonly Grid _interruptedPanel = new() { Visibility = Visibility.Collapsed };
    private readonly Grid _consentHost = new() { Visibility = Visibility.Collapsed };

    private readonly TextBlock _interruptedTag = new();
    private readonly TextBlock _interruptedTitle = new();
    private readonly TextBlock _interruptedDesc = new();
    private readonly Button _interruptedRetryBtn = new();
    private readonly Button _interruptedBackBtn = new();

    private CancellationTokenSource? _sessionCts;
    private ApproximateLocation? _location;
    private LibraryGame? _installedGame;
    private DiagnosticFlowStep _activeStep = DiagnosticFlowStep.Idle;
    private bool _running;
    private int _runGeneration;
    private bool _switchingRegion;
    private bool _cancellingByUser;
    private bool _unloaded;
    private bool _pickingFromTesting;
    private string? _activePresetRegionLabel;
    private string? _measuringRegionId;
    private Control? _lastFocusedBeforeConsent;
    private Control? _lastFocusedBeforeSubView;

    public DiagnosticPage()
        : this(new DiagnosticStartRequest(null, null, AutoStart: false), WinUiEngineComposition.Client)
    {
    }

    public DiagnosticPage(string? gameId, string? gameTitle, DiagnosticEngineClient? engine, bool autoStart = false)
        : this(new DiagnosticStartRequest(gameId, gameTitle, AutoStart: autoStart), engine ?? WinUiEngineComposition.Client)
    {
    }

    public DiagnosticPage(DiagnosticStartRequest request, DiagnosticEngineClient? engine = null)
    {
        _initialRequest = request ?? throw new ArgumentNullException(nameof(request));
        _client = engine ?? WinUiEngineComposition.Client;
        _controller = new DiagnosticFlowController(new EngineClientFlowAdapter(_client));

        Background = new SolidColorBrush(Color.FromArgb(0, 0, 0, 0));
        BuildLayout();

        var esc = new KeyboardAccelerator { Key = VirtualKey.Escape };
        esc.Invoked += OnEscapeInvoked;
        KeyboardAccelerators.Add(esc);
        // Sem isso o WinUI mostra um balão "Esc" solto sobre a tela.
        KeyboardAcceleratorPlacementMode = KeyboardAcceleratorPlacementMode.Hidden;

        Loaded += OnLoaded;
        Unloaded += OnUnloaded;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
    }

    public void ConfigureGame(string? gameId, string? gameTitle)
    {
        if (_running) return;
        _controller.InitializeContext(gameId, gameTitle, _controller.Mode);
    }

    private void BuildLayout()
    {
        _regionPickerView.BackRequested += HandleRegionPickerBack;
        _regionPickerView.RegionConfirmed += regionId => _ = HandleRegionConfirmedAsync(regionId);

        _testingView.CancelRequested += () => _ = CancelActiveTestAsync();
        _testingView.ChangeServerRequested += () => _ = SwitchRegionDuringTestAsync();

        _resultView.BackRequested += () => ShellChrome.Shell?.NavigateBackFromOverlay();
        _resultView.RetestRequested += () => _ = RestartCurrentTestAsync();
        _resultView.RunCompleteRequested += () => _ = StartCompleteFromQuickAsync();
        _resultView.DetailsRequested += OpenDetails;
        _resultView.PlayRequested += () => _ = LaunchInstalledGameAsync();
        _resultView.CopyRequested += CopyCompleteResult;
        _resultView.ShareRequested += () => _ = OpenShareViewAsync();
        _resultView.OpenXRayRequested += () => ShellNavigation.Navigate(NavigationRoute.XRay);
        _resultView.GoHomeRequested += () => ShellNavigation.Navigate(NavigationRoute.Home);

        _detailsView.BackRequested += ReturnFromDetails;
        _detailsView.CopyRequested += text => CopyTextToClipboard(text);

        _shareView.BackRequested += ReturnFromShare;
        _shareView.CopyRequested += (text, channel) =>
        {
            CopyTextToClipboard(text, showToast: false);
            if (_controller.LastCompleteResult is { } r)
            {
                _ = _client.TrackAnalyticsAsync("result_shared", r.GameId, r.Verdict, channel);
            }
        };

        BuildInterruptedPanel();

        _stageHost.Children.Add(_regionPickerView);
        _stageHost.Children.Add(_testingView);
        _stageHost.Children.Add(_resultView);
        _stageHost.Children.Add(_detailsView);
        _stageHost.Children.Add(_shareView);
        _stageHost.Children.Add(_interruptedPanel);

        _stagePad.Padding = new Thickness(32, 16, 32, 32);
        _stagePad.Child = _stageHost;
        _scroller.Content = _stagePad;
        _scroller.SizeChanged += (_, e) => ApplyResponsivePadding(e.NewSize.Width, e.NewSize.Height);

        _rootGrid.Children.Add(_scroller);
        _rootGrid.Children.Add(_consentHost);
        Content = _rootGrid;
    }

    private void BuildInterruptedPanel()
    {
        var card = new Border
        {
            MaxWidth = 520,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(28),
            Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E)),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };

        var stack = new StackPanel { Spacing = 12 };
        _interruptedTag.Style = ResStyle("TechLabelStyle");
        stack.Children.Add(_interruptedTag);

        _interruptedTitle.FontFamily = ResFont("HeadingFont");
        _interruptedTitle.FontWeight = FontWeights.Normal;
        _interruptedTitle.FontSize = 32;
        _interruptedTitle.LineHeight = 34;
        _interruptedTitle.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _interruptedTitle.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _interruptedTitle.TextWrapping = TextWrapping.Wrap;
        stack.Children.Add(_interruptedTitle);

        _interruptedDesc.FontSize = 14;
        _interruptedDesc.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _interruptedDesc.TextWrapping = TextWrapping.Wrap;
        stack.Children.Add(_interruptedDesc);

        var actions = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            Margin = new Thickness(0, 8, 0, 0),
        };

        if (ResStyle("PillPrimaryButtonStyle") is { } pri) _interruptedRetryBtn.Style = pri;
        _interruptedRetryBtn.Height = 46;
        _interruptedRetryBtn.MinHeight = 46;
        _interruptedRetryBtn.Padding = new Thickness(22, 0, 22, 0);
        _interruptedRetryBtn.FontSize = 14;
        _interruptedRetryBtn.UseSystemFocusVisuals = true;
        _interruptedRetryBtn.Click += (_, _) => _ = RestartCurrentTestAsync();
        Fluid.Feedback(_interruptedRetryBtn);

        if (ResStyle("SecondaryButtonStyle") is { } sec) _interruptedBackBtn.Style = sec;
        _interruptedBackBtn.Height = 46;
        _interruptedBackBtn.MinHeight = 46;
        _interruptedBackBtn.UseSystemFocusVisuals = true;
        _interruptedBackBtn.Click += (_, _) => ShellChrome.Shell?.NavigateBackFromOverlay();
        Fluid.Feedback(_interruptedBackBtn);

        actions.Children.Add(_interruptedRetryBtn);
        actions.Children.Add(_interruptedBackBtn);
        stack.Children.Add(actions);

        card.Child = stack;
        _interruptedPanel.Children.Add(card);
    }

    private void ApplyResponsivePadding(double width, double height)
    {
        if (width <= 0 || height <= 0) return;
        var side = width < 760 ? 20 : 32;
        var top = height < 640 ? 12 : 16;
        _stagePad.Padding = new Thickness(side, top, side, 32);
    }

    private async void OnLoaded(object sender, RoutedEventArgs e)
    {
        Loaded -= OnLoaded;
        _client.ProgressChanged += OnEngineProgress;

        var locationTask = LoadApproximateLocationAsync();
        var flowTask = InitializeFlowAsync();
        await Task.WhenAll(locationTask, flowTask);
    }

    private async void OnUnloaded(object sender, RoutedEventArgs e)
    {
        _unloaded = true;
        ++_runGeneration;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
        _client.ProgressChanged -= OnEngineProgress;
        if (_running)
        {
            _running = false;
            try { await _client.CancelAsync("user_cancelled"); }
            catch { /* encerrado no host */ }
        }
        _sessionCts?.Cancel();
    }

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        if (_unloaded) return;
        _regionPickerView.LocalizeUI();
        _testingView.LocalizeButtons();
    });

    /// <summary>Volta um passo dentro do teste (Detalhes e Compartilhar voltam ao resultado).</summary>
    public bool TryStepBack()
    {
        switch (_activeStep)
        {
            case DiagnosticFlowStep.TechnicalDetails:
                ReturnFromDetails();
                return true;
            case DiagnosticFlowStep.Sharing:
                ReturnFromShare();
                return true;
            default:
                return false;
        }
    }

    private void OnEscapeInvoked(KeyboardAccelerator sender, KeyboardAcceleratorInvokedEventArgs args)
    {
        if (_consentHost.Visibility == Visibility.Visible)
        {
            _consentHost.Children.Clear();
            _consentHost.Visibility = Visibility.Collapsed;
            args.Handled = true;
            if (_activeStep is DiagnosticFlowStep.Idle or DiagnosticFlowStep.ConsentRequired)
            {
                _lastFocusedBeforeConsent = null;
                ShellChrome.Shell?.NavigateBackFromOverlay();
            }
            else
            {
                RestoreFocus(_lastFocusedBeforeConsent);
                _lastFocusedBeforeConsent = null;
            }
            return;
        }

        switch (_activeStep)
        {
            case DiagnosticFlowStep.ConsentRequired:
                args.Handled = true;
                ShellChrome.Shell?.NavigateBackFromOverlay();
                break;
            case DiagnosticFlowStep.Testing:
                args.Handled = true;
                _ = CancelActiveTestAsync();
                break;
            case DiagnosticFlowStep.TechnicalDetails:
                args.Handled = true;
                ReturnFromDetails();
                break;
            case DiagnosticFlowStep.Sharing:
                args.Handled = true;
                ReturnFromShare();
                break;
            case DiagnosticFlowStep.SelectingRegion:
                args.Handled = true;
                HandleRegionPickerBack();
                break;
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
            _regionPickerView.ApplyLocation(loc);
            _testingView.ApplyLocation(loc);
            _resultView.ApplyLocation(loc);
        }
        catch
        {
            _location = null;
        }
    }

    private async Task InitializeFlowAsync()
    {
        var generation = _runGeneration;
        var initialMode = _initialRequest.InitialMode ?? DiagnosticCheckMode.Complete;
        _controller.InitializeContext(
            _initialRequest.GameId,
            _initialRequest.GameTitle,
            initialMode,
            _initialRequest.InitialDecision,
            _initialRequest.RegionChoice,
            _initialRequest.ConsentGiven);

        try
        {
            if (_initialRequest.OpenRegionPickerFirst)
            {
                var decision = _initialRequest.InitialDecision
                    ?? await _controller.LoadDecisionAndDefaultsAsync(_initialRequest.GameId, _initialRequest.GameTitle, loadDefaultMode: _initialRequest.InitialMode is null);
                if (_unloaded || generation != _runGeneration) return;
                if (decision is not null)
                {
                    OpenRegionPicker(decision, _initialRequest.RegionChoice, fromTesting: false);
                }
                else
                {
                    ShowInterrupted(Strings.Tr("Não foi possível consultar os servidores."), DiagnosticInterruptionKind.None);
                }
                return;
            }

            if (_initialRequest.InitialDecision is null || _initialRequest.InitialMode is null)
            {
                await _controller.LoadDecisionAndDefaultsAsync(
                    _initialRequest.GameId,
                    _initialRequest.GameTitle,
                    loadDefaultMode: _initialRequest.InitialMode is null);
            }
            if (_unloaded || generation != _runGeneration) return;

            if (_initialRequest.AutoStart)
            {
                if (_controller.Decision is { Ask: true } decision && string.IsNullOrWhiteSpace(_initialRequest.RegionChoice))
                {
                    OpenRegionPicker(decision, null, fromTesting: false);
                    return;
                }

                await RunFlowStartAsync(
                    _controller.Mode,
                    _initialRequest.RegionChoice,
                    _initialRequest.RememberChoice,
                    _initialRequest.ConsentGiven);
            }
            else
            {
                ShowInlineConfirmDialog();
            }
        }
        catch (DiagnosticEngineException ex)
        {
            if (!_unloaded && generation == _runGeneration) ShowInterrupted(ex.Message, DiagnosticInterruptionKind.None);
        }
        catch
        {
            if (!_unloaded && generation == _runGeneration) ShowInterrupted(Strings.Tr("Não foi possível iniciar a medição agora."), DiagnosticInterruptionKind.None);
        }
    }

    private void ShowInlineConfirmDialog(bool consentOnly = false)
    {
        _lastFocusedBeforeConsent = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;
        _consentHost.Children.Clear();
        var dialog = new ConfirmTestDialog(
            _controller.GameId,
            _controller.GameTitle,
            _client,
            _controller.Mode,
            _controller.Decision,
            _controller.SelectedRegionChoice,
            consentModeOnly: consentOnly);

        dialog.Cancelled += () =>
        {
            _consentHost.Children.Clear();
            _consentHost.Visibility = Visibility.Collapsed;
            if (_activeStep is DiagnosticFlowStep.Idle or DiagnosticFlowStep.ConsentRequired)
            {
                _lastFocusedBeforeConsent = null;
                ShellChrome.Shell?.NavigateBackFromOverlay();
            }
            else
            {
                RestoreFocus(_lastFocusedBeforeConsent);
                _lastFocusedBeforeConsent = null;
            }
        };

        dialog.GameDetailsRequested += () =>
        {
            _consentHost.Children.Clear();
            _consentHost.Visibility = Visibility.Collapsed;
            _lastFocusedBeforeConsent = null;
            if (!DiagnosticFlowLogic.IsGenericGameId(_controller.GameId))
            {
                var gameId = _controller.GameId!;
                var gameTitle = string.IsNullOrWhiteSpace(_controller.GameTitle) ? gameId : _controller.GameTitle!;
                ShellNavigation.OpenGameDetails(
                    new GameDetailsTarget(CatalogGameId: gameId, LibraryGameId: _installedGame?.Id, Title: gameTitle),
                    NavigationRoute.Library);
            }
        };

        dialog.ChangeServerRequested += (mode, decision, overrideId) =>
        {
            _consentHost.Children.Clear();
            _consentHost.Visibility = Visibility.Collapsed;
            _controller.InitializeContext(_controller.GameId, _controller.GameTitle, mode, decision, overrideId, _controller.ConsentGiven);
            if (decision is not null)
            {
                OpenRegionPicker(decision, overrideId, fromTesting: false);
            }
        };

        dialog.TestConfirmed += confirmed =>
        {
            _consentHost.Children.Clear();
            _consentHost.Visibility = Visibility.Collapsed;
            _ = RunFlowStartAsync(confirmed.Mode, confirmed.RegionChoice, confirmed.RememberChoice, confirmed.ConsentGiven);
        };

        _consentHost.Children.Add(dialog);
        _consentHost.Visibility = Visibility.Visible;
        if (consentOnly) _activeStep = DiagnosticFlowStep.ConsentRequired;
    }

    private void OpenRegionPicker(RegionDecision decision, string? currentRegionId, bool fromTesting)
    {
        _pickingFromTesting = fromTesting;
        _regionPickerView.Configure(decision, _controller.GameTitle, currentRegionId, _location);
        SetActiveView(DiagnosticFlowStep.SelectingRegion);
    }

    private void HandleRegionPickerBack()
    {
        if (!_pickingFromTesting && _initialRequest.ReturnToConfirmOnPickerBack)
        {
            var gameId = _controller.GameId;
            var title = _controller.GameTitle;
            ShellChrome.Shell?.NavigateBackFromOverlay();
            ShellNavigation.ConfirmDiagnostic(gameId, title);
            return;
        }

        if (_pickingFromTesting)
        {
            ShowInterrupted(Strings.Tr("Nada foi salvo."), DiagnosticInterruptionKind.UserCancelled);
            return;
        }

        ShellChrome.Shell?.NavigateBackFromOverlay();
    }

    private async Task HandleRegionConfirmedAsync(string regionId)
    {
        _pickingFromTesting = false;
        await RunFlowStartAsync(
            _controller.Mode,
            regionId,
            rememberChoice: !DiagnosticFlowLogic.IsGenericGameId(_controller.GameId),
            consentGiven: _controller.ConsentGiven);
    }

    private async Task SwitchRegionDuringTestAsync()
    {
        if (!_running || _switchingRegion || _cancellingByUser) return;
        var generation = ++_runGeneration;
        _switchingRegion = true;
        try
        {
            var nextStep = await _controller.SwitchRegionDuringTestAsync();
            if (_unloaded || generation != _runGeneration) return;
            _running = false;
            if (nextStep == DiagnosticFlowStep.SelectingRegion && _controller.Decision is { } decision)
            {
                OpenRegionPicker(decision, _measuringRegionId ?? _controller.SelectedRegionChoice, fromTesting: true);
            }
        }
        catch (DiagnosticEngineException ex)
        {
            if (!_unloaded && generation == _runGeneration)
            {
                _running = false;
                ShowInterrupted(ex.Message, DiagnosticInterruptionKind.None);
            }
        }
        catch
        {
            if (generation == _runGeneration) _running = false;
        }
        finally
        {
            if (generation == _runGeneration) _switchingRegion = false;
        }
    }

    private async Task CancelActiveTestAsync()
    {
        if (!_running)
        {
            ShellChrome.Shell?.NavigateBackFromOverlay();
            return;
        }
        if (_cancellingByUser || _switchingRegion) return;
        var generation = ++_runGeneration;
        _cancellingByUser = true;
        try
        {
            await _controller.CancelByUserAsync();
        }
        catch
        {
            // Cancelado no host.
        }
        finally
        {
            if (generation == _runGeneration) _cancellingByUser = false;
        }
        if (!_unloaded && generation == _runGeneration)
        {
            _running = false;
            ShowInterrupted(Strings.Tr("Nada foi salvo."), DiagnosticInterruptionKind.UserCancelled);
        }
    }

    private async Task RunFlowStartAsync(
        DiagnosticCheckMode mode,
        string? regionChoice,
        bool rememberChoice,
        bool consentGiven)
    {
        if (_running) return;

        var env = _client.EnvironmentMonitor.Current;
        var runGeneration = ++_runGeneration;
        _running = true;
        _switchingRegion = false;
        _cancellingByUser = false;
        ShellChrome.Shell?.ClearBackdrop();
        _measuringRegionId = null;
        _activePresetRegionLabel = DiagnosticFlowLogic.FindRegionLabel(_controller.Decision, regionChoice);

        _testingView.BeginSession(
            mode,
            _controller.GameTitle,
            env,
            _location,
            regionChoice,
            _activePresetRegionLabel);
        SetActiveView(DiagnosticFlowStep.Testing);

        _sessionCts?.Dispose();
        _sessionCts = new CancellationTokenSource();

        try
        {
            var step = await _controller.StartTestAsync(
                mode,
                regionChoice,
                rememberChoice,
                consentGiven,
                _sessionCts.Token);

            if (_unloaded || runGeneration != _runGeneration || _switchingRegion || _cancellingByUser) return;
            _running = false;

            switch (step)
            {
                case DiagnosticFlowStep.ConsentRequired:
                    ShowInlineConfirmDialog(consentOnly: true);
                    break;

                case DiagnosticFlowStep.SelectingRegion when _controller.LastInterruption == DiagnosticInterruptionKind.RegionChanged:
                    // SwitchRegionDuringTestAsync abre o seletor com fromTesting: true.
                    break;

                case DiagnosticFlowStep.SelectingRegion when _controller.Decision is { } decision:
                    OpenRegionPicker(decision, regionChoice, fromTesting: false);
                    break;

                case DiagnosticFlowStep.ResultQuick when _controller.LastQuickResult is { } quick:
                    ShowQuickResult(quick);
                    break;

                case DiagnosticFlowStep.ResultComplete or DiagnosticFlowStep.ResultInconclusive when _controller.LastCompleteResult is { } complete:
                    await ShowCompleteResultAsync(complete, runGeneration);
                    break;

                case DiagnosticFlowStep.Interrupted:
                    if (_controller.LastInterruption != DiagnosticInterruptionKind.RegionChanged)
                    {
                        ShowInterrupted(_controller.LastErrorMessage, _controller.LastInterruption);
                    }
                    break;
            }
        }
        finally
        {
            if (runGeneration == _runGeneration)
            {
                _running = false;
            }
        }
    }

    private void OnEngineProgress(object? sender, DiagnosticProgress progress) => DispatcherQueue.TryEnqueue(() =>
    {
        if (!_running || _unloaded || _switchingRegion || _cancellingByUser || _activeStep != DiagnosticFlowStep.Testing) return;
        if (!string.IsNullOrWhiteSpace(progress.RegionId)) _measuringRegionId = progress.RegionId;
        _testingView.ApplyProgress(
            _controller.Mode,
            progress,
            _controller.GameTitle,
            _client.EnvironmentMonitor.Current,
            _activePresetRegionLabel);
    });

    private async Task ShowCompleteResultAsync(DiagnosticResult result, int runGeneration)
    {
        if (_unloaded || runGeneration != _runGeneration || _switchingRegion || _cancellingByUser) return;

        if (!string.IsNullOrWhiteSpace(_initialRequest.DuelChallengeUri))
        {
            _ = _client.TrackAnalyticsAsync("result_viewed", result.GameId, DiagnosticFlowLogic.IsInconclusive(result) ? "inconclusive" : result.Verdict);
            ShellNavigation.OpenDuel(_initialRequest.DuelChallengeUri, result);
            return;
        }

        _installedGame = await FindInstalledGameAsync();
        if (_unloaded || runGeneration != _runGeneration || _switchingRegion || _cancellingByUser) return;

        var isInstalled = _installedGame is { IsInstalled: true };
        var isLaunchable = _installedGame is { IsLaunchable: true };
        var presentation = DiagnosticFlowLogic.BuildCompleteResult(result, isInstalled, isLaunchable);

        _resultView.ApplyLocation(_location);
        _resultView.ShowComplete(presentation);
        SetActiveView(presentation.IsInconclusive ? DiagnosticFlowStep.ResultInconclusive : DiagnosticFlowStep.ResultComplete);

        if (!presentation.IsInconclusive)
        {
            _ = ApplyBackdropArtworkAsync(runGeneration);
        }
        _ = _client.TrackAnalyticsAsync("result_viewed", result.GameId, presentation.IsInconclusive ? "inconclusive" : result.Verdict);
    }

    private void ShowQuickResult(QuickCheckResult result)
    {
        var presentation = DiagnosticFlowLogic.BuildQuickResult(result);
        _resultView.ApplyLocation(_location);
        _resultView.ShowQuick(presentation);
        SetActiveView(DiagnosticFlowStep.ResultQuick);
        _ = _client.TrackAnalyticsAsync("result_viewed", result.GameId, presentation.Sufficient ? "quick_reading" : "inconclusive");
    }

    private void OpenDetails()
    {
        if (_controller.LastCompleteResult is not { } result) return;
        _lastFocusedBeforeSubView = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;
        var details = DiagnosticFlowLogic.BuildDetails(result);
        _detailsView.Show(details);
        SetActiveView(DiagnosticFlowStep.TechnicalDetails);
        _ = _client.TrackAnalyticsAsync("details_viewed", result.GameId, result.Verdict);
    }

    private void ReturnFromDetails()
    {
        if (_controller.LastCompleteResult is null)
        {
            _lastFocusedBeforeSubView = null;
            ShellChrome.Shell?.NavigateBackFromOverlay();
            return;
        }
        SetActiveView(DiagnosticFlowLogic.IsInconclusive(_controller.LastCompleteResult)
            ? DiagnosticFlowStep.ResultInconclusive
            : DiagnosticFlowStep.ResultComplete);
        RestoreFocus(_lastFocusedBeforeSubView);
        _lastFocusedBeforeSubView = null;
    }

    private async Task OpenShareViewAsync()
    {
        if (_controller.LastCompleteResult is not { } result || DiagnosticFlowLogic.IsInconclusive(result)) return;
        var generation = _runGeneration;
        _lastFocusedBeforeSubView = XamlRoot is not null ? FocusManager.GetFocusedElement(XamlRoot) as Control : null;

        string? widePath = Artwork.FirstExisting(_installedGame?.HeroArtworkPath);
        bool hasIgdbCredit = false;
        if (!DiagnosticFlowLogic.IsGenericGameId(result.GameId))
        {
            try
            {
                var cat = await CatalogPageServices.Bridge.SearchAsync(result.GameTitle ?? string.Empty, offset: 0, limit: 10);
                if (_unloaded || generation != _runGeneration) return;
                var match = cat.Games.FirstOrDefault(g => string.Equals(g.Id, result.GameId, StringComparison.OrdinalIgnoreCase));
                if (Artwork.FirstExisting(match?.WidePath, match?.CoverPath) is { } igdbPath)
                {
                    widePath = igdbPath;
                    hasIgdbCredit = true;
                }
            }
            catch
            {
                // Mantém arte instalada ou fundo neutro sem impedir o compartilhamento.
            }
        }
        if (_unloaded || generation != _runGeneration) return;

        SetActiveView(DiagnosticFlowStep.Sharing);
        await _shareView.ShowAsync(result, widePath, hasIgdbCredit);
    }

    private void ReturnFromShare()
    {
        if (_controller.LastCompleteResult is null)
        {
            _lastFocusedBeforeSubView = null;
            ShellChrome.Shell?.NavigateBackFromOverlay();
            return;
        }
        SetActiveView(DiagnosticFlowStep.ResultComplete);
        RestoreFocus(_lastFocusedBeforeSubView);
        _lastFocusedBeforeSubView = null;
    }

    private void RestoreFocus(Control? target)
    {
        if (target is null) return;
        DispatcherQueue.TryEnqueue(() =>
        {
            if (!_unloaded && target.IsLoaded && target.IsEnabled)
            {
                target.Focus(FocusState.Keyboard);
            }
        });
    }

    private async Task RestartCurrentTestAsync()
    {
        if (_controller.LastCompleteResult is not null || _controller.LastQuickResult is not null)
        {
            _ = _client.TrackAnalyticsAsync("retest_started", _controller.GameId);
        }
        await RunFlowStartAsync(_controller.Mode, _controller.SelectedRegionChoice, _controller.RememberChoice, _controller.ConsentGiven);
    }

    private Task StartCompleteFromQuickAsync() =>
        RunFlowStartAsync(DiagnosticCheckMode.Complete, _controller.SelectedRegionChoice, _controller.RememberChoice, consentGiven: false);

    private void ShowInterrupted(string? detail, DiagnosticInterruptionKind kind)
    {
        var (tag, title, desc) = kind switch
        {
            DiagnosticInterruptionKind.NetworkChanged => (
                Strings.Tr("REDE MUDOU NO MEIO"),
                Strings.Tr("A conexão mudou"),
                Strings.Tr("O teste foi cancelado e a leitura parcial descartada.")),
            DiagnosticInterruptionKind.PowerSuspended => (
                Strings.Tr("PC EM SUSPENSÃO"),
                Strings.Tr("O PC entrou em suspensão"),
                Strings.Tr("O teste foi cancelado e a leitura parcial descartada.")),
            DiagnosticInterruptionKind.UserCancelled => (
                Strings.Tr("CANCELADO"),
                Strings.Tr("Teste cancelado"),
                Strings.Tr("Nada foi salvo.")),
            DiagnosticInterruptionKind.RegionChanged => (
                Strings.Tr("SERVIDOR ALTERADO"),
                Strings.Tr("Escolha cancelada"),
                Strings.Tr("Nenhuma leitura parcial foi mantida.")),
            _ => (
                Strings.Tr("NÃO FOI POSSÍVEL CONCLUIR"),
                Strings.Tr("Não deu pra iniciar o teste"),
                string.IsNullOrWhiteSpace(detail) ? Strings.Tr("Verifique sua conexão e tente de novo.") : detail!),
        };

        _interruptedTag.Text = tag.ToUpper(CultureInfo.CurrentCulture);
        _interruptedTag.Foreground = kind == DiagnosticInterruptionKind.NetworkChanged
            ? ResBrush("CautionBrush", Color.FromArgb(255, 0xF5, 0x9E, 0x0B))
            : ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _interruptedTitle.Text = title;
        _interruptedDesc.Text = desc;
        _interruptedRetryBtn.Content = Strings.Tr("TESTAR DE NOVO");
        _interruptedBackBtn.Content = Strings.Tr("Voltar");

        SetActiveView(DiagnosticFlowStep.Interrupted);
    }

    private void SetActiveView(DiagnosticFlowStep step)
    {
        _activeStep = step;
        var pickingRegion = step == DiagnosticFlowStep.SelectingRegion;
        _scroller.VerticalScrollBarVisibility = pickingRegion ? ScrollBarVisibility.Disabled : ScrollBarVisibility.Auto;
        _stagePad.VerticalAlignment = pickingRegion ? VerticalAlignment.Stretch : VerticalAlignment.Top;
        _stageHost.VerticalAlignment = pickingRegion ? VerticalAlignment.Stretch : VerticalAlignment.Top;

        _regionPickerView.Visibility = pickingRegion ? Visibility.Visible : Visibility.Collapsed;
        _testingView.Visibility = step == DiagnosticFlowStep.Testing ? Visibility.Visible : Visibility.Collapsed;
        _resultView.Visibility = step is DiagnosticFlowStep.ResultComplete or DiagnosticFlowStep.ResultQuick or DiagnosticFlowStep.ResultInconclusive
            ? Visibility.Visible
            : Visibility.Collapsed;
        _detailsView.Visibility = step == DiagnosticFlowStep.TechnicalDetails ? Visibility.Visible : Visibility.Collapsed;
        _shareView.Visibility = step == DiagnosticFlowStep.Sharing ? Visibility.Visible : Visibility.Collapsed;
        _interruptedPanel.Visibility = step == DiagnosticFlowStep.Interrupted ? Visibility.Visible : Visibility.Collapsed;

        UIElement? visible = step switch
        {
            DiagnosticFlowStep.SelectingRegion => _regionPickerView,
            DiagnosticFlowStep.Testing => _testingView,
            DiagnosticFlowStep.ResultComplete or DiagnosticFlowStep.ResultQuick or DiagnosticFlowStep.ResultInconclusive => _resultView,
            DiagnosticFlowStep.TechnicalDetails => _detailsView,
            DiagnosticFlowStep.Sharing => _shareView,
            DiagnosticFlowStep.Interrupted => _interruptedPanel,
            _ => null,
        };
        if (visible is not null)
        {
            Choreo.FadeSlideIn(visible, ms: Choreo.Base, dy: 12);
        }
    }

    private async Task<LibraryGame?> FindInstalledGameAsync()
    {
        if (DiagnosticFlowLogic.IsGenericGameId(_controller.GameId) && string.IsNullOrWhiteSpace(_controller.GameTitle))
        {
            return null;
        }
        try
        {
            var snapshot = await LibraryPageServices.Bridge.GetSnapshotAsync();
            return snapshot.Games.FirstOrDefault(g =>
                g.IsInstalled && (
                    (!string.IsNullOrWhiteSpace(_controller.GameId) && string.Equals(g.DiagnosticGameId, _controller.GameId, StringComparison.OrdinalIgnoreCase))
                    || (!string.IsNullOrWhiteSpace(_controller.GameTitle) && string.Equals(g.Title, _controller.GameTitle, StringComparison.OrdinalIgnoreCase))));
        }
        catch
        {
            return null;
        }
    }

    private async Task ApplyBackdropArtworkAsync(int runGeneration)
    {
        try
        {
            string? artPath = Artwork.FirstExisting(_installedGame?.HeroArtworkPath);
            if (artPath is null && !DiagnosticFlowLogic.IsGenericGameId(_controller.GameId))
            {
                var cat = await CatalogPageServices.Bridge.SearchAsync(_controller.GameTitle ?? string.Empty, offset: 0, limit: 10);
                if (_unloaded || runGeneration != _runGeneration) return;
                var match = cat.Games.FirstOrDefault(g => string.Equals(g.Id, _controller.GameId, StringComparison.OrdinalIgnoreCase));
                artPath = Artwork.FirstExisting(match?.WidePath);
            }
            if (!_unloaded && runGeneration == _runGeneration && artPath is not null && _activeStep == DiagnosticFlowStep.ResultComplete)
            {
                ShellChrome.Shell?.SetBackdrop(new[] { artPath }, BackdropKind.Veil);
            }
        }
        catch
        {
            // Mantém fundo sólido.
        }
    }

    private void CopyCompleteResult()
    {
        if (_controller.LastCompleteResult is not { } result) return;
        var presentation = DiagnosticFlowLogic.BuildCompleteResult(result);
        CopyTextToClipboard(presentation.ShareText);
        _ = _client.TrackAnalyticsAsync("result_shared", result.GameId, result.Verdict, "clipboard");
    }

    private void CopyTextToClipboard(string text, bool showToast = true)
    {
        if (string.IsNullOrWhiteSpace(text)) return;
        try
        {
            var package = new Windows.ApplicationModel.DataTransfer.DataPackage();
            package.SetText(text);
            Windows.ApplicationModel.DataTransfer.Clipboard.SetContent(package);
            if (showToast)
            {
                ShellChrome.Shell?.ShowToast(Strings.Tr("Resultado copiado."));
            }
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível copiar agora."));
        }
    }

    private async Task LaunchInstalledGameAsync()
    {
        if (_installedGame is not { IsInstalled: true, IsLaunchable: true } game) return;
        ShellChrome.Shell?.ShowToast(Strings.Format("Abrindo {0}…", game.Title));
        try
        {
            var result = await LibraryPageServices.Bridge.LaunchAsync(game.Id);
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
