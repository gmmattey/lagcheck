using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class LocalizationTests
{
    [Fact]
    public void Saved_engine_headline_follows_the_current_language()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("UNSTABLE CONDITIONS", service.Translate("CONDIÇÕES INSTÁVEIS"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("CONDICIONES INESTABLES", service.Relocalize("UNSTABLE CONDITIONS"));
            Assert.Equal("texto do motor", service.Relocalize("texto do motor"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void All_registered_keys_have_valid_english_and_spanish_translations()
    {
        var service = LocalizationService.Instance;
        Assert.NotEmpty(service.AllKeys);

        foreach (var key in service.AllKeys)
        {
            var entry = service.GetEntry(key);
            Assert.NotNull(entry);

            Assert.False(string.IsNullOrWhiteSpace(entry.Value.En), $"Key '{key}' has empty EN translation");
            Assert.False(string.IsNullOrWhiteSpace(entry.Value.Es), $"Key '{key}' has empty ES translation");

            // Format placeholders check: if key has {0}, both translations must have {0}
            if (key.Contains("{0}"))
            {
                Assert.Contains("{0}", entry.Value.En);
                Assert.Contains("{0}", entry.Value.Es);
            }
        }
    }

    [Fact]
    public void Unknown_keys_fallback_to_the_original_text()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.En;

            var unknown = "Um texto aleatório que não existe na tabela";
            Assert.Equal(unknown, service.Translate(unknown));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Language_switching_translates_canonical_verdicts()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("● PRONTO PARA RANKED", Strings.Tr("● PRONTO PARA RANKED"));
            Assert.Equal("▲ EU EVITARIA RANKED AGORA", Strings.Tr("▲ EU EVITARIA RANKED AGORA"));
            Assert.Equal("— INCONCLUSIVO", Strings.Tr("— INCONCLUSIVO"));

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("● READY FOR RANKED", Strings.Tr("● PRONTO PARA RANKED"));
            Assert.Equal("▲ I'D AVOID RANKED RIGHT NOW", Strings.Tr("▲ EU EVITARIA RANKED AGORA"));
            Assert.Equal("— INCONCLUSIVE", Strings.Tr("— INCONCLUSIVO"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("● LISTO PARA RANKED", Strings.Tr("● PRONTO PARA RANKED"));
            Assert.Equal("▲ EVITARÍA RANKED AHORA", Strings.Tr("▲ EU EVITARIA RANKED AGORA"));
            Assert.Equal("— INCONCLUSO", Strings.Tr("— INCONCLUSIVO"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Completo_key_is_not_overwritten_by_controller_support_translation()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("Complete", Strings.Tr("Completo"));
            Assert.Equal("Full support", Strings.Tr("Suporte completo"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("Completa", Strings.Tr("Completo"));
            Assert.Equal("Total", Strings.Tr("Suporte completo"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Home_launch_cta_is_localized_in_all_supported_languages()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("JOGAR AGORA", Strings.Tr("JOGAR AGORA"));

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("PLAY NOW", Strings.Tr("JOGAR AGORA"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("JUGAR AHORA", Strings.Tr("JOGAR AGORA"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Quick_action_returns_to_portuguese_after_a_language_switch()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("▶ JUGAR AHORA", Strings.Tr("▶ JOGAR AGORA"));

            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("▶ JOGAR AGORA", Strings.Tr("▶ JOGAR AGORA"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Format_string_interpolates_arguments_correctly()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("Conexão · Valorant", Strings.Format("Conexão · {0}", "Valorant"));

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("Connection · Valorant", Strings.Format("Conexão · {0}", "Valorant"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("Conexión · Valorant", Strings.Format("Conexión · {0}", "Valorant"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Theory]
    [InlineData("pt-BR", AppLanguage.PtBr)]
    [InlineData("en-US", AppLanguage.En)]
    [InlineData("en-GB", AppLanguage.En)]
    [InlineData("es-ES", AppLanguage.Es)]
    [InlineData("es-MX", AppLanguage.Es)]
    public void System_language_detection_maps_culture_correctly(string cultureName, AppLanguage expected)
    {
        var prev = CultureInfo.CurrentUICulture;
        try
        {
            CultureInfo.CurrentUICulture = new CultureInfo(cultureName);
            Assert.Equal(expected, LocalizationService.ResolveSystemLanguage());
        }
        finally
        {
            CultureInfo.CurrentUICulture = prev;
        }
    }

    [Fact]
    public void Settings_ps5_categories_and_fullscreen_strings_are_localized_correctly()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("Tela e janela", Strings.Tr("Tela e janela"));
            Assert.Equal("Modo tela cheia", Strings.Tr("Modo tela cheia"));
            Assert.Equal("Abrir em tela cheia", Strings.Tr("Abrir em tela cheia"));
            Assert.Equal("Ligado", Strings.Tr("Ligado"));
            Assert.Equal("Desligado", Strings.Tr("Desligado"));

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("Screen and window", Strings.Tr("Tela e janela"));
            Assert.Equal("Full screen mode", Strings.Tr("Modo tela cheia"));
            Assert.Equal("Open in full screen", Strings.Tr("Abrir em tela cheia"));
            Assert.Equal("On", Strings.Tr("Ligado"));
            Assert.Equal("Off", Strings.Tr("Desligado"));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("Pantalla y ventana", Strings.Tr("Tela e janela"));
            Assert.Equal("Modo pantalla completa", Strings.Tr("Modo tela cheia"));
            Assert.Equal("Abrir en pantalla completa", Strings.Tr("Abrir em tela cheia"));
            Assert.Equal("Activado", Strings.Tr("Ligado"));
            Assert.Equal("Desactivado", Strings.Tr("Desligado"));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Effective_culture_follows_selected_app_language()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal("pt-BR", service.EffectiveCulture.Name);

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal("en-US", service.EffectiveCulture.Name);

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal("es-ES", service.EffectiveCulture.Name);
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void GamePills_translates_tags_to_selected_language()
    {
        var service = LocalizationService.Instance;
        var prev = service.SelectedLanguage;
        var game = new LibraryGame(
            Id: "steam_949230",
            Title: "Cities: Skylines II",
            Platform: GamePlatform.Steam,
            IsInstalled: true,
            IsFavorite: false,
            IsLaunchable: true,
            LastPlayedEpochMs: null,
            LastLaunchedEpochMs: null,
            InstalledAtEpochMs: null,
            CoverArtworkPath: null,
            HeroArtworkPath: null,
            NetworkKind: GameNetworkKind.Offline,
            DiagnosticGameId: null,
            NetworkLabel: "Offline",
            Tags: new[] { "Simulation", "Strategy", "Casual" },
            Description: null,
            AlsoIds: System.Array.Empty<string>());

        try
        {
            service.SelectedLanguage = AppLanguage.PtBr;
            Assert.Equal(new[] { "Simulação", "Estratégia", "Casual" }, GamePills.Labels(game));

            service.SelectedLanguage = AppLanguage.En;
            Assert.Equal(new[] { "Simulation", "Strategy", "Casual" }, GamePills.Labels(game));

            service.SelectedLanguage = AppLanguage.Es;
            Assert.Equal(new[] { "Simulación", "Estrategia", "Casual" }, GamePills.Labels(game));
        }
        finally
        {
            service.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void Every_Strings_key_in_WinUI_source_files_has_non_empty_en_and_es_translations()
    {
        var winUiDir = FindWinUiProjectDir();
        var csFiles = Directory.EnumerateFiles(winUiDir, "*.cs", SearchOption.AllDirectories)
            .Where(path =>
                !path.Contains($"{Path.DirectorySeparatorChar}obj{Path.DirectorySeparatorChar}", StringComparison.OrdinalIgnoreCase)
                && !path.Contains($"{Path.DirectorySeparatorChar}bin{Path.DirectorySeparatorChar}", StringComparison.OrdinalIgnoreCase))
            .OrderBy(path => path, StringComparer.OrdinalIgnoreCase)
            .ToArray();

        Assert.NotEmpty(csFiles);

        var callPattern = new Regex(
            @"(?:Strings\.(?:Tr|Format)|LocalizationService\.Instance\.(?:Translate|Format))\(\s*""((?:[^""\\]|\\.)*)""",
            RegexOptions.Singleline | RegexOptions.Compiled);
        var placeholderPattern = new Regex(@"\{(\d+)(?:,[^}:]+)?(?::[^}]+)?\}", RegexOptions.Compiled);

        var usages = new Dictionary<string, List<string>>(StringComparer.Ordinal);
        foreach (var file in csFiles)
        {
            var content = File.ReadAllText(file);
            var relative = Path.GetRelativePath(winUiDir, file);
            foreach (Match match in callPattern.Matches(content))
            {
                var key = UnescapeCSharpLiteral(match.Groups[1].Value);
                if (!usages.TryGetValue(key, out var files))
                {
                    files = new List<string>();
                    usages[key] = files;
                }
                if (!files.Contains(relative, StringComparer.Ordinal))
                {
                    files.Add(relative);
                }
            }
        }

        Assert.True(usages.Count >= 150, $"Expected at least 150 localization keys, found {usages.Count}.");

        var service = LocalizationService.Instance;
        var failures = new List<string>();
        foreach (var (key, files) in usages.OrderBy(kv => kv.Key, StringComparer.Ordinal))
        {
            var entry = service.GetEntry(key);
            if (entry is null)
            {
                failures.Add($"Missing key \"{key}\" (used in: {string.Join(", ", files)})");
                continue;
            }

            if (string.IsNullOrWhiteSpace(entry.Value.En))
            {
                failures.Add($"Empty EN translation for \"{key}\"");
            }
            if (string.IsNullOrWhiteSpace(entry.Value.Es))
            {
                failures.Add($"Empty ES translation for \"{key}\"");
            }

            var expectedPlaceholders = placeholderPattern.Matches(key)
                .Select(m => m.Groups[1].Value)
                .Distinct(StringComparer.Ordinal)
                .OrderBy(x => x, StringComparer.Ordinal)
                .ToArray();
            if (expectedPlaceholders.Length > 0)
            {
                var enPlaceholders = placeholderPattern.Matches(entry.Value.En)
                    .Select(m => m.Groups[1].Value)
                    .Distinct(StringComparer.Ordinal)
                    .OrderBy(x => x, StringComparer.Ordinal)
                    .ToArray();
                var esPlaceholders = placeholderPattern.Matches(entry.Value.Es)
                    .Select(m => m.Groups[1].Value)
                    .Distinct(StringComparer.Ordinal)
                    .OrderBy(x => x, StringComparer.Ordinal)
                    .ToArray();

                if (!expectedPlaceholders.SequenceEqual(enPlaceholders, StringComparer.Ordinal))
                {
                    failures.Add($"EN placeholder mismatch for \"{key}\": expected [{string.Join(",", expectedPlaceholders)}], got [{string.Join(",", enPlaceholders)}]");
                }
                if (!expectedPlaceholders.SequenceEqual(esPlaceholders, StringComparer.Ordinal))
                {
                    failures.Add($"ES placeholder mismatch for \"{key}\": expected [{string.Join(",", expectedPlaceholders)}], got [{string.Join(",", esPlaceholders)}]");
                }
            }
        }

        Assert.True(failures.Count == 0, string.Join(Environment.NewLine, failures));
    }

    private static string FindWinUiProjectDir()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir is not null)
        {
            var sibling = Path.Combine(dir.FullName, "LagCheck.WinUI");
            if (Directory.Exists(sibling) && File.Exists(Path.Combine(sibling, "LagCheck.WinUI.csproj")))
            {
                return sibling;
            }
            var nested = Path.Combine(dir.FullName, "apps", "windows", "LagCheck.WinUI");
            if (Directory.Exists(nested) && File.Exists(Path.Combine(nested, "LagCheck.WinUI.csproj")))
            {
                return nested;
            }
            dir = dir.Parent;
        }
        throw new DirectoryNotFoundException("Could not locate LagCheck.WinUI directory from AppContext.BaseDirectory.");
    }

    private static string UnescapeCSharpLiteral(string raw)
    {
        if (!raw.Contains('\\')) return raw;
        var sb = new StringBuilder(raw.Length);
        for (var i = 0; i < raw.Length; i++)
        {
            if (raw[i] != '\\' || i + 1 >= raw.Length)
            {
                sb.Append(raw[i]);
                continue;
            }

            var next = raw[++i];
            switch (next)
            {
                case '\\': sb.Append('\\'); break;
                case '"': sb.Append('"'); break;
                case '\'': sb.Append('\''); break;
                case 'n': sb.Append('\n'); break;
                case 'r': sb.Append('\r'); break;
                case 't': sb.Append('\t'); break;
                case '0': sb.Append('\0'); break;
                case 'u' when i + 4 < raw.Length
                    && int.TryParse(raw.Substring(i + 1, 4), NumberStyles.HexNumber, CultureInfo.InvariantCulture, out var code):
                    sb.Append((char)code);
                    i += 4;
                    break;
                default:
                    sb.Append(next);
                    break;
            }
        }
        return sb.ToString();
    }
}
