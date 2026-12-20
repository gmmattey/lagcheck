using System;
using System.Collections.Generic;
using System.Globalization;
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
/// Tela "Detalhes técnicos" (etapa 4C): exibe exatamente os dados e textos enviados pelo
/// <c>ReadinessPresenter</c> do motor (percentis, picos, série parado/carga, achados, recomendações e nota subordinada).
/// </summary>
public sealed class TechnicalDetailsView : Grid
{
    private readonly Button _backBtn = new();
    private readonly TextBlock _titleText = new();
    private readonly TextBlock _subtitleText = new();
    private readonly Border _estimateBadge = new();
    private readonly TextBlock _estimateBadgeText = new();
    private readonly Button _shareBtn = new();
    private readonly Button _copyBtn = new();

    private readonly Grid _bodyGrid = new() { ColumnSpacing = 24, RowSpacing = 18 };
    private readonly StackPanel _leftCol = new() { Spacing = 14 };
    private readonly StackPanel _rightCol = new() { Spacing = 14 };

    private string _copyText = string.Empty;

    public event Action? BackRequested;
    public event Action<string>? CopyRequested;
    public event Action? ShareRequested;

    public TechnicalDetailsView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowSpacing = 20;

        // Cabeçalho
        var header = new Grid { ColumnSpacing = 16 };
        header.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        header.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        header.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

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
        header.Children.Add(_backBtn);

        var titleStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 14,
            VerticalAlignment = VerticalAlignment.Center,
        };
        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 34;
        _titleText.LineHeight = 34;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _titleText.VerticalAlignment = VerticalAlignment.Center;
        titleStack.Children.Add(_titleText);

        _subtitleText.FontSize = 14;
        _subtitleText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _subtitleText.VerticalAlignment = VerticalAlignment.Center;
        titleStack.Children.Add(_subtitleText);

        _estimateBadge.Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        _estimateBadge.CornerRadius = new CornerRadius(8);
        _estimateBadge.Padding = new Thickness(10, 4, 10, 4);
        _estimateBadge.VerticalAlignment = VerticalAlignment.Center;
        _estimateBadge.Visibility = Visibility.Collapsed;
        _estimateBadgeText.Style = ResStyle("TechLabelStyle");
        _estimateBadgeText.Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        _estimateBadge.Child = _estimateBadgeText;
        titleStack.Children.Add(_estimateBadge);

        Grid.SetColumn(titleStack, 1);
        header.Children.Add(titleStack);

        var actionsRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            VerticalAlignment = VerticalAlignment.Center,
        };

        if (ResStyle("SecondaryButtonStyle") is { } shareSecStyle) _shareBtn.Style = shareSecStyle;
        _shareBtn.Height = 44;
        _shareBtn.MinHeight = 44;
        _shareBtn.Padding = new Thickness(18, 0, 18, 0);
        _shareBtn.UseSystemFocusVisuals = true;
        _shareBtn.Visibility = Visibility.Collapsed;
        _shareBtn.Click += (_, _) => ShareRequested?.Invoke();
        Fluid.Feedback(_shareBtn);
        actionsRow.Children.Add(_shareBtn);

        if (ResStyle("SecondaryButtonStyle") is { } secStyle) _copyBtn.Style = secStyle;
        _copyBtn.Height = 44;
        _copyBtn.MinHeight = 44;
        _copyBtn.Padding = new Thickness(18, 0, 18, 0);
        _copyBtn.UseSystemFocusVisuals = true;
        _copyBtn.Click += (_, _) => CopyRequested?.Invoke(_copyText);
        Fluid.Feedback(_copyBtn);
        actionsRow.Children.Add(_copyBtn);

        Grid.SetColumn(actionsRow, 2);
        header.Children.Add(actionsRow);

        Grid.SetRow(header, 0);
        Children.Add(header);

        // Corpo em duas colunas
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(440) });
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        Grid.SetColumn(_leftCol, 0);
        _bodyGrid.Children.Add(_leftCol);

        Grid.SetColumn(_rightCol, 1);
        _bodyGrid.Children.Add(_rightCol);

        Grid.SetRow(_bodyGrid, 1);
        Children.Add(_bodyGrid);
    }

    public void Show(DiagnosticDetailsPresentation model, bool canShare = false)
    {
        _copyText = model.CopyText;
        _titleText.Text = model.Title.ToUpper(CultureInfo.CurrentCulture);
        _subtitleText.Text = model.ContextSubtitle;
        _estimateBadgeText.Text = Strings.Tr("ESTIMATIVA").ToUpper(CultureInfo.CurrentCulture);
        _estimateBadge.Visibility = model.IsEstimate ? Visibility.Visible : Visibility.Collapsed;
        _shareBtn.Content = Strings.Tr("Mandar pro squad");
        _shareBtn.Visibility = canShare ? Visibility.Visible : Visibility.Collapsed;
        _copyBtn.Content = Strings.Tr("Copiar");

        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar ao resultado"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar ao resultado"));
        AutomationProperties.SetName(_shareBtn, Strings.Tr("Mandar pro squad"));
        AutomationProperties.SetName(_copyBtn, Strings.Tr("Copiar detalhes técnicos"));

        _leftCol.Children.Clear();
        _rightCol.Children.Clear();

        if (model.MetricRows.Count > 0)
        {
            _leftCol.Children.Add(BuildKvCard(model.MetricRows));
        }

        if (model.Findings.Count > 0 || model.Recommendations.Count > 0)
        {
            _leftCol.Children.Add(BuildFindingsAndRecommendationsCard(model.Findings, model.Recommendations));
        }

        if (model.RestSeries.Count >= 2)
        {
            _rightCol.Children.Add(BuildSeriesCard(
                Strings.Format("PARADO · {0} RESPOSTAS", model.RestSeries.Count),
                model.RestSeries,
                Color.FromArgb(255, 0x7C, 0x3A, 0xED)));
        }

        if (model.LoadSeries.Count >= 2)
        {
            _rightCol.Children.Add(BuildSeriesCard(
                Strings.Format("COM A REDE OCUPADA · {0} RESPOSTAS", model.LoadSeries.Count),
                model.LoadSeries,
                Color.FromArgb(255, 0xA7, 0x8B, 0xFA)));
        }

        if (model.RouteRows.Count > 0)
        {
            _rightCol.Children.Add(BuildKvCard(model.RouteRows));
        }
    }

    private Border BuildKvCard(IReadOnlyList<(string Key, string Value)> rows)
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var divider = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);

        var stack = new StackPanel();
        for (var i = 0; i < rows.Count; i++)
        {
            var (k, v) = rows[i];
            var rowGrid = new Grid
            {
                ColumnSpacing = 16,
                Padding = new Thickness(0, 10, 0, 10),
                BorderBrush = divider,
                BorderThickness = new Thickness(0, 0, 0, i == rows.Count - 1 ? 0 : 1),
            };
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            rowGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            rowGrid.Children.Add(new TextBlock
            {
                Text = k,
                FontSize = 14,
                Foreground = sec,
                VerticalAlignment = VerticalAlignment.Center,
            });

            var valText = new TextBlock
            {
                Text = v,
                FontFamily = ResFont("MetricFont"),
                FontSize = 14,
                Foreground = pri,
                VerticalAlignment = VerticalAlignment.Center,
                TextAlignment = TextAlignment.Right,
            };
            Grid.SetColumn(valText, 1);
            rowGrid.Children.Add(valText);
            stack.Children.Add(rowGrid);
        }

        return new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(20, 8, 20, 8),
            Child = stack,
        };
    }

    private Border BuildFindingsAndRecommendationsCard(
        IReadOnlyList<DiagnosticResultFindingItem> findings,
        IReadOnlyList<string> recommendations)
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        var stack = new StackPanel { Spacing = 10 };
        if (findings.Count > 0)
        {
            stack.Children.Add(new TextBlock
            {
                Text = Strings.Tr("O QUE ENCONTRAMOS").ToUpper(CultureInfo.CurrentCulture),
                Style = ResStyle("TechLabelStyle"),
            });
            foreach (var f in findings)
            {
                var (color, glyph) = f.Severity.ToUpperInvariant() switch
                {
                    "POSITIVE" => (Color.FromArgb(255, 0x22, 0xC5, 0x5E), "●"),
                    "WARNING" => (Color.FromArgb(255, 0xF5, 0x9E, 0x0B), "▲"),
                    "NEGATIVE" => (Color.FromArgb(255, 0xFF, 0x5A, 0x36), "▲"),
                    _ => (Color.FromArgb(255, 0x8A, 0x93, 0xA0), "—"),
                };
                var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10 };
                row.Children.Add(new TextBlock { Text = glyph, FontSize = 11, Foreground = new SolidColorBrush(color), VerticalAlignment = VerticalAlignment.Center });
                row.Children.Add(new TextBlock { Text = string.IsNullOrWhiteSpace(f.Detail) ? f.Label : $"{f.Label} ({f.Detail})", FontSize = 13, Foreground = pri, TextWrapping = TextWrapping.Wrap });
                stack.Children.Add(row);
            }
        }

        if (recommendations.Count > 0)
        {
            stack.Children.Add(new TextBlock
            {
                Text = Strings.Tr("PRÓXIMOS PASSOS").ToUpper(CultureInfo.CurrentCulture),
                Style = ResStyle("TechLabelStyle"),
                Margin = new Thickness(0, findings.Count > 0 ? 6 : 0, 0, 0),
            });
            foreach (var rec in recommendations)
            {
                stack.Children.Add(new TextBlock
                {
                    Text = rec,
                    FontSize = 13,
                    Foreground = sec,
                    TextWrapping = TextWrapping.Wrap,
                });
            }
        }

        return new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(20, 16, 20, 16),
            Child = stack,
        };
    }

    private Border BuildSeriesCard(string headerText, IReadOnlyList<double> series, Color lineColor)
    {
        var surface = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var stack = new StackPanel { Spacing = 8 };
        stack.Children.Add(new TextBlock
        {
            Text = headerText.ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });
        stack.Children.Add(new Border
        {
            Height = 140,
            Child = DiagnosticResultView.CreateLatencySparkline(series, lineColor),
        });
        return new Border
        {
            Background = surface,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(20, 16, 20, 16),
            Child = stack,
        };
    }

    private void UpdateResponsive(double width)
    {
        if (width <= 0) return;
        var stacked = width < 880;
        _bodyGrid.RowDefinitions.Clear();
        if (stacked)
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            Grid.SetColumn(_rightCol, 0);
            Grid.SetRow(_rightCol, 1);
            _bodyGrid.ColumnSpacing = 0;
        }
        else
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(Math.Clamp(width * 0.38, 360, 440));
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            Grid.SetColumn(_rightCol, 1);
            Grid.SetRow(_rightCol, 0);
            _bodyGrid.ColumnSpacing = 24;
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
