using System;
using System.Globalization;
using LagCheck.WinUI.Localization;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Imaging;
using Windows.System;
using Windows.UI;

namespace LagCheck.WinUI.Controls;

/// <summary>
/// Tela de boas-vindas na primeira execução (etapa 5): explica o propósito da medição,
/// os dois modos (20 s / 35 s), o Acesso Rápido e avisa de forma direta sobre a
/// telemetria anônima ligada por padrão (onde desligar em Ajustes → Privacidade).
/// Não inicia medição nem altera `analyticsEnabled`.
/// </summary>
public sealed class OnboardingView : Grid
{
    private readonly Grid _cardsGrid = new() { ColumnSpacing = 18, RowSpacing = 16 };
    private readonly StackPanel _rootStack = new()
    {
        MaxWidth = 1180,
        HorizontalAlignment = HorizontalAlignment.Stretch,
        VerticalAlignment = VerticalAlignment.Center,
        Margin = new Thickness(32, 24, 32, 28),
        Spacing = 18,
    };
    private readonly List<Border> _cardArtHosts = new();
    private readonly List<Border> _cards = new();
    private readonly Button _skipBtn = new();
    private readonly Button _confirmBtn = new();

    public event Action? Completed;

    public OnboardingView()
    {
        BuildLayout();
        KeyDown += OnKeyDown;
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width, e.NewSize.Height);
    }

    private void OnKeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key != VirtualKey.Escape) return;
        e.Handled = true;
        Completed?.Invoke();
    }

    private void BuildLayout()
    {
        Background = new SolidColorBrush(Color.FromArgb(0xEC, 0x0B, 0x0D, 0x10));
        HorizontalAlignment = HorizontalAlignment.Stretch;
        VerticalAlignment = VerticalAlignment.Stretch;

        var scroll = new ScrollViewer
        {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
        };

        var root = _rootStack;

        // Wordmark oficial no topo
        var wordmark = new Image
        {
            Source = new BitmapImage(new Uri("ms-appx:///Assets/wordmark-primary.svg")),
            Height = 20,
            Stretch = Stretch.Uniform,
            HorizontalAlignment = HorizontalAlignment.Left,
        };
        AutomationProperties.SetName(wordmark, "Lagcheck");
        root.Children.Add(wordmark);

        // Título principal
        var headline = new TextBlock
        {
            Text = Strings.Tr("DÁ PRA JOGAR AGORA?").ToUpper(CultureInfo.CurrentCulture),
            FontFamily = ResFont("HeadingFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 34,
            LineHeight = 36,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
            TextWrapping = TextWrapping.Wrap,
        };
        root.Children.Add(headline);

        // 3 cartões de introdução
        _cardsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _cardsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _cardsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _cardsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _cardsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _cardsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

        var card1 = BuildCard(
            BuildMapArt(),
            Strings.Tr("Testa o caminho até o servidor"),
            Strings.Tr("Do seu PC até a região de referência. Não é o ping oficial do jogo."),
            stepIndex: 0);

        var card2 = BuildCard(
            BuildModesArt(),
            Strings.Tr("Rápido ou completo"),
            Strings.Tr("O rápido mostra o ping. O completo ocupa a rede e dá o veredito."),
            stepIndex: 1);

        var card3 = BuildCard(
            BuildSlotsArt(),
            Strings.Tr("Seus 3 jogos em 1 clique"),
            Strings.Tr("Fixe até 3 jogos para o Acesso Rápido. Jogos instalados aparecem na aba Jogos."),
            stepIndex: 2);

        _cardsGrid.Children.Add(card1);
        _cardsGrid.Children.Add(card2);
        _cardsGrid.Children.Add(card3);
        root.Children.Add(_cardsGrid);

        // Aviso curto e honesto sobre telemetria anônima ligada por padrão
        var privacyNotice = BuildPrivacyNotice();
        root.Children.Add(privacyNotice);

        // Ações finais
        var footer = new Grid { ColumnSpacing = 12 };
        footer.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        footer.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        footer.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        if (ResStyle("SecondaryButtonStyle") is { } secStyle) _skipBtn.Style = secStyle;
        _skipBtn.Content = Strings.Tr("Pular");
        _skipBtn.MinHeight = 44;
        _skipBtn.Padding = new Thickness(20, 0, 20, 0);
        _skipBtn.UseSystemFocusVisuals = true;
        AutomationProperties.SetName(_skipBtn, Strings.Tr("Pular"));
        _skipBtn.Click += (_, _) => Completed?.Invoke();
        Fluid.Feedback(_skipBtn);
        Grid.SetColumn(_skipBtn, 0);
        footer.Children.Add(_skipBtn);

        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _confirmBtn.Style = priStyle;
        _confirmBtn.Content = Strings.Tr("Entendi");
        _confirmBtn.MinWidth = 170;
        _confirmBtn.MinHeight = 46;
        _confirmBtn.UseSystemFocusVisuals = true;
        AutomationProperties.SetName(_confirmBtn, Strings.Tr("Entendi"));
        _confirmBtn.Click += (_, _) => Completed?.Invoke();
        Fluid.Feedback(_confirmBtn);
        Grid.SetColumn(_confirmBtn, 2);
        footer.Children.Add(_confirmBtn);

        root.Children.Add(footer);
        scroll.Content = root;
        Children.Add(scroll);

        Loaded += (_, _) => _confirmBtn.Focus(FocusState.Programmatic);
    }

    private Border BuildCard(UIElement visual, string title, string description, int stepIndex)
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));
        var purple = Color.FromArgb(255, 0x7C, 0x3A, 0xED);
        var mutedDot = Color.FromArgb(255, 0x3A, 0x41, 0x4C);

        var stack = new StackPanel { Spacing = 14 };

        var artHost = new Border
        {
            Height = 164,
            CornerRadius = new CornerRadius(14),
            Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B)),
            Child = visual,
            Clip = null,
        };
        _cardArtHosts.Add(artHost);
        stack.Children.Add(artHost);

        stack.Children.Add(new TextBlock
        {
            Text = title,
            FontFamily = ResFont("HeadingBoldFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 24,
            LineHeight = 27,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = pri,
            TextWrapping = TextWrapping.Wrap,
        });

        stack.Children.Add(new TextBlock
        {
            Text = description,
            FontSize = 14,
            Foreground = sec,
            TextWrapping = TextWrapping.Wrap,
        });

        var dots = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            Margin = new Thickness(0, 4, 0, 0),
        };
        for (var i = 0; i < 3; i++)
        {
            dots.Children.Add(new Border
            {
                Width = i == stepIndex ? 22 : 8,
                Height = 8,
                CornerRadius = new CornerRadius(9),
                Background = new SolidColorBrush(i == stepIndex ? purple : mutedDot),
            });
        }
        stack.Children.Add(dots);

        var card = new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(22),
            Padding = new Thickness(22),
            Child = stack,
        };
        _cards.Add(card);
        return card;
    }

    private UIElement BuildMapArt()
    {
        var map = new RouteMapView(animate: false)
        {
            HorizontalAlignment = HorizontalAlignment.Stretch,
            VerticalAlignment = VerticalAlignment.Stretch,
        };
        AutomationProperties.SetName(map, Strings.Tr("Mapa global de regiões de teste"));
        return map;
    }

    private UIElement BuildModesArt()
    {
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var lilac = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));

        var row = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 32,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };

        row.Children.Add(BuildModeBadge("20", "s", Strings.Tr("Rápido"), pri, sec));
        row.Children.Add(BuildModeBadge(Strings.Tr("até 35"), "s", Strings.Tr("Completo"), lilac, sec));
        return row;
    }

    private StackPanel BuildModeBadge(string value, string unit, string label, Brush valueBrush, Brush labelBrush)
    {
        var stack = new StackPanel { Spacing = 4, HorizontalAlignment = HorizontalAlignment.Center };
        var metricRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4, HorizontalAlignment = HorizontalAlignment.Center };
        metricRow.Children.Add(new TextBlock
        {
            Text = value,
            FontFamily = ResFont("MetricFont"),
            FontSize = 36,
            LineHeight = 38,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = valueBrush,
        });
        metricRow.Children.Add(new TextBlock
        {
            Text = unit,
            FontFamily = ResFont("MetricFont"),
            FontSize = 20,
            Foreground = labelBrush,
            VerticalAlignment = VerticalAlignment.Bottom,
            Margin = new Thickness(0, 0, 0, 6),
        });
        stack.Children.Add(metricRow);
        stack.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 13,
            Foreground = labelBrush,
            HorizontalAlignment = HorizontalAlignment.Center,
        });
        return stack;
    }

    private UIElement BuildSlotsArt()
    {
        var row = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var slotBg = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var accent = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));

        for (var i = 0; i < 3; i++)
        {
            var slot = new Border
            {
                Width = 66,
                Height = 88,
                CornerRadius = new CornerRadius(10),
                Background = slotBg,
                Child = new SvgIcon
                {
                    Data = Glyphs.Grid,
                    Size = 22,
                    Foreground = accent,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center,
                },
            };
            row.Children.Add(slot);
        }
        return row;
    }

    private Border BuildPrivacyNotice()
    {
        var panel = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));
        var lilac = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));

        var stack = new StackPanel { Spacing = 4 };
        stack.Children.Add(new TextBlock
        {
            Text = Strings.Tr("ESTATÍSTICAS ANÔNIMAS").ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
            Foreground = sec,
        });
        stack.Children.Add(new TextBlock
        {
            Text = Strings.Tr("Para melhorar o Lagcheck, estatísticas anônimas de uso vêm ligadas (sem IP, nome do PC ou rede). Você pode desligar quando quiser em Ajustes → Privacidade."),
            FontSize = 13,
            Foreground = sec,
            TextWrapping = TextWrapping.Wrap,
        });

        var row = new Grid { ColumnSpacing = 14 };
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        var shieldIcon = new SvgIcon
        {
            Data = Glyphs.Shield,
            Size = 20,
            Foreground = pri,
            VerticalAlignment = VerticalAlignment.Center,
        };
        Grid.SetColumn(shieldIcon, 0);
        row.Children.Add(shieldIcon);

        Grid.SetColumn(stack, 1);
        row.Children.Add(stack);

        return new Border
        {
            Background = panel,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(18, 14, 18, 14),
            Child = row,
        };
    }

    private void UpdateResponsive(double width, double height)
    {
        if (width <= 0 || _cardsGrid.Children.Count < 3) return;
        var compactHeight = height > 0 && height < 720;
        _rootStack.Margin = compactHeight ? new Thickness(24, 14, 24, 16) : new Thickness(32, 24, 32, 28);
        _rootStack.Spacing = compactHeight ? 12 : 18;
        foreach (var host in _cardArtHosts)
        {
            host.Height = compactHeight ? 104 : 164;
        }
        foreach (var card in _cards)
        {
            card.Padding = compactHeight ? new Thickness(16) : new Thickness(22);
        }

        var stacked = width < 860;
        _cardsGrid.ColumnSpacing = stacked ? 0 : 18;
        if (stacked)
        {
            _cardsGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _cardsGrid.ColumnDefinitions[2].Width = new GridLength(0);
            for (var i = 0; i < 3; i++)
            {
                Grid.SetColumn((FrameworkElement)_cardsGrid.Children[i], 0);
                Grid.SetRow((FrameworkElement)_cardsGrid.Children[i], i);
            }
        }
        else
        {
            _cardsGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            _cardsGrid.ColumnDefinitions[2].Width = new GridLength(1, GridUnitType.Star);
            for (var i = 0; i < 3; i++)
            {
                Grid.SetColumn((FrameworkElement)_cardsGrid.Children[i], i);
                Grid.SetRow((FrameworkElement)_cardsGrid.Children[i], 0);
            }
        }
    }

    private static Brush ResBrush(string key, Color fallback) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is Brush brush
            ? brush
            : new SolidColorBrush(fallback);

    private static FontFamily ResFont(string key) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is FontFamily font
            ? font
            : new FontFamily("Segoe UI");

    private static Style? ResStyle(string key) =>
        Application.Current?.Resources.TryGetValue(key, out var val) == true && val is Style style
            ? style
            : null;
}
