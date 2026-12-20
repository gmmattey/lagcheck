using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Diagnostic;

/// <summary>
/// Tela "Escolha o servidor" (etapa 4C): mapa interativo por continente (RouteMapView)
/// e lista por área vinda de <c>region.decide</c>.
/// </summary>
public sealed class RegionPickerView : Grid
{
    private readonly Button _backBtn = new();
    private readonly TextBlock _titleText = new();
    private readonly TextBlock _subtitleText = new();
    private readonly Grid _bodyGrid = new() { ColumnSpacing = 24, RowSpacing = 16 };
    private readonly StackPanel _leftCol = new() { Spacing = 14 };
    private readonly Border _mapFrame = new() { CornerRadius = new CornerRadius(12) };
    private readonly RouteMapView _map = new(animate: true) { CornerRadius = new CornerRadius(12) };
    private readonly WrapPanel _continentChips = new() { Spacing = 8 };

    private readonly Grid _rightCol = new() { RowSpacing = 10 };
    private readonly TextBlock _areaLabel = new();
    private readonly StackPanel _citiesList = new() { Spacing = 10 };
    private readonly TextBlock _disclaimerText = new();
    private readonly Button _confirmBtn = new();

    private RegionDecision? _decision;
    private string? _selectedArea;
    private string? _selectedRegionId;
    private string _gameTitle = string.Empty;
    private double _lastWidth = 1100;
    private double _lastHeight = 760;

    public event Action? BackRequested;
    public event Action<string>? RegionConfirmed;

    public RegionPickerView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width, e.NewSize.Height);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowSpacing = 20;

        // Cabeçalho: voltar + ESCOLHA O SERVIDOR + subtítulo
        var headerRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 16,
            VerticalAlignment = VerticalAlignment.Center,
        };

        _backBtn.Width = 44;
        _backBtn.Height = 44;
        _backBtn.MinWidth = 44;
        _backBtn.MinHeight = 44;
        _backBtn.Padding = new Thickness(0);
        _backBtn.CornerRadius = new CornerRadius(12);
        _backBtn.BorderThickness = new Thickness(0);
        _backBtn.Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        _backBtn.UseSystemFocusVisuals = true;
        _backBtn.Content = new SvgIcon
        {
            Data = Glyphs.ChevronLeft,
            Size = 18,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
        };
        _backBtn.Click += (_, _) => BackRequested?.Invoke();
        Fluid.Feedback(_backBtn);
        headerRow.Children.Add(_backBtn);

        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 34;
        _titleText.LineHeight = 34;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _titleText.VerticalAlignment = VerticalAlignment.Center;
        headerRow.Children.Add(_titleText);

        _subtitleText.FontSize = 14;
        _subtitleText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _subtitleText.VerticalAlignment = VerticalAlignment.Center;
        _subtitleText.TextTrimming = TextTrimming.CharacterEllipsis;
        headerRow.Children.Add(_subtitleText);

        Grid.SetRow(headerRow, 0);
        Children.Add(headerRow);

        // Corpo em duas colunas
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.65, GridUnitType.Star) });
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.0, GridUnitType.Star), MinWidth = 320 });

        _mapFrame.Background = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10));
        _mapFrame.Height = 400;
        _map.SetInteractive(true);
        _map.RegionClicked += (_, regionId) => SelectRegion(regionId);
        _map.AreaClicked += (_, area) => SelectArea(area, keepRegionIfInArea: false);
        _mapFrame.Child = _map;

        _leftCol.Children.Add(_mapFrame);
        _leftCol.Children.Add(_continentChips);
        Grid.SetColumn(_leftCol, 0);
        _bodyGrid.Children.Add(_leftCol);

        _rightCol.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _rightCol.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        _rightCol.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

        _areaLabel.Style = ResStyle("TechLabelStyle");
        Grid.SetRow(_areaLabel, 0);
        _rightCol.Children.Add(_areaLabel);

        var citiesScroll = new ScrollViewer
        {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Content = _citiesList,
        };
        Grid.SetRow(citiesScroll, 1);
        _rightCol.Children.Add(citiesScroll);

        var footerStack = new StackPanel { Spacing = 10, Margin = new Thickness(0, 6, 0, 0) };
        _disclaimerText.FontSize = 13;
        _disclaimerText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _disclaimerText.TextWrapping = TextWrapping.Wrap;
        footerStack.Children.Add(_disclaimerText);

        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _confirmBtn.Style = priStyle;
        _confirmBtn.Height = 48;
        _confirmBtn.MinHeight = 48;
        _confirmBtn.Padding = new Thickness(20, 0, 20, 0);
        _confirmBtn.FontSize = 14;
        _confirmBtn.HorizontalAlignment = HorizontalAlignment.Stretch;
        _confirmBtn.UseSystemFocusVisuals = true;
        _confirmBtn.Click += (_, _) =>
        {
            if (!string.IsNullOrWhiteSpace(_selectedRegionId))
            {
                RegionConfirmed?.Invoke(_selectedRegionId!);
            }
        };
        Fluid.Feedback(_confirmBtn);
        footerStack.Children.Add(_confirmBtn);

        Grid.SetRow(footerStack, 2);
        _rightCol.Children.Add(footerStack);

        Grid.SetColumn(_rightCol, 1);
        _bodyGrid.Children.Add(_rightCol);

        Grid.SetRow(_bodyGrid, 1);
        Children.Add(_bodyGrid);
    }

    public void Configure(
        RegionDecision decision,
        string? gameTitle,
        string? initialRegionId,
        ApproximateLocation? location)
    {
        _decision = decision ?? throw new ArgumentNullException(nameof(decision));
        _gameTitle = string.IsNullOrWhiteSpace(gameTitle) ? Strings.Tr("Conexão geral") : gameTitle.Trim();

        ApplyLocation(location);
        _map.Reset();
        _map.SetAvailableRegions(decision.Groups);

        var preferred = !string.IsNullOrWhiteSpace(initialRegionId)
            ? initialRegionId
            : DiagnosticFlowLogic.InitialSelectedRegion(decision, null);

        var initialArea = FindAreaForRegion(decision, preferred)
            ?? decision.Groups.FirstOrDefault()?.Area;

        _selectedRegionId = preferred;
        _selectedArea = initialArea;

        LocalizeUI();
        RenderContinentChips();
        RenderCityList();

        if (!string.IsNullOrWhiteSpace(_selectedRegionId))
        {
            _map.SelectRegion(_selectedRegionId!, null);
        }
        else if (!string.IsNullOrWhiteSpace(_selectedArea))
        {
            var ids = decision.Groups
                .FirstOrDefault(g => string.Equals(g.Area, _selectedArea, StringComparison.OrdinalIgnoreCase))
                ?.Regions.Select(r => r.Id).ToArray();
            _map.FocusRegions(ids);
        }

        UpdateConfirmButton();
    }

    public void ApplyLocation(ApproximateLocation? location)
    {
        if (location is { Enabled: true, HasCoordinates: true })
        {
            _map.SetUser(location.Latitude, location.Longitude, location.City);
        }
        else
        {
            _map.SetUser(null, null, null);
        }
    }

    public void LocalizeUI()
    {
        _titleText.Text = Strings.Tr("ESCOLHA O SERVIDOR").ToUpper(CultureInfo.CurrentCulture);
        _subtitleText.Text = Strings.Format("{0} · vale para este teste", _gameTitle);
        _disclaimerText.Text = Strings.Tr("Lagcheck mede o caminho até a região. Não é o servidor da sua partida.");
        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar"));
        UpdateConfirmButton();
    }

    private void SelectArea(string area, bool keepRegionIfInArea)
    {
        if (_decision is null) return;
        var group = _decision.Groups.FirstOrDefault(g => string.Equals(g.Area, area, StringComparison.OrdinalIgnoreCase));
        if (group is null) return;

        _selectedArea = group.Area;
        if (!keepRegionIfInArea
            || string.IsNullOrWhiteSpace(_selectedRegionId)
            || !group.Regions.Any(r => string.Equals(r.Id, _selectedRegionId, StringComparison.OrdinalIgnoreCase)))
        {
            _selectedRegionId = null;
            _map.FocusRegions(group.Regions.Select(r => r.Id).ToArray());
        }

        RenderContinentChips();
        RenderCityList();
        UpdateConfirmButton();
    }

    private void SelectRegion(string regionId)
    {
        if (_decision is null) return;
        var area = FindAreaForRegion(_decision, regionId);
        if (area is not null) _selectedArea = area;
        _selectedRegionId = regionId;

        _map.SelectRegion(regionId, null);
        RenderContinentChips();
        RenderCityList();
        UpdateConfirmButton();
    }

    private void RenderContinentChips()
    {
        _continentChips.Children.Clear();
        if (_decision is null) return;

        var activeBg = ResBrush("TextPrimaryBrush", Colors.White);
        var activeFg = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10));
        var idleBg = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var idleFg = ResBrush("TextPrimaryBrush", Colors.White);

        foreach (var group in _decision.Groups)
        {
            var isSelected = string.Equals(group.Area, _selectedArea, StringComparison.OrdinalIgnoreCase);
            var chip = new Button
            {
                Content = group.Name,
                Height = 44,
                MinHeight = 44,
                MinWidth = 44,
                Padding = new Thickness(14, 0, 14, 0),
                CornerRadius = new CornerRadius(22),
                BorderThickness = new Thickness(0),
                FontFamily = ResFont("BodySemiBoldFont"),
                FontWeight = FontWeights.Normal,
                FontSize = 13,
                Background = isSelected ? activeBg : idleBg,
                Foreground = isSelected ? activeFg : idleFg,
                UseSystemFocusVisuals = true,
            };
            AutomationProperties.SetName(chip, isSelected ? $"{group.Name}, {Strings.Tr("Selecionado")}" : group.Name);
            var capturedArea = group.Area;
            chip.Click += (_, _) => SelectArea(capturedArea, keepRegionIfInArea: false);
            _continentChips.Children.Add(chip);
        }
    }

    private void RenderCityList()
    {
        _citiesList.Children.Clear();
        if (_decision is null) return;

        var group = _decision.Groups.FirstOrDefault(g => string.Equals(g.Area, _selectedArea, StringComparison.OrdinalIgnoreCase))
            ?? _decision.Groups.FirstOrDefault();
        if (group is null) return;

        _areaLabel.Text = group.Name.ToUpper(CultureInfo.CurrentCulture);

        var selectedBg = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var idleBg = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var textPrimary = ResBrush("TextPrimaryBrush", Colors.White);
        var textSecondary = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var purpleLight = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));

        var suggestedIds = new HashSet<string>(_decision.RegionIds, StringComparer.OrdinalIgnoreCase);

        foreach (var region in group.Regions)
        {
            var isSelected = string.Equals(region.Id, _selectedRegionId, StringComparison.OrdinalIgnoreCase);
            var isSuggested = suggestedIds.Contains(region.Id);
            var sub = isSuggested && string.Equals(_decision.Source, "confirmed", StringComparison.OrdinalIgnoreCase)
                ? Strings.Tr("Região confirmada do jogo")
                : isSuggested && (_decision.SuggestedOption || string.Equals(_decision.Source, "nearby", StringComparison.OrdinalIgnoreCase))
                    ? Strings.Tr("Sugerido para onde você está")
                    : Strings.Tr("Medida pela região AWS mais próxima");

            var rowGrid = new Grid { ColumnSpacing = 12 };
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            var textStack = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Spacing = 2 };
            textStack.Children.Add(new TextBlock
            {
                Text = region.Label,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontWeight = FontWeights.Normal,
                FontSize = 15,
                Foreground = textPrimary,
                TextTrimming = TextTrimming.CharacterEllipsis,
            });
            textStack.Children.Add(new TextBlock
            {
                Text = sub,
                FontSize = 12,
                Foreground = textSecondary,
                TextTrimming = TextTrimming.CharacterEllipsis,
            });
            rowGrid.Children.Add(textStack);

            if (isSelected)
            {
                var checkIcon = new SvgIcon
                {
                    Data = GameCoverFactory.CheckIconPath,
                    Size = 18,
                    Foreground = purpleLight,
                    VerticalAlignment = VerticalAlignment.Center,
                };
                Grid.SetColumn(checkIcon, 1);
                rowGrid.Children.Add(checkIcon);
            }

            var btn = new Button
            {
                MinHeight = 58,
                Padding = new Thickness(16, 10, 16, 10),
                CornerRadius = new CornerRadius(12),
                BorderThickness = new Thickness(0),
                Background = isSelected ? selectedBg : idleBg,
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Stretch,
                UseSystemFocusVisuals = true,
                Content = rowGrid,
            };
            AutomationProperties.SetName(btn, isSelected ? $"{region.Label}, {sub}, {Strings.Tr("Selecionado")}" : $"{region.Label}, {sub}");
            var capturedId = region.Id;
            btn.Click += (_, _) => SelectRegion(capturedId);
            Fluid.Feedback(btn, scale: 1.008f, lift: -1f);
            _citiesList.Children.Add(btn);
        }
    }

    private void UpdateConfirmButton()
    {
        if (string.IsNullOrWhiteSpace(_selectedRegionId))
        {
            _confirmBtn.IsEnabled = false;
            _confirmBtn.Content = Strings.Tr("ESCOLHA UMA CIDADE");
            AutomationProperties.SetName(_confirmBtn, Strings.Tr("Escolha uma cidade"));
            return;
        }

        var label = DiagnosticFlowLogic.FindRegionLabel(_decision, _selectedRegionId) ?? _selectedRegionId!;
        _confirmBtn.IsEnabled = true;
        _confirmBtn.Content = Strings.Format("TESTAR EM {0}", label.ToUpper(CultureInfo.CurrentCulture));
        AutomationProperties.SetName(_confirmBtn, Strings.Format("Testar em {0}", label));
    }

    private static string? FindAreaForRegion(RegionDecision decision, string? regionId)
    {
        if (string.IsNullOrWhiteSpace(regionId)) return null;
        foreach (var group in decision.Groups)
        {
            if (group.Regions.Any(r => string.Equals(r.Id, regionId, StringComparison.OrdinalIgnoreCase)))
            {
                return group.Area;
            }
        }
        return null;
    }

    private void UpdateResponsive(double width, double height)
    {
        if (width <= 0 || height <= 0) return;
        _lastWidth = width;
        _lastHeight = height;

        var stacked = width < 880;
        _bodyGrid.RowDefinitions.Clear();
        if (stacked)
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 0;
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            Grid.SetColumn(_rightCol, 0);
            Grid.SetRow(_rightCol, 1);
            _bodyGrid.ColumnSpacing = 0;
            _mapFrame.Height = Math.Clamp(height * 0.30, 150, 280);
        }
        else
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1.65, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(1.0, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 320;
            Grid.SetColumn(_rightCol, 1);
            Grid.SetRow(_rightCol, 0);
            _bodyGrid.ColumnSpacing = 24;
            _mapFrame.Height = Math.Clamp(Math.Min(width * 0.48 * 0.54, height * 0.46), 190, 440);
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
