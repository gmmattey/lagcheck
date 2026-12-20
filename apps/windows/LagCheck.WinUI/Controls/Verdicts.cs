#if WINDOWS
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.UI;
#endif
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Controls;

public enum VerdictTone
{
    Ok,
    Warn,
    Bad,
    Unknown,
}

/// <summary>
/// Mapeia o veredito já emitido pelo motor (<c>ready</c>, <c>caution</c>, <c>not_ready</c>, <c>inconclusive</c>)
/// para texto, cor e forma acessível. Nenhuma regra de cálculo ou limiar mora aqui.
/// </summary>
public static class Verdicts
{
    public static VerdictTone ToneOf(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return VerdictTone.Unknown;
        return raw.Trim().ToLowerInvariant() switch
        {
            "ready" => VerdictTone.Ok,
            "caution" => VerdictTone.Warn,
            "not_ready" or "notready" => VerdictTone.Bad,
            "inconclusive" => VerdictTone.Unknown,
            _ => VerdictTone.Unknown,
        };
    }

#if WINDOWS
    public static Color ColorOf(VerdictTone tone) => tone switch
    {
        VerdictTone.Ok => Color.FromArgb(255, 0x22, 0xC5, 0x5E),
        VerdictTone.Warn => Color.FromArgb(255, 0xF5, 0x9E, 0x0B),
        VerdictTone.Bad => Color.FromArgb(255, 0xFF, 0x5A, 0x36),
        _ => Color.FromArgb(255, 0x8A, 0x93, 0xA0),
    };
#endif

    public static string Headline(VerdictTone tone) => tone switch
    {
        VerdictTone.Ok => Strings.Tr("Pronto para ranked"),
        VerdictTone.Warn => Strings.Tr("Condições instáveis"),
        VerdictTone.Bad => Strings.Tr("Eu evitaria ranked agora"),
        _ => Strings.Tr("— INCONCLUSIVO"),
    };

    public static string Headline(string? verdict, string? engineHeadline = null) =>
        // O texto salvo no histórico vem no idioma do dia do teste; traduz para o idioma atual.
        !string.IsNullOrWhiteSpace(engineHeadline) ? LocalizationService.Instance.Relocalize(engineHeadline.Trim()) : Headline(ToneOf(verdict));

    public static string StatusWord(VerdictTone tone) => tone switch
    {
        VerdictTone.Ok => Strings.Tr("Conexão boa"),
        VerdictTone.Warn => Strings.Tr("Conexão instável"),
        VerdictTone.Bad => Strings.Tr("Conexão ruim"),
        _ => Strings.Tr("Medição inconclusiva"),
    };

#if WINDOWS
    /// <summary>Marcador por forma além da cor: círculo = pronto, quadrado = atenção, losango = evitar, traço = inconclusivo.</summary>
    public static FrameworkElement Marker(VerdictTone tone, double size = 10)
    {
        var brush = new SolidColorBrush(ColorOf(tone));
        FrameworkElement marker = tone switch
        {
            VerdictTone.Ok => new Ellipse { Width = size, Height = size, Fill = brush },
            VerdictTone.Warn => new Rectangle { Width = size, Height = size, RadiusX = 2, RadiusY = 2, Fill = brush },
            VerdictTone.Bad => new Rectangle { Width = size, Height = size, Fill = brush, RenderTransformOrigin = new Windows.Foundation.Point(0.5, 0.5), RenderTransform = new RotateTransform { Angle = 45 } },
            _ => new Border { Width = size, Height = Math.Max(2, Math.Round(size * 0.28)), CornerRadius = new CornerRadius(1), Background = brush },
        };
        marker.VerticalAlignment = VerticalAlignment.Center;
        return marker;
    }
#endif
}
