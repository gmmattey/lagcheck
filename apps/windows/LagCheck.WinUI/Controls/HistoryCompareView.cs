using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading.Tasks;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;
using Microsoft.UI;
using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Windows.UI;

namespace LagCheck.WinUI.Controls;

/// <summary>
/// Tela "Comparar testes" (etapa 5): compara duas medições via `history.compare`
/// exibindo lado a lado os números do motor e o resumo de diferença sem apontar culpado.
/// </summary>
public sealed class HistoryCompareView : Grid
{
    private sealed record CandidateOption(string SessionId, string Label);

    private readonly Button _backBtn = new();
    private readonly TextBlock _titleText = new();
    private readonly TextBlock _subtitleText = new();

    private readonly Grid _selectorGrid = new() { ColumnSpacing = 12, RowSpacing = 10 };
    private readonly TextBlock _labelA = new();
    private IReadOnlyList<EngineHistoryEntry> _entries = Array.Empty<EngineHistoryEntry>();
    private readonly ComboBox _selectA = new();
    private readonly TextBlock _labelB = new();
    private readonly ComboBox _selectB = new();

    private readonly ScrollViewer _contentScroll = new()
    {
        VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
        HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
    };
    private readonly StackPanel _contentRoot = new() { Spacing = 16 };
    private readonly StackPanel _loadingPanel = new() { Orientation = Orientation.Horizontal, Spacing = 10, Visibility = Visibility.Collapsed };
    private readonly TextBlock _loadingText = new();
    private readonly Border _errorCard = new() { CornerRadius = new CornerRadius(12), Padding = new Thickness(20), Visibility = Visibility.Collapsed };
    private readonly TextBlock _errorTitle = new();
    private readonly TextBlock _errorDesc = new();
    private readonly Button _retryBtn = new();
    private readonly Grid _columnsGrid = new() { ColumnSpacing = 20, RowSpacing = 16, Visibility = Visibility.Collapsed };

    private IReadOnlyList<CandidateOption> _candidates = Array.Empty<CandidateOption>();
    private bool _suppressSelection;
    private int _compareTicket;
    private string? _lastSessionIdA;
    private string? _lastSessionIdB;

    public event Action? BackRequested;

    public HistoryCompareView()
    {
        BuildLayout();
        SizeChanged += (_, e) => UpdateResponsive(e.NewSize.Width);
    }

    private void BuildLayout()
    {
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        RowSpacing = 16;

        var surfaceBrush = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));

        // Cabeçalho
        var header = new StackPanel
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
        _backBtn.Background = surfaceBrush;
        _backBtn.UseSystemFocusVisuals = true;
        _backBtn.Content = new SvgIcon
        {
            Data = Glyphs.ChevronLeft,
            Size = 18,
            Foreground = priBrush,
        };
        _backBtn.Click += (_, _) => BackRequested?.Invoke();
        Fluid.Feedback(_backBtn);
        header.Children.Add(_backBtn);

        var titleStack = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
        _titleText.FontFamily = ResFont("HeadingFont");
        _titleText.FontWeight = FontWeights.Normal;
        _titleText.FontSize = 34;
        _titleText.LineHeight = 34;
        _titleText.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
        _titleText.Foreground = priBrush;
        titleStack.Children.Add(_titleText);

        _subtitleText.FontSize = 14;
        _subtitleText.Foreground = secBrush;
        _subtitleText.TextTrimming = TextTrimming.CharacterEllipsis;
        titleStack.Children.Add(_subtitleText);

        header.Children.Add(titleStack);
        Grid.SetRow(header, 0);
        Children.Add(header);

        // Seletores A / B
        _selectorGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _selectorGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _selectorGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _selectorGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

        var panelA = BuildSelectorBox(_labelA, _selectA);
        Grid.SetColumn(panelA, 0);
        Grid.SetRow(panelA, 0);
        _selectorGrid.Children.Add(panelA);

        var panelB = BuildSelectorBox(_labelB, _selectB);
        Grid.SetColumn(panelB, 1);
        Grid.SetRow(panelB, 0);
        _selectorGrid.Children.Add(panelB);

        _selectA.SelectionChanged += async (_, _) =>
        {
            if (_suppressSelection) return;
            _suppressSelection = true;
            LimitSecondSelector(null);
            _suppressSelection = false;
            await TriggerSelectedComparisonAsync();
        };
        _selectB.SelectionChanged += async (_, _) =>
        {
            if (_suppressSelection) return;
            await TriggerSelectedComparisonAsync();
        };

        Grid.SetRow(_selectorGrid, 1);
        Children.Add(_selectorGrid);

        // Conteúdo rolável
        var ring = new ProgressRing
        {
            IsActive = true,
            Width = 22,
            Height = 22,
            Foreground = ResBrush("LilacBrush", Color.FromArgb(255, 0xA7, 0x8B, 0xFA)),
        };
        _loadingText.FontSize = 14;
        _loadingText.Foreground = secBrush;
        _loadingText.VerticalAlignment = VerticalAlignment.Center;
        _loadingPanel.Children.Add(ring);
        _loadingPanel.Children.Add(_loadingText);
        _contentRoot.Children.Add(_loadingPanel);

        _errorCard.Background = surfaceBrush;
        var errStack = new StackPanel { Spacing = 10 };
        _errorTitle.FontFamily = ResFont("HeadingBoldFont");
        _errorTitle.FontWeight = FontWeights.Normal;
        _errorTitle.FontSize = 22;
        _errorTitle.Foreground = priBrush;
        _errorTitle.TextWrapping = TextWrapping.Wrap;
        _errorDesc.FontSize = 14;
        _errorDesc.Foreground = secBrush;
        _errorDesc.TextWrapping = TextWrapping.Wrap;
        if (ResStyle("PillPrimaryButtonStyle") is { } priStyle) _retryBtn.Style = priStyle;
        _retryBtn.HorizontalAlignment = HorizontalAlignment.Left;
        _retryBtn.Click += async (_, _) =>
        {
            if (!string.IsNullOrWhiteSpace(_lastSessionIdA) && !string.IsNullOrWhiteSpace(_lastSessionIdB))
            {
                await RunCompareAsync(_lastSessionIdA, _lastSessionIdB);
            }
            else
            {
                await TriggerSelectedComparisonAsync();
            }
        };
        Fluid.Feedback(_retryBtn);
        errStack.Children.Add(_errorTitle);
        errStack.Children.Add(_errorDesc);
        errStack.Children.Add(_retryBtn);
        _errorCard.Child = errStack;
        _contentRoot.Children.Add(_errorCard);

        _columnsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _columnsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
        _columnsGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(360) });
        _columnsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _columnsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _columnsGrid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        _contentRoot.Children.Add(_columnsGrid);

        _contentScroll.Content = _contentRoot;
        Grid.SetRow(_contentScroll, 2);
        Children.Add(_contentScroll);
    }

    private StackPanel BuildSelectorBox(TextBlock label, ComboBox combo)
    {
        label.Style = ResStyle("TechLabelStyle");
        combo.HorizontalAlignment = HorizontalAlignment.Stretch;
        combo.MinHeight = 44;
        combo.CornerRadius = new CornerRadius(10);
        combo.DisplayMemberPath = nameof(CandidateOption.Label);

        var stack = new StackPanel { Spacing = 6 };
        stack.Children.Add(label);
        stack.Children.Add(combo);
        return stack;
    }

    public async Task LoadAsync(
        IReadOnlyList<EngineHistoryEntry> entries,
        string? preferredGameId,
        Func<string?, string?, string?> resolveGameName)
    {
        LocalizeStatic();
        _entries = entries;
        var candidates = HistoryFilterLogic.CollectComparableCandidates(entries);
        var culture = LocalizationService.Instance.EffectiveCulture;

        _candidates = candidates.Select(e =>
        {
            var game = SessionHistoryStore.IsGeneralId(e.GameId)
                ? Strings.Tr("Conexão geral")
                : (resolveGameName(e.GameId, e.GameTitle) ?? e.GameTitle ?? e.GameId ?? Strings.Tr("Conexão geral"));
            var region = !string.IsNullOrWhiteSpace(e.RegionLabel)
                ? e.RegionLabel!
                : RegionCatalog.Label(e.RegionId);
            var when = e.CapturedAtEpochMs is { } ms && ms > 0
                ? DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("dd/MM HH:mm", culture)
                : "—";
            var ping = e.PingMs is { } p ? $"{p.ToString("0", culture)} ms" : "—";
            return new CandidateOption(e.SessionId, $"{game} · {region} · {when} · {ping}");
        }).ToArray();

        _suppressSelection = true;
        _selectA.ItemsSource = _candidates;
        _selectB.ItemsSource = _candidates;

        if (_candidates.Count < 2)
        {
            _selectA.IsEnabled = false;
            _selectB.IsEnabled = false;
            _suppressSelection = false;
            ShowError(
                Strings.Tr("Poucas medições para comparar"),
                Strings.Tr("Você precisa de pelo menos 2 testes válidos no histórico."),
                showRetry: false);
            return;
        }

        _selectA.IsEnabled = true;
        _selectB.IsEnabled = true;
        var pair = HistoryFilterLogic.PickDefaultComparisonPair(entries, preferredGameId);
        var idxA = pair is { } pPair
            ? FindCandidateIndex(pPair.SessionIdA, fallback: 1)
            : 1;
        var idxB = pair is { } pPairB
            ? FindCandidateIndex(pPairB.SessionIdB, fallback: 0)
            : 0;
        if (idxA == idxB && _candidates.Count >= 2)
        {
            idxA = 1;
            idxB = 0;
        }

        _selectA.SelectedIndex = idxA;
        LimitSecondSelector(_candidates[idxB].SessionId);
        _suppressSelection = false;

        await TriggerSelectedComparisonAsync();
    }

    /// <summary>O segundo seletor só oferece testes compatíveis com o primeiro.</summary>
    private void LimitSecondSelector(string? preferredSessionId)
    {
        if (_selectA.SelectedItem is not CandidateOption first) return;
        var ids = HistoryFilterLogic.CompatibleWith(_entries, first.SessionId).Select(e => e.SessionId).ToHashSet(StringComparer.Ordinal);
        var options = _candidates.Where(c => ids.Contains(c.SessionId)).ToArray();
        _selectB.ItemsSource = options;
        _selectB.SelectedIndex = options.Length == 0
            ? -1
            : Math.Max(0, Array.FindIndex(options, c => string.Equals(c.SessionId, preferredSessionId, StringComparison.Ordinal)));
        if (options.Length == 0)
        {
            ++_compareTicket;
            _loadingPanel.Visibility = Visibility.Collapsed;
            _columnsGrid.Visibility = Visibility.Collapsed;
            ShowError(
                Strings.Tr("Poucas medições para comparar"),
                Strings.Tr("Faça dois testes do mesmo jogo, no mesmo servidor e na mesma rede."),
                showRetry: false);
        }
    }

    private int FindCandidateIndex(string sessionId, int fallback)
    {
        for (var i = 0; i < _candidates.Count; i++)
        {
            if (string.Equals(_candidates[i].SessionId, sessionId, StringComparison.Ordinal))
            {
                return i;
            }
        }
        return Math.Clamp(fallback, 0, Math.Max(0, _candidates.Count - 1));
    }

    private async Task TriggerSelectedComparisonAsync()
    {
        if (_selectA.SelectedItem is not CandidateOption a || _selectB.SelectedItem is not CandidateOption b)
        {
            return;
        }

        if (string.Equals(a.SessionId, b.SessionId, StringComparison.Ordinal))
        {
            ShowError(
                Strings.Tr("Escolha dois testes diferentes"),
                Strings.Tr("Selecione uma medição diferente em cada campo para comparar."),
                showRetry: false);
            return;
        }

        await RunCompareAsync(a.SessionId, b.SessionId);
    }

    private async Task RunCompareAsync(string sessionIdA, string sessionIdB)
    {
        var ticket = ++_compareTicket;
        _lastSessionIdA = sessionIdA;
        _lastSessionIdB = sessionIdB;

        _loadingPanel.Visibility = Visibility.Visible;
        _errorCard.Visibility = Visibility.Collapsed;
        _columnsGrid.Visibility = Visibility.Collapsed;

        try
        {
            var result = await WinUiEngineComposition.Client.CompareHistoryAsync(sessionIdA, sessionIdB);
            if (ticket != _compareTicket) return;

            var model = HistoryCompareLogic.Build(result);
            RenderComparison(model);
        }
        catch (OperationCanceledException)
        {
            // Ignora troca de seleção.
        }
        catch (Exception ex)
        {
            if (ticket != _compareTicket) return;
            ShowError(
                Strings.Tr("Não foi possível comparar agora"),
                EngineErrorFormatter.Format(ex, "O serviço local de medição não respondeu. Tente de novo."),
                showRetry: true);
        }
        finally
        {
            if (ticket == _compareTicket)
            {
                _loadingPanel.Visibility = Visibility.Collapsed;
            }
        }
    }

    private void LocalizeStatic()
    {
        _titleText.Text = Strings.Tr("COMPARAR TESTES").ToUpper(CultureInfo.CurrentCulture);
        _subtitleText.Text = string.Empty;
        _labelA.Text = Strings.Tr("PRIMEIRO TESTE").ToUpper(CultureInfo.CurrentCulture);
        _labelB.Text = Strings.Tr("SEGUNDO TESTE").ToUpper(CultureInfo.CurrentCulture);
        _loadingText.Text = Strings.Tr("Comparando medições…");
        _retryBtn.Content = Strings.Tr("Tentar de novo");

        AutomationProperties.SetName(_backBtn, Strings.Tr("Voltar ao histórico"));
        ToolTipService.SetToolTip(_backBtn, Strings.Tr("Voltar ao histórico"));
        AutomationProperties.SetName(_selectA, Strings.Tr("Primeiro teste para comparar"));
        AutomationProperties.SetName(_selectB, Strings.Tr("Segundo teste para comparar"));
    }

    private void ShowError(string title, string description, bool showRetry)
    {
        _loadingPanel.Visibility = Visibility.Collapsed;
        _columnsGrid.Visibility = Visibility.Collapsed;
        _errorTitle.Text = title;
        _errorDesc.Text = description;
        _retryBtn.Visibility = showRetry ? Visibility.Visible : Visibility.Collapsed;
        _errorCard.Visibility = Visibility.Visible;
    }

    private void RenderComparison(HistoryComparePresentation model)
    {
        _subtitleText.Text = model.Subtitle;
        _errorCard.Visibility = Visibility.Collapsed;
        _columnsGrid.Children.Clear();

        var colA = BuildEntryCard(model.EntryA);
        var colB = BuildEntryCard(model.EntryB);
        var colDelta = BuildDeltaCard(model);

        _columnsGrid.Children.Add(colA);
        _columnsGrid.Children.Add(colB);
        _columnsGrid.Children.Add(colDelta);

        _columnsGrid.Visibility = Visibility.Visible;
        UpdateResponsive(ActualWidth);
    }

    private FrameworkElement BuildEntryCard(HistoryCompareColumnModel col)
    {
        var surfaceBrush = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));
        var toneColor = Verdicts.ColorOf(col.Tone);

        var stack = new StackPanel { Spacing = 14 };
        stack.Children.Add(new TextBlock
        {
            Text = col.TimestampLabel.ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });

        stack.Children.Add(new TextBlock
        {
            Text = $"{col.GameTitle} · {col.RegionLabel}",
            FontSize = 13,
            Foreground = secBrush,
            TextTrimming = TextTrimming.CharacterEllipsis,
        });

        var verdictRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center,
        };
        verdictRow.Children.Add(Verdicts.Marker(col.Tone, 8));
        verdictRow.Children.Add(new TextBlock
        {
            Text = col.VerdictHeadline,
            FontFamily = ResFont("HeadingBoldFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 16,
            Foreground = new SolidColorBrush(toneColor),
            TextWrapping = TextWrapping.Wrap,
        });
        stack.Children.Add(verdictRow);

        stack.Children.Add(BuildMetricItem(col.PingText, "ms", Strings.Tr("Ping"), priBrush, secBrush));
        stack.Children.Add(BuildMetricItem(col.JitterText, "ms", Strings.Tr("Jitter"), priBrush, secBrush));
        stack.Children.Add(BuildMetricItem(col.LossText, "%", Strings.Tr("Perda"), priBrush, secBrush));
        stack.Children.Add(BuildMetricItem(col.LoadDeltaText, "ms", Strings.Tr("Rede ocupada"), priBrush, secBrush));

        return new Border
        {
            Background = surfaceBrush,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(20),
            Child = stack,
        };
    }

    private FrameworkElement BuildMetricItem(
        string value,
        string unit,
        string label,
        Brush priBrush,
        Brush secBrush)
    {
        var stack = new StackPanel { Spacing = 2 };
        var valueRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
        valueRow.Children.Add(new TextBlock
        {
            Text = value,
            FontFamily = ResFont("MetricFont"),
            FontSize = 34,
            LineHeight = 36,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = priBrush,
        });
        if (!string.Equals(value, "—", StringComparison.Ordinal))
        {
            valueRow.Children.Add(new TextBlock
            {
                Text = unit,
                FontFamily = ResFont("MetricFont"),
                FontSize = 16,
                Foreground = secBrush,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 4),
            });
        }
        stack.Children.Add(valueRow);
        stack.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 13,
            Foreground = secBrush,
        });
        return stack;
    }

    private FrameworkElement BuildDeltaCard(HistoryComparePresentation model)
    {
        var surfaceBrush = ResBrush("SurfaceBrush", Color.FromArgb(255, 0x15, 0x18, 0x1E));
        var priBrush = ResBrush("TextPrimaryBrush", Colors.White);
        var secBrush = ResBrush("TextSecondaryBrush", Color.FromArgb(255, 0x9A, 0xA3, 0xB5));
        var amberColor = Verdicts.ColorOf(VerdictTone.Warn);

        var stack = new StackPanel { Spacing = 14 };
        stack.Children.Add(new TextBlock
        {
            Text = Strings.Tr("O QUE MUDOU").ToUpper(CultureInfo.CurrentCulture),
            Style = ResStyle("TechLabelStyle"),
        });

        stack.Children.Add(new TextBlock
        {
            Text = string.IsNullOrWhiteSpace(model.SummaryText)
                ? (model.IncompatibilityReason ?? Strings.Tr("Medições de contextos diferentes"))
                : model.SummaryText,
            FontFamily = ResFont("HeadingBoldFont"),
            FontWeight = FontWeights.Normal,
            FontSize = 26,
            LineHeight = 30,
            LineStackingStrategy = LineStackingStrategy.BlockLineHeight,
            Foreground = priBrush,
            TextWrapping = TextWrapping.Wrap,
        });

        if (!model.Comparable && !string.IsNullOrWhiteSpace(model.IncompatibilityReason))
        {
            var warnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
            warnRow.Children.Add(Verdicts.Marker(VerdictTone.Warn, 8));
            warnRow.Children.Add(new TextBlock
            {
                Text = model.IncompatibilityReason!,
                FontSize = 14,
                Foreground = new SolidColorBrush(amberColor),
                TextWrapping = TextWrapping.Wrap,
            });
            stack.Children.Add(warnRow);
        }

        if (model.Deltas.Count > 0)
        {
            var deltasStack = new StackPanel { Spacing = 10 };
            foreach (var delta in model.Deltas)
            {
                var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
                row.Children.Add(Verdicts.Marker(delta.Tone, 8));
                row.Children.Add(new TextBlock
                {
                    Text = delta.Label,
                    FontSize = 14,
                    Foreground = priBrush,
                    TextWrapping = TextWrapping.Wrap,
                });
                deltasStack.Children.Add(row);
            }
            stack.Children.Add(deltasStack);
        }

        stack.Children.Add(new TextBlock
        {
            Text = model.Footnote,
            FontSize = 13,
            Foreground = secBrush,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(0, 8, 0, 0),
        });

        return new Border
        {
            Background = surfaceBrush,
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(20),
            Child = stack,
        };
    }

    private void UpdateResponsive(double width)
    {
        if (width <= 0) return;

        var narrowSelectors = width < 820;
        _selectorGrid.ColumnSpacing = narrowSelectors ? 0 : 12;
        if (_selectorGrid.Children.Count >= 2)
        {
            if (narrowSelectors)
            {
                _selectorGrid.ColumnDefinitions[1].Width = new GridLength(0);
                Grid.SetColumn((FrameworkElement)_selectorGrid.Children[0], 0);
                Grid.SetRow((FrameworkElement)_selectorGrid.Children[0], 0);
                Grid.SetColumn((FrameworkElement)_selectorGrid.Children[1], 0);
                Grid.SetRow((FrameworkElement)_selectorGrid.Children[1], 1);
            }
            else
            {
                _selectorGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
                Grid.SetColumn((FrameworkElement)_selectorGrid.Children[0], 0);
                Grid.SetRow((FrameworkElement)_selectorGrid.Children[0], 0);
                Grid.SetColumn((FrameworkElement)_selectorGrid.Children[1], 1);
                Grid.SetRow((FrameworkElement)_selectorGrid.Children[1], 0);
            }
        }

        if (_columnsGrid.Children.Count < 3) return;
        var stacked = width < 980;
        _columnsGrid.ColumnSpacing = stacked ? 0 : 20;
        if (stacked)
        {
            _columnsGrid.ColumnDefinitions[1].Width = new GridLength(0);
            _columnsGrid.ColumnDefinitions[2].Width = new GridLength(0);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[0], 0);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[0], 0);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[1], 0);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[1], 1);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[2], 0);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[2], 2);
        }
        else
        {
            _columnsGrid.ColumnDefinitions[1].Width = new GridLength(1, GridUnitType.Star);
            _columnsGrid.ColumnDefinitions[2].Width = new GridLength(width < 1160 ? 310 : 360);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[0], 0);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[0], 0);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[1], 1);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[1], 0);
            Grid.SetColumn((FrameworkElement)_columnsGrid.Children[2], 2);
            Grid.SetRow((FrameworkElement)_columnsGrid.Children[2], 0);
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
