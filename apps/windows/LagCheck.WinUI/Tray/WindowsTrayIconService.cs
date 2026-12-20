using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using LagCheck.WinUI.Diagnostic;

namespace LagCheck.WinUI.Tray;

/// <summary>
/// Ícone da bandeja via P/Invoke puro (<c>Shell_NotifyIconW</c>), sem pacotes NuGet externos.
/// Exibe o último veredito no ícone e tooltip e oferece menu (Abrir, Acesso Rápido, Sair).
/// </summary>
public sealed class WindowsTrayIconService : IDisposable
{
    private const uint WM_USER = 0x0400;
    private const uint WM_TRAYICON = WM_USER + 42;
    private const uint WM_NULL = 0x0000;
    private const uint WM_CONTEXTMENU = 0x007B;
    private const uint WM_LBUTTONUP = 0x0202;
    private const uint WM_LBUTTONDBLCLK = 0x0203;
    private const uint WM_RBUTTONUP = 0x0205;

    private const uint NIM_ADD = 0x00000000;
    private const uint NIM_MODIFY = 0x00000001;
    private const uint NIM_DELETE = 0x00000002;

    private const uint NIF_MESSAGE = 0x00000001;
    private const uint NIF_ICON = 0x00000002;
    private const uint NIF_TIP = 0x00000004;

    private const uint IMAGE_ICON = 1;
    private const uint LR_LOADFROMFILE = 0x00000010;
    private const uint DI_NORMAL = 0x0003;

    private const uint MF_STRING = 0x00000000;
    private const uint MF_GRAYED = 0x00000001;
    private const uint MF_SEPARATOR = 0x00000800;

    private const uint TPM_RIGHTBUTTON = 0x0002;
    private const uint TPM_RETURNCMD = 0x0100;
    private const uint TPM_NONOTIFY = 0x0080;

    private readonly string _className = "LagCheckTrayWindow_" + Guid.NewGuid().ToString("N");
    private readonly WndProcDelegate _wndProcDelegate;
    private nint _hInstance;
    private nint _hwnd;
    private nint _baseIcon;
    private nint _currentIcon;
    private uint _taskbarCreatedMessage;
    private bool _iconAdded;
    private bool _disposed;

    private TrayStatusModel _status = TrayStatusBuilder.BuildStatus(null, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
    private QuickAccessList? _quickAccess;
    private TrayVerdictKind? _renderedBadgeKind;

    public event Action? OpenRequested;
    public event Action<string?, string?>? QuickTestRequested;
    public event Action? ExitRequested;

    public bool IsAvailable => !_disposed && _hwnd != nint.Zero && _iconAdded;

    public WindowsTrayIconService()
    {
        _wndProcDelegate = WindowProc;
    }

    public void Initialize()
    {
        if (_disposed || _hwnd != nint.Zero) return;

        _taskbarCreatedMessage = RegisterWindowMessageW("TaskbarCreated");
        _hInstance = GetModuleHandleW(null);
        var wc = new WNDCLASSEXW
        {
            cbSize = (uint)Marshal.SizeOf<WNDCLASSEXW>(),
            lpfnWndProc = Marshal.GetFunctionPointerForDelegate(_wndProcDelegate),
            hInstance = _hInstance,
            lpszClassName = _className,
        };

        if (RegisterClassExW(ref wc) == 0)
        {
            return;
        }

        // Janela invisível de nível superior (sem HWND_MESSAGE) para receber o broadcast "TaskbarCreated".
        _hwnd = CreateWindowExW(
            0,
            _className,
            string.Empty,
            0,
            0, 0, 0, 0,
            nint.Zero,
            nint.Zero,
            _hInstance,
            nint.Zero);

        if (_hwnd == nint.Zero)
        {
            UnregisterClassW(_className, _hInstance);
            return;
        }

        _baseIcon = LoadBaseIcon();
        ApplyTrayIcon(add: true);
    }

    public void UpdateState(TrayStatusModel status, QuickAccessList? quickAccess)
    {
        if (_disposed) return;
        _status = status ?? throw new ArgumentNullException(nameof(status));
        _quickAccess = quickAccess;
        if (_hwnd == nint.Zero) return;
        ApplyTrayIcon(add: !_iconAdded);
    }

    private void ApplyTrayIcon(bool add)
    {
        if (_hwnd == nint.Zero) return;

        var needsNewIcon = !_iconAdded || _renderedBadgeKind != _status.VerdictKind || _currentIcon == nint.Zero;
        if (needsNewIcon)
        {
            var previousCustom = _currentIcon != nint.Zero && _currentIcon != _baseIcon ? _currentIcon : nint.Zero;
            var badgeArgb = TrayStatusBuilder.BadgeColorArgb(_status.VerdictKind);
            _currentIcon = CreateIconWithBadge(_baseIcon, badgeArgb, _status.VerdictKind);
            _renderedBadgeKind = _status.VerdictKind;

            if (previousCustom != nint.Zero)
            {
                DestroyIcon(previousCustom);
            }
        }

        var nid = new NOTIFYICONDATAW
        {
            cbSize = (uint)Marshal.SizeOf<NOTIFYICONDATAW>(),
            hWnd = _hwnd,
            uID = 1,
            uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP,
            uCallbackMessage = WM_TRAYICON,
            hIcon = _currentIcon,
            szTip = TrayStatusBuilder.TruncateTooltip(_status.TooltipText),
            szInfo = string.Empty,
            szInfoTitle = string.Empty,
        };

        var ok = Shell_NotifyIconW(add ? NIM_ADD : NIM_MODIFY, ref nid);
        if (add)
        {
            _iconAdded = ok;
        }
        else if (!ok)
        {
            _iconAdded = Shell_NotifyIconW(NIM_ADD, ref nid);
        }
    }

    private nint WindowProc(nint hWnd, uint msg, nint wParam, nint lParam)
    {
        if (_taskbarCreatedMessage != 0 && msg == _taskbarCreatedMessage && !_disposed)
        {
            _iconAdded = false;
            ApplyTrayIcon(add: true);
            return nint.Zero;
        }

        if (msg == WM_TRAYICON && !_disposed)
        {
            var mouseMsg = (uint)(lParam.ToInt64() & 0xFFFF);
            if (mouseMsg is WM_LBUTTONUP or WM_LBUTTONDBLCLK)
            {
                OpenRequested?.Invoke();
                return nint.Zero;
            }
            if (mouseMsg is WM_RBUTTONUP or WM_CONTEXTMENU)
            {
                ShowContextMenu();
                return nint.Zero;
            }
        }

        return DefWindowProcW(hWnd, msg, wParam, lParam);
    }

    private void ShowContextMenu()
    {
        if (_hwnd == nint.Zero || _disposed) return;

        var items = TrayStatusBuilder.BuildMenuItems(_status, _quickAccess);
        var hMenu = CreatePopupMenu();
        if (hMenu == nint.Zero) return;

        try
        {
            var actionsById = new Dictionary<uint, TrayMenuAction>();
            foreach (var item in items)
            {
                if (item.IsSeparator)
                {
                    AppendMenuW(hMenu, MF_SEPARATOR, 0, null);
                }
                else
                {
                    var flags = MF_STRING | (item.IsEnabled ? 0u : MF_GRAYED);
                    AppendMenuW(hMenu, flags, item.CommandId, item.Label);
                    if (item.IsEnabled && item.CommandId != 0)
                    {
                        actionsById[item.CommandId] = item;
                    }
                }
            }

            if (!GetCursorPos(out var pt)) return;
            SetForegroundWindow(_hwnd);
            var selected = TrackPopupMenuEx(
                hMenu,
                TPM_RIGHTBUTTON | TPM_RETURNCMD | TPM_NONOTIFY,
                pt.X,
                pt.Y,
                _hwnd,
                nint.Zero);
            PostMessageW(_hwnd, WM_NULL, nint.Zero, nint.Zero);

            if (selected > 0 && actionsById.TryGetValue((uint)selected, out var action))
            {
                switch (action.Kind)
                {
                    case TrayMenuActionKind.OpenApp:
                        OpenRequested?.Invoke();
                        break;
                    case TrayMenuActionKind.QuickTest:
                        QuickTestRequested?.Invoke(action.GameId, action.GameTitle);
                        break;
                    case TrayMenuActionKind.GeneralTest:
                        QuickTestRequested?.Invoke(null, null);
                        break;
                    case TrayMenuActionKind.Exit:
                        ExitRequested?.Invoke();
                        break;
                }
            }
        }
        finally
        {
            DestroyMenu(hMenu);
        }
    }

    private static nint LoadBaseIcon()
    {
        try
        {
            var iconPath = Path.Combine(AppContext.BaseDirectory, "Assets", "lagcheck.ico");
            if (File.Exists(iconPath))
            {
                var hIcon = LoadImageW(nint.Zero, iconPath, IMAGE_ICON, 32, 32, LR_LOADFROMFILE);
                if (hIcon != nint.Zero) return hIcon;
            }
        }
        catch
        {
            // Usa ícone de fallback gerado em memória.
        }
        return CreateFallbackIcon();
    }

    private static nint CreateFallbackIcon()
    {
        var pixels = new int[32 * 32];
        const int bg = unchecked((int)0xFF7C3AED);
        const int fg = unchecked((int)0xFFFFFFFF);
        for (var y = 0; y < 32; y++)
        {
            for (var x = 0; x < 32; x++)
            {
                var dx = Math.Max(0, Math.Max(2 - x, x - 29));
                var dy = Math.Max(0, Math.Max(2 - y, y - 29));
                if (dx * dx + dy * dy <= 16)
                {
                    pixels[y * 32 + x] = bg;
                }
            }
        }
        // Traço "L" simples caso lagcheck.ico não esteja no diretório.
        for (var y = 8; y < 24; y++)
        {
            for (var x = 10; x < 14; x++) pixels[y * 32 + x] = fg;
        }
        for (var y = 20; y < 24; y++)
        {
            for (var x = 10; x < 22; x++) pixels[y * 32 + x] = fg;
        }
        return CreateIconFromPixels(pixels);
    }

    private static nint CreateIconWithBadge(nint baseIcon, uint? badgeArgb, TrayVerdictKind kind)
    {
        if (badgeArgb is null)
        {
            return baseIcon;
        }

        const int size = 32;
        var bmi = new BITMAPINFOHEADER
        {
            biSize = (uint)Marshal.SizeOf<BITMAPINFOHEADER>(),
            biWidth = size,
            biHeight = -size,
            biPlanes = 1,
            biBitCount = 32,
            biCompression = 0,
        };

        var hbmColor = CreateDIBSection(nint.Zero, ref bmi, 0, out var bits, nint.Zero, 0);
        if (hbmColor == nint.Zero || bits == nint.Zero)
        {
            return baseIcon;
        }

        var hbmMask = nint.Zero;
        try
        {
            var pixels = new int[size * size];
            Marshal.Copy(pixels, 0, bits, pixels.Length);

            var hdc = CreateCompatibleDC(nint.Zero);
            if (hdc != nint.Zero)
            {
                var old = SelectObject(hdc, hbmColor);
                try
                {
                    DrawIconEx(hdc, 0, 0, baseIcon, size, size, 0, nint.Zero, DI_NORMAL);
                }
                finally
                {
                    SelectObject(hdc, old);
                    DeleteDC(hdc);
                }
            }

            Marshal.Copy(bits, pixels, 0, pixels.Length);

            // Forma e cor do veredito (círculo = pronto, quadrado = atenção, losango = evitar) com anel escuro de contraste.
            const double cx = 23.5;
            const double cy = 24.0;
            const int borderColor = unchecked((int)0xFF0B0D10);
            var dotColor = unchecked((int)badgeArgb.Value);
            for (var y = 15; y < size; y++)
            {
                for (var x = 15; x < size; x++)
                {
                    var dx = x - cx;
                    var dy = y - cy;
                    var adx = Math.Abs(dx);
                    var ady = Math.Abs(dy);

                    bool insideFill;
                    bool insideBorder;
                    switch (kind)
                    {
                        case TrayVerdictKind.Caution:
                            insideFill = Math.Max(adx, ady) <= 4.3;
                            insideBorder = Math.Max(adx, ady) <= 6.3;
                            break;
                        case TrayVerdictKind.NotReady:
                            insideFill = (adx + ady) <= 5.5;
                            insideBorder = (adx + ady) <= 7.5;
                            break;
                        default:
                            var d2 = dx * dx + dy * dy;
                            insideFill = d2 <= 5.0 * 5.0;
                            insideBorder = d2 <= 7.0 * 7.0;
                            break;
                    }

                    if (insideFill)
                    {
                        pixels[y * size + x] = dotColor;
                    }
                    else if (insideBorder)
                    {
                        pixels[y * size + x] = borderColor;
                    }
                }
            }

            Marshal.Copy(pixels, 0, bits, pixels.Length);
            hbmMask = CreateBitmap(size, size, 1, 1, new byte[size * 4]);
            if (hbmMask == nint.Zero) return baseIcon;

            var ii = new ICONINFO
            {
                fIcon = true,
                xHotspot = 0,
                yHotspot = 0,
                hbmMask = hbmMask,
                hbmColor = hbmColor,
            };
            var created = CreateIconIndirect(ref ii);
            return created != nint.Zero ? created : baseIcon;
        }
        finally
        {
            if (hbmMask != nint.Zero) DeleteObject(hbmMask);
            DeleteObject(hbmColor);
        }
    }

    private static nint CreateIconFromPixels(int[] pixels)
    {
        const int size = 32;
        var bmi = new BITMAPINFOHEADER
        {
            biSize = (uint)Marshal.SizeOf<BITMAPINFOHEADER>(),
            biWidth = size,
            biHeight = -size,
            biPlanes = 1,
            biBitCount = 32,
            biCompression = 0,
        };
        var hbmColor = CreateDIBSection(nint.Zero, ref bmi, 0, out var bits, nint.Zero, 0);
        if (hbmColor == nint.Zero || bits == nint.Zero) return nint.Zero;

        var hbmMask = nint.Zero;
        try
        {
            Marshal.Copy(pixels, 0, bits, pixels.Length);
            hbmMask = CreateBitmap(size, size, 1, 1, new byte[size * 4]);
            if (hbmMask == nint.Zero) return nint.Zero;

            var ii = new ICONINFO
            {
                fIcon = true,
                xHotspot = 0,
                yHotspot = 0,
                hbmMask = hbmMask,
                hbmColor = hbmColor,
            };
            return CreateIconIndirect(ref ii);
        }
        finally
        {
            if (hbmMask != nint.Zero) DeleteObject(hbmMask);
            DeleteObject(hbmColor);
        }
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;

        if (_iconAdded && _hwnd != nint.Zero)
        {
            var nid = new NOTIFYICONDATAW
            {
                cbSize = (uint)Marshal.SizeOf<NOTIFYICONDATAW>(),
                hWnd = _hwnd,
                uID = 1,
                szTip = string.Empty,
                szInfo = string.Empty,
                szInfoTitle = string.Empty,
            };
            Shell_NotifyIconW(NIM_DELETE, ref nid);
            _iconAdded = false;
        }

        if (_currentIcon != nint.Zero && _currentIcon != _baseIcon)
        {
            DestroyIcon(_currentIcon);
        }
        _currentIcon = nint.Zero;

        if (_baseIcon != nint.Zero)
        {
            DestroyIcon(_baseIcon);
            _baseIcon = nint.Zero;
        }

        if (_hwnd != nint.Zero)
        {
            DestroyWindow(_hwnd);
            _hwnd = nint.Zero;
        }

        if (_hInstance != nint.Zero)
        {
            UnregisterClassW(_className, _hInstance);
            _hInstance = nint.Zero;
        }
    }

    [UnmanagedFunctionPointer(CallingConvention.Winapi)]
    private delegate nint WndProcDelegate(nint hWnd, uint msg, nint wParam, nint lParam);

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct NOTIFYICONDATAW
    {
        public uint cbSize;
        public nint hWnd;
        public uint uID;
        public uint uFlags;
        public uint uCallbackMessage;
        public nint hIcon;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)]
        public string szTip;
        public uint dwState;
        public uint dwStateMask;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)]
        public string szInfo;
        public uint uTimeoutOrVersion;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 64)]
        public string szInfoTitle;
        public uint dwInfoFlags;
        public Guid guidItem;
        public nint hBalloonIcon;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct WNDCLASSEXW
    {
        public uint cbSize;
        public uint style;
        public nint lpfnWndProc;
        public int cbClsExtra;
        public int cbWndExtra;
        public nint hInstance;
        public nint hIcon;
        public nint hCursor;
        public nint hbrBackground;
        public string? lpszMenuName;
        public string lpszClassName;
        public nint hIconSm;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct POINT
    {
        public int X;
        public int Y;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct BITMAPINFOHEADER
    {
        public uint biSize;
        public int biWidth;
        public int biHeight;
        public ushort biPlanes;
        public ushort biBitCount;
        public uint biCompression;
        public uint biSizeImage;
        public int biXPelsPerMeter;
        public int biYPelsPerMeter;
        public uint biClrUsed;
        public uint biClrImportant;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct ICONINFO
    {
        [MarshalAs(UnmanagedType.Bool)]
        public bool fIcon;
        public int xHotspot;
        public int yHotspot;
        public nint hbmMask;
        public nint hbmColor;
    }

    [DllImport("shell32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool Shell_NotifyIconW(uint dwMessage, ref NOTIFYICONDATAW lpData);

    [DllImport("kernel32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern nint GetModuleHandleW(string? lpModuleName);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern ushort RegisterClassExW(ref WNDCLASSEXW lpwcx);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool UnregisterClassW(string lpClassName, nint hInstance);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern nint CreateWindowExW(
        uint dwExStyle,
        string lpClassName,
        string lpWindowName,
        uint dwStyle,
        int x,
        int y,
        int nWidth,
        int nHeight,
        nint hWndParent,
        nint hMenu,
        nint hInstance,
        nint lpParam);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DestroyWindow(nint hWnd);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern uint RegisterWindowMessageW(string lpString);

    [DllImport("user32.dll", ExactSpelling = true)]
    private static extern nint DefWindowProcW(nint hWnd, uint msg, nint wParam, nint lParam);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    private static extern nint LoadImageW(nint hInst, string name, uint type, int cx, int cy, uint fuLoad);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DestroyIcon(nint hIcon);

    [DllImport("user32.dll", ExactSpelling = true)]
    private static extern nint CreatePopupMenu();

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DestroyMenu(nint hMenu);

    [DllImport("user32.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool AppendMenuW(nint hMenu, uint uFlags, nuint uIDNewItem, string? lpNewItem);

    [DllImport("user32.dll", ExactSpelling = true)]
    private static extern int TrackPopupMenuEx(nint hMenu, uint uFlags, int x, int y, nint hwnd, nint lptpm);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool GetCursorPos(out POINT lpPoint);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool SetForegroundWindow(nint hWnd);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool PostMessageW(nint hWnd, uint msg, nint wParam, nint lParam);

    [DllImport("user32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DrawIconEx(
        nint hdc,
        int xLeft,
        int yTop,
        nint hIcon,
        int cxWidth,
        int cyWidth,
        uint istepIfAniCur,
        nint hbrFlickerFreeDraw,
        uint diFlags);

    [DllImport("user32.dll", ExactSpelling = true)]
    private static extern nint CreateIconIndirect(ref ICONINFO piconinfo);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    private static extern nint CreateCompatibleDC(nint hdc);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DeleteDC(nint hdc);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    private static extern nint CreateDIBSection(
        nint hdc,
        ref BITMAPINFOHEADER pbmi,
        uint usage,
        out nint ppvBits,
        nint hSection,
        uint offset);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    private static extern nint CreateBitmap(int nWidth, int nHeight, uint nPlanes, uint nBitCount, byte[]? lpBits);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    private static extern nint SelectObject(nint hdc, nint h);

    [DllImport("gdi32.dll", ExactSpelling = true)]
    [return: MarshalAs(UnmanagedType.Bool)]
    private static extern bool DeleteObject(nint ho);
}
