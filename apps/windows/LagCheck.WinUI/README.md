# Lagcheck Windows (WinUI 3)

Shell WinUI 3 do protótipo Lagcheck para Windows. Esta camada só apresenta estados e despacha comandos ao motor local Kotlin; não calcula score, veredito, compatibilidade de jogo, consentimento de dados nem resolução de duelo por conta própria.

## Limites da integração

- `LagCheck.WinUI.Library.ILibraryBridge` e `LagCheck.WinUI.Catalog.ICatalogBridge` adaptam o host local para a tela **Jogos** (`LibraryPage`) e **Início** (`HomePage`). Sem catálogo ou biblioteca disponíveis, as telas exibem estado explícito sem simular jogos.
- `LagCheck.WinUI.Diagnostic.DiagnosticEngineClient` é a fronteira NDJSON local com `engine-host` (`lagcheck-engine-v2` com fallback compatível). O host impõe sessão única entre teste Completo/Rápido e Raio-X.
- Regras de negócio (score, veredito, `METERED_CONSENT_REQUIRED`, `duel.resolve`, `history.stability`, `history.compare`) moram no domínio KMP e no `engine-host`. Não existe medição automática ao abrir o app ou selecionar um jogo.

## Recursos que precisam entrar no pacote

As fontes oficiais (`Barlow`, `Barlow Semi Condensed` e `Chakra Petch`) e os SVGs oficiais da marca (`shared/design-system/assets/brand/wordmark-primary.svg` e `lagcheck-mark.svg`) entram no pacote pelo `.csproj`. O código não recria logo nem tipografia.

## Verificação e ambiente

O projeto usa `Microsoft.WindowsAppSDK` `2.0.1` e segmenta `net10.0-windows10.0.19041.0` (`Platforms: x64`). Os testes de contrato (`LagCheck.WinUI.Tests`, em `net10.0`) rodam sem iniciar o WinUI nem abrir rede; o build completo do app WinUI 3 e o empacotamento (`scripts/package-winui.ps1`, `scripts/build-installer.ps1`) rodam em ambiente Windows.

## Interface e armadilhas de build WinUI

Tokens visuais ficam em `Styles/Theme.xaml`, ícones em `Controls/Glyphs.cs` e mapa em `Controls/RouteMapView.cs`. Armadilhas conhecidas no XAML/WinUI: `FlowLayout` em XAML derruba o `MarkupCompilePass1` sem mensagem (use `Controls/WrapPanel`), um `Geometry` não pode ser compartilhado entre dois `Path`, e chamadas como `Grid.SetColumn(grid.Children[i], ...)` exigem conversão explícita para `FrameworkElement`.
