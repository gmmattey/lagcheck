using System.Globalization;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Pages;

public sealed partial class XRayPage : Page
{
    public XRayPage()
    {
        InitializeComponent();
        LocalizeUI();
        UpdateEnvironment(WinUiEngineComposition.Client.EnvironmentMonitor.Current);
    }

    private void XRayPage_Loaded(object sender, RoutedEventArgs e)
    {
        WinUiEngineComposition.Client.EnvironmentMonitor.NetworkChanged += OnNetworkChanged;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;
        UpdateEnvironment(WinUiEngineComposition.Client.EnvironmentMonitor.Current);
    }

    private void XRayPage_Unloaded(object sender, RoutedEventArgs e)
    {
        WinUiEngineComposition.Client.EnvironmentMonitor.NetworkChanged -= OnNetworkChanged;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;
    }

    private void OnNetworkChanged(object? sender, NetworkEnvironmentSnapshot snapshot) =>
        DispatcherQueue.TryEnqueue(() => UpdateEnvironment(snapshot));

    private void OnLanguageChanged() => DispatcherQueue.TryEnqueue(() =>
    {
        LocalizeUI();
        UpdateEnvironment(WinUiEngineComposition.Client.EnvironmentMonitor.Current);
    });

    private void LocalizeUI()
    {
        TitleText.Text = Strings.Tr("RAIO-X DA CONEXÃO").ToUpper(CultureInfo.CurrentCulture);
        EnvEyebrow.Text = Strings.Tr("REDE OBSERVADA NESTE PC");
        TransportLabel.Text = Strings.Tr("CONEXÃO");
        LocalIpLabel.Text = Strings.Tr("IP LOCAL");
        GatewayLabel.Text = Strings.Tr("ROTEADOR");
        NoticeText.Text = Strings.Tr("As abas de Internet, Servidor e Minha rede entram na etapa do Raio-X.");
        GeneralCheckBtn.Content = Strings.Tr("Testar conexão geral");
    }

    private void UpdateEnvironment(NetworkEnvironmentSnapshot snapshot)
    {
        TransportValue.Text = snapshot.TransportType switch
        {
            "ethernet" => Strings.Tr("Cabo"),
            "wifi" => Strings.Tr("Wi-Fi"),
            "cellular" => Strings.Tr("Rede móvel"),
            _ => Strings.Tr("Sem rede"),
        };
        LocalIpValue.Text = string.IsNullOrWhiteSpace(snapshot.LocalIp) ? "—" : snapshot.LocalIp;
        GatewayValue.Text = string.IsNullOrWhiteSpace(snapshot.GatewayAddress) ? "—" : snapshot.GatewayAddress;
    }

    private void GeneralCheck_Click(object sender, RoutedEventArgs e) =>
        ShellNavigation.NavigateToDiagnostic(null, null);
}
