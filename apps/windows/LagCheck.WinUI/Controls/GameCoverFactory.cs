using System;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.UI;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Controls;

/// <summary>
/// Constrói miniaturas 3:4 do catálogo e Acesso Rápido seguindo a composição aprovada:
/// superfície #15181E, fallback neutro com ícone, selo "NO PC" quando instalado,
/// botão irmão de Acesso Rápido (alvo mínimo 40 px) e nome acessível para Narrador.
/// </summary>
public static class GameCoverFactory
{
    public const string GamepadIconPath = "M7 7h10a5 5 0 0 1 5 5v1a3.5 3.5 0 0 1-6 2.5H8A3.5 3.5 0 0 1 2 13v-1a5 5 0 0 1 5-5zM8 10v4M6 12h4M16 11h 0.01M18 13h 0.01";
    public const string CheckIconPath = "M5 12l5 5 9-10";
    public const string PlusIconPath = "M12 5v14M5 12h14";

    public sealed class CoverCardHandles
    {
        public required Grid Root { get; init; }
        public required Button MainButton { get; init; }
        public required Image CoverImage { get; init; }
        public required SvgIcon FallbackIcon { get; init; }
        public required Border InstalledBadge { get; init; }
        public required TextBlock InstalledBadgeText { get; init; }
        public required TextBlock TitleBlock { get; init; }
        public Button? QuickAccessButton { get; init; }
        public Border? QuickAccessPill { get; init; }
        public SvgIcon? QuickAccessIcon { get; init; }
    }

    public static CoverCardHandles CreateCard(
        double width,
        double height,
        bool showTitle = true,
        double titleFontSize = 13,
        bool includeQuickAccessButton = false)
    {
        var root = new Grid
        {
            Width = width,
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
        };

        var coverBox = new Grid
        {
            Width = width,
            Height = height,
            CornerRadius = new CornerRadius(8),
            Background = (Brush)Application.Current.Resources["SurfaceBrush"],
        };
        coverBox.Children.Add(new StripedBackground { Band = 14 });

        var fallbackIcon = new SvgIcon
        {
            Data = GamepadIconPath,
            Size = Math.Max(20, Math.Round(width * 0.24)),
            Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        coverBox.Children.Add(fallbackIcon);

        var coverImage = new Image
        {
            Stretch = Stretch.UniformToFill,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        coverBox.Children.Add(coverImage);

        var installedText = new TextBlock
        {
            Text = Strings.Tr("NO PC"),
            FontFamily = (FontFamily)Application.Current.Resources["TechnicalFont"],
            FontWeight = Microsoft.UI.Text.FontWeights.Normal,
            FontSize = 10,
            Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
        };
        var installedBadge = new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(0xD1, 0x0B, 0x0D, 0x10)),
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(8, 3, 8, 3),
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(8, 8, 0, 0),
            IsHitTestVisible = false,
            Visibility = Visibility.Collapsed,
            Child = installedText,
        };
        coverBox.Children.Add(installedBadge);

        var titleBlock = new TextBlock
        {
            Margin = new Thickness(0, 6, 0, 0),
            Width = width,
            FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
            FontWeight = Microsoft.UI.Text.FontWeights.Normal,
            FontSize = titleFontSize,
            LineHeight = Math.Round(titleFontSize * 1.25),
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
            TextWrapping = TextWrapping.Wrap,
            MaxLines = 2,
            TextTrimming = TextTrimming.CharacterEllipsis,
            Visibility = showTitle ? Visibility.Visible : Visibility.Collapsed,
        };

        var cardStack = new StackPanel
        {
            Width = width,
            Orientation = Orientation.Vertical,
        };
        cardStack.Children.Add(coverBox);
        if (showTitle)
        {
            cardStack.Children.Add(titleBlock);
        }

        var mainButton = new Button
        {
            Width = width,
            MinHeight = Math.Max(40, height),
            Padding = new Thickness(0),
            BorderThickness = new Thickness(0),
            Background = new SolidColorBrush(Colors.Transparent),
            CornerRadius = new CornerRadius(8),
            HorizontalContentAlignment = HorizontalAlignment.Left,
            VerticalContentAlignment = VerticalAlignment.Top,
            IsTabStop = true,
            UseSystemFocusVisuals = true,
            Content = cardStack,
        };
        Fluid.Feedback(mainButton, scale: 1.02f, lift: -2f);
        root.Children.Add(mainButton);

        Button? quickAccessButton = null;
        Border? quickAccessPill = null;
        SvgIcon? quickAccessIcon = null;

        if (includeQuickAccessButton)
        {
            quickAccessIcon = new SvgIcon
            {
                Data = PlusIconPath,
                Size = 15,
                Foreground = new SolidColorBrush(Colors.White),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            };

            quickAccessPill = new Border
            {
                Width = 28,
                Height = 28,
                CornerRadius = new CornerRadius(14),
                Background = new SolidColorBrush(Color.FromArgb(0xBF, 0x0B, 0x0D, 0x10)),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
                Child = quickAccessIcon,
            };

            quickAccessButton = new Button
            {
                Width = 40,
                Height = 40,
                MinWidth = 40,
                MinHeight = 40,
                Padding = new Thickness(0),
                BorderThickness = new Thickness(0),
                CornerRadius = new CornerRadius(20),
                Background = new SolidColorBrush(Colors.Transparent),
                HorizontalAlignment = HorizontalAlignment.Right,
                VerticalAlignment = VerticalAlignment.Top,
                Margin = new Thickness(0, 2, 2, 0),
                IsTabStop = true,
                UseSystemFocusVisuals = true,
                Content = quickAccessPill,
            };
            root.Children.Add(quickAccessButton);
        }

        return new CoverCardHandles
        {
            Root = root,
            MainButton = mainButton,
            CoverImage = coverImage,
            FallbackIcon = fallbackIcon,
            InstalledBadge = installedBadge,
            InstalledBadgeText = installedText,
            TitleBlock = titleBlock,
            QuickAccessButton = quickAccessButton,
            QuickAccessPill = quickAccessPill,
            QuickAccessIcon = quickAccessIcon,
        };
    }

    public static void BindCard(
        CoverCardHandles handles,
        string name,
        string? coverPath,
        bool isInstalled,
        bool isInQuickAccess,
        int decodeWidth = 244,
        string? accessibleHint = null)
    {
        handles.TitleBlock.Text = name;
        handles.InstalledBadgeText.Text = Strings.Tr("NO PC");
        handles.InstalledBadge.Visibility = isInstalled ? Visibility.Visible : Visibility.Collapsed;

        var existingPath = Artwork.FirstExisting(coverPath);
        var bitmap = Artwork.Load(existingPath, decodeWidth: decodeWidth);
        handles.CoverImage.Source = bitmap;
        handles.FallbackIcon.Visibility = bitmap is null ? Visibility.Visible : Visibility.Collapsed;

        var mainName = accessibleHint is null
            ? (isInstalled ? $"{name} · {Strings.Tr("NO PC")}" : name)
            : $"{name} · {accessibleHint}";
        AutomationProperties.SetName(handles.MainButton, mainName);
        ToolTipService.SetToolTip(handles.MainButton, name);

        if (handles.QuickAccessButton is not null && handles.QuickAccessPill is not null && handles.QuickAccessIcon is not null)
        {
            handles.QuickAccessIcon.Data = isInQuickAccess ? CheckIconPath : PlusIconPath;
            handles.QuickAccessPill.Background = isInQuickAccess
                ? (Brush)Application.Current.Resources["PurpleBrush"]
                : new SolidColorBrush(Color.FromArgb(0xBF, 0x0B, 0x0D, 0x10));

            var qaLabel = isInQuickAccess
                ? Strings.Format("Remover {0} do Acesso Rápido", name)
                : Strings.Format("Adicionar {0} ao Acesso Rápido", name);
            AutomationProperties.SetName(handles.QuickAccessButton, qaLabel);
            ToolTipService.SetToolTip(handles.QuickAccessButton, qaLabel);
        }
    }

    public static Grid CreateThumbnailBox(double width, double height, string? coverPath, string accessibleName, int decodeWidth = 144)
    {
        var box = new Grid
        {
            Width = width,
            Height = height,
            CornerRadius = new CornerRadius(8),
            Background = (Brush)Application.Current.Resources["PanelBrush"],
        };
        var icon = new SvgIcon
        {
            Data = GamepadIconPath,
            Size = Math.Max(18, Math.Round(width * 0.36)),
            Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        box.Children.Add(icon);

        var bitmap = Artwork.Load(Artwork.FirstExisting(coverPath), decodeWidth: decodeWidth);
        if (bitmap is not null)
        {
            var img = new Image
            {
                Source = bitmap,
                Stretch = Stretch.UniformToFill,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            };
            AutomationProperties.SetName(img, accessibleName);
            box.Children.Add(img);
            icon.Visibility = Visibility.Collapsed;
        }
        return box;
    }
}
