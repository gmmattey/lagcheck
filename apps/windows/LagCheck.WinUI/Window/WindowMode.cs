namespace LagCheck.WinUI.Windowing;

using System;
using System.Runtime.InteropServices;
using Microsoft.UI.Windowing;
using Windows.Graphics;

public static class WindowMode
{
    private const int SW_RESTORE = 9;

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool SetForegroundWindow(nint hWnd);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool ShowWindow(nint hWnd, int nCmdShow);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool IsIconic(nint hWnd);

    private static readonly WindowPrefsStore _prefsStore = new();
    private static Microsoft.UI.Xaml.Window? _window;
    private static AppWindow? _appWindow;
    private static RectInt32? _savedBounds;
    private static bool _lastFullScreen;

    public static bool IsFullScreen
    {
        get
        {
            try
            {
                return _appWindow?.Presenter?.Kind == AppWindowPresenterKind.FullScreen;
            }
            catch
            {
                return false;
            }
        }
    }

    public static bool StartFullScreen
    {
        get
        {
            try
            {
                return _prefsStore.Load().StartFullScreen;
            }
            catch
            {
                return false;
            }
        }
        set
        {
            try
            {
                var prefs = _prefsStore.Load();
                if (prefs.StartFullScreen != value)
                {
                    prefs.StartFullScreen = value;
                    _prefsStore.Save(prefs);
                }
            }
            catch
            {
                // Tolerante a erro
            }
        }
    }

    public static bool MinimizeToTrayOnClose
    {
        get
        {
            try
            {
                return _prefsStore.Load().MinimizeToTrayOnClose;
            }
            catch
            {
                return false;
            }
        }
        set
        {
            try
            {
                var prefs = _prefsStore.Load();
                if (prefs.MinimizeToTrayOnClose != value)
                {
                    prefs.MinimizeToTrayOnClose = value;
                    _prefsStore.Save(prefs);
                }
            }
            catch
            {
                // Tolerante a erro
            }
        }
    }

    public static void HideToTray()
    {
        try
        {
            _appWindow?.Hide();
        }
        catch
        {
            // Ignora falha ao ocultar janela.
        }
    }

    public static void RestoreFromTray()
    {
        try
        {
            _appWindow?.Show();
            if (_window is not null)
            {
                var hwnd = WinRT.Interop.WindowNative.GetWindowHandle(_window);
                if (hwnd != nint.Zero)
                {
                    if (IsIconic(hwnd))
                    {
                        ShowWindow(hwnd, SW_RESTORE);
                    }
                    SetForegroundWindow(hwnd);
                }
                _window.Activate();
            }
        }
        catch
        {
            // Ignora falha ao restaurar janela.
        }
    }

    public static event Action? FullScreenChanged;

    public static nint WindowHandle => _window is not null ? WinRT.Interop.WindowNative.GetWindowHandle(_window) : nint.Zero;

    internal static void SetRestoredBounds(RectInt32 bounds)
    {
        if (bounds.Width > 0 && bounds.Height > 0)
        {
            _savedBounds = bounds;
        }
    }

    internal static void Attach(Microsoft.UI.Xaml.Window window)
    {
        _window = window;
        _appWindow = window.AppWindow;
        if (_appWindow is not null)
        {
            try
            {
                var pos = _appWindow.Position;
                var size = _appWindow.Size;
                if (size.Width > 0 && size.Height > 0)
                {
                    _savedBounds = new RectInt32(pos.X, pos.Y, size.Width, size.Height);
                }
                else
                {
                    _savedBounds = new RectInt32(80, 60, 1600, 940);
                }
                _lastFullScreen = _appWindow.Presenter?.Kind == AppWindowPresenterKind.FullScreen;
            }
            catch
            {
                _savedBounds = new RectInt32(80, 60, 1600, 940);
            }

            _appWindow.Changed -= OnAppWindowChanged;
            _appWindow.Changed += OnAppWindowChanged;
        }
    }

    private static void OnAppWindowChanged(AppWindow sender, AppWindowChangedEventArgs args)
    {
        try
        {
            var isFs = sender.Presenter?.Kind == AppWindowPresenterKind.FullScreen;
            if (isFs != _lastFullScreen)
            {
                _lastFullScreen = isFs;
                FullScreenChanged?.Invoke();
            }
        }
        catch
        {
            // Proteção contra falhas no evento de mudança
        }
    }

    public static void SetFullScreen(bool on)
    {
        if (_appWindow is null) return;
        try
        {
            if (on)
            {
                if (_appWindow.Presenter?.Kind != AppWindowPresenterKind.FullScreen)
                {
                    var pos = _appWindow.Position;
                    var size = _appWindow.Size;
                    if (size.Width > 0 && size.Height > 0)
                    {
                        _savedBounds = new RectInt32(pos.X, pos.Y, size.Width, size.Height);
                    }
                    _appWindow.SetPresenter(AppWindowPresenterKind.FullScreen);
                }
            }
            else
            {
                if (_appWindow.Presenter?.Kind == AppWindowPresenterKind.FullScreen)
                {
                    _appWindow.SetPresenter(AppWindowPresenterKind.Overlapped);
                    if (_savedBounds is { Width: > 0, Height: > 0 } bounds)
                    {
                        _appWindow.MoveAndResize(bounds);
                    }
                }
            }

            var currentFs = _appWindow.Presenter?.Kind == AppWindowPresenterKind.FullScreen;
            if (currentFs != _lastFullScreen)
            {
                _lastFullScreen = currentFs;
                FullScreenChanged?.Invoke();
            }
        }
        catch
        {
            // Tudo em try/catch
        }
    }
}
