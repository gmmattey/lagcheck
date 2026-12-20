using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.Foundation;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Localization;
using Ellipse = Microsoft.UI.Xaml.Shapes.Ellipse;

namespace LagCheck.WinUI.Diagnostic;

/// <summary>
/// Tela "Resultado" (etapa 4C): Pronto, Evitar/Atenção, Inconclusivo e Leitura Rápida.
/// Sem selo de confiança, sem nota em inconclusivo/Rápido, e com "estimativa" explícita quando <c>isEstimate</c>.
/// </summary>
public sealed class DiagnosticResultView : Grid
{
    private readonly Button _backBtn = new();
    private readonly Border _estimateBadge = new();
    private readonly TextBlock _estimateBadgeText = new();
    private readonly TextBlock _contextText = new();

    private readonly Grid _bodyGrid = new() { ColumnSpacing = 44, RowSpacing = 24 };
    private readonly StackPanel _leftCol = new() { Spacing = 16 };
    private readonly StackPanel _rightCol = new() { Spacing = 14 };

    private readonly StackPanel _verdictHeader = new() { Spacing = 10 };
    private readonly Grid _verdictMarkerHost = new() { HorizontalAlignment = HorizontalAlignment.Left };
    private readonly TextBlock _quickEyebrow = new() { Visibility = Visibility.Collapsed };
    private readonly TextBlock _verdictHeadline = new();
    private readonly TextBlock _subtitleText = new();
    private readonly TextBlock _detailText = new() { Visibility = Visibility.Collapsed };
    private readonly StackPanel _metricsRow = new() { Orientation = Orientation.Horizontal, Spacing = 44 };
    private readonly StackPanel _bulletsList = new() { Spacing = 8 };
    private readonly StackPanel _actionsStack = new() { Spacing = 10, Margin = new Thickness(0, 8, 0, 0) };

    private readonly Border _mapFrame = new() { CornerRadius = new CornerRadius(12) };
    private readonly RouteMapView _map = new(animate: false) { CornerRadius = new CornerRadius(12) };
    private readonly Border _routeCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20, 18, 20, 18) };
    private readonly StackPanel _routeCardBody = new() { Spacing = 8 };
    private readonly Border _seriesCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20, 18, 20, 18), Visibility = Visibility.Collapsed };
    private readonly StackPanel _seriesCardBody = new() { Spacing = 8 };

    private ApproximateLocation? _location;

    public event Action? BackRequested;
    public event Action? RetestRequested;
    public event Action? RunCompleteRequested;
    public event Action? DetailsRequested;
    public event Action? PlayRequested;
    public event Action? CopyRequested;
    public event Action? ShareRequested;
    public event Action? OpenXRayRequested;
    public event Action? GoHomeRequested;

    public DiagnosticResultView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowSpacing = 18;

        // Linha 0: voltar + badge estimativa + contexto
        var topRow = new Grid { ColumnSpacing = 12 };
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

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
        topRow.Children.Add(_backBtn);

        var rightContext = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Center,
        };
        _estimateBadge.Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        _estimateBadge.CornerRadius = new CornerRadius(8);
        _estimateBadge.Padding = new Thickness(10, 4, 10, 4);
        _estimateBadge.Visibility = Visibility.Collapsed;
        _estimateBadgeText.Style = ResStyle("TechLabelStyle");
        _estimateBadgeText.Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        _estimateBadge.Child = _estimateBadgeText;
        rightContext.Children.Add(_estimateBadge);

        _contextText.FontFamily = ResFont("TechnicalFont");
        _contextText.FontSize = 12;
        _contextText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _contextText.VerticalAlignment = VerticalAlignment.Center;
        _contextText.TextTrimming = TextTrimming.CharacterEllipsis;
        rightContext.Children.Add(_contextText);

        Grid.SetColumn(rightContext, 1);
        topRow.Children.Add(rightContext);

        Grid.SetRow(topRow, 0);
        Children.Add(topRow);

        // Linha 1: duas colunas
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(480) });
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        _quickEyebrow.Style = ResStyle("TechLabelStyle");
        _quickEyebrow.Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        _verdictHeader.Children.Add(_verdictMarkerHost);
        _verdictHeader.Children.Add(_quickEyebrow);

        _verdictHeadline.FontFamily = ResFont("HeadingFont");
        _verdictHeadline.FontWeight = FontWeights.Normal;
        _verdictHeadline.FontSize = 52;
        _verdictHeadline.LineHeight = 52;
        _verdictHeadline.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _verdictHeadline.TextWrapping = TextWrapping.Wrap;
        AutomationProperties.SetLiveSetting(_verdictHeadline, AutomationLiveSetting.Assertive);
        _verdictHeader.Children.Add(_verdictHeadline);
        _leftCol.Children.Add(_verdictHeader);

        var copyBlock = new StackPanel { Spacing = 6 };
        _subtitleText.FontFamily = ResFont("BodySemiBoldFont");
        _subtitleText.FontWeight = FontWeights.Normal;
        _subtitleText.FontSize = 18;
        _subtitleText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _subtitleText.TextWrapping = TextWrapping.Wrap;
        copyBlock.Children.Add(_subtitleText);

        _detailText.FontSize = 14;
        _detailText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _detailText.TextWrapping = TextWrapping.Wrap;
        copyBlock.Children.Add(_detailText);
        _leftCol.Children.Add(copyBlock);

        _leftCol.Children.Add(_metricsRow);
        _leftCol.Children.Add(_bulletsList);
        _leftCol.Children.Add(_actionsStack);

        Grid.SetColumn(_leftCol, 0);
        _bodyGrid.Children.Add(_leftCol);

        _mapFrame.Background = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10));
        _mapFrame.Height = 276;
        _mapFrame.Child = _map;
        _rightCol.Children.Add(_mapFrame);

        _routeCard.Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        _routeCard.Child = _routeCardBody;
        _rightCol.Children.Add(_routeCard);

        _seriesCard.Background = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        _seriesCard.Child = _seriesCardBody;
        _rightCol.Children.Add(_seriesCard);

        Grid.SetColumn(_rightCol, 1);
        _bodyGrid.Children.Add(_rightCol);

        Grid.SetRow(_bodyGrid, 1);
        Children.Add(_bodyGrid);
    }

    public void ApplyLocation(ApproximateLocation? location)
    {
        _location = location;
        if (location is { Enabled: true, HasCoordinates: true })
        {
            _map.SetUser(location.Latitude, location.Longitude, location.City);
        }
        else
        {
            _map.SetUser(null, null, null);
        }
    }

    public void ShowComplete(DiagnosticCompleteResultPresentation model)
    {
        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar"));

        _contextText.Text = model.ContextLine;
        _estimateBadgeText.Text = Strings.Tr("ESTIMATIVA").ToUpper(CultureInfo.CurrentCulture);
        _estimateBadge.Visibility = model.IsEstimate ? Visibility.Visible : Visibility.Collapsed;
        ToolTipService.SetToolTip(_estimateBadge, Strings.Tr("Estimativa regional medida pelo PC"));

        _quickEyebrow.Visibility = Visibility.Collapsed;
        _verdictMarkerHost.Children.Clear();
        _verdictMarkerHost.Visibility = model.IsInconclusive ? Visibility.Collapsed : Visibility.Visible;
        if (!model.IsInconclusive)
        {
            _verdictMarkerHost.Children.Add(Verdicts.Marker(model.Tone, 22));
        }

        _verdictHeadline.Text = model.VerdictHeadline.ToUpper(CultureInfo.CurrentCulture);
        _verdictHeadline.Foreground = model.IsInconclusive
            ? ResBrush("TextPrimaryBrush", Colors.White)
            : new SolidColorBrush(Verdicts.ColorOf(model.Tone));

        _subtitleText.Text = model.Subtitle;
        var extraDetail = model.IsInconclusive
            ? (model.ResponseCountText ?? string.Empty)
            : model.Recommendations.FirstOrDefault() ?? string.Empty;
        if (!string.IsNullOrWhiteSpace(extraDetail))
        {
            _detailText.Text = extraDetail;
            _detailText.Visibility = Visibility.Visible;
        }
        else if (model.IsEstimate)
        {
            _detailText.Text = Strings.Tr("Estimativa regional medida pelo computador (sem versão nativa de PC).");
            _detailText.Visibility = Visibility.Visible;
        }
        else
        {
            _detailText.Visibility = Visibility.Collapsed;
        }

        RenderMetrics(model.Metrics, metricSize: 52);
        RenderCompleteBullets(model);
        RenderCompleteActions(model);
        RenderMap(model.RouteRegionId, model.RoutePingMs);
        RenderProofCard(
            model.RegionIsGameScope
                ? Strings.Format("Região do jogo · {0}", model.RouteRegionLabel ?? "—")
                : Strings.Format("Rota de referência · {0}", model.RouteRegionLabel ?? "—"),
            model.WhatItProves,
            model.WhatItDoesNotProve);
        RenderSeriesCard(model.LatencySeries, model.Tone);

        AnnounceVerdict(model.IsEstimate ? $"{model.VerdictHeadline}. {Strings.Tr("Estimativa")}" : model.VerdictHeadline);
    }

    public void ShowQuick(DiagnosticQuickResultPresentation model)
    {
        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar"));

        _contextText.Text = model.ContextLine;
        _estimateBadgeText.Text = Strings.Tr("ESTIMATIVA").ToUpper(CultureInfo.CurrentCulture);
        _estimateBadge.Visibility = model.IsEstimate ? Visibility.Visible : Visibility.Collapsed;

        _verdictMarkerHost.Children.Clear();
        _verdictMarkerHost.Visibility = Visibility.Collapsed;
        _quickEyebrow.Text = Strings.Tr("TESTE RÁPIDO").ToUpper(CultureInfo.CurrentCulture);
        _quickEyebrow.Visibility = Visibility.Visible;

        _verdictHeadline.Text = model.Title.ToUpper(CultureInfo.CurrentCulture);
        _verdictHeadline.Foreground = ResBrush("TextPrimaryBrush", Colors.White);

        _subtitleText.Text = model.Subtitle;
        if (model.IsEstimate)
        {
            _detailText.Text = Strings.Tr("Estimativa regional medida pelo computador (sem versão nativa de PC).");
            _detailText.Visibility = Visibility.Visible;
        }
        else
        {
            _detailText.Visibility = Visibility.Collapsed;
        }

        RenderMetrics(model.Metrics, metricSize: 64);

        _bulletsList.Children.Clear();
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        if (!string.IsNullOrWhiteSpace(model.ResponseCountText))
        {
            _bulletsList.Children.Add(BulletRow("NEUTRAL", model.ResponseCountText, pri));
        }
        if (!string.IsNullOrWhiteSpace(model.WifiSummaryText))
        {
            _bulletsList.Children.Add(BulletRow("NEUTRAL", model.WifiSummaryText!, pri));
        }
        foreach (var note in model.Notes)
        {
            _bulletsList.Children.Add(BulletRow("NEUTRAL", note, sec));
        }

        RenderQuickActions();
        RenderMap(model.RouteRegionId, model.RoutePingMs);
        RenderProofCard(
            Strings.Format("Rota de referência · {0}", model.RouteRegionLabel ?? "—"),
            model.WhatItProves,
            model.WhatItDoesNotProve);
        _seriesCard.Visibility = Visibility.Collapsed;

        AnnounceVerdict(model.Title);
    }

    private void RenderMetrics(IReadOnlyList<DiagnosticMetricDisplay> metrics, double metricSize)
    {
        _metricsRow.Children.Clear();
        _metricsRow.Visibility = metrics.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
        if (metrics.Count == 0) return;

        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        foreach (var metric in metrics)
        {
            var col = new StackPanel { Spacing = 4 };
            var valRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5 };
            valRow.Children.Add(new TextBlock
            {
                Text = metric.Value,
                FontFamily = ResFont("MetricFont"),
                FontSize = metricSize,
                LineHeight = metricSize,
                LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
                Foreground = pri,
            });
            if (!string.IsNullOrEmpty(metric.Unit))
            {
                valRow.Children.Add(new TextBlock
                {
                    Text = metric.Unit,
                    FontSize = 13,
                    Foreground = sec,
                    VerticalAlignment = VerticalAlignment.Bottom,
                    Margin = new Thickness(0, 0, 0, 6),
                });
            }
            col.Children.Add(valRow);
            col.Children.Add(new TextBlock
            {
                Text = metric.Label.ToUpper(CultureInfo.CurrentCulture),
                Style = ResStyle("TechLabelStyle"),
            });
            _metricsRow.Children.Add(col);
        }
    }

    private void RenderCompleteBullets(DiagnosticCompleteResultPresentation model)
    {
        _bulletsList.Children.Clear();
        var pri = ResBrush("TextPrimaryBrush", Colors.White);
        var sec = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));

        if (model.IsInconclusive)
        {
            _bulletsList.Children.Add(BulletRow("NEUTRAL", Strings.Tr("Firewall, antivírus ou VPN podem bloquear o teste."), sec));
            _bulletsList.Children.Add(BulletRow("NEUTRAL", Strings.Tr("Sem base suficiente, não há nota nem recomendação."), sec));
            return;
        }

        if (!string.IsNullOrWhiteSpace(model.ResponseCountText))
        {
            _bulletsList.Children.Add(BulletRow("POSITIVE", model.ResponseCountText!, pri));
        }

        foreach (var finding in model.Findings.Take(4))
        {
            _bulletsList.Children.Add(BulletRow(finding.Severity, finding.Label, pri));
        }
    }

    private StackPanel BulletRow(string severity, string text, Brush textBrush)
    {
        var row = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            VerticalAlignment = VerticalAlignment.Center,
        };

        var (color, glyph) = severity.ToUpperInvariant() switch
        {
            "POSITIVE" => (Color.FromArgb(255, 0x22, 0xC5, 0x5E), "●"),
            "WARNING" => (Color.FromArgb(255, 0xF5, 0x9E, 0x0B), "▲"),
            "NEGATIVE" => (Color.FromArgb(255, 0xFF, 0x5A, 0x36), "▲"),
            _ => (Color.FromArgb(255, 0x8A, 0x93, 0xA0), "—"),
        };

        row.Children.Add(new TextBlock
        {
            Text = glyph,
            FontSize = 11,
            Foreground = new SolidColorBrush(color),
            VerticalAlignment = VerticalAlignment.Center,
        });
        row.Children.Add(new TextBlock
        {
            Text = text,
            FontSize = 14,
            Foreground = textBrush,
            TextWrapping = TextWrapping.Wrap,
        });
        return row;
    }

    private void RenderCompleteActions(DiagnosticCompleteResultPresentation model)
    {
        _actionsStack.Children.Clear();

        if (model.IsInconclusive)
        {
            var retryBtn = PrimaryButton(Strings.Tr("TENTAR DE NOVO"), () => RetestRequested?.Invoke());
            _actionsStack.Children.Add(retryBtn);

            var pair = new Grid { ColumnSpacing = 10 };
            pair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            pair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            var xrayBtn = SecondaryButton(Strings.Tr("Abrir Raio-X"), () => OpenXRayRequested?.Invoke());
            var homeBtn = SecondaryButton(Strings.Tr("Voltar ao início"), () => GoHomeRequested?.Invoke());
            Grid.SetColumn(xrayBtn, 0);
            Grid.SetColumn(homeBtn, 1);
            pair.Children.Add(xrayBtn);
            pair.Children.Add(homeBtn);
            _actionsStack.Children.Add(pair);
            return;
        }

        if (model.PrimaryActionIsPlay)
        {
            _actionsStack.Children.Add(PrimaryButton(Strings.Tr("JOGAR AGORA"), () => PlayRequested?.Invoke(), iconPath: "M7 5l12 7-12 7z"));
            var pair = new Grid { ColumnSpacing = 10 };
            pair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            pair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            var againBtn = SecondaryButton(Strings.Tr("Testar de novo"), () => RetestRequested?.Invoke());
            var detailsBtn = SecondaryButton(Strings.Tr("Ver detalhes"), () => DetailsRequested?.Invoke());
            Grid.SetColumn(againBtn, 0);
            Grid.SetColumn(detailsBtn, 1);
            pair.Children.Add(againBtn);
            pair.Children.Add(detailsBtn);
            _actionsStack.Children.Add(pair);
            if (model.CanShare)
            {
                _actionsStack.Children.Add(SecondaryButton(Strings.Tr("Mandar pro squad"), () => ShareRequested?.Invoke(), iconPath: "M12 15V3M8 7l4-4 4 4M5 12v8h14v-8"));
            }
            else
            {
                _actionsStack.Children.Add(SecondaryButton(Strings.Tr("Copiar resultado"), () => CopyRequested?.Invoke()));
            }
            return;
        }

        // Caution / Not Ready / Pronto mas não instalado
        _actionsStack.Children.Add(PrimaryButton(Strings.Tr("TESTAR DE NOVO"), () => RetestRequested?.Invoke()));
        var secPair = new Grid { ColumnSpacing = 10 };
        secPair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        secPair.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        var detBtn = SecondaryButton(Strings.Tr("Ver detalhes"), () => DetailsRequested?.Invoke());
        var shareOrCopyBtn = model.CanShare
            ? SecondaryButton(Strings.Tr("Mandar pro squad"), () => ShareRequested?.Invoke(), iconPath: "M12 15V3M8 7l4-4 4 4M5 12v8h14v-8")
            : SecondaryButton(Strings.Tr("Copiar resultado"), () => CopyRequested?.Invoke());
        Grid.SetColumn(detBtn, 0);
        Grid.SetColumn(shareOrCopyBtn, 1);
        secPair.Children.Add(detBtn);
        secPair.Children.Add(shareOrCopyBtn);
        _actionsStack.Children.Add(secPair);

        if (model.CanPlayGame)
        {
            _actionsStack.Children.Add(TextLinkButton(Strings.Tr("Jogar mesmo assim"), () => PlayRequested?.Invoke()));
        }
    }

    private void RenderQuickActions()
    {
        _actionsStack.Children.Clear();
        _actionsStack.Children.Add(PrimaryButton(Strings.Tr("FAZER TESTE COMPLETO"), () => RunCompleteRequested?.Invoke()));
        _actionsStack.Children.Add(SecondaryButton(Strings.Tr("Repetir rápido"), () => RetestRequested?.Invoke()));
        _actionsStack.Children.Add(TextLinkButton(Strings.Tr("Voltar ao início"), () => GoHomeRequested?.Invoke()));
    }

    private void RenderMap(string? regionId, double? pingMs)
    {
        ApplyLocation(_location);
        _map.Reset();
        if (!string.IsNullOrWhiteSpace(regionId))
        {
            _map.SelectRegion(regionId!, pingMs);
        }
    }

    private void RenderProofCard(string title, IReadOnlyList<string> proves, IReadOnlyList<string> doesNotProve)
    {
        _routeCardBody.Children.Clear();
        _routeCardBody.Children.Add(new TextBlock
        {
            Text = title,
            FontFamily = ResFont("BodySemiBoldFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 14,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
        });

        _routeCardBody.Children.Add(ProofRow(Strings.Tr("PROVA"), string.Join(" ", proves)));
        _routeCardBody.Children.Add(ProofRow(Strings.Tr("NÃO PROVA"), string.Join(" ", doesNotProve)));
    }

    private Grid ProofRow(string tag, string text)
    {
        var row = new Grid { ColumnSpacing = 14 };
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(88) });
        row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

        var tagText = new TextBlock
        {
            Text = tag.ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(0, 3, 0, 0),
        };
        row.Children.Add(tagText);

        var body = new TextBlock
        {
            Text = text,
            FontSize = 14,
            Foreground = ResBrush("TextPrimaryBrush", Colors.White),
            TextWrapping = TextWrapping.Wrap,
        };
        Grid.SetColumn(body, 1);
        row.Children.Add(body);
        return row;
    }

    private void RenderSeriesCard(IReadOnlyList<double> series, VerdictTone tone)
    {
        _seriesCardBody.Children.Clear();
        if (series.Count < 2)
        {
            _seriesCard.Visibility = Visibility.Collapsed;
            return;
        }

        _seriesCard.Visibility = Visibility.Visible;
        _seriesCardBody.Children.Add(new TextBlock
        {
            Text = Strings.Tr("PING NESTE TESTE · PARADO E COM A REDE OCUPADA").ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });

        var color = tone == VerdictTone.Bad
            ? Verdicts.ColorOf(VerdictTone.Bad)
            : Color.FromArgb(255, 0x7C, 0x3A, 0xED);

        var chartHost = new Border
        {
            Height = 110,
            Child = CreateLatencySparkline(series, color),
        };
        _seriesCardBody.Children.Add(chartHost);
    }

    internal static FrameworkElement CreateLatencySparkline(IReadOnlyList<double> values, Color lineColor)
    {
        if (values is null || values.Count < 2) return new Grid();

        var grid = new Grid { HorizontalAlignment = HorizontalAlignment.Stretch, VerticalAlignment = VerticalAlignment.Stretch };
        var canvas = new Canvas { HorizontalAlignment = HorizontalAlignment.Stretch, VerticalAlignment = VerticalAlignment.Stretch };
        grid.Children.Add(canvas);

        void Redraw()
        {
            canvas.Children.Clear();
            var w = grid.ActualWidth;
            var h = grid.ActualHeight;
            if (w <= 20 || h <= 20) return;

            var min = values.Min();
            var max = values.Max();
            var range = max - min;
            const double padX = 10;
            const double padY = 12;
            var usableW = w - padX * 2;
            var usableH = h - padY * 2;

            var pts = new PointCollection();
            var areaPts = new PointCollection { new Point(padX, h - 2) };
            for (var i = 0; i < values.Count; i++)
            {
                var x = padX + usableW * i / (values.Count - 1);
                var y = range <= 0.0001
                    ? padY + usableH * 0.5
                    : padY + usableH * (1.0 - (values[i] - min) / range);
                var pt = new Point(x, y);
                pts.Add(pt);
                areaPts.Add(pt);
            }
            areaPts.Add(new Point(w - padX, h - 2));

            canvas.Children.Add(new Polygon
            {
                Points = areaPts,
                Fill = new SolidColorBrush(Color.FromArgb(0x20, lineColor.R, lineColor.G, lineColor.B)),
                IsHitTestVisible = false,
            });
            canvas.Children.Add(new Polyline
            {
                Points = pts,
                Stroke = new SolidColorBrush(lineColor),
                StrokeThickness = 2,
                StrokeLineJoin = PenLineJoin.Round,
                IsHitTestVisible = false,
            });
        }

        grid.SizeChanged += (_, _) => Redraw();
        grid.Loaded += (_, _) => Redraw();
        return grid;
    }

    private Button PrimaryButton(string label, Action onClick, string? iconPath = null)
    {
        object content = label;
        if (!string.IsNullOrWhiteSpace(iconPath))
        {
            var stack = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 8,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            };
            stack.Children.Add(new SvgIcon { Data = iconPath!, Size = 16, Foreground = new SolidColorBrush(Colors.White) });
            stack.Children.Add(new TextBlock
            {
                Text = label,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontWeight = FontWeights.Normal,
                FontSize = 14,
                Foreground = new SolidColorBrush(Colors.White),
                VerticalAlignment = VerticalAlignment.Center,
            });
            content = stack;
        }

        var btn = new Button
        {
            Content = content,
            Height = 48,
            MinHeight = 48,
            Padding = new Thickness(20, 0, 20, 0),
            HorizontalAlignment = HorizontalAlignment.Stretch,
            UseSystemFocusVisuals = true,
        };
        if (ResStyle("PillPrimaryButtonStyle") is { } style) btn.Style = style;
        btn.Height = 48;
        btn.FontSize = 14;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        Fluid.Feedback(btn);
        return btn;
    }

    private Button SecondaryButton(string label, Action onClick, string? iconPath = null)
    {
        object content = label;
        if (!string.IsNullOrWhiteSpace(iconPath))
        {
            var stack = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 8,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            };
            stack.Children.Add(new SvgIcon { Data = iconPath!, Size = 16, Foreground = ResBrush("TextPrimaryBrush", Colors.White) });
            stack.Children.Add(new TextBlock
            {
                Text = label,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontWeight = FontWeights.Normal,
                FontSize = 13,
                Foreground = ResBrush("TextPrimaryBrush", Colors.White),
                VerticalAlignment = VerticalAlignment.Center,
            });
            content = stack;
        }

        var btn = new Button
        {
            Content = content,
            Height = 46,
            MinHeight = 46,
            Padding = new Thickness(16, 0, 16, 0),
            HorizontalAlignment = HorizontalAlignment.Stretch,
            UseSystemFocusVisuals = true,
        };
        if (ResStyle("SecondaryButtonStyle") is { } style) btn.Style = style;
        btn.Height = 46;
        btn.MinHeight = 46;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        Fluid.Feedback(btn);
        return btn;
    }

    private Button TextLinkButton(string label, Action onClick)
    {
        var btn = new Button
        {
            Content = label,
            Height = 44,
            MinHeight = 44,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            UseSystemFocusVisuals = true,
        };
        if (ResStyle("TextLinkButtonStyle") is { } style) btn.Style = style;
        AutomationProperties.SetName(btn, label);
        btn.Click += (_, _) => onClick();
        Fluid.Feedback(btn);
        return btn;
    }

    private void AnnounceVerdict(string message)
    {
        try
        {
            var peer = FrameworkElementAutomationPeer.FromElement(_verdictHeadline);
            peer?.RaiseNotificationEvent(
                AutomationNotificationKind.Other,
                AutomationNotificationProcessing.ImportantMostRecent,
                message,
                "lagcheck-verdict");
        }
        catch
        {
            // Ambiente sem cliente UIA conectado.
        }
    }

    private void UpdateResponsive(double width)
    {
        if (width <= 0) return;
        var stacked = width < 920;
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
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(Math.Clamp(width * 0.42, 380, 480));
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            Grid.SetColumn(_rightCol, 1);
            Grid.SetRow(_rightCol, 0);
            _bodyGrid.ColumnSpacing = width < 1100 ? 28 : 44;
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
