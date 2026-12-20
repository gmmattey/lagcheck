using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Settings;
using LagCheck.WinUI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Windows.System;

namespace LagCheck.WinUI.Pages;

public sealed partial class SettingsPage : Page
{
    private readonly ISettingsBridge _bridge;
    private WindowsPreferences? _preferences;
    private IReadOnlyList<SettingsRegionOption> _regionOptions = Array.Empty<SettingsRegionOption>();
    private IReadOnlyList<EngineCatalogRegion> _catalogRegions = Array.Empty<EngineCatalogRegion>();
    private EngineUpdateStatus? _lastUpdateStatus;
    private bool _loading;
    private bool _loadingLanguage;
    private bool _loadingFullScreen;
    private bool _loadingCombos;
    private int _loadTicket;

    public SettingsPage() : this(SettingsPageServices.Bridge) { }

    internal SettingsPage(ISettingsBridge bridge)
    {
        _bridge = bridge;
        InitializeComponent();
        LocalizeUI();
        InitLanguageSelection();
        Loaded += SettingsPage_Loaded;
        Unloaded += SettingsPage_Unloaded;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
    }

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        InitLanguageSelection();
        LocalizeUI();
        PopulateRegionComboBox(_preferences?.ManualRegionId);
        if (_lastUpdateStatus is not null)
        {
            RowCheckUpdates.Description = SettingsLogic.FormatUpdateStatusDescription(_lastUpdateStatus);
        }
    });

    private void InitLanguageSelection()
    {
        _loadingLanguage = true;
        LanguageComboBox.SelectedIndex = LocalizationService.Instance.SelectedLanguage switch
        {
            AppLanguage.System => 0,
            AppLanguage.PtBr => 1,
            AppLanguage.En => 2,
            AppLanguage.Es => 3,
            _ => 0,
        };
        _loadingLanguage = false;
    }

    private async void LanguageComboBox_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_loadingLanguage || LanguageComboBox.SelectedItem is not ComboBoxItem item || item.Tag is not string tag)
            return;

        var selected = AppLanguageExtensions.FromCode(tag);
        if (LocalizationService.Instance.SelectedLanguage != selected)
        {
            LocalizationService.Instance.SelectedLanguage = selected;
        }

        if (_preferences is { } current)
        {
            var wireLang = SettingsLogic.EffectiveLanguageToWire(selected);
            if (!string.Equals(current.Language, wireLang, StringComparison.OrdinalIgnoreCase))
            {
                await SavePreferencesAsync(current with { Language = wireLang });
            }
        }
    }

    private void LocalizeUI()
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        HeaderTitle.Text = Strings.Tr("Ajustes").ToUpper(culture);

        ErrorBannerTitle.Text = Strings.Tr("Ajustes indisponíveis agora");
        RetrySettingsButton.Content = Strings.Tr("Tentar de novo");

        LabelGroupTest.Text = Strings.Tr("TESTE").ToUpper(culture);
        LabelGroupPc.Text = Strings.Tr("ESTE PC E JANELA").ToUpper(culture);
        LabelGroupAppearance.Text = Strings.Tr("APARÊNCIA E IDIOMA").ToUpper(culture);
        LabelGroupPrivacy.Text = Strings.Tr("PRIVACIDADE").ToUpper(culture);
        LabelGroupAbout.Text = Strings.Tr("ATUALIZAÇÕES E SOBRE").ToUpper(culture);

        RowCheckMode.Title = Strings.Tr("Modo padrão");
        RowCheckMode.Description = Strings.Tr("Usado no Início e no Acesso Rápido.");
        ModeItemComplete.Content = Strings.Tr("Completo (35 s)");
        ModeItemQuick.Content = Strings.Tr("Rápido (20 s)");

        RowManualRegion.Title = Strings.Tr("Servidor");
        RowManualRegion.Description = Strings.Tr("Automático escolhe pela sua rede.");

        RowScanGames.Title = Strings.Tr("Procurar jogos instalados");
        RowScanGames.Description = Strings.Tr("Steam, Epic e Xbox.");
        ScanGamesButton.Content = Strings.Tr("Procurar");

        RowArtwork.Title = Strings.Tr("Baixar imagens dos jogos");
        RowArtwork.Description = Strings.Tr("Baixa capas e banners das lojas. Desligado, só usa o que já existe no PC.");

        RowFullScreenMode.Title = Strings.Tr("Modo tela cheia");
        RowFullScreenMode.Description = Strings.Tr("Alterna entre janela e tela cheia. Atalho: F11.");

        RowStartFullScreen.Title = Strings.Tr("Abrir em tela cheia");
        RowStartFullScreen.Description = Strings.Tr("Inicia o Lagcheck já em tela cheia.");

        RowLanguage.Title = Strings.Tr("Idioma do aplicativo");
        RowLanguage.Description = Strings.Tr("Escolha o idioma da interface. Por padrão, segue as configurações do Windows.");
        LangItemSystem.Content = Strings.Tr("Sistema");

        RowReduceMotion.Title = Strings.Tr("Reduzir movimento");
        RowReduceMotion.Description = Strings.Tr("Tira transições e animações.");

        RowAnalytics.Title = Strings.Tr("Estatísticas anônimas");
        RowAnalytics.Description = Strings.Tr("Ligada por padrão. Sem IP, nome do PC ou rede.");

        RowApproximateLocation.Title = Strings.Tr("Localização aproximada");
        RowApproximateLocation.Description = Strings.Tr("Só para o mapa e para sugerir a região.");

        RowRenewAnalyticsId.Title = Strings.Tr("Gerar novo ID local");
        RenewAnalyticsIdButton.Content = Strings.Tr("Gerar novo ID local");

        RowClearHistory.Title = Strings.Tr("Apagar histórico");
        RowClearHistory.Description = Strings.Tr("Remove os testes deste PC.");
        ClearHistoryButton.Content = Strings.Tr("Apagar");

        RowAutoUpdates.Title = Strings.Tr("Verificar automaticamente");
        RowAutoUpdates.Description = Strings.Tr("Procura novas versões ao abrir o app.");

        RowCheckUpdates.Title = Strings.Tr("Atualizações");
        CheckUpdatesButton.Content = Strings.Tr("Verificar agora");

        RowPrivacyPolicy.Title = Strings.Tr("Política de privacidade");
        RowPrivacyPolicy.Description = Strings.Tr("Abre no navegador.");
        PrivacyPolicyButton.Content = Strings.Tr("Abrir");

        RowSupport.Title = Strings.Tr("Suporte");
        RowSupport.Description = Strings.Tr("Abre no navegador.");
        SupportButton.Content = Strings.Tr("Abrir");

        RowAbout.Title = Strings.Tr("Sobre o Lagcheck");
        RowAbout.Description = Strings.Tr("Medições UDP até infraestrutura de referência. Sem conta obrigatória e sem anúncios.");
        RowAbout.ValueText = SettingsLogic.FormatVersionLabel(EngineProtocol.ClientVersion);
    }

    private void SettingsPage_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key != VirtualKey.Escape) return;
        e.Handled = true;
        ShellChrome.Shell?.NavigateBackFromOverlay();
    }

    private async void SettingsPage_Loaded(object sender, RoutedEventArgs e)
    {
        WindowMode.FullScreenChanged += OnFullScreenChanged;
        UpdateFullScreenToggle();
        StartFullScreenSwitch.IsOn = WindowMode.StartFullScreen;
        UpdateResponsiveLayout(ActualWidth);

        Choreo.FadeSlideIn(HeaderTitle, dy: 14, delayMs: 0);
        Choreo.FadeSlideIn(LeftColumn, dy: 12, delayMs: 25);
        Choreo.FadeSlideIn(RightColumn, dy: 12, delayMs: 45);

        await LoadFromEngineAsync();
    }

    private void SettingsPage_Unloaded(object sender, RoutedEventArgs e)
    {
        WindowMode.FullScreenChanged -= OnFullScreenChanged;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    private async Task LoadFromEngineAsync()
    {
        var ticket = ++_loadTicket;
        ErrorBanner.Visibility = Visibility.Collapsed;

        try
        {
            var settingsTask = _bridge.GetAsync();
            var catalogTask = TryLoadCatalogRegionsAsync();
            await Task.WhenAll(settingsTask, catalogTask);
            if (ticket != _loadTicket) return;

            _catalogRegions = await catalogTask;
            Apply(await settingsTask);
        }
        catch (OperationCanceledException)
        {
            return;
        }
        catch (Exception ex)
        {
            if (ticket != _loadTicket) return;
            SetEnabled(false);
            PopulateRegionComboBox(null);
            ErrorBannerDesc.Text = EngineErrorFormatter.Format(
                ex,
                "O serviço local de medição não respondeu. Tente de novo.");
            ErrorBanner.Visibility = Visibility.Visible;
        }

        await RefreshUpdateStatusAsync(checkNow: false);
    }

    private static async Task<IReadOnlyList<EngineCatalogRegion>> TryLoadCatalogRegionsAsync()
    {
        try
        {
            var snapshot = await CatalogPageServices.Bridge.GetSnapshotV2Async(0, 600);
            return snapshot.Regions;
        }
        catch
        {
            return Array.Empty<EngineCatalogRegion>();
        }
    }

    private void OnFullScreenChanged() => DispatcherQueue.TryEnqueue(UpdateFullScreenToggle);

    private void UpdateFullScreenToggle()
    {
        _loadingFullScreen = true;
        FullScreenModeSwitch.IsOn = WindowMode.IsFullScreen;
        _loadingFullScreen = false;
    }

    private void FullScreenModeSwitch_Toggled(object sender, RoutedEventArgs e)
    {
        if (_loadingFullScreen) return;
        WindowMode.SetFullScreen(FullScreenModeSwitch.IsOn);
    }

    private void StartFullScreenSwitch_Toggled(object sender, RoutedEventArgs e)
    {
        if (_loadingFullScreen) return;
        WindowMode.StartFullScreen = StartFullScreenSwitch.IsOn;
    }

    private async void Preference_Toggled(object sender, RoutedEventArgs e)
    {
        if (_loading || _preferences is null || sender is not ToggleSwitch toggle || toggle.Tag is not string key)
            return;

        var current = _preferences;
        var next = key switch
        {
            "reduceMotion" => current with { ReduceMotion = toggle.IsOn },
            "artworkDownload" => current with { ArtworkDownloadEnabled = toggle.IsOn },
            "approximateLocation" => current with { ApproximateLocationEnabled = toggle.IsOn },
            "analytics" => current with { AnalyticsEnabled = toggle.IsOn },
            "automaticUpdates" => current with { AutomaticUpdates = toggle.IsOn },
            _ => current,
        };
        await SavePreferencesAsync(next);
    }

    private async void CheckModeComboBox_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_loading || _loadingCombos || _preferences is null) return;
        if (CheckModeComboBox.SelectedItem is not ComboBoxItem item || item.Tag is not string tag) return;

        var normalized = SettingsLogic.NormalizeCheckMode(tag);
        if (string.Equals(_preferences.DefaultCheckMode, normalized, StringComparison.OrdinalIgnoreCase)) return;

        await SavePreferencesAsync(_preferences with { DefaultCheckMode = normalized });
    }

    private async void RegionComboBox_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_loading || _loadingCombos || _preferences is null) return;
        var idx = RegionComboBox.SelectedIndex;
        if (idx < 0 || idx >= _regionOptions.Count) return;

        var chosen = SettingsLogic.NormalizeManualRegionId(_regionOptions[idx].Id);
        if (string.Equals(_preferences.ManualRegionId, chosen, StringComparison.OrdinalIgnoreCase)) return;

        await SavePreferencesAsync(_preferences with { ManualRegionId = chosen });
    }

    private async Task SavePreferencesAsync(WindowsPreferences next)
    {
        if (_preferences is null) return;
        var previous = _preferences;
        SetEnabled(false);
        try
        {
            var saved = await _bridge.SetAsync(next);
            ErrorBanner.Visibility = Visibility.Collapsed;
            Apply(saved);
            ShellChrome.Shell?.ShowToast(Strings.Tr("Ajustes salvos neste PC."));
        }
        catch (Exception ex)
        {
            Apply(previous);
            ShellChrome.Shell?.ShowToast(EngineErrorFormatter.Format(
                ex,
                "Não foi possível salvar os ajustes. Nada foi alterado."));
        }
    }

    private void Apply(WindowsPreferences preferences)
    {
        _loading = true;
        _preferences = preferences;

        ReduceMotionSwitch.IsOn = preferences.ReduceMotion;
        ArtworkSwitch.IsOn = preferences.ArtworkDownloadEnabled;
        ApproximateLocationSwitch.IsOn = preferences.ApproximateLocationEnabled;
        AnalyticsSwitch.IsOn = preferences.AnalyticsEnabled;
        AutomaticUpdatesSwitch.IsOn = preferences.AutomaticUpdates;
        Motion.Reduced = preferences.ReduceMotion;

        _loadingCombos = true;
        var mode = SettingsLogic.NormalizeCheckMode(preferences.DefaultCheckMode);
        CheckModeComboBox.SelectedIndex = string.Equals(mode, "quick", StringComparison.Ordinal) ? 1 : 0;
        PopulateRegionComboBox(preferences.ManualRegionId);
        _loadingCombos = false;

        _loading = false;
        SetEnabled(true);
    }

    private void PopulateRegionComboBox(string? manualRegionId)
    {
        var previousSuppress = _loadingCombos;
        _loadingCombos = true;

        _regionOptions = SettingsLogic.BuildRegionOptions(_catalogRegions);
        RegionComboBox.ItemsSource = _regionOptions.Select(r => r.Label).ToArray();

        var normalized = SettingsLogic.NormalizeManualRegionId(manualRegionId);
        var selectedIndex = 0;
        if (!string.IsNullOrWhiteSpace(normalized))
        {
            for (var i = 0; i < _regionOptions.Count; i++)
            {
                if (string.Equals(_regionOptions[i].Id, normalized, StringComparison.OrdinalIgnoreCase))
                {
                    selectedIndex = i;
                    break;
                }
            }
        }
        RegionComboBox.SelectedIndex = selectedIndex;

        _loadingCombos = previousSuppress;
    }

    private void SetEnabled(bool enabled)
    {
        CheckModeComboBox.IsEnabled = enabled;
        RowCheckMode.IsEnabled = enabled;

        RegionComboBox.IsEnabled = enabled;
        RowManualRegion.IsEnabled = enabled;

        ReduceMotionSwitch.IsEnabled = enabled;
        RowReduceMotion.IsEnabled = enabled;

        ArtworkSwitch.IsEnabled = enabled;
        RowArtwork.IsEnabled = enabled;

        ApproximateLocationSwitch.IsEnabled = enabled;
        RowApproximateLocation.IsEnabled = enabled;

        AnalyticsSwitch.IsEnabled = enabled;
        RowAnalytics.IsEnabled = enabled;

        AutomaticUpdatesSwitch.IsEnabled = enabled;
        RowAutoUpdates.IsEnabled = enabled;

        RenewAnalyticsIdButton.IsEnabled = enabled;
        RowRenewAnalyticsId.IsEnabled = enabled;

        // Controles locais do app e links permanecem sempre habilitados
        RowFullScreenMode.IsEnabled = true;
        RowStartFullScreen.IsEnabled = true;
        StartFullScreenSwitch.IsEnabled = true;
        FullScreenModeSwitch.IsEnabled = true;
        RowLanguage.IsEnabled = true;
        LanguageComboBox.IsEnabled = true;
        RowScanGames.IsEnabled = true;
        ScanGamesButton.IsEnabled = true;
        RowClearHistory.IsEnabled = true;
        ClearHistoryButton.IsEnabled = true;
        RowPrivacyPolicy.IsEnabled = true;
        PrivacyPolicyButton.IsEnabled = true;
        RowSupport.IsEnabled = true;
        SupportButton.IsEnabled = true;
    }

    private async void RetrySettings_Click(object sender, RoutedEventArgs e) => await LoadFromEngineAsync();

    private async void ScanGames_Click(object sender, RoutedEventArgs e)
    {
        ScanGamesButton.IsEnabled = false;
        RowScanGames.Description = Strings.Tr("Procurando jogos em Steam, Epic e Xbox…");
        try
        {
            var result = await LibraryPageServices.Bridge.RescanAsync();
            if (!result.Succeeded)
            {
                RowScanGames.Description = string.IsNullOrWhiteSpace(result.Message)
                    ? Strings.Tr("O serviço local de medição não respondeu. Tente de novo.")
                    : result.Message!;
                return;
            }
            var count = result.Snapshot?.Games.Count ?? 0;
            var msg = Strings.Format("{0} jogos encontrados neste PC.", count);
            RowScanGames.Description = msg;
            ShellChrome.Shell?.ShowToast(msg);
        }
        catch (Exception ex)
        {
            RowScanGames.Description = EngineErrorFormatter.Format(
                ex,
                "O serviço local de medição não respondeu. Tente de novo.");
        }
        finally
        {
            ScanGamesButton.IsEnabled = true;
        }
    }

    private async void ClearHistory_Click(object sender, RoutedEventArgs e)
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

        ClearHistoryButton.IsEnabled = false;
        try
        {
            await SessionHistoryServices.Store.ClearAsync(WinUiEngineComposition.Client);
            ShellChrome.Shell?.ShowToast(Strings.Tr("Histórico apagado."));
        }
        catch (Exception ex)
        {
            ShellChrome.Shell?.ShowToast(EngineErrorFormatter.Format(
                ex,
                "Não foi possível apagar o histórico agora."));
        }
        finally
        {
            ClearHistoryButton.IsEnabled = true;
        }
    }

    private async void CheckUpdates_Click(object sender, RoutedEventArgs e) => await RefreshUpdateStatusAsync(checkNow: true);

    private async void RenewAnalyticsId_Click(object sender, RoutedEventArgs e)
    {
        RenewAnalyticsIdButton.IsEnabled = false;
        RowRenewAnalyticsId.IsEnabled = false;
        RowRenewAnalyticsId.Description = Strings.Tr("Gerando um novo identificador local…");
        try
        {
            await WinUiEngineComposition.RenewAnalyticsIdAsync();
            RowRenewAnalyticsId.Description = Strings.Tr("Novo identificador gerado neste PC.");
        }
        catch
        {
            RowRenewAnalyticsId.Description = Strings.Tr("Não foi possível gerar um novo identificador agora.");
        }
        finally
        {
            RenewAnalyticsIdButton.IsEnabled = _preferences is not null;
            RowRenewAnalyticsId.IsEnabled = _preferences is not null;
        }
    }

    private async Task RefreshUpdateStatusAsync(bool checkNow)
    {
        CheckUpdatesButton.IsEnabled = false;
        RowCheckUpdates.IsEnabled = false;

        if (checkNow) RowCheckUpdates.Description = Strings.Tr("Verificando a fonte configurada…");
        try
        {
            var update = checkNow
                ? await WinUiEngineComposition.CheckForUpdatesAsync()
                : await WinUiEngineComposition.GetUpdateStatusAsync();
            _lastUpdateStatus = update;
            RowCheckUpdates.Description = SettingsLogic.FormatUpdateStatusDescription(update);
            CheckUpdatesButton.IsEnabled = update.Configured;
            RowCheckUpdates.IsEnabled = update.Configured;
        }
        catch
        {
            RowCheckUpdates.Description = Strings.Tr("Não foi possível consultar atualizações agora.");
            CheckUpdatesButton.IsEnabled = true;
            RowCheckUpdates.IsEnabled = true;
        }
    }

    private async void PrivacyPolicy_Click(object sender, RoutedEventArgs e) => await OpenExternalUrlAsync(SettingsLogic.PrivacyPolicyUrl);

    private async void Support_Click(object sender, RoutedEventArgs e) => await OpenExternalUrlAsync(SettingsLogic.SupportUrl);

    private static async Task OpenExternalUrlAsync(string url)
    {
        try
        {
            await Launcher.LaunchUriAsync(new Uri(url));
        }
        catch
        {
            ShellChrome.Shell?.ShowToast(Strings.Tr("Não foi possível abrir o navegador agora."));
        }
    }

    private void SettingsPage_SizeChanged(object sender, SizeChangedEventArgs e) =>
        UpdateResponsiveLayout(e.NewSize.Width);

    private void UpdateResponsiveLayout(double width)
    {
        if (width <= 0) return;

        var stacked = width < 820;
        if (stacked)
        {
            ColumnsGrid.ColumnDefinitions[1].Width = new GridLength(0);
            ColumnsGrid.ColumnSpacing = 0;
            Grid.SetColumn(RightColumn, 0);
            Grid.SetRow(RightColumn, 1);
        }
        else
        {
            ColumnsGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            ColumnsGrid.ColumnSpacing = 24;
            Grid.SetColumn(RightColumn, 1);
            Grid.SetRow(RightColumn, 0);
        }
    }
}
