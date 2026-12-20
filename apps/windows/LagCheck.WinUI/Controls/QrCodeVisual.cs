using System;
using LagCheck.WinUI.Diagnostic;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Shapes;
using Windows.Foundation;
using Windows.UI;
using Path = Microsoft.UI.Xaml.Shapes.Path;

namespace LagCheck.WinUI.Controls;

/// <summary>
/// Renderiza localmente a matriz QR emitida pelo motor Kotlin (ZXing), sem uso de rede.
/// </summary>
public sealed class QrCodeVisual : UserControl
{
    private readonly Border _frame = new();
    private readonly Viewbox _box = new() { Stretch = Stretch.Uniform };
    private readonly Canvas _canvas = new();
    private readonly Path _path = new();
    private QrMatrix? _matrix;
    private double _moduleAreaSize = 120;

    public QrCodeVisual()
    {
        _frame.Background = new SolidColorBrush(Color.FromArgb(255, 0xF4, 0xF5, 0xF7));
        _frame.CornerRadius = new CornerRadius(10);
        _frame.Padding = new Thickness(8);

        _path.Fill = new SolidColorBrush(Color.FromArgb(255, 0x0B, 0x0D, 0x10));
        _canvas.Children.Add(_path);
        _box.Child = _canvas;
        _box.Width = _moduleAreaSize;
        _box.Height = _moduleAreaSize;

        _frame.Child = _box;
        Content = _frame;
        IsTabStop = false;
    }

    public QrMatrix? Matrix => _matrix;

    public double ModuleAreaSize
    {
        get => _moduleAreaSize;
        set
        {
            _moduleAreaSize = Math.Max(40, value);
            _box.Width = _moduleAreaSize;
            _box.Height = _moduleAreaSize;
        }
    }

    public Thickness QuietZonePadding
    {
        get => _frame.Padding;
        set => _frame.Padding = value;
    }

    public CornerRadius FrameCornerRadius
    {
        get => _frame.CornerRadius;
        set => _frame.CornerRadius = value;
    }

    public void SetMatrix(QrMatrix? matrix)
    {
        _matrix = matrix;
        if (matrix is null || !matrix.IsValid)
        {
            _path.Data = null;
            return;
        }

        var size = matrix.Size;
        _canvas.Width = size;
        _canvas.Height = size;

        var geometry = new PathGeometry { FillRule = FillRule.Nonzero };
        for (var y = 0; y < size; y++)
        {
            var row = matrix.Rows[y];
            var x = 0;
            while (x < size)
            {
                if (row[x] != '1')
                {
                    x++;
                    continue;
                }

                var start = x;
                while (x < size && row[x] == '1')
                {
                    x++;
                }

                var figure = new PathFigure
                {
                    StartPoint = new Point(start, y),
                    IsClosed = true,
                    IsFilled = true,
                };
                figure.Segments.Add(new LineSegment { Point = new Point(x, y) });
                figure.Segments.Add(new LineSegment { Point = new Point(x, y + 1) });
                figure.Segments.Add(new LineSegment { Point = new Point(start, y + 1) });
                geometry.Figures.Add(figure);
            }
        }

        _path.Data = geometry;
    }
}
