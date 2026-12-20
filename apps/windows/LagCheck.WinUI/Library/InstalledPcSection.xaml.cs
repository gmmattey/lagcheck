using System;
using System.Collections.Generic;
using System.Linq;
using Microsoft.UI;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Library;

/// <summary>
/// Exibe os jogos instalados neste PC agrupados pelos 3 casos de <c>supportCase</c>:
/// <c>catalog</c> ("Testar"), <c>general</c> ("Testar conexão") e <c>solo</c> (sem teste).
/// </summary>
public sealed partial class InstalledPcSection : UserControl
{
    private InstalledPcGroups _groups = new(Array.Empty<LibraryGame>(), Array.Empty<LibraryGame>(), Array.Empty<LibraryGame>());
    private bool _hasScanned;
    private bool _isScanning;
    private bool _hasSearchQuery;
    private int _lastColumnsLayout;

    public event Action<LibraryGame>? LaunchRequested;
    public event Action<LibraryGame>? TestCatalogRequested;
    public event Action? TestGeneralRequested;
    public event Action<LibraryGame>? DetailsRequested;
    public event Action? PickFromCatalogRequested;
    public event Action? RescanRequested;

    public InstalledPcSection()
    {
        InitializeComponent();
        LocalizeUI();
    }

    public bool HasAnyIgdbCover =>
        _groups.Catalog.Any(g => string.Equals(g.CoverCredit, "IGDB", StringComparison.OrdinalIgnoreCase) && Artwork.FirstExisting(g.CoverArtworkPath) is not null);

    public void LocalizeUI()
    {
        NoInstalledTag.Text = Strings.Tr("NENHUM JOGO NO PC");
        NoInstalledTitle.Text = Strings.Tr("Não achamos jogos instalados");
        NoInstalledDesc.Text = Strings.Tr("Escolha pelo catálogo ou procure de novo em Steam, Epic e Xbox.");
        PickFromCatalogBtn.Content = Strings.Tr("ESCOLHER JOGO");
        RescanEmptyBtn.Content = Strings.Tr("Procurar de novo");
        EmptySearchText.Text = Strings.Tr("Nenhum jogo neste PC corresponde à busca.");
        GeneralGroupSubtitle.Text = Strings.Tr("Mede sua conexão, não o servidor do jogo");
        SoloGroupSubtitle.Text = Strings.Tr("Sem servidor para medir");
        Render();
    }

    public void Update(InstalledPcGroups groups, bool hasScanned, bool isScanning, bool hasSearchQuery)
    {
        _groups = groups;
        _hasScanned = hasScanned;
        _isScanning = isScanning;
        _hasSearchQuery = hasSearchQuery;
        Render();
    }

    private void InstalledPcSection_SizeChanged(object sender, SizeChangedEventArgs e)
    {
        var bucket = e.NewSize.Width switch
        {
            < 720 => 1,
            < 900 => 2,
            < 1040 => 3,
            _ => 4,
        };
        if (bucket != _lastColumnsLayout)
        {
            _lastColumnsLayout = bucket;
            Render();
        }
    }

    private void Render()
    {
        var isEmpty = _groups.IsEmpty;
        if (isEmpty && _hasSearchQuery)
        {
            NoInstalledState.Visibility = Visibility.Collapsed;
            EmptySearchState.Visibility = Visibility.Visible;
            CatalogGroupPanel.Visibility = Visibility.Collapsed;
            SecondaryGroupsGrid.Visibility = Visibility.Collapsed;
            return;
        }

        if (isEmpty && (_hasScanned || !_isScanning))
        {
            NoInstalledState.Visibility = Visibility.Visible;
            EmptySearchState.Visibility = Visibility.Collapsed;
            CatalogGroupPanel.Visibility = Visibility.Collapsed;
            SecondaryGroupsGrid.Visibility = Visibility.Collapsed;
            return;
        }

        NoInstalledState.Visibility = Visibility.Collapsed;
        EmptySearchState.Visibility = Visibility.Collapsed;

        var wide = ActualWidth <= 0 || ActualWidth >= 900;
        var catalogCols = ActualWidth switch
        {
            > 0 and < 720 => 1,
            > 0 and < 1040 => 2,
            _ => 3,
        };
        var generalCols = wide ? 2 : 1;

        if (_groups.Catalog.Count > 0)
        {
            CatalogGroupPanel.Visibility = Visibility.Visible;
            CatalogGroupLabel.Text = Strings.Format("COM TESTE DO JOGO · {0}", _groups.Catalog.Count).ToUpperInvariant();
            PopulateCardGrid(CatalogCardsGrid, _groups.Catalog, catalogCols, "catalog");
        }
        else
        {
            CatalogGroupPanel.Visibility = Visibility.Collapsed;
            CatalogCardsGrid.Children.Clear();
        }

        var hasGeneral = _groups.General.Count > 0;
        var hasSolo = _groups.Solo.Count > 0;
        SecondaryGroupsGrid.Visibility = hasGeneral || hasSolo ? Visibility.Visible : Visibility.Collapsed;

        if (wide)
        {
            GeneralColDef.Width = hasGeneral && hasSolo ? new GridLength(2, GridUnitType.Star) : new GridLength(1, GridUnitType.Star);
            SoloColDef.Width = hasGeneral && hasSolo ? new GridLength(1, GridUnitType.Star) : (hasSolo ? new GridLength(1, GridUnitType.Star) : new GridLength(0));
            Grid.SetColumn(GeneralGroupPanel, 0);
            Grid.SetRow(GeneralGroupPanel, 0);
            Grid.SetColumn(SoloGroupPanel, hasGeneral ? 1 : 0);
            Grid.SetRow(SoloGroupPanel, 0);
        }
        else
        {
            GeneralColDef.Width = new GridLength(1, GridUnitType.Star);
            SoloColDef.Width = new GridLength(0);
            Grid.SetColumn(GeneralGroupPanel, 0);
            Grid.SetRow(GeneralGroupPanel, 0);
            Grid.SetColumn(SoloGroupPanel, 0);
            Grid.SetRow(SoloGroupPanel, hasGeneral ? 1 : 0);
        }

        if (hasGeneral)
        {
            GeneralGroupPanel.Visibility = Visibility.Visible;
            GeneralGroupLabel.Text = Strings.Format("SÓ CONEXÃO GERAL · {0}", _groups.General.Count).ToUpperInvariant();
            PopulateCardGrid(GeneralCardsGrid, _groups.General, generalCols, "general");
        }
        else
        {
            GeneralGroupPanel.Visibility = Visibility.Collapsed;
            GeneralCardsGrid.Children.Clear();
        }

        if (hasSolo)
        {
            SoloGroupPanel.Visibility = Visibility.Visible;
            SoloGroupLabel.Text = Strings.Format("JOGO SOLO · {0}", _groups.Solo.Count).ToUpperInvariant();
            PopulateCardGrid(SoloCardsGrid, _groups.Solo, 1, "solo");
        }
        else
        {
            SoloGroupPanel.Visibility = Visibility.Collapsed;
            SoloCardsGrid.Children.Clear();
        }
    }

    private void PopulateCardGrid(Grid grid, IReadOnlyList<LibraryGame> games, int columns, string supportCase)
    {
        grid.Children.Clear();
        grid.ColumnDefinitions.Clear();
        grid.RowDefinitions.Clear();

        var colCount = Math.Max(1, columns);
        for (var c = 0; c < colCount; c++)
        {
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        }

        var rowCount = (games.Count + colCount - 1) / colCount;
        for (var r = 0; r < rowCount; r++)
        {
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        }

        for (var i = 0; i < games.Count; i++)
        {
            var card = BuildPcCard(games[i], supportCase);
            Grid.SetRow(card, i / colCount);
            Grid.SetColumn(card, i % colCount);
            grid.Children.Add(card);
        }
    }

    private Border BuildPcCard(LibraryGame game, string supportCase)
    {
        var card = new Border
        {
            Background = (Brush)Application.Current.Resources["SurfaceBrush"],
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(12),
        };

        var root = new Grid { ColumnSpacing = 14 };
        root.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        root.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        var thumb = GameCoverFactory.CreateThumbnailBox(72, 96, game.CoverArtworkPath, game.Title, decodeWidth: 144);
        Grid.SetColumn(thumb, 0);
        root.Children.Add(thumb);

        var info = new StackPanel
        {
            VerticalAlignment = VerticalAlignment.Center,
            Spacing = 4,
        };
        Grid.SetColumn(info, 1);

        var title = new TextBlock
        {
            Text = game.Title,
            FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
            FontWeight = Microsoft.UI.Text.FontWeights.Normal,
            FontSize = 15,
            Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
            MaxLines = 1,
            TextTrimming = TextTrimming.CharacterEllipsis,
        };
        info.Children.Add(title);

        var metaRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center,
        };
        metaRow.Children.Add(new TextBlock
        {
            Text = ShortPlatformName(game.Platform),
            FontSize = 12,
            Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
            VerticalAlignment = VerticalAlignment.Center,
        });

        if (supportCase == "catalog" && game.IsEstimate)
        {
            var estPill = new Border
            {
                Background = (Brush)Application.Current.Resources["PanelBrush"],
                CornerRadius = new CornerRadius(8),
                Padding = new Thickness(8, 2, 8, 2),
                Child = new TextBlock
                {
                    Text = Strings.Tr("Estimativa"),
                    FontFamily = (FontFamily)Application.Current.Resources["TechnicalFont"],
                    FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                    FontSize = 10,
                    Foreground = (Brush)Application.Current.Resources["PurpleLightBrush"],
                },
            };
            ToolTipService.SetToolTip(estPill, Strings.Tr("Estimativa regional medida pelo PC"));
            metaRow.Children.Add(estPill);
        }

        info.Children.Add(metaRow);

        var actions = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            Margin = new Thickness(0, 6, 0, 0),
        };

        if (game.IsInstalled && game.IsLaunchable)
        {
            var playBtn = new Button
            {
                Content = Strings.Tr("Jogar"),
                MinWidth = 40,
                MinHeight = 40,
                Height = 40,
                Padding = new Thickness(16, 0, 16, 0),
                CornerRadius = new CornerRadius(10),
                BorderThickness = new Thickness(0),
                Background = (Brush)Application.Current.Resources["PanelBrush"],
                Foreground = (Brush)Application.Current.Resources["TextPrimaryBrush"],
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(playBtn, Strings.Format("Jogar {0}", game.Title));
            playBtn.Click += (_, _) => LaunchRequested?.Invoke(game);
            actions.Children.Add(playBtn);
        }

        if (supportCase == "catalog" && !string.IsNullOrWhiteSpace(game.DiagnosticGameId))
        {
            var testBtn = new Button
            {
                Content = Strings.Tr("Testar"),
                MinWidth = 40,
                MinHeight = 40,
                Height = 40,
                Padding = new Thickness(14, 0, 14, 0),
                CornerRadius = new CornerRadius(10),
                BorderThickness = new Thickness(0),
                Background = new SolidColorBrush(Colors.Transparent),
                Foreground = (Brush)Application.Current.Resources["PurpleLightBrush"],
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                UseSystemFocusVisuals = true,
            };
            var testName = game.IsEstimate
                ? Strings.Format("Testar {0} (estimativa)", game.Title)
                : Strings.Format("Testar {0}", game.Title);
            AutomationProperties.SetName(testBtn, testName);
            testBtn.Click += (_, _) => TestCatalogRequested?.Invoke(game);
            actions.Children.Add(testBtn);

            var detailsBtn = new Button
            {
                Content = Strings.Tr("Detalhes"),
                MinWidth = 40,
                MinHeight = 40,
                Height = 40,
                Padding = new Thickness(12, 0, 12, 0),
                CornerRadius = new CornerRadius(10),
                BorderThickness = new Thickness(0),
                Background = new SolidColorBrush(Colors.Transparent),
                Foreground = (Brush)Application.Current.Resources["TextSecondaryBrush"],
                FontFamily = (FontFamily)Application.Current.Resources["BodyMediumFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(detailsBtn, Strings.Format("Abrir página de {0}", game.Title));
            detailsBtn.Click += (_, _) => DetailsRequested?.Invoke(game);
            actions.Children.Add(detailsBtn);
        }
        else if (supportCase == "general")
        {
            var testConnBtn = new Button
            {
                Content = Strings.Tr("Testar conexão"),
                MinWidth = 40,
                MinHeight = 40,
                Height = 40,
                Padding = new Thickness(14, 0, 14, 0),
                CornerRadius = new CornerRadius(10),
                BorderThickness = new Thickness(0),
                Background = new SolidColorBrush(Colors.Transparent),
                Foreground = (Brush)Application.Current.Resources["PurpleLightBrush"],
                FontFamily = (FontFamily)Application.Current.Resources["BodySemiBoldFont"],
                FontWeight = Microsoft.UI.Text.FontWeights.Normal,
                FontSize = 13,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(testConnBtn, Strings.Format("Testar conexão para {0}", game.Title));
            testConnBtn.Click += (_, _) => TestGeneralRequested?.Invoke();
            actions.Children.Add(testConnBtn);
        }

        if (actions.Children.Count > 0)
        {
            info.Children.Add(actions);
        }

        root.Children.Add(info);
        card.Child = root;
        return card;
    }

    private static string ShortPlatformName(GamePlatform platform) => platform switch
    {
        GamePlatform.Steam => "Steam",
        GamePlatform.EpicGames => "Epic Games",
        GamePlatform.Xbox => "Xbox",
        _ => Strings.Tr("PC local"),
    };

    private void PickFromCatalog_Click(object sender, RoutedEventArgs e) => PickFromCatalogRequested?.Invoke();
    private void Rescan_Click(object sender, RoutedEventArgs e) => RescanRequested?.Invoke();
}
