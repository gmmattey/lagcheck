using System;
using System.Collections.Generic;
using System.Globalization;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Documents;
using Microsoft.UI.Xaml.Media;
using Windows.UI;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Localization;
using Ellipse = Microsoft.UI.Xaml.Shapes.Ellipse;

namespace LagCheck.WinUI.Diagnostic;

/// <summary>
/// Tela "Testando" (etapa 4C): modos Rápido (20 s) e Completo usando apenas fases e métricas reais
/// emitidas nos eventos <c>progress</c> do motor, sem tempos ou etapas inventados.
/// </summary>
public sealed class TestingProgressView : Grid
{
    private readonly TextBlock _modeLabel = new();
    private readonly TextBlock _durationLabel = new();
    private readonly TextBlock _phaseTitle = new();
    private readonly TextBlock _contextText = new();
    private readonly Grid _bodyGrid = new() { ColumnSpacing = 40, RowSpacing = 18 };
    private readonly Border _mapFrame = new() { CornerRadius = new CornerRadius(12) };
    private readonly RouteMapView _map = new(animate: true) { CornerRadius = new CornerRadius(12) };
    private readonly StackPanel _rightCol = new() { Spacing = 20 };
    private readonly TextBlock _pingText = new();
    private readonly Run _pingValueRun = new() { Text = "—" };
    private readonly Run _pingUnitRun = new() { Text = string.Empty };
    private readonly TextBlock _pingCaption = new();
    private readonly Grid _progressTrack = new() { Height = 6, CornerRadius = new CornerRadius(3) };
    private readonly Border _progressFill = new() { Height = 6, CornerRadius = new CornerRadius(3), HorizontalAlignment = HorizontalAlignment.Left, Width = 0 };
    private readonly StackPanel _stepsList = new() { Spacing = 14 };
    private readonly Button _switchRegionBtn = new();
    private readonly Button _cancelBtn = new();

    private double _ratio;
    private bool _converged;
    private string? _lastRegionId;

    public event Action? CancelRequested;
    public event Action? ChangeServerRequested;

    public TestingProgressView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width, e.NewSize.Height);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowSpacing = 14;

        // Linha 0: tipo de teste e duração informativa
        var topRow = new Grid();
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        topRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

        _modeLabel.Style = ResStyle("TechLabelStyle");
        _modeLabel.Foreground = ResBrush("PurpleLightBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA));
        topRow.Children.Add(_modeLabel);

        _durationLabel.Style = ResStyle("TechLabelStyle");
        _durationLabel.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        Grid.SetColumn(_durationLabel, 1);
        topRow.Children.Add(_durationLabel);

        Grid.SetRow(topRow, 0);
        Children.Add(topRow);

        // Linha 1: fase real + contexto
        var titleBlock = new StackPanel { Spacing = 4 };
        _phaseTitle.FontFamily = ResFont("HeadingFont");
        _phaseTitle.FontWeight = FontWeights.Normal;
        _phaseTitle.FontSize = 34;
        _phaseTitle.LineHeight = 36;
        _phaseTitle.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _phaseTitle.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        titleBlock.Children.Add(_phaseTitle);

        _contextText.FontSize = 14;
        _contextText.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        titleBlock.Children.Add(_contextText);

        Grid.SetRow(titleBlock, 1);
        Children.Add(titleBlock);

        // Linha 2: mapa + telemetria ao vivo
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.6, GridUnitType.Star) });
        _bodyGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1.0, GridUnitType.Star), MinWidth = 280 });

        _mapFrame.Background = ResBrush("DeepBrush", Color.FromArgb(255, 0x0B, 0x0D, 0x10));
        _mapFrame.Height = 420;
        _mapFrame.Child = _map;
        Grid.SetColumn(_mapFrame, 0);
        _bodyGrid.Children.Add(_mapFrame);

        var pingWrap = new StackPanel { Spacing = 6 };
        _pingText.FontFamily = ResFont("MetricFont");
        _pingText.FontSize = 84;
        _pingText.LineHeight = 84;
        _pingText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _pingText.Foreground = ResBrush("TextPrimaryBrush", Colors.White);
        _pingUnitRun.FontFamily = ResFont("BodyFont");
        _pingUnitRun.FontSize = 16;
        _pingUnitRun.Foreground = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        _pingText.Inlines.Add(_pingValueRun);
        _pingText.Inlines.Add(_pingUnitRun);
        pingWrap.Children.Add(_pingText);

        _pingCaption.Style = ResStyle("TechLabelStyle");
        _pingCaption.Text = Strings.Tr("PING AGORA").ToUpper(CultureInfo.CurrentCulture);
        pingWrap.Children.Add(_pingCaption);
        _rightCol.Children.Add(pingWrap);

        _progressTrack.Background = ResBrush("PanelBrush", Color.FromArgb(255, 0x1E, 0x23, 0x2B));
        _progressFill.Background = ResBrush("PurpleBrush", Color.FromArgb(255, 0x7C, 0x3A, 0xED));
        _progressTrack.Children.Add(_progressFill);
        _progressTrack.SizeChanged += (_, _) => UpdateProgressBar(_ratio);
        _rightCol.Children.Add(_progressTrack);

        _rightCol.Children.Add(_stepsList);
        Grid.SetColumn(_rightCol, 1);
        _bodyGrid.Children.Add(_rightCol);

        Grid.SetRow(_bodyGrid, 2);
        Children.Add(_bodyGrid);

        // Linha 3: mudar servidor + cancelar
        var footer = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            HorizontalAlignment = HorizontalAlignment.Center,
            Spacing = 20,
            Margin = new Thickness(0, 4, 0, 0),
        };

        if (ResStyle("TextLinkButtonStyle") is { } linkStyle)
        {
            _switchRegionBtn.Style = linkStyle;
            _cancelBtn.Style = linkStyle;
        }
        _switchRegionBtn.MinHeight = 44;
        _switchRegionBtn.UseSystemFocusVisuals = true;
        _switchRegionBtn.Click += (_, _) => ChangeServerRequested?.Invoke();
        Fluid.Feedback(_switchRegionBtn);

        _cancelBtn.MinHeight = 44;
        _cancelBtn.UseSystemFocusVisuals = true;
        _cancelBtn.Click += (_, _) => CancelRequested?.Invoke();
        Fluid.Feedback(_cancelBtn);

        footer.Children.Add(_switchRegionBtn);
        footer.Children.Add(_cancelBtn);
        Grid.SetRow(footer, 3);
        Children.Add(footer);
    }

    public void BeginSession(
        DiagnosticCheckMode mode,
        string? gameTitle,
        NetworkEnvironmentSnapshot env,
        ApproximateLocation? location,
        string? presetRegionId,
        string? presetRegionLabel)
    {
        _converged = false;
        _lastRegionId = null;
        _ratio = 0.02;
        UpdateProgressBar(_ratio);

        ApplyLocation(location);
        _map.Reset();
        if (!string.IsNullOrWhiteSpace(presetRegionId))
        {
            _lastRegionId = presetRegionId;
            _converged = true;
            _map.Converge(presetRegionId!);
        }
        else
        {
            _map.BeginDiscovery();
        }

        _pingValueRun.Text = "—";
        _pingUnitRun.Text = string.Empty;

        var initialProgress = new DiagnosticProgress(
            SessionId: string.Empty,
            Phase: mode == DiagnosticCheckMode.Quick ? "regional" : "preread",
            Ratio: 0.02,
            LatestPingMs: null,
            RegionId: presetRegionId,
            Mode: DiagnosticFlowLogic.ToWireMode(mode),
            Stage: mode == DiagnosticCheckMode.Quick ? "regional" : null,
            RegionLabel: presetRegionLabel);

        var presentation = DiagnosticFlowLogic.BuildProgressPresentation(
            mode,
            initialProgress,
            gameTitle ?? string.Empty,
            env,
            presetRegionLabel);

        ApplyPresentation(presentation);
        LocalizeButtons();
    }

    public void ApplyProgress(
        DiagnosticCheckMode mode,
        DiagnosticProgress progress,
        string? gameTitle,
        NetworkEnvironmentSnapshot env,
        string? fallbackRegionLabel)
    {
        var presentation = DiagnosticFlowLogic.BuildProgressPresentation(
            mode,
            progress,
            gameTitle ?? string.Empty,
            env,
            fallbackRegionLabel);

        ApplyPresentation(presentation);

        if (!string.IsNullOrWhiteSpace(progress.RegionId)
            && (!_converged || !string.Equals(_lastRegionId, progress.RegionId, StringComparison.OrdinalIgnoreCase)))
        {
            _converged = true;
            _lastRegionId = progress.RegionId;
            _map.Converge(progress.RegionId!);
        }

        if (progress.LatestPingMs is { } ping)
        {
            _pingValueRun.Text = ping.ToString("0", LocalizationService.Instance.EffectiveCulture);
            _pingUnitRun.Text = " ms";
            _map.Probe(ping);
        }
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

    public void LocalizeButtons()
    {
        _pingCaption.Text = Strings.Tr("PING AGORA").ToUpper(CultureInfo.CurrentCulture);
        _switchRegionBtn.Content = Strings.Tr("Mudar servidor");
        _cancelBtn.Content = Strings.Tr("Cancelar · Esc");
        AutomationProperties.SetName(_switchRegionBtn, Strings.Tr("Mudar servidor"));
        AutomationProperties.SetName(_cancelBtn, Strings.Tr("Cancelar teste"));
    }

    private void ApplyPresentation(DiagnosticProgressPresentation presentation)
    {
        _modeLabel.Text = presentation.ModeLabel.ToUpper(CultureInfo.CurrentCulture);
        _durationLabel.Text = presentation.ModeDurationHint.ToUpper(CultureInfo.CurrentCulture);
        _phaseTitle.Text = presentation.PhaseTitle.ToUpper(CultureInfo.CurrentCulture);
        _contextText.Text = presentation.ContextLine;

        UpdateProgressBar(presentation.Ratio);
        AutomationProperties.SetName(_progressTrack, Strings.Format("Progresso {0} por cento", (int)Math.Round(presentation.Ratio * 100)));

        RenderSteps(presentation.Steps);
    }

    private void UpdateProgressBar(double ratio)
    {
        _ratio = Math.Clamp(ratio, 0.0, 1.0);
        _progressFill.Width = Math.Max(0, _progressTrack.ActualWidth * _ratio);
    }

    private void RenderSteps(IReadOnlyList<DiagnosticProgressStep> steps)
    {
        _stepsList.Children.Clear();
        var green = ResBrush("ReadyBrush", Color.FromArgb(255, 0x22, 0xC5, 0x5E));
        var purple = ResBrush("PurpleBrush", Color.FromArgb(255, 0x7C, 0x3A, 0xED));
        var textPrimary = ResBrush("TextPrimaryBrush", Colors.White);
        var textSecondary = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x8A, 0x93, 0xA0));
        var mutedDot = new SolidColorBrush(Color.FromArgb(255, 0x3A, 0x41, 0x4C));

        foreach (var step in steps)
        {
            var row = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 14,
                VerticalAlignment = VerticalAlignment.Top,
            };

            FrameworkElement marker = step.State switch
            {
                DiagnosticStepState.Completed => new SvgIcon
                {
                    Data = GameCoverFactory.CheckIconPath,
                    Size = 18,
                    Foreground = green,
                    VerticalAlignment = VerticalAlignment.Top,
                    Margin = new Thickness(0, 1, 0, 0),
                },
                DiagnosticStepState.Active => new Grid
                {
                    Width = 18,
                    Height = 18,
                    VerticalAlignment = VerticalAlignment.Top,
                    Margin = new Thickness(0, 1, 0, 0),
                    Children =
                    {
                        new Ellipse { Width = 18, Height = 18, Fill = new SolidColorBrush(Color.FromArgb(0x45, 0xA7, 0x8B, 0xFA)) },
                        new Ellipse { Width = 10, Height = 10, Fill = purple },
                    },
                },
                _ => new Border
                {
                    Width = 18,
                    Height = 18,
                    VerticalAlignment = VerticalAlignment.Top,
                    Margin = new Thickness(0, 1, 0, 0),
                    Child = new Ellipse { Width = 8, Height = 8, Fill = mutedDot },
                },
            };

            var textCol = new StackPanel { Spacing = 2 };
            textCol.Children.Add(new TextBlock
            {
                Text = step.Label,
                FontFamily = ResFont("BodySemiBoldFont"),
                FontWeight = FontWeights.Normal,
                FontSize = 14,
                Foreground = step.State == DiagnosticStepState.Pending ? textSecondary : textPrimary,
            });
            if (!string.IsNullOrWhiteSpace(step.Detail))
            {
                textCol.Children.Add(new TextBlock
                {
                    Text = step.Detail,
                    FontSize = 12,
                    Foreground = textSecondary,
                    TextWrapping = TextWrapping.Wrap,
                });
            }

            row.Children.Add(marker);
            row.Children.Add(textCol);
            _stepsList.Children.Add(row);
        }
    }

    private void UpdateResponsive(double width, double height)
    {
        if (width <= 0 || height <= 0) return;
        var stacked = width < 820;
        _bodyGrid.RowDefinitions.Clear();
        if (stacked)
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 0;
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            _bodyGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            Grid.SetColumn(_rightCol, 0);
            Grid.SetRow(_rightCol, 1);
            _bodyGrid.ColumnSpacing = 0;
            _mapFrame.Height = Math.Clamp(height * 0.34, 180, 320);
        }
        else
        {
            _bodyGrid.ColumnDefinitions[0].Width = new GridLength(1.6, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].Width = new GridLength(1.0, GridUnitType.Star);
            _bodyGrid.ColumnDefinitions[1].MinWidth = 280;
            Grid.SetColumn(_rightCol, 1);
            Grid.SetRow(_rightCol, 0);
            _bodyGrid.ColumnSpacing = 40;
            _mapFrame.Height = Math.Clamp(height * 0.54, 240, 440);
        }
        _pingText.FontSize = Math.Clamp(height * 0.1, 52, 88);
        _pingText.LineHeight = _pingText.FontSize;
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
