using System.Runtime.CompilerServices;
using System.Text.RegularExpressions;
using Xunit;

namespace LagCheck.WinUI.Tests;

public class FrameNavigationPagesTests
{
    // Página aberta por Frame.Navigate sem .xaml fecha o app sem passar por nenhum catch.
    [Fact]
    public void Every_page_opened_by_frame_navigation_has_xaml()
    {
        var app = Path.GetFullPath(Path.Combine(Path.GetDirectoryName(ThisFile())!, "..", "LagCheck.WinUI"));
        var shell = File.ReadAllText(Path.Combine(app, "ShellPage.xaml.cs"));
        var pages = Regex.Matches(shell, @"(?:NavigateFrame\(typeof\(|NavigationRoute\.\w+ => typeof\()(\w+Page)\)")
            .Select(m => m.Groups[1].Value)
            .Distinct()
            .ToArray();

        Assert.Contains("DuelPage", pages);
        var missing = pages.Where(page =>
            !Directory.EnumerateFiles(app, $"{page}.xaml", SearchOption.AllDirectories).Any());
        Assert.Empty(missing);
    }

    private static string ThisFile([CallerFilePath] string path = "") => path;
}
