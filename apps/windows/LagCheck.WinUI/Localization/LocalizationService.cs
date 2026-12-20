using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text.Json;

namespace LagCheck.WinUI.Localization;

/// <summary>
/// Central multi-language service for Lagcheck Windows (PT-BR, EN, ES).
/// Mirrors the robust architecture of Android's UiStrings and iOS AppLocalization:
/// - The canonical PT-BR text is the key.
/// - If a translation is missing or language is PT-BR, it falls back cleanly to PT-BR (never blank, never tech keys).
/// - Honors system language by default, with explicit user override stored in local preferences.
/// </summary>
public sealed class LocalizationService
{
    private static readonly Lazy<LocalizationService> _instance = new(() => new LocalizationService());
    public static LocalizationService Instance => _instance.Value;

    private readonly record struct TranslationEntry(string En, string Es);
    private readonly Dictionary<string, TranslationEntry> _table = new(StringComparer.Ordinal);
    private AppLanguage _selectedLanguage = AppLanguage.System;

    public event Action? LanguageChanged;

    public LocalizationService()
    {
        PopulateTranslations();
        LoadPreference();
    }

    public AppLanguage SelectedLanguage
    {
        get => _selectedLanguage;
        set
        {
            if (_selectedLanguage == value) return;
            _selectedLanguage = value;
            SavePreference();
            LanguageChanged?.Invoke();
        }
    }

    public AppLanguage EffectiveLanguage => _selectedLanguage switch
    {
        AppLanguage.System => ResolveSystemLanguage(),
        var specific => specific
    };

    public CultureInfo EffectiveCulture => EffectiveLanguage switch
    {
        AppLanguage.En => new CultureInfo("en-US"),
        AppLanguage.Es => new CultureInfo("es-ES"),
        _ => new CultureInfo("pt-BR")
    };

    public static AppLanguage ResolveSystemLanguage()
    {
        var cultureName = CultureInfo.CurrentUICulture.Name;
        if (cultureName.StartsWith("en", StringComparison.OrdinalIgnoreCase)) return AppLanguage.En;
        if (cultureName.StartsWith("es", StringComparison.OrdinalIgnoreCase)) return AppLanguage.Es;
        return AppLanguage.PtBr;
    }

    public string Translate(string ptText)
    {
        if (string.IsNullOrEmpty(ptText)) return ptText;
        if (!_table.TryGetValue(ptText, out var entry)) return ptText;

        return EffectiveLanguage switch
        {
            AppLanguage.En => entry.En,
            AppLanguage.Es => entry.Es,
            _ => ptText
        };
    }

    /// <summary>Traduz para o idioma atual um texto salvo em qualquer um dos três idiomas.</summary>
    public string Relocalize(string text)
    {
        if (_table.ContainsKey(text)) return Translate(text);
        var key = _table.FirstOrDefault(p => p.Value.En == text || p.Value.Es == text).Key;
        return key is null ? text : Translate(key);
    }

    public string Format(string ptFormat, params object[] args)
    {
        var translatedFormat = Translate(ptFormat);
        try
        {
            return string.Format(CultureInfo.InvariantCulture, translatedFormat, args);
        }
        catch
        {
            return translatedFormat;
        }
    }

    public IReadOnlyCollection<string> AllKeys => _table.Keys;

    public (string En, string Es)? GetEntry(string ptText) =>
        _table.TryGetValue(ptText, out var e) ? (e.En, e.Es) : null;

    private void Add(string pt, string en, string es)
    {
        _table[pt] = new TranslationEntry(en, es);
    }

    private void PopulateTranslations()
    {
        // -------------------------------------------------------------
        // 1. Navegação, Barra Lateral e Shell (ShellPage)
        // -------------------------------------------------------------
        Add("Início", "Home", "Inicio");
        Add("Biblioteca", "Library", "Biblioteca");
        Add("Conexão", "Connection", "Conexión");
        Add("Histórico", "History", "Historial");
        Add("Abrir página de {0}", "Open {0} page", "Abrir la página de {0}");
        Add("Nenhum teste ainda", "No tests yet", "Aún no hay pruebas");
        Add("Tentar de novo", "Try again", "Intentar de nuevo");
        Add("{0:0.#} h", "{0:0.#} h", "{0:0.#} h");
        Add("{0:0} h", "{0:0} h", "{0:0} h");
        Add("{0} min", "{0} min", "{0} min");
        Add("Ajustes", "Settings", "Ajustes");
        Add("Buscar jogo...", "Search games...", "Buscar juego...");
        Add("Buscar jogo (Ctrl+F)", "Search game (Ctrl+F)", "Buscar juego (Ctrl+F)");
        Add("Recolher barra lateral", "Collapse sidebar", "Contraer barra lateral");
        Add("Expandir barra lateral", "Expand sidebar", "Expandir barra lateral");
        Add("Biblioteca de jogos instalados", "Installed games library", "Biblioteca de juegos instalados");
        Add("Diagnóstico de rota de rede", "Network route check", "Diagnóstico de ruta de red");
        Add("Histórico de conexões", "Connection history", "Historial de conexiones");
        Add("Ajustes do launcher", "Launcher settings", "Ajustes del launcher");
        Add("REDE ATIVA", "ACTIVE NETWORK", "RED ACTIVA");
        Add("Rede ativa · Conectado", "Active network · Connected", "Red activa · Conectado");
        Add("PC GAMER", "PC GAMER", "PC GAMER");
        Add("BUILD v0.1.0 · WINUI 3", "BUILD v0.1.0 · WINUI 3", "BUILD v0.1.0 · WINUI 3");
        Add("Conexão · {0}", "Connection · {0}", "Conexión · {0}");

        // -------------------------------------------------------------
        // 2. Vereditos de Rede e Regra de Produto (docs/07-voz-do-produto.md)
        // -------------------------------------------------------------
        Add("● PRONTO PARA RANKED", "● READY FOR RANKED", "● LISTO PARA RANKED");
        Add("▲ EU EVITARIA RANKED AGORA", "▲ I'D AVOID RANKED RIGHT NOW", "▲ EVITARÍA RANKED AHORA");
        Add("▲ CONDIÇÕES INSTÁVEIS", "▲ UNSTABLE CONDITIONS", "▲ CONDICIONES INESTABLES");
        Add("— INCONCLUSIVO", "— INCONCLUSIVE", "— INCONCLUSO");
        Add("PRONTO PARA RANKED", "READY FOR RANKED", "LISTO PARA RANKED");
        Add("CONDIÇÕES INSTÁVEIS", "UNSTABLE CONDITIONS", "CONDICIONES INESTABLES");
        Add("EU EVITARIA RANKED AGORA", "I'D AVOID RANKED RIGHT NOW", "EVITARÍA RANKED AHORA");
        Add("Pronto para jogar", "Ready to play", "Listo para jugar");
        Add("Conexão boa", "Good connection", "Buena conexión");
        Add("Condições instáveis", "Unstable conditions", "Condiciones inestables");
        Add("Evitaria Ranked", "Avoid Ranked", "Evitaría Ranked");
        Add("Inconclusivo", "Inconclusive", "Inconcluso");
        Add("sua conexão", "your connection", "tu conexión");
        Add("ESTABILIDADE DA ROTA", "ROUTE STABILITY", "ESTABILIDAD DE LA RUTA");
        Add("COMPETITIVO", "COMPETITIVE", "COMPETITIVO");
        Add("RESPOSTA", "RESPONSE", "RESPUESTA");
        Add("JITTER", "JITTER", "JITTER");
        Add("SOB CARGA", "UNDER LOAD", "BAJO CARGA");
        Add("PERDA", "LOSS", "PÉRDIDA");
        Add("EVIDÊNCIA DE ROTA", "ROUTE EVIDENCE", "EVIDENCIA DE RUTA");
        Add("Conexão instável", "Unstable connection", "Conexión inestable");
        Add("Conexão ruim", "Poor connection", "Conexión deficiente");
        Add("Conexão indeterminada", "Indeterminate connection", "Conexión indeterminada");
        Add("Medição inconclusiva", "Inconclusive test", "Medición inconclusa");
        Add("Eu evitaria ranked agora", "I'd avoid ranked right now", "Evitaría ranked ahora");
        Add("Pronto para ranked", "Ready for ranked", "Listo para ranked");

        // -------------------------------------------------------------
        // 3. Ações Rápidas do Launcher (Home & Game Details)
        // -------------------------------------------------------------
        Add("▶ JOGAR AGORA", "▶ PLAY NOW", "▶ JUGAR AHORA");
        Add("JOGAR AGORA", "PLAY NOW", "JUGAR AHORA");
        Add("Iniciar jogo instalado", "Launch installed game", "Iniciar juego instalado");
        Add("Personalizar", "Customize", "Personalizar");
        Add("PLATAFORMAS", "PLATFORMS", "PLATAFORMAS");
        Add("ROTA", "ROUTE", "RUTA");
        Add("{0} teste · {1}", "{0} test · {1}", "{0} prueba · {1}");
        Add("{0} captura", "{0} capture", "{0} captura");
        Add("{0} favorito", "{0} favorite", "{0} favorito");
        Add("{0} jogo instalado", "{0} installed game", "{0} juego instalado");
        Add("Concluído", "Done", "Listo");
        Add("Mostrar todos", "Show all", "Mostrar todos");
        Add("Ocultar todos", "Hide all", "Ocultar todos");
        Add("Restaurar padrão", "Restore defaults", "Restaurar valores");
        Add("Mostrar widgets", "Show widgets", "Mostrar widgets");
        Add("Mostrar {0}", "Show {0}", "Mostrar {0}");
        Add("Mover para trás", "Move back", "Mover atrás");
        Add("Mover para frente", "Move forward", "Mover adelante");
        Add("Alterar tamanho", "Change size", "Cambiar tamaño");
        Add("Ocultar widget", "Hide widget", "Ocultar widget");
        Add("DESATUALIZADO", "OUTDATED", "DESACTUALIZADO");
        Add("Arraste os cards para mover; use os botões para tamanho e visibilidade.", "Drag cards to move them; use the buttons for size and visibility.", "Arrastra las tarjetas para moverlas; usa los botones para tamaño y visibilidad.");
        Add("Não foi possível carregar este widget.", "Could not load this widget.", "No se pudo cargar este widget.");
        Add("Escolher um jogo", "Choose a game", "Elegir un juego");
        Add("Região de referência", "Reference region", "Región de referencia");
        Add("Não foi possível pedir a abertura do jogo.", "Could not ask to open the game.", "No se pudo pedir la apertura del juego.");
        Add("Não foi possível atualizar os favoritos.", "Could not update favorites.", "No se pudieron actualizar los favoritos.");
        Add("HISTÓRICO", "HISTORY", "HISTORIAL");
        Add("Sem testes ainda", "No tests yet", "Aún no hay pruebas");
        Add("Teste sua conexão para ver aqui o histórico das medições.", "Test your connection to see your measurement history here.", "Prueba tu conexión para ver aquí el historial de mediciones.");
        Add("Este PC", "This PC", "Este PC");
        Add("Remove transições e a rotação automática de arte.", "Removes transitions and automatic artwork rotation.", "Quita transiciones y la rotación automática de arte.");
        Add("Baixa capas e banners das lojas. Desligado, só usa o que já existe no PC.", "Downloads covers and banners from the stores. When off, it only uses what is already on this PC.", "Descarga portadas y banners de las tiendas. Apagado, solo usa lo que ya está en el PC.");
        Add("Usada só para centralizar o mapa da rota. Fica neste PC.", "Only used to center the route map. Stays on this PC.", "Solo se usa para centrar el mapa de la ruta. Se queda en este PC.");
        Add("Dados anônimos de uso. Você pode desligar quando quiser.", "Anonymous usage data. You can turn it off anytime.", "Datos anónimos de uso. Puedes apagarlo cuando quieras.");
        Add("Procura novas versões ao abrir o app.", "Looks for new versions when the app opens.", "Busca nuevas versiones al abrir la app.");
        Add("Status da plataforma: {0}.", "Platform status: {0}.", "Estado de la plataforma: {0}.");
        Add("operacional", "operational", "operativo");
        Add("Testar conexão", "Test connection", "Probar conexión");
        Add("Testar agora", "Test now", "Probar ahora");
        Add("Detalhes do jogo", "Game details", "Detalles del juego");
        Add("duplo clique para detalhes", "double-click for details", "doble clic para detalles");
        Add("Jogar {0}", "Play {0}", "Jugar {0}");
        Add("HISTÓRICO DE TESTES", "TEST HISTORY", "HISTORIAL DE PRUEBAS");
        Add("ÚLTIMA ATIVIDADE", "LAST ACTIVITY", "ÚLTIMA ACTIVIDAD");
        Add("ÚLTIMO PING", "LATEST PING", "ÚLTIMO PING");
        Add("PRONTO PARA JOGAR?", "READY TO PLAY?", "¿LISTO PARA JUGAR?");
        Add("Fazer o primeiro teste", "Run your first test", "Hacer la primera prueba");
        Add("Último uso registrado pelo launcher.", "Last use recorded by the launcher.", "Último uso registrado por el launcher.");
        Add("Nenhum teste válido deste jogo ainda.", "No valid test for this game yet.", "Aún no hay pruebas válidas de este juego.");
        Add("Nenhum teste válido ainda.", "No valid test yet.", "Aún no hay pruebas válidas.");
        Add("Pings de testes distintos; não é monitoramento ao vivo.", "Pings from separate tests; not live monitoring.", "Pings de pruebas separadas; no es monitoreo en vivo.");
        Add("Copiar resultado", "Copy result", "Copiar resultado");
        Add("Resultado copiado.", "Result copied.", "Resultado copiado.");
        Add("Não foi possível copiar agora.", "Could not copy right now.", "No se pudo copiar ahora.");
        Add("Avaliar rota e estabilidade pré-partida", "Evaluate pre-match route and stability", "Evaluar ruta y estabilidad pre-partida");
        Add("Favoritar jogo", "Favorite game", "Agregar a favoritos");
        Add("Remover favorito", "Remove favorite", "Quitar de favoritos");
        Add("FAVORITAR", "FAVORITE", "FAVORITO");
        Add("REMOVER FAVORITO", "REMOVE FAVORITE", "QUITAR DE FAVORITOS");
        Add("Atualizar imagem oficial", "Refresh official artwork", "Actualizar imagen oficial");
        Add("Atualizando imagem...", "Refreshing artwork...", "Actualizando imagen...");
        Add("Imagem atualizada com sucesso.", "Artwork updated successfully.", "Imagen actualizada con éxito.");
        Add("Não foi possível atualizar a imagem agora.", "Could not update artwork right now.", "No se pudo actualizar la imagen ahora.");
        Add("Iniciando {0}...", "Launching {0}...", "Iniciando {0}...");
        Add("COCKPIT DE TELEMETRIA", "TELEMETRY COCKPIT", "CABINA DE TELEMETRÍA");
        Add("NENHUM JOGO LOCAL ENCONTRADO", "NO LOCAL GAMES FOUND", "NO SE ENCONTRARON JUEGOS LOCALES");
        Add("O Lagcheck monitora seus jogos instalados (Steam, Epic, Xbox) ou sua rota geral.",
            "Lagcheck checks your installed games (Steam, Epic, Xbox) or your general connection route.",
            "Lagcheck monitorea tus juegos instalados (Steam, Epic, Xbox) o tu ruta general.");
        Add("Procurar jogos instalados", "Scan installed games", "Buscar juegos instalados");
        Add("Testar conexão geral", "Test general connection", "Probar conexión general");

        // -------------------------------------------------------------
        // 4. Biblioteca de Jogos (Library)
        // -------------------------------------------------------------
        Add("BIBLIOTECA", "LIBRARY", "BIBLIOTECA");
        Add("{0} JOGO", "{0} GAME", "{0} JUEGO");
        Add("{0} JOGOS", "{0} GAMES", "{0} JUEGOS");
        Add("Buscar na sua biblioteca", "Search in your library", "Buscar en tu biblioteca");
        Add("Fazer varredura de launchers instalados", "Scan installed game launchers", "Escanear launchers instalados");
        Add("Procurar jogos", "Scan games", "Buscar juegos");
        Add("Varrendo launchers instalados...", "Scanning installed launchers...", "Escaneando launchers instalados...");
        Add("Varredura concluída.", "Scan completed.", "Escaneo completado.");
        Add("Ordenar: Nome A–Z", "Sort: Name A–Z", "Ordenar: Nombre A–Z");
        Add("Ordenar: Mais recentes", "Sort: Most recent", "Ordenar: Más recientes");
        Add("Ordenar: Plataforma", "Sort: Platform", "Ordenar: Plataforma");
        Add("Ordenar: Favoritos primeiro", "Sort: Favorites first", "Ordenar: Favoritos primero");
        Add("Todos os jogos", "All games", "Todos los juegos");
        Add("Instalados", "Installed", "Instalados");
        Add("PC local", "Local PC", "PC local");
        Add("Favoritos", "Favorites", "Favoritos");
        Add("Recentes", "Recent", "Recientes");
        Add("Nenhum jogo corresponde à busca ou ao filtro atual.", "No games match the current search or filter.", "Ningún juego coincide con la búsqueda o el filtro actual.");
        Add("NÃO INSTALADO", "NOT INSTALLED", "NO INSTALADO");
        Add("Conexão suportada", "Diagnostic supported", "Conexión admitida");
        Add("Conexão geral", "General connection", "Conexión general");
        Add("Offline / Sem medição", "Offline / No check", "Offline / Sin medición");
        Add("Sem diagnóstico", "No diagnostic", "Sin diagnóstico");

        // -------------------------------------------------------------
        // 5. Diagnóstico de Conexão e Métricas (DiagnosticPage)
        // -------------------------------------------------------------
        Add("DIAGNÓSTICO DE CONEXÃO", "CONNECTION DIAGNOSTIC", "DIAGNÓSTICO DE CONEXIÓN");
        Add("CONECTANDO", "CONNECTING", "CONECTANDO");
        Add("TODOS", "ALL", "TODOS");
        Add("INSTALADOS", "INSTALLED", "INSTALADOS");
        Add("RECENTES", "RECENT", "RECIENTES");
        Add("FAVORITOS", "FAVORITES", "FAVORITOS");
        Add("PC LOCAL", "LOCAL PC", "PC LOCAL");
        Add("DIAGNÓSTICO INDISPONÍVEL", "DIAGNOSTIC UNAVAILABLE", "DIAGNÓSTICO NO DISPONIBLE");
        Add("DIAGNÓSTICO HOMOLOGADO", "VERIFIED DIAGNOSTIC", "DIAGNÓSTICO HOMOLOGADO");
        Add("SEM DIAGNÓSTICO ONLINE", "NO ONLINE DIAGNOSTIC", "SIN DIAGNÓSTICO ONLINE");
        Add("CONEXÃO GERAL", "GENERAL CONNECTION", "CONEXIÓN GENERAL");
        Add("O motor local não concluiu a ação.", "Local engine did not complete the action.", "El motor local no completó la acción.");
        Add("Não foi possível ler a biblioteca local agora.", "Could not read local library right now.", "No se pudo leer la biblioteca local ahora.");
        Add("LATÊNCIA EM REPOUSO", "IDLE LATENCY", "LATENCIA EN REPOSO");
        Add("Testando servidores de menor latência…", "Testing lowest latency servers…", "Probando servidores de menor latencia…");
        Add("Medindo a resposta e os reflexos da sua conexão…", "Measuring ping and connection responsiveness…", "Midiendo la respuesta y reflejos de tu conexión…");
        Add("Simulando tráfego na rede para medir acréscimo de atraso…", "Simulating network traffic to measure latency increase…", "Simulando tráfico de red para medir incremento de retraso…");
        Add("Comparando os resultados com as exigências de jogo…", "Comparing results with game requirements…", "Comparando resultados con las exigencias del juego…");
        Add("Mais rápido até agora: {0} ({1:0} ms)", "Fastest so far: {0} ({1:0} ms)", "Más rápido hasta ahora: {0} ({1:0} ms)");
        Add("● Voz e chamadas: Bom · Sem cortes nem atraso.",
            "● Voice and chat: Good · Clean audio without cutoffs or delay.",
            "● Voz y chat: Bueno · Audio limpio sin cortes ni retraso.");
        Add("▲ Voz e chamadas: Atenção · Possível atraso em chamadas.",
            "▲ Voice and chat: Caution · Possible delay in calls.",
            "▲ Voz y chat: Atención · Posible retraso en llamadas.");
        Add("● Streaming ao vivo: Bom · Upload de {0} Mbps (1080p60).",
            "● Live streaming: Good · {0} Mbps upload (1080p60).",
            "● Transmisión en vivo: Bueno · Subida de {0} Mbps (1080p60).");
        Add("● NAT: Aberto ou moderado · Bom para partidas online.",
            "● NAT: Open or moderate · Good for online matches.",
            "● NAT: Abierto o moderado · Bueno para partidas online.");
        Add("— Medição inconclusiva", "— Inconclusive check", "— Medición inconclusa");
        Add("Não foi possível concluir", "Could not complete", "No se pudo completar");
        Add("{0} · Competitivo", "{0} · Competitive", "{0} · Competitivo");
        Add("CARGA", "LOAD", "CARGA");
        Add("ANALISANDO", "ANALYZING", "ANALIZANDO");
        Add("Varrendo servidores mais próximos…", "Scanning nearest servers…", "Buscando servidores más cercanos…");
        Add("● CONEXÃO   ● LATÊNCIA   ● SOB CARGA   ● ANÁLISE", "● CONNECTION   ● LATENCY   ● UNDER LOAD   ● ANALYSIS", "● CONEXIÓN   ● LATENCIA   ● BAJO CARGA   ● ANÁLISIS");
        Add("Varrendo regiões mundiais…", "Scanning global regions…", "Escaneando regiones mundiales…");
        Add("Medindo latência de repouso até os servidores…", "Measuring idle latency to servers…", "Midiendo latencia de reposo a los servidores…");
        Add("Testando estabilidade sob carga de download e upload…", "Testing stability under download and upload load…", "Probando estabilidad bajo carga de descarga y subida…");
        Add("Consolidando veredito e traçado de rota…", "Consolidating verdict and route trace…", "Consolidando veredicto y trazado de ruta…");
        Add("Medição cancelada.", "Check cancelled.", "Medición cancelada.");
        Add("Falha ao medir: verifique a conexão com a internet.", "Check failed: verify internet connection.", "Fallo al medir: comprueba tu conexión a internet.");
        Add("Abrindo {0}…", "Opening {0}…", "Abriendo {0}…");
        Add("Imagem oficial atualizada a partir do cache local.", "Official artwork updated from the local cache.", "Imagen oficial actualizada desde la caché local.");
        Add("Não foi possível atualizar a imagem agora.", "Could not update the image right now.", "No se pudo actualizar la imagen ahora.");
        Add("Procurando…", "Searching…", "Buscando…");
        Add("Atenção antes de jogar", "Heads-up before you play", "Atención antes de jugar");
        Add("Eu evitaria jogar online agora", "I'd avoid playing online right now", "Evitaría jugar en línea ahora");
        Add("ÚLTIMA ATIVIDADE", "LAST ACTIVITY", "ÚLTIMA ACTIVIDAD");
        Add("INSTALADO EM", "INSTALLED ON", "INSTALADO EL");
        Add("jogado", "played", "jugado");
        Add("sem partidas", "no matches", "sin partidas");
        Add("Sem medições", "No measurements", "Sin mediciones");
        Add("Seg", "Mon", "Lun");
        Add("Qua", "Wed", "Mié");
        Add("Sex", "Fri", "Vie");
        Add("Mostra a última atividade registrada pelo launcher neste PC.", "Shows the last activity recorded by the launcher on this PC.", "Muestra la última actividad registrada por el launcher en este PC.");
        Add("Diagnóstico de Conexão", "Connection Check", "Diagnóstico de conexión");
        Add("LATÊNCIA", "LATENCY", "LATENCIA");
        Add("ANÁLISE", "ANALYSIS", "ANÁLISIS");
        Add("Você", "You", "Tú");
        Add("Enviando sondas a todos os servidores…", "Sending probes to every server…", "Enviando sondas a todos los servidores…");
        Add("Testando os reflexos da sua rede.", "Testing your network's reflexes.", "Probando los reflejos de tu red.");
        Add("Cada milissegundo conta em {0}.", "Every millisecond counts in {0}.", "Cada milisegundo cuenta en {0}.");
        Add("Cada milissegundo conta em jogos competitivos.", "Every millisecond counts in competitive games.", "Cada milisegundo cuenta en juegos competitivos.");
        Add("Enchendo a fila para ver se a rede aguenta a pressão.", "Filling the queue to see if the network holds under pressure.", "Llenando la cola para ver si la red aguanta la presión.");
        Add("Simulando aquela luta final com a casa inteira online.", "Simulating that final fight with the whole house online.", "Simulando esa pelea final con toda la casa en línea.");
        Add("Comparando com o que {0} exige.", "Comparing with what {0} requires.", "Comparando con lo que exige {0}.");
        Add("Comparando com o que jogos competitivos exigem.", "Comparing with what competitive games require.", "Comparando con lo que exigen los juegos competitivos.");
        Add("Não foi possível abrir esta tela agora.", "Could not open this screen right now.", "No se pudo abrir esta pantalla ahora.");
        Add("Cancelar", "Cancel", "Cancelar");
        Add("Testar novamente", "Test again", "Probar de nuevo");
        Add("Escolher outro jogo", "Choose another game", "Elegir otro juego");
        Add("RESPOSTA", "RESPONSE", "RESPUESTA");
        Add("JITTER", "JITTER", "JITTER");
        Add("SOB CARGA", "UNDER LOAD", "BAJO CARGA");
        Add("UPLOAD", "UPLOAD", "SUBIDA");
        Add("EVIDÊNCIA DE ROTA", "ROUTE EVIDENCE", "EVIDENCIA DE RUTA");
        Add("Traçado de rota ativa até o datacenter regional", "Active route trace to regional datacenter", "Trazado de ruta activa al datacenter regional");
        Add("VOZ, STREAMING E NAT", "VOICE, STREAMING AND NAT", "VOZ, STREAMING Y NAT");
        Add("ROTA ESTIMADA: {0}", "ESTIMATED ROUTE: {0}", "RUTA ESTIMADA: {0}");
        Add("● Bom · Latência e jitter baixos: voz sem cortes nem atraso.",
            "● Good · Low latency and jitter: clean voice with no cutoffs.",
            "● Bueno · Baja latencia y jitter: voz clara sin cortes ni retraso.");
        Add("● Bom · Upload estável para transmissão em 1080p60.",
            "● Good · Stable upload for 1080p60 streaming.",
            "● Bueno · Subida estable para streaming en 1080p60.");
        Add("● Aberto ou moderado · Bom para partidas online e chat.",
            "● Open or moderate · Good for online matches and voice chat.",
            "● Abierto o moderado · Bueno para partidas online y chat.");
        Add("▲ Atenção · Oscilação na rota pode causar cortes no Discord.",
            "▲ Caution · Route jitter may cause audio dropouts in Discord.",
            "▲ Atención · Oscilación en la ruta puede causar cortes en Discord.");
        Add("▲ Instável · Upload oscilou durante o teste: risco de perda de quadros.",
            "▲ Unstable · Upload dropped during check: risk of frame drops.",
            "▲ Inestable · Subida osciló durante la prueba: riesgo de pérdida de cuadros.");
        Add("▲ Restrito / Estrito · Pode dificultar entrar em lobbies ou salas de voz.",
            "▲ Strict NAT · May cause trouble joining lobbies or voice parties.",
            "▲ Estricto · Puede dificultar unirse a lobbies o salas de voz.");

        // -------------------------------------------------------------
        // 6. Histórico de Sessões (HistoryPage)
        // -------------------------------------------------------------
        Add("REGISTRO LOCAL", "LOCAL LOG", "REGISTRO LOCAL");
        Add("Histórico de Sessões", "Session History", "Historial de Sesiones");
        Add("Resultados concluídos ficam guardados apenas neste PC.", "Completed results are stored only on this PC.", "Los resultados completados se guardan solo en esta PC.");
        Add("Buscar por região ou veredito", "Search by region or verdict", "Buscar por región o veredicto");
        Add("Sem testes nesta sessão", "No tests in this session", "Sin pruebas en esta sesión");
        Add("Quando uma medição terminar pelo motor compartilhado, o resultado real aparece aqui.",
            "When a measurement finishes through the engine, the real result appears here.",
            "Cuando finalice una medición con el motor compartido, el resultado real aparecerá aquí.");
        Add("Nenhuma medição corresponde à busca.", "No measurements match the search.", "Ninguna medición coincide con la búsqueda.");
        Add("Um jogador", "Single-player", "Un jugador");
        Add("Multijogador", "Multiplayer", "Multijugador");
        Add("Multijogador online", "Online multiplayer", "Multijugador en línea");
        Add("Co-op", "Co-op", "Cooperativo");
        Add("Co-op online", "Online co-op", "Cooperativo en línea");
        Add("MMO", "MMO", "MMO");
        Add("Jogo entre plataformas", "Cross-platform", "Multiplataforma");
        Add("DESENVOLVEDORA", "DEVELOPER", "DESARROLLADORA");
        Add("PUBLICADORA", "PUBLISHER", "DISTRIBUIDORA");
        Add("LANÇAMENTO", "RELEASE", "LANZAMIENTO");
        Add("JOGO", "GAME", "JUEGO");
        Add("REGIÃO", "REGION", "REGIÓN");
        Add("RESULTADO", "RESULT", "RESULTADO");
        Add("HORA", "TIME", "HORA");
        Add("Buscar por jogo, região ou resultado", "Search by game, region or result", "Buscar por juego, región o resultado");
        Add("REGIÃO NÃO INFORMADA", "REGION NOT SPECIFIED", "REGIÓN NO ESPECIFICADA");

        // -------------------------------------------------------------
        // 7. Configurações e Ajustes (SettingsPage)
        // -------------------------------------------------------------
        Add("SISTEMA · CONFIGURAÇÕES", "SYSTEM · SETTINGS", "SISTEMA · CONFIGURACIÓN");
        Add("Ajustes do Launcher", "Launcher Settings", "Ajustes del Launcher");
        Add("Controle o comportamento da interface e diagnósticos de rede neste PC.",
            "Control interface behavior and network diagnostics on this PC.",
            "Controla el comportamiento de la interfaz y diagnósticos de red en esta PC.");
        Add("Conectando aos ajustes locais…", "Connecting to local settings…", "Conectando con los ajustes locales…");
        Add("Ajustes locais conectados.", "Local settings connected.", "Ajustes locales conectados.");
        Add("Ajustes indisponíveis: o host local não respondeu.", "Settings unavailable: local host did not respond.", "Ajustes no disponibles: el host local no respondió.");
        Add("Ajustes salvos neste PC.", "Settings saved on this PC.", "Ajustes guardados en esta PC.");
        Add("Não foi possível salvar os ajustes. Nada foi alterado.", "Could not save settings. Nothing was changed.", "No se pudieron guardar los ajustes. No se modificó nada.");

        // Idioma
        Add("Idioma do aplicativo", "App language", "Idioma de la aplicación");
        Add("Escolha o idioma da interface. Por padrão, segue as configurações do Windows.",
            "Choose interface language. By default, follows Windows settings.",
            "Elige el idioma de la interfaz. Por defecto, sigue la configuración de Windows.");
        Add("Sistema (Padrão)", "System (Default)", "Sistema (Predeterminado)");

        // Interface e Visual
        Add("Interface e Visual", "Interface and Visuals", "Interfaz y Visual");
        Add("Reduzir movimento", "Reduce motion", "Reducir movimiento");
        Add("Desativa animações e transições visuais para resposta imediata.",
            "Disables animations and visual transitions for immediate response.",
            "Desactiva animaciones y transiciones visuales para respuesta inmediata.");
        Add("Baixar imagens dos jogos", "Download game artwork", "Descargar imágenes de juegos");
        Add("Carrega capas e banners oficiais do cache local dos seus launchers. Desligado, usa miniaturas neutras.",
            "Loads official covers and banners from local launcher cache. Disabled, uses neutral thumbnails.",
            "Carga portadas y banners oficiales del caché local de tus launchers. Desactivado, usa miniaturas neutras.");

        // Privacidade e Rede
        Add("Privacidade e Rede", "Privacy and Network", "Privacidad y Red");
        Add("Localização aproximada", "Approximate location", "Ubicación aproximada");
        Add("Usa a cidade estimada pelo IP para traçar a rota geográfica. Nunca utiliza GPS.",
            "Uses estimated city by IP to plot geographical route. Never uses GPS.",
            "Usa la ciudad estimada por IP para trazar la ruta geográfica. Nunca usa GPS.");
        Add("Enviar estatísticas anônimas", "Send anonymous stats", "Enviar estadísticas anónimas");
        Add("Apenas veredito e rota da partida. Sem endereço IP, nome de rede ou identificador pessoal.",
            "Only match verdict and route. No IP address, network name or personal identifier.",
            "Solo veredicto y ruta de la partida. Sin dirección IP, nombre de red o identificador personal.");
        Add("Gerar novo ID local", "Generate new local ID", "Generar nuevo ID local");
        Add("Gerando um novo identificador local…", "Generating new local identifier…", "Generando un nuevo identificador local…");
        Add("Novo identificador gerado neste PC.", "New identifier generated on this PC.", "Nuevo identificador generado en esta PC.");
        Add("Não foi possível gerar um novo identificador agora.", "Could not generate new identifier right now.", "No se pudo generar un nuevo identificador ahora.");

        // Atualizações
        Add("Atualizações", "Updates", "Actualizaciones");
        Add("Verificar automaticamente", "Check automatically", "Verificar automáticamente");
        Add("Consulta periodicamente por novas versões no canal oficial do GitHub.",
            "Periodically checks for new versions on official GitHub channel.",
            "Consulta periódicamente nuevas versiones en el canal oficial de GitHub.");
        Add("Conectando ao atualizador local…", "Connecting to local updater…", "Conectando con el actualizador local…");
        Add("Verificar agora", "Check now", "Verificar ahora");
        Add("Verificando a fonte configurada…", "Checking configured source…", "Comprobando la fuente configurada…");
        Add("Nenhuma fonte de atualização está configurada.", "No update source is configured.", "No hay ninguna fuente de actualización configurada.");
        Add("Última verificação: {0}. ", "Last checked: {0}. ", "Última comprobación: {0}. ");
        Add("Ainda não verificado. ", "Not checked yet. ", "Aún no verificado. ");
        Add("Atualização {0} encontrada.", "Update {0} found.", "Actualización {0} encontrada.");
        Add("disponível", "available", "disponible");
        Add("Atualização pronta no host local.", "Update ready on local host.", "Actualización lista en el host local.");
        Add("Não foi possível verificar agora.", "Could not check right now.", "No se pudo verificar ahora.");
        Add("Nenhuma atualização disponível.", "No update available.", "No hay actualizaciones disponibles.");
        Add("Não foi possível consultar atualizações agora.", "Could not check for updates right now.", "No se pudo consultar actualizaciones ahora.");

        // Sobre
        Add("Sobre o Lagcheck", "About Lagcheck", "Acerca de Lagcheck");
        Add("Lagcheck para Windows — Launcher gamer com pre-flight check de rede integrado. Sem conta obrigatória e sem anúncios.",
            "Lagcheck for Windows — Gamer launcher with built-in pre-flight network test. No account required, no ads.",
            "Lagcheck para Windows — Launcher gamer con prueba de red pre-flight integrada. Sin cuenta obligatoria y sin anuncios.");
        Add("Versão v0.1.0 · WinUI 3 (x64) · Repositório Oficial",
            "Version v0.1.0 · WinUI 3 (x64) · Official Repository",
            "Versión v0.1.0 · WinUI 3 (x64) · Repositorio Oficial");

        // Categorias e Ajustes PlayStation 5 (SettingsPage)
        Add("Tela e janela", "Screen and window", "Pantalla y ventana");
        Add("Modo tela cheia", "Full screen mode", "Modo pantalla completa");
        Add("Alterna entre janela e tela cheia. Atalho: F11.",
            "Toggles between windowed and full screen. Shortcut: F11.",
            "Alterna entre ventana y pantalla completa. Atajo: F11.");
        Add("Abrir em tela cheia", "Open in full screen", "Abrir en pantalla completa");
        Add("Inicia o Lagcheck já em tela cheia.",
            "Starts Lagcheck in full screen.",
            "Inicia Lagcheck en pantalla completa.");
        Add("Aparência e idioma", "Appearance and language", "Apariencia e idioma");
        Add("Jogos e imagens", "Games and artwork", "Juegos e imágenes");
        Add("Privacidade e rede", "Privacy and network", "Privacidad y red");
        Add("Ligado", "On", "Activado");
        Add("Desligado", "Off", "Desactivado");
        Add("Versão do aplicativo", "App version", "Versión de la aplicación");
        Add("Configurações relacionadas", "Related settings", "Configuraciones relacionadas");

        // -------------------------------------------------------------
        // 8. Ficha do Jogo e Telas Auxiliares
        // -------------------------------------------------------------
        Add("Voltar", "Back", "Volver");
        Add("Voltar à tela anterior", "Go back to previous screen", "Volver a la pantalla anterior");
        Add("ATIVIDADE RECENTE", "RECENT ACTIVITY", "ACTIVIDAD RECIENTE");
        Add("DIAS JOGADOS", "DAYS PLAYED", "DÍAS JUGADOS");
        Add("CAPTURAS", "SCREENSHOTS", "CAPTURAS");
        Add("Prints que você tirou neste jogo na Steam.", "Screenshots you took in this game on Steam.", "Capturas que tomaste en este juego en Steam.");
        Add("Abrir no visualizador", "Open in viewer", "Abrir en el visor");
        Add("Fechar", "Close", "Cerrar");
        Add("Heatmap de atividade ativo localmente neste PC.", "Activity heatmap stored locally on this PC.", "Mapa de calor de actividad almacenado localmente en esta PC.");
        Add("Menos", "Less", "Menos");
        Add("Mais", "More", "Más");
        Add("PLATAFORMA", "PLATFORM", "PLATAFORMA");
        Add("REDE E DIAGNÓSTICO", "NETWORK & DIAGNOSTIC", "RED Y DIAGNÓSTICO");
        Add("HISTÓRICO DE MEDIÇÕES", "MEASUREMENT HISTORY", "HISTORIAL DE MEDICIONES");
        Add("Nenhuma medição registrada para este jogo nesta sessão.", "No measurements logged for this game in this session.", "Ninguna medición registrada para este juego en esta sesión.");
        Add("Medir agora", "Test now", "Medir ahora");

        Add("INTEGRAÇÃO LOCAL", "LOCAL INTEGRATION", "INTEGRACIÓN LOCAL");
        Add("Biblioteca em integração", "Library in integration", "Biblioteca en integración");
        Add("A leitura local dos jogos instalados ainda não foi conectada à interface WinUI. Nenhum jogo é exibido até a fonte real ficar disponível.",
            "Local reading of installed games has not yet been connected to WinUI. No games are displayed until real source is available.",
            "La lectura local de juegos instalados aún no se ha conectado a WinUI. No se muestra ningún juego hasta que la fuente real esté disponible.");
        Add("Diagnóstico indisponível", "Diagnostic unavailable", "Diagnóstico no disponible");
        Add("O motor compartilhado ainda não está conectado a esta interface. Nenhuma medição foi iniciada e nenhum resultado foi criado.",
            "Shared engine is not connected to this interface yet. No measurement was started and no result was created.",
            "El motor compartido aún no está conectado a esta interfaz. No se inició ninguna medición ni se creó ningún resultado.");

        Add("CATÁLOGO OFICIAL", "OFFICIAL CATALOG", "CATÁLOGO OFICIAL");
        Add("Catálogo de Jogos", "Games Catalog", "Catálogo de Juegos");
        Add("Escolha um contexto de diagnóstico quando a fonte local estiver disponível.",
            "Choose a diagnostic context when the local source is available.",
            "Elige un contexto de diagnóstico cuando la fuente local esté disponible.");
        Add("Buscar no catálogo", "Search catalog", "Buscar en el catálogo");
        Add("Catálogo indisponível", "Catalog unavailable", "Catálogo no disponible");
        Add("O catálogo local ainda não respondeu. Esta tela não inventa jogos, endpoints ou compatibilidade.",
            "Local catalog has not responded yet. This screen does not invent games, endpoints or compatibility.",
            "El catálogo local aún no respondió. Esta pantalla no inventa juegos, endpoints ni compatibilidad.");
        Add("Nenhum jogo no catálogo", "No games in catalog", "Ningún juego en el catálogo");
        Add("O catálogo local não retornou jogos compatíveis.", "Local catalog did not return compatible games.", "El catálogo local no devolvió juegos compatibles.");
        Add("TESTAR", "CHECK", "PROBAR");
        Add("Testar contexto do jogo", "Check game context", "Probar contexto del juego");

        // Home Windows: jogos e informações disponíveis neste PC.
        Add("INSTALADOS", "INSTALLED", "INSTALADOS");
        Add("ATIVIDADE CONHECIDA", "KNOWN ACTIVITY", "ACTIVIDAD CONOCIDA");
        Add("Nenhuma atividade conhecida para este jogo.", "No known activity for this game.", "No hay actividad conocida de este juego.");
        Add("Última atividade: {0}", "Last activity: {0}", "Última actividad: {0}");
        Add("HISTÓRICO DE TESTES", "TEST HISTORY", "HISTORIAL DE MEDICIONES");
        Add("Sem testes válidos deste jogo.", "No valid tests for this game.", "No hay mediciones válidas de este juego.");
        Add("Última leitura: {0}", "Latest reading: {0}", "Última medición: {0}");
        Add("Dados insuficientes para mostrar tendência.", "Not enough data to show a trend.", "No hay datos suficientes para mostrar una tendencia.");
        Add("STATUS DAS PLATAFORMAS", "PLATFORM STATUS", "ESTADO DE LAS PLATAFORMAS");
        Add("Não verificado", "Not checked", "Sin verificar");
        Add("Galeria local", "Local gallery", "Galería local");
        Add("Abrir Biblioteca", "Open library", "Abrir biblioteca");
        Add("Abrir teste geral", "Open general test", "Abrir medición general");
        Add("Abrir Histórico", "Open history", "Abrir historial");
        Add("Abrir Ajustes", "Open settings", "Abrir ajustes");
        Add("Operacional", "Operational", "Operativo");
        Add("Degradado", "Degraded", "Degradado");
        Add("Indisponível", "Unavailable", "No disponible");
        Add("Consulta do site; não cobre todos os serviços da plataforma.", "Site query; does not cover every platform service.", "Consulta del sitio; no cubre todos los servicios de la plataforma.");
        Add("Histórico de testes deste jogo.", "Test history for this game.", "Historial de mediciones de este juego.");
        Add("Somente última atividade conhecida.", "Only the last known activity.", "Solo la última actividad conocida.");
        Add("Sem atividade disponível.", "No activity available.", "No hay actividad disponible.");
        Add("Pings de testes distintos; não é monitoramento ao vivo.", "Ping from separate tests; not live monitoring.", "Ping de mediciones separadas; no es monitoreo en vivo.");
        Add("Abrir detalhes do jogo", "Open game details", "Abrir detalles del juego");
        Add("Consultando…", "Checking…", "Consultando…");
        Add("Status desatualizado", "Status out of date", "Estado desactualizado");
        Add("Status indisponível", "Status unavailable", "Estado no disponible");
        Add("Demais dias: sem dados.", "Other days: no data.", "Otros días: sin datos.");
        Add("ESTE PC", "THIS PC", "ESTA PC");
        Add("SEU PC", "YOUR PC", "TU PC");
        Add("Leituras da sua conexão e da atividade conhecida na biblioteca local.", "Your connection readings and known activity in your local library.", "Las mediciones de tu conexión y la actividad conocida de tu biblioteca local.");
        Add("Ver histórico", "View history", "Ver historial");
        Add("Sem medições válidas ainda.", "No valid tests yet.", "Aún no hay mediciones válidas.");
        Add("Leitura disponível: {0}", "Available reading: {0}", "Medición disponible: {0}");
        Add("{0} medições sem data confiável.", "{0} tests without a reliable date.", "{0} mediciones sin fecha confiable.");
        Add("Pings de medições distintas; não é monitoramento ao vivo.", "Ping from separate tests; not live monitoring.", "Ping de mediciones separadas; no es monitoreo en vivo.");
        Add("CAPTURAS LOCAIS", "LOCAL SCREENSHOTS", "CAPTURAS LOCALES");
        Add("GALERIA", "GALLERY", "GALERÍA");
        Add("Capturas reais salvas no seu PC.", "Real screenshots saved on your PC.", "Capturas reales guardadas en tu PC.");
        Add("Nenhuma captura local ainda.", "No local screenshots yet.", "Aún no hay capturas locales.");
        Add("As capturas locais disponíveis nos jogos conhecidos aparecem aqui.", "Available local screenshots from known games appear here.", "Las capturas locales disponibles de los juegos conocidos aparecen aquí.");
        Add("Carregando capturas", "Loading screenshots", "Cargando capturas");

        // Widgets da tela Início
        Add("ÚLTIMO TESTE", "LAST TEST", "ÚLTIMA PRUEBA");
        Add("QUALIDADE DA ROTA", "ROUTE QUALITY", "CALIDAD DE RUTA");
        Add("ÚLTIMA ATIVIDADE", "RECENT ACTIVITY", "ACTIVIDAD RECIENTE");
        Add("CAPTURAS", "SCREENSHOTS", "CAPTURAS");
        Add("FAVORITOS", "FAVORITES", "FAVORITOS");
        Add("Nenhum teste ainda.", "No tests yet.", "Aún no hay pruebas.");
        Add("Status indisponível.", "Status unavailable.", "Estado no disponible.");
        Add("Sem teste ainda.", "No tests yet.", "Sin pruebas aún.");
        Add("Sem atividade registrada pelo launcher.", "No activity recorded by the launcher.", "Sin actividad registrada por el launcher.");
        Add("Nenhum favorito instalado ainda.", "No favorite installed games yet.", "Aún no hay favoritos instalados.");
        Add("Atualizar", "Refresh", "Actualizar");
        Add("Ver galeria", "View gallery", "Ver galería");
        Add("Detalhes", "Details", "Detalles");
        Add("MÍN", "MIN", "MÍN");
        Add("MÉD", "AVG", "MED");
        Add("MÁX", "MAX", "MÁX");
        Add("REGIÃO", "REGION", "REGIÓN");
        Add("TESTES RECENTES", "RECENT TESTS", "PRUEBAS RECIENTES");
        Add("hoje", "today", "hoy");
        Add("ontem", "yesterday", "ayer");
        Add("há {0} dias", "{0} days ago", "hace {0} días");
        Add("{0} testes · {1}", "{0} tests · {1}", "{0} pruebas · {1}");
        Add("{0} testes", "{0} tests", "{0} pruebas");
        Add("{0} capturas", "{0} screenshots", "{0} capturas");
        Add("{0} favoritos", "{0} favorites", "{0} favoritos");
        Add("{0} jogos instalados", "{0} installed games", "{0} juegos instalados");
        Add("Consulta do site · atualizado {0:HH:mm}", "Site query · updated {0:HH:mm}", "Consulta del sitio · actualizado {0:HH:mm}");
        Add("Captura de {0}", "Screenshot of {0}", "Captura de {0}");
        Add("Status das plataformas desatualizado.", "Platform status out of date.", "Estado de plataformas desactualizado.");
        Add("todos os serviços operacionais", "all services operational", "todos los servicios operativos");
        Add("instabilidade detectada", "instability detected", "inestabilidad detectada");
        Add("Último teste: {0:0.#} ms, {1}.", "Last test: {0:0.#} ms, {1}.", "Última prueba: {0:0.#} ms, {1}.");
        Add("Status das plataformas: {0}.", "Platform status: {0}.", "Estado de las plataformas: {0}.");
        Add("Qualidade da rota: jitter {0}, perda {1}, região {2}.", "Route quality: jitter {0}, loss {1}, region {2}.", "Calidad de ruta: jitter {0}, pérdida {1}, región {2}.");
        Add("Última atividade: {0} ({1}).", "Recent activity: {0} ({1}).", "Actividad reciente: {0} ({1}).");
        Add("Última atividade: {0}, {1}.", "Recent activity: {0}, {1}.", "Actividad reciente: {0}, {1}.");
        Add("{0} capturas salvas.", "{0} saved screenshots.", "{0} capturas guardadas.");
        Add("{0} favoritos instalados.", "{0} installed favorites.", "{0} favoritos instalados.");
        Add("Não foi possível carregar as capturas agora.", "Couldn't load screenshots right now.", "No se pudieron cargar las capturas ahora.");

        // -------------------------------------------------------------
        // Gêneros de loja (Steam e Microsoft Store)
        // -------------------------------------------------------------
        Add("Simulação", "Simulation", "Simulación");
        Add("Ação", "Action", "Acción");
        Add("Aventura", "Adventure", "Aventura");
        Add("Estratégia", "Strategy", "Estrategia");
        Add("RPG", "RPG", "Rol");
        Add("Corrida", "Racing", "Carreras");
        Add("Esportes", "Sports", "Deportes");
        Add("Casual", "Casual", "Casual");
        Add("Indie", "Indie", "Indie");
        Add("Luta", "Fighting", "Lucha");
        Add("Tiro", "Shooter", "Disparos");
        Add("Plataforma", "Platformer", "Plataformas");
        Add("Cartas e tabuleiro", "Card & board", "Cartas y tablero");
        Add("Clássicos", "Classics", "Clásicos");
        Add("Quebra-cabeça", "Puzzle & trivia", "Rompecabezas");
        Add("Gratuito para jogar", "Free to Play", "Gratis para jugar");
        Add("Acesso Antecipado", "Early Access", "Acceso anticipado");
        Add("Multijogador Massivo", "Massively Multiplayer", "Multijugador masivo");
        Add("ESTABILIDADE DA REDE", "NETWORK STABILITY", "ESTABILIDAD DE LA RED");
        Add("ESTABILIDADE NO JOGO", "IN-GAME STABILITY", "ESTABILIDAD EN EL JUEGO");
        Add("Rede estável", "Stable network", "Red estable");
        Add("Condições instáveis", "Unstable conditions", "Condiciones inestables");
        Add("Rede instável", "Unstable network", "Red inestable");
        Add("{0}% estável", "{0}% stable", "{0}% estable");
        Add("{0}% estável em {1} medições", "{0}% stable across {1} tests", "{0}% estable en {1} mediciones");
        Add("{0}% estável em {1} medição", "{0}% stable across {1} test", "{0}% estable en {1} medición");
        Add("Estabilidade: {0} ({1}%), último ping {2:0.#} ms.", "Stability: {0} ({1}%), latest ping {2:0.#} ms.", "Estabilidad: {0} ({1}%), último ping {2:0.#} ms.");
        Add("Visão geral", "Overview", "Vista general");
        Add("Ver detalhes", "See details", "Ver detalles");
        Add("Ver detalhes da estabilidade", "See stability details", "Ver detalles de estabilidad");
        Add("PING", "PING", "PING");
        Add("PING MÉD", "AVG PING", "PING PROM");
        Add("7 dias", "7 days", "7 días");
        Add("14 dias", "14 days", "14 días");
        Add("30 dias", "30 days", "30 días");
        Add("Todas as redes", "All networks", "Todas las redes");
        Add("Wi-Fi", "Wi-Fi", "Wi-Fi");
        Add("Rede móvel", "Cellular", "Red móvil");
        Add("Ethernet", "Ethernet", "Ethernet");
        Add("Poucas medições ainda", "Few measurements yet", "Pocas mediciones aún");
        Add("Faça pelo menos 3 testes na mesma rede para ver a evolução.", "Run at least 3 tests on the same network to see trends.", "Haz al menos 3 pruebas en la misma red para ver la evolución.");
        Add("1 inconclusivo", "1 inconclusive", "1 no concluyente");
        Add("{0} inconclusivos", "{0} inconclusive", "{0} no concluyentes");
        Add("Ordenar: Mais jogados", "Sort: Most played", "Ordenar: Más jugados");
        Add("Baixando atualização", "Downloading update", "Descargando actualización");
        Add("Atualização pendente", "Update pending", "Actualización pendiente");
        Add("Baixando", "Downloading", "Descargando");
        Add("Atualização", "Update", "Actualización");
        Add("{0:N0} jogando agora", "{0:N0} playing now", "{0:N0} jugando ahora");
        Add("ATUALIZAÇÕES E NOTÍCIAS", "UPDATES & NEWS", "ACTUALIZACIONES Y NOTICIAS");
        Add("CAPTURAS DA LOJA", "STORE SCREENSHOTS", "CAPTURAS DE LA TIENDA");
        Add("Imagens divulgadas pela loja oficial.", "Screenshots published by the official store.", "Imágenes publicadas por la tienda oficial.");
        Add("Abrir no navegador", "Open in browser", "Abrir en el navegador");
        Add("TEMPO JOGADO", "PLAYTIME", "TIEMPO JUGADO");
        Add("TAMANHO NO DISCO", "DISK SIZE", "TAMAÑO EN DISCO");
        Add("ESTADO NO LAUNCHER", "LAUNCHER STATUS", "ESTADO EN EL LAUNCHER");
        Add("CONTROLE", "CONTROLLER", "MANDO");
        Add("Suporte completo", "Full support", "Total");
        Add("Parcial", "Partial support", "Parcial");
        Add("AVALIAÇÃO", "REVIEWS", "VALORACIÓN");
        Add("{0:N0} análises", "{0:N0} reviews", "{0:N0} reseñas");
        Add("RECURSOS", "FEATURES", "FUNCIONES");
        Add("Nuvem", "Cloud saves", "Guardado en la nube");
        Add("IDIOMA PT-BR", "PT-BR LANGUAGE", "IDIOMA PT-BR");
        Add("Disponível", "Available", "Disponible");
        Add("REQUISITOS MÍNIMOS", "MINIMUM REQUIREMENTS", "REQUISITOS MÍNIMOS");
        Add("Jogo solo, sem servidor para medir", "Solo game, no server to measure", "Juego individual, sin servidor para medir");
        Add("Download ativo detectado no launcher ({0}). Isso pode elevar ping e jitter durante o teste.", "Active launcher download detected ({0}). This may increase ping and jitter during the test.", "Descarga activa detectada en el launcher ({0}). Esto puede elevar el ping y el jitter durante la prueba.");

        // -------------------------------------------------------------
        // Navegação no topo (Etapa 4A) e Raio-X
        // -------------------------------------------------------------
        Add("Jogos", "Games", "Juegos");
        Add("Raio-X", "X-ray", "Rayos X");
        Add("Cabo", "Cable", "Cable");
        Add("Sem rede", "No network", "Sin red");
        Add("Navegação principal", "Main navigation", "Navegación principal");
        Add("Selecionado", "Selected", "Seleccionado");
        Add("Conexão: {0}", "Connection: {0}", "Conexión: {0}");
        Add("Tela cheia", "Full screen", "Pantalla completa");
        Add("Modo janela", "Windowed mode", "Modo ventana");
        Add("RAIO-X DA CONEXÃO", "CONNECTION X-RAY", "RAYOS X DE LA CONEXIÓN");
        Add("REDE OBSERVADA NESTE PC", "NETWORK OBSERVED ON THIS PC", "RED OBSERVADA EN ESTA PC");
        Add("CONEXÃO", "CONNECTION", "CONEXIÓN");
        Add("IP LOCAL", "LOCAL IP", "IP LOCAL");
        Add("ROTEADOR", "ROUTER", "ROUTER");
        Add("As abas de Internet, Servidor e Minha rede entram na etapa do Raio-X.", "Internet, Server, and My network tabs arrive in the X-ray stage.", "Las pestañas Internet, Servidor y Mi red llegan en la etapa de Rayos X.");

        // -------------------------------------------------------------
        // Início, Jogos e Neste PC (Etapa 4B)
        // -------------------------------------------------------------
        Add("DÁ PRA JOGAR AGORA?", "CAN YOU PLAY RIGHT NOW?", "¿SE PUEDE JUGAR AHORA?");
        Add("PRIMEIRO TESTE", "FIRST TEST", "PRIMERA PRUEBA");
        Add("Último teste · {0}", "Last test · {0}", "Última prueba · {0}");
        Add("Último teste · PC", "Last test · PC", "Última prueba · PC");
        Add("Estimativa", "Estimate", "Estimación");
        Add("Último jogo · {0} · {1}", "Last game · {0} · {1}", "Último juego · {0} · {1}");
        Add("Último jogo · {0}", "Last game · {0}", "Último juego · {0}");
        Add("instável", "unstable", "inestable");
        Add("Instável", "Unstable", "Inestable");
        Add("fora do ar", "outage", "fuera de servicio");
        Add("Fora do ar", "Outage", "Fuera de servicio");
        Add("sem dados", "no data", "sin datos");
        Add("Sem dados", "No data", "Sin datos");
        Add("agora", "just now", "ahora");
        Add("há {0} min", "{0} min ago", "hace {0} min");
        Add("há {0} h", "{0} h ago", "hace {0} h");
        Add("hoje, {0}", "today, {0}", "hoy, {0}");
        Add("ontem, {0}", "yesterday, {0}", "ayer, {0}");
        Add("Abrir jogo", "Open game", "Abrir juego");
        Add("Trocar jogo", "Change game", "Cambiar juego");
        Add("ACESSO RÁPIDO · TESTA EM 1 CLIQUE", "QUICK ACCESS · 1-CLICK TEST", "ACCESO RÁPIDO · PRUEBA EN 1 CLIC");
        Add("POPULARES", "POPULAR", "POPULARES");
        Add("Catálogo salvo no PC", "Catalog saved on PC", "Catálogo guardado en esta PC");
        Add("Carregando jogos…", "Loading games…", "Cargando juegos…");
        Add("Não deu pra carregar os jogos", "Could not load games", "No se pudieron cargar los juegos");
        Add("Conecte à internet uma vez. Depois a lista fica salva neste PC.", "Connect to the internet once. After that, the list stays saved on this PC.", "Conéctate a internet una vez. Después, la lista queda guardada en esta PC.");
        Add("TENTAR DE NOVO", "TRY AGAIN", "INTENTAR DE NUEVO");
        Add("Faça um teste geral ou escolha um jogo para ver como está sua rota.", "Run a general test or pick a game to check your route.", "Haz una prueba general o elige un juego para ver cómo está tu ruta.");
        Add("TESTAR AGORA", "TEST NOW", "PROBAR AHORA");
        Add("Escolher jogo", "Choose game", "Elegir juego");
        Add("Testar {0} agora", "Test {0} now", "Probar {0} ahora");
        Add("Acesso rápido", "Quick access", "Acceso rápido");
        Add("Adicionar", "Add", "Agregar");
        Add("Adicionar jogo ao Acesso Rápido", "Add game to Quick Access", "Agregar juego a Acceso Rápido");
        Add("O primeiro teste completo aparece aqui.", "Your first complete test appears here.", "Tu primera prueba completa aparecerá aquí.");
        Add("Último teste: nenhum teste ainda", "Last test: no tests yet", "Última prueba: sin pruebas aún");
        Add("Último teste", "Last test", "Última prueba");
        Add("Status das plataformas indisponível", "Platform status unavailable", "Estado de plataformas no disponible");
        Add("NO PC", "ON PC", "EN PC");
        Add("Remover {0} do Acesso Rápido", "Remove {0} from Quick Access", "Quitar {0} de Acceso Rápido");
        Add("Adicionar {0} ao Acesso Rápido", "Add {0} to Quick Access", "Agregar {0} a Acceso Rápido");
        Add("Limite de 3 jogos", "3-game limit", "Límite de 3 juegos");
        Add("Escolha qual sai para entrar {0}:", "Choose which one leaves to add {0}:", "Elige cuál sale para agregar {0}:");
        Add("Substituir", "Replace", "Reemplazar");
        Add("Substituir {0}", "Replace {0}", "Reemplazar {0}");
        Add("NENHUM JOGO NO PC", "NO GAMES ON PC", "SIN JUEGOS EN ESTA PC");
        Add("Não achamos jogos instalados", "No installed games found", "No encontramos juegos instalados");
        Add("Escolha pelo catálogo ou procure de novo em Steam, Epic e Xbox.", "Pick from the catalog or scan Steam, Epic, and Xbox again.", "Elige desde el catálogo o vuelve a buscar en Steam, Epic y Xbox.");
        Add("ESCOLHER JOGO", "CHOOSE GAME", "ELEGIR JUEGO");
        Add("Procurar de novo", "Scan again", "Buscar de nuevo");
        Add("Nenhum jogo neste PC corresponde à busca.", "No games on this PC match your search.", "Ningún juego en esta PC coincide con la búsqueda.");
        Add("Mede sua conexão, não o servidor do jogo", "Measures your connection, not the game server", "Mide tu conexión, no el servidor del juego");
        Add("Sem servidor para medir", "No server to measure", "Sin servidor para medir");
        Add("COM TESTE DO JOGO · {0}", "WITH GAME TEST · {0}", "CON PRUEBA DEL JUEGO · {0}");
        Add("SÓ CONEXÃO GERAL · {0}", "GENERAL CONNECTION ONLY · {0}", "SOLO CONEXIÓN GENERAL · {0}");
        Add("JOGO SOLO · {0}", "SOLO GAME · {0}", "JUEGO INDIVIDUAL · {0}");
        Add("Estimativa regional medida pelo PC", "Regional estimate measured from PC", "Estimación regional medida desde la PC");
        Add("Jogar", "Play", "Jugar");
        Add("Testar", "Test", "Probar");
        Add("Testar {0} (estimativa)", "Test {0} (estimate)", "Probar {0} (estimación)");
        Add("Testar {0}", "Test {0}", "Probar {0}");
        Add("Testar conexão para {0}", "Test connection for {0}", "Probar conexión para {0}");
        Add("Todos", "All", "Todos");
        Add("Neste PC", "On this PC", "En esta PC");
        Add("PC e console", "PC & console", "PC y consola");
        Add("Mobile", "Mobile", "Móvil");
        Add("JOGOS", "GAMES", "JUEGOS");
        Add("Buscar jogo", "Search game", "Buscar juego");
        Add("Nome A–Z", "Name A–Z", "Nombre A–Z");
        Add("Nome Z–A", "Name Z–A", "Nombre Z–A");
        Add("Catálogo salvo no PC · sem atualização agora", "Catalog saved on PC · offline right now", "Catálogo guardado en esta PC · sin actualización ahora");
        Add("PRIMEIRA ABERTURA SEM INTERNET", "FIRST LAUNCH WITHOUT INTERNET", "PRIMERA APERTURA SIN INTERNET");
        Add("ACESSO RÁPIDO {0}/{1}", "QUICK ACCESS {0}/{1}", "ACCESO RÁPIDO {0}/{1}");
        Add("Vazio", "Empty", "Vacío");
        Add("Z–A", "Z–A", "Z–A");
        Add("A–Z", "A–Z", "A–Z");
        Add("TODOS OS JOGOS · {0} · {1}", "ALL GAMES · {0} · {1}", "TODOS LOS JUEGOS · {0} · {1}");
        Add("Jogo inválido.", "Invalid game.", "Juego inválido.");

        // -------------------------------------------------------------
        // Fluxo de Teste (Etapa 4C)
        // -------------------------------------------------------------
        Add("Desconhecida", "Unknown", "Desconocida");
        Add("conectado por cabo", "connected via cable", "conectado por cable");
        Add("conectado por Wi-Fi", "connected via Wi-Fi", "conectado por Wi-Fi");
        Add("conectado por rede móvel", "connected via cellular", "conectado por red móvil");
        Add("conexão desconhecida", "unknown connection", "conexión desconocida");
        Add("Teste geral · {0}", "General test · {0}", "Prueba general · {0}");
        Add("Instalado neste PC · {0}", "Installed on this PC · {0}", "Instalado en esta PC · {0}");
        Add("No catálogo · {0}", "In catalog · {0}", "En el catálogo · {0}");
        Add("Automático", "Automatic", "Automático");
        Add("Escolher servidor", "Choose server", "Elegir servidor");
        Add("{0} · automático", "{0} · automatic", "{0} · automático");
        Add("Mais próximo · automático", "Nearest · automatic", "Más cercano · automático");
        Add("{0} · fixo em Ajustes", "{0} · fixed in Settings", "{0} · fijo en Ajustes");
        Add("{0} · lembrado", "{0} · remembered", "{0} · recordado");
        Add("{0} · sugerido", "{0} · suggested", "{0} · sugerido");
        Add("MODO", "MODE", "MODO");
        Add("SERVIDOR", "SERVER", "SERVIDOR");
        Add("Completo · até 35 s", "Complete · up to 35 s", "Completa · hasta 35 s");
        Add("Rápido · 20 s", "Quick · 20 s", "Rápida · 20 s");
        Add("Mudar", "Change", "Cambiar");
        Add("Mudar servidor", "Change server", "Cambiar servidor");
        Add("Carregando…", "Loading…", "Cargando…");
        Add("Não foi possível consultar os servidores agora.", "Could not check servers right now.", "No se pudieron consultar los servidores ahora.");
        Add("CONEXÃO LIMITADA OU MÓVEL", "METERED OR MOBILE CONNECTION", "CONEXIÓN LIMITADA O MÓVIL");
        Add("Uso de dados", "Data usage", "Uso de datos");
        Add("O teste completo usa até 50 MB para testar a conexão sob carga. Deseja continuar?",
            "The complete test uses up to 50 MB to test the connection under load. Do you want to continue?",
            "La prueba completa usa hasta 50 MB para probar la conexión bajo carga. ¿Quieres continuar?");
        Add("No Teste Rápido (20 s) não há download de carga.",
            "Quick Test (20 s) does not run a load download.",
            "En la Prueba Rápida (20 s) no hay descarga de carga.");
        Add("Continuar", "Continue", "Continuar");
        Add("Usar Teste Rápido (20 s)", "Use Quick Test (20 s)", "Usar Prueba Rápida (20 s)");

        Add("ESCOLHA O SERVIDOR", "CHOOSE SERVER", "ELIGE EL SERVIDOR");
        Add("{0} · vale para este teste", "{0} · applies to this test", "{0} · aplica para esta prueba");
        Add("Lagcheck mede o caminho até a região. Não é o servidor da sua partida.",
            "Lagcheck measures the path to the region. It is not your match server.",
            "Lagcheck mide la ruta hasta la región. No es el servidor de tu partida.");
        Add("Região confirmada do jogo", "Confirmed game region", "Región confirmada del juego");
        Add("Sugerido para onde você está", "Suggested for your location", "Sugerido para tu ubicación");
        Add("Medida pela região AWS mais próxima", "Measured via the nearest AWS region", "Medida por la región AWS más cercana");
        Add("ESCOLHA UMA CIDADE", "CHOOSE A CITY", "ELIGE UNA CIUDAD");
        Add("Escolha uma cidade", "Choose a city", "Elige una ciudad");
        Add("TESTAR EM {0}", "TEST IN {0}", "PROBAR EN {0}");
        Add("Testar em {0}", "Test in {0}", "Probar en {0}");

        Add("Rota de referência", "Reference route", "Ruta de referencia");
        Add("Wi-Fi local", "Local Wi-Fi", "Wi-Fi local");
        Add("Rota em repouso", "Idle route", "Ruta en reposo");
        Add("ESCOLHENDO ROTA", "CHOOSING ROUTE", "ELIGIENDO RUTA");
        Add("WI-FI LOCAL", "LOCAL WI-FI", "WI-FI LOCAL");
        Add("MEDINDO A ROTA", "MEASURING ROUTE", "MIDIENDO LA RUTA");
        Add("MEDINDO", "MEASURING", "MIDIENDO");
        Add("TESTE RÁPIDO", "QUICK TEST", "PRUEBA RÁPIDA");
        Add("20 s", "20 s", "20 s");
        Add("Rede local · Wi-Fi", "Local network · Wi-Fi", "Red local · Wi-Fi");
        Add("Parado: {0:0} ms", "Idle: {0:0} ms", "En reposo: {0:0} ms");
        Add("Rede parada", "Idle network", "Red en reposo");
        Add("Baixando para ver se o ping sobe", "Downloading to see if ping rises", "Descargando para ver si sube el ping");
        Add("Rede ocupada", "Busy network", "Red ocupada");
        Add("REDE LOCAL", "LOCAL NETWORK", "RED LOCAL");
        Add("REDE PARADA", "IDLE NETWORK", "RED EN REPOSO");
        Add("REDE OCUPADA", "BUSY NETWORK", "RED OCUPADA");
        Add("TESTE COMPLETO", "COMPLETE TEST", "PRUEBA COMPLETA");
        Add("até 35 s", "up to 35 s", "hasta 35 s");
        Add("PING AGORA", "PING NOW", "PING AHORA");
        Add("Cancelar · Esc", "Cancel · Esc", "Cancelar · Esc");
        Add("Cancelar teste", "Cancel test", "Cancelar prueba");
        Add("Progresso {0} por cento", "Progress {0} percent", "Progreso {0} por ciento");

        Add("{0} de {1} respostas chegaram", "{0} of {1} replies arrived", "Llegaron {0} de {1} respuestas");
        Add("Apenas quantas respostas UDP chegaram antes do encerramento.",
            "Only how many UDP replies arrived before ending.",
            "Solo cuántas respuestas UDP llegaron antes de terminar.");
        Add("Latência, jitter e perda até a região medida via UDP.",
            "Latency, jitter, and loss to the measured region over UDP.",
            "Latencia, jitter y pérdida hasta la región medida por UDP.");
        Add("Não é o ping real do servidor da sua partida nem garante desempenho futuro.",
            "It is not the real ping of your match server and does not guarantee future performance.",
            "No es el ping real del servidor de tu partida ni garantiza el rendimiento futuro.");
        Add("Ping", "Ping", "Ping");
        Add("Jitter", "Jitter", "Jitter");
        Add("Perda", "Loss", "Pérdida");
        Add("Rota medida até {0}.", "Route measured to {0}.", "Ruta medida hasta {0}.");
        Add("Ping típico", "Typical ping", "Ping típico");
        Add("Maior resposta", "Peak reply", "Respuesta máxima");
        Add("{0} respostas válidas", "{0} valid replies", "{0} respuestas válidas");
        Add("Wi-Fi local: {0:0} ms (máx {1:0} ms)", "Local Wi-Fi: {0:0} ms (max {1:0} ms)", "Wi-Fi local: {0:0} ms (máx {1:0} ms)");
        Add("Wi-Fi local: respostas insuficientes", "Local Wi-Fi: insufficient replies", "Wi-Fi local: respuestas insuficientes");
        Add("Leitura de 20 s, só com a rede parada", "20 s reading, idle network only", "Lectura de 20 s, solo con la red en reposo");
        Add("Não entra no histórico e não dá veredito", "Not saved to history and gives no verdict", "No entra al historial y no da veredicto");
        Add("Encerrado no limite de 20 s.", "Ended at the 20 s limit.", "Finalizado al límite de 20 s.");
        Add("O ping até {0} nestes 20 s, com a rede parada.", "Ping to {0} in these 20 s while idle.", "El ping hasta {0} en estos 20 s, en reposo.");
        Add("Apenas quantas respostas UDP chegaram dentro de 20 s.", "Only how many UDP replies arrived within 20 s.", "Solo cuántas respuestas UDP llegaron en 20 s.");
        Add("Como fica com a rede ocupada, nem o servidor da partida.",
            "How it behaves under load, nor your match server.",
            "Cómo queda con la red ocupada, ni el servidor de la partida.");
        Add("Para este jogo sem versão nativa de PC, é uma estimativa regional medida pelo computador.",
            "For this game without a native PC version, it is a regional estimate measured from your computer.",
            "Para este juego sin versión nativa de PC, es una estimación regional medida desde tu computadora.");
        Add("LEITURA RÁPIDA", "QUICK READING", "LECTURA RÁPIDA");
        Add("NÃO FOI POSSÍVEL MEDIR", "COULD NOT MEASURE", "NO SE PUDO MEDIR");
        Add("Leitura em repouso até {0}.", "Idle reading to {0}.", "Lectura en reposo hasta {0}.");
        Add("Faltaram respostas UDP válidas nos 20 s para resumir o ping.",
            "Too few valid UDP replies in 20 s to summarize ping.",
            "Faltaron respuestas UDP válidas en los 20 s para resumir el ping.");

        Add("ESTIMATIVA", "ESTIMATE", "ESTIMACIÓN");
        Add("Estimativa regional medida pelo computador (sem versão nativa de PC).",
            "Regional estimate measured from your computer (no native PC version).",
            "Estimación regional medida desde la computadora (sin versión nativa de PC).");
        Add("Firewall, antivírus ou VPN podem bloquear o teste.",
            "Firewall, antivirus, or VPN may block the test.",
            "Firewall, antivirus o VPN pueden bloquear la prueba.");
        Add("Sem base suficiente, não há nota nem recomendação.",
            "Without enough data, there is no score or recommendation.",
            "Sin base suficiente, no hay puntuación ni recomendación.");
        Add("Abrir Raio-X", "Open X-ray", "Abrir Rayos X");
        Add("Voltar ao início", "Back to home", "Volver al inicio");
        Add("Testar de novo", "Test again", "Probar de nuevo");
        Add("TESTAR DE NOVO", "TEST AGAIN", "PROBAR DE NUEVO");
        Add("Jogar mesmo assim", "Play anyway", "Jugar igual");
        Add("FAZER TESTE COMPLETO", "RUN COMPLETE TEST", "HACER PRUEBA COMPLETA");
        Add("Repetir rápido", "Repeat quick test", "Repetir rápida");
        Add("Região do jogo · {0}", "Game region · {0}", "Región del juego · {0}");
        Add("Rota de referência · {0}", "Reference route · {0}", "Ruta de referencia · {0}");
        Add("PROVA", "PROVES", "PRUEBA");
        Add("NÃO PROVA", "DOES NOT PROVE", "NO PRUEBA");
        Add("PING NESTE TESTE · PARADO E COM A REDE OCUPADA",
            "PING IN THIS TEST · IDLE AND UNDER LOAD",
            "PING EN ESTA PRUEBA · EN REPOSO Y BAJO CARGA");

        Add("95% das respostas até", "95% of replies within", "95% de respuestas hasta");
        Add("99% das respostas até", "99% of replies within", "99% de respuestas hasta");
        Add("Maior pico", "Highest spike", "Pico máximo");
        Add("Fora de ordem", "Out of order", "Fuera de orden");
        Add("Respostas", "Replies", "Respuestas");
        Add("{0} de {1}", "{0} of {1}", "{0} de {1}");
        Add("Sem resposta (timeout)", "Timed out", "Sin respuesta (timeout)");
        Add("Nota (0 a 100)", "Score (0 to 100)", "Puntuación (0 a 100)");
        Add("Peso principal", "Main factor", "Factor principal");
        Add("Usos adequados", "Suitable uses", "Usos adecuados");
        Add("Região do jogo", "Game region", "Región del juego");
        Add("Protocolo", "Protocol", "Protocolo");
        Add("Tipo", "Type", "Tipo");
        Add("Versão da regra", "Rule version", "Versión de la regla");
        Add("DETALHES TÉCNICOS", "TECHNICAL DETAILS", "DETALLES TÉCNICOS");
        Add("Copiar", "Copy", "Copiar");
        Add("Voltar ao resultado", "Back to result", "Volver al resultado");
        Add("Copiar detalhes técnicos", "Copy technical details", "Copiar detalles técnicos");
        Add("PARADO · {0} RESPOSTAS", "IDLE · {0} REPLIES", "EN REPOSO · {0} RESPUESTAS");
        Add("COM A REDE OCUPADA · {0} RESPOSTAS", "UNDER LOAD · {0} REPLIES", "BAJO CARGA · {0} RESPUESTAS");
        Add("O QUE ENCONTRAMOS", "WHAT WE FOUND", "LO QUE ENCONTRAMOS");
        Add("PRÓXIMOS PASSOS", "NEXT STEPS", "PRÓXIMOS PASOS");

        Add("O download sob carga não conseguiu transferir dados.",
            "The load download could not transfer data.",
            "La descarga bajo carga no pudo transferir datos.");
        Add("A rede ocupada não teve respostas suficientes para avaliar.",
            "The busy network phase did not get enough replies to evaluate.",
            "La red ocupada no tuvo respuestas suficientes para evaluar.");
        Add("Muitas sondas ficaram sem resposta durante o teste.",
            "Too many probes went unanswered during the test.",
            "Muchas sondas quedaron sin respuesta durante la prueba.");
        Add("Faltaram respostas UDP suficientes para avaliar a rota.",
            "Not enough UDP replies arrived to evaluate the route.",
            "Faltaron respuestas UDP suficientes para evaluar la ruta.");
        Add("Não recebemos respostas suficientes para avaliar sua rota com segurança.",
            "We didn't receive enough valid replies to evaluate your route reliably.",
            "No recibimos suficientes respuestas válidas para evaluar tu ruta con seguridad.");

        Add("Não foi possível consultar os servidores.", "Could not query servers.", "No se pudieron consultar los servidores.");
        Add("Não foi possível iniciar a medição agora.", "Could not start the test right now.", "No se pudo iniciar la medición ahora.");
        Add("Teste cancelado para escolher outro servidor.", "Test cancelled to pick another server.", "Prueba cancelada para elegir otro servidor.");
        Add("Nada foi salvo.", "Nothing was saved.", "No se guardó nada.");
        Add("REDE MUDOU NO MEIO", "NETWORK CHANGED MID-TEST", "LA RED CAMBIÓ EN MEDIO");
        Add("A conexão mudou", "Connection changed", "La conexión cambió");
        Add("O teste foi cancelado e a leitura parcial descartada.",
            "The test was cancelled and the partial reading was discarded.",
            "La prueba fue cancelada y la lectura parcial descartada.");
        Add("PC EM SUSPENSÃO", "PC SUSPENDED", "PC EN SUSPENSIÓN");
        Add("O PC entrou em suspensão", "PC went to sleep", "La PC entró en suspensión");
        Add("CANCELADO", "CANCELLED", "CANCELADO");
        Add("Teste cancelado", "Test cancelled", "Prueba cancelada");
        Add("SERVIDOR ALTERADO", "SERVER CHANGED", "SERVIDOR CAMBIADO");
        Add("Escolha cancelada", "Selection cancelled", "Selección cancelada");
        Add("Nenhuma leitura parcial foi mantida.", "No partial reading was kept.", "No se conservó ninguna lectura parcial.");
        Add("NÃO FOI POSSÍVEL CONCLUIR", "COULD NOT COMPLETE", "NO SE PUDO COMPLETAR");
        Add("Não deu pra iniciar o teste", "Could not start the test", "No se pudo iniciar la prueba");
        Add("Verifique sua conexão e tente de novo.", "Check your connection and try again.", "Comprueba tu conexión e inténtalo de nuevo.");

        // -------------------------------------------------------------
        // Etapa 5: Tela do Jogo, Histórico v2, Comparar, Compartilhar, Ajustes, Boas-vindas e Estados
        // -------------------------------------------------------------
        Add("Cabo", "Wired", "Cable");
        Add("Wi-Fi", "Wi-Fi", "Wi-Fi");
        Add("Rede móvel", "Mobile data", "Red móvil");
        Add("Outro", "Other", "Otro");
        Add("Sem medições", "No measurements yet", "Sin mediciones aún");
        Add("Rede estável", "Stable network", "Red estable");
        Add("Condições instáveis", "Unstable conditions", "Condiciones inestables");
        Add("Rede instável", "Unstable network", "Red inestable");
        Add("Poucas medições ainda", "Few measurements yet", "Pocas mediciones aún");
        Add("Medições de contextos diferentes", "Measurements from different contexts", "Mediciones de contextos diferentes");
        Add("A comparação mostra o que foi medido. Não aponta culpado.",
            "The comparison shows what was measured. It doesn't point blame.",
            "La comparación muestra lo que se midió. No señala culpables.");
        Add("{0}: igual", "{0}: unchanged", "{0}: igual");
        Add("{0}: {1} {2} menor", "{0}: {1} {2} lower", "{0}: {1} {2} menos");
        Add("{0}: {1} {2} maior", "{0}: {1} {2} higher", "{0}: {1} {2} más");
        Add("O serviço local de medição não respondeu. Tente de novo.",
            "The local measurement service did not respond. Try again.",
            "El servicio local de medición no respondió. Inténtalo de nuevo.");
        Add("Só jogos do catálogo ou o teste geral podem ser compartilhados.",
            "Only catalog games or the general test can be shared.",
            "Solo se pueden compartir juegos del catálogo o la prueba general.");
        Add("Medições inconclusivas não podem ser compartilhadas.",
            "Inconclusive measurements cannot be shared.",
            "Las mediciones inconclusas no se pueden compartir.");
        Add("Essa medição não está mais no histórico.",
            "This measurement is no longer in history.",
            "Esta medición ya no está en el historial.");
        Add("Medição cancelada.", "Measurement cancelled.", "Medición cancelada.");

        Add("COMPARAR TESTES", "COMPARE TESTS", "COMPARAR PRUEBAS");
        Add("Comparar testes", "Compare tests", "Comparar pruebas");
        Add("PRIMEIRO TESTE", "FIRST TEST", "PRIMERA PRUEBA");
        Add("SEGUNDO TESTE", "SECOND TEST", "SEGUNDA PRUEBA");
        Add("Comparando medições…", "Comparing measurements…", "Comparando mediciones…");
        Add("Voltar ao histórico", "Back to history", "Volver al historial");
        Add("Primeiro teste para comparar", "First test to compare", "Primera prueba para comparar");
        Add("Segundo teste para comparar", "Second test to compare", "Segunda prueba para comparar");
        Add("Poucas medições para comparar", "Too few measurements to compare", "Pocas mediciones para comparar");
        Add("Você precisa de pelo menos 2 testes válidos no histórico.",
            "You need at least 2 valid tests in history.",
            "Necesitas al menos 2 pruebas válidas en el historial.");
        Add("Escolha dois testes diferentes", "Choose two different tests", "Elige dos pruebas diferentes");
        Add("Selecione uma medição diferente em cada campo para comparar.",
            "Select a different measurement in each field to compare.",
            "Selecciona una medición diferente en cada campo para comparar.");
        Add("Não foi possível comparar agora", "Could not compare right now", "No se pudo comparar ahora");
        Add("O QUE MUDOU", "WHAT CHANGED", "QUÉ CAMBIÓ");

        Add("HISTÓRICO", "HISTORY", "HISTORIAL");
        Add("Apagar", "Clear", "Borrar");
        Add("Buscar por jogo, região ou resultado", "Search by game, region, or verdict", "Buscar por juego, región o resultado");
        Add("Carregando histórico…", "Loading history…", "Cargando historial…");
        Add("Não deu pra carregar o histórico", "Could not load history", "No se pudo cargar el historial");
        Add("Seus testes aparecerão aqui", "Your tests will appear here", "Tus pruebas aparecerán aquí");
        Add("O primeiro teste completo já aparece na lista.",
            "Your first complete test will show up in the list.",
            "Tu primera prueba completa ya aparecerá en la lista.");
        Add("FAZER PRIMEIRO TESTE", "RUN FIRST TEST", "HACER PRIMERA PRUEBA");
        Add("Limpar filtros", "Clear filters", "Limpiar filtros");
        Add("Apagar histórico", "Clear history", "Borrar historial");
        Add("Buscar no histórico", "Search history", "Buscar en el historial");
        Add("{0} dias", "{0} days", "{0} días");
        Add("{0} DIAS", "{0} DAYS", "{0} DÍAS");
        Add("Todas as redes", "All networks", "Todas las redes");
        Add("CONEXÃO GERAL", "GENERAL CONNECTION", "CONEXIÓN GENERAL");
        Add("{0} de {1} prontos", "{0} of {1} ready", "{0} de {1} listos");
        Add("Filtre por uma rede para ver o gráfico completo da rota.",
            "Filter by one network to see the full route chart.",
            "Filtra por una red para ver el gráfico completo de la ruta.");
        Add("Poucas medições ainda para desenhar a curva.",
            "Not enough measurements yet to draw the trend line.",
            "Aún hay pocas mediciones para trazar la curva.");
        Add("Ocupada", "Under load", "Bajo carga");
        Add("Apagar histórico?", "Clear history?", "¿Borrar historial?");
        Add("Todas as medições salvas neste PC serão removidas.",
            "All saved measurements on this PC will be removed.",
            "Se eliminarán todas las mediciones guardadas en esta PC.");
        Add("Histórico apagado.", "History cleared.", "Historial borrado.");
        Add("Não foi possível apagar o histórico agora.", "Could not clear history right now.", "No se pudo borrar el historial ahora.");
        Add("Não foi possível copiar para a área de transferência.", "Could not copy to clipboard.", "No se pudo copiar al portapapeles.");
        Add("Detalhes copiados.", "Details copied.", "Detalles copiados.");

        Add("MANDAR PRO SQUAD", "SEND TO SQUAD", "ENVIAR AL SQUAD");
        Add("Mandar pro squad", "Send to squad", "Enviar al squad");
        Add("Preparando texto e link…", "Preparing text and link…", "Preparando texto y enlace…");
        Add("Não deu pra preparar o envio", "Could not prepare share link", "No se pudo preparar el envío");
        Add("Copiar texto pro Discord", "Copy text for Discord", "Copiar texto para Discord");
        Add("Copiar link", "Copy link", "Copiar enlace");
        Add("TEXTO QUE VAI PRA CALL", "TEXT FOR VOICE CHAT", "TEXTO PARA LA LLAMADA");
        Add("LINK DO RESULTADO", "RESULT LINK", "ENLACE DEL RESULTADO");
        Add("Válido por 30 min · sem conta e sem placar salvo em servidor.",
            "Valid for 30 min · no account and no scoreboard stored on server.",
            "Válido por 30 min · sin cuenta ni marcador guardado en servidor.");
        Add("Medido com pacotes UDP reais. Teste a sua conexão no Lagcheck.",
            "Measured with real UDP packets. Test your connection on Lagcheck.",
            "Medido con paquetes UDP reales. Prueba tu conexión en Lagcheck.");
        Add("TESTE · {0}", "TEST · {0}", "PRUEBA · {0}");
        Add("Não foi possível gerar o link agora.", "Could not generate the link right now.", "No se pudo generar el enlace ahora.");
        Add("Link copiado para a área de transferência.", "Link copied to clipboard.", "Enlace copiado al portapapeles.");
        Add("Texto copiado para a área de transferência.", "Text copied to clipboard.", "Texto copiado al portapapeles.");
        Add("Link copiado.", "Link copied.", "Enlace copiado.");
        Add("Texto pro Discord copiado.", "Discord text copied.", "Texto para Discord copiado.");

        Add("Automático", "Automatic", "Automático");
        Add("Versão {0} · WinUI 3 (x64)", "Version {0} · WinUI 3 (x64)", "Versión {0} · WinUI 3 (x64)");
        Add("Última verificação: {0}. ", "Last checked: {0}. ", "Última comprobación: {0}. ");
        Add("Ainda não verificado. ", "Not checked yet. ", "Aún no comprobado. ");
        Add("Atualização {0} encontrada.", "Update {0} found.", "Actualización {0} encontrada.");
        Add("disponível", "available", "disponible");
        Add("Baixando atualização…", "Downloading update…", "Descargando actualización…");
        Add("Atualização pronta no host local.", "Update ready on local host.", "Actualización lista en el host local.");
        Add("Não foi possível verificar agora.", "Could not check right now.", "No se pudo comprobar ahora.");
        Add("Nenhuma atualização disponível.", "No update available.", "No hay actualizaciones disponibles.");
        Add("Ajustes indisponíveis agora", "Settings unavailable right now", "Ajustes no disponibles ahora");
        Add("TESTE", "TEST", "PRUEBA");
        Add("ESTE PC E JANELA", "THIS PC AND WINDOW", "ESTA PC Y VENTANA");
        Add("APARÊNCIA E IDIOMA", "APPEARANCE AND LANGUAGE", "APARIENCIA E IDIOMA");
        Add("PRIVACIDADE", "PRIVACY", "PRIVACIDAD");
        Add("ATUALIZAÇÕES E SOBRE", "UPDATES AND ABOUT", "ACTUALIZACIONES Y ACERCA DE");
        Add("Modo padrão", "Default mode", "Modo predeterminado");
        Add("Usado no Início e no Acesso Rápido.", "Used on Home and Quick Access.", "Se usa en Inicio y Acceso Rápido.");
        Add("Rápido (20 s)", "Quick (20 s)", "Rápida (20 s)");
        Add("Servidor", "Server", "Servidor");
        Add("Automático escolhe pela sua rede.", "Automatic picks based on your network.", "Automático elige según tu red.");
        Add("Procurar jogos instalados", "Scan installed games", "Buscar juegos instalados");
        Add("Steam, Epic e Xbox.", "Steam, Epic, and Xbox.", "Steam, Epic y Xbox.");
        Add("Procurar", "Scan", "Buscar");
        Add("Inicia o Lagcheck já em tela cheia.", "Starts Lagcheck directly in full screen.", "Inicia Lagcheck directamente en pantalla completa.");
        Add("Tira transições e animações.", "Turns off transitions and animations.", "Desactiva transiciones y animaciones.");
        Add("Sistema", "System", "Sistema");
        Add("Estatísticas anônimas", "Anonymous analytics", "Estadísticas anónimas");
        Add("Ligada por padrão. Sem IP, nome do PC ou rede.", "On by default. No IP, PC name, or network.", "Activadas por defecto. Sin IP, nombre de PC ni red.");
        Add("Só para o mapa e para sugerir a região.", "Only for the map and server suggestion.", "Solo para el mapa y sugerir la región.");
        Add("Remove os testes deste PC.", "Removes saved tests from this PC.", "Elimina las pruebas de esta PC.");
        Add("Atualizações", "Updates", "Actualizaciones");
        Add("Política de privacidade", "Privacy policy", "Política de privacidad");
        Add("Suporte", "Support", "Soporte");
        Add("Abre no navegador.", "Opens in your browser.", "Se abre en el navegador.");
        Add("Abrir", "Open", "Abrir");
        Add("Sobre o Lagcheck", "About Lagcheck", "Acerca de Lagcheck");
        Add("Medições UDP até infraestrutura de referência. Sem conta obrigatória e sem anúncios.",
            "UDP measurements to reference infrastructure. No account required and no ads.",
            "Mediciones UDP hacia infraestructura de referencia. Sin cuenta obligatoria ni anuncios.");
        Add("Procurando jogos em Steam, Epic e Xbox…", "Scanning Steam, Epic, and Xbox…", "Buscando juegos en Steam, Epic y Xbox…");
        Add("{0} jogos encontrados neste PC.", "{0} games found on this PC.", "{0} juegos encontrados en esta PC.");
        Add("Não foi possível abrir o navegador agora.", "Could not open the browser right now.", "No se pudo abrir el navegador ahora.");

        Add("DÁ PRA JOGAR AGORA?", "IS IT GOOD TO PLAY NOW?", "¿SE PUEDE JUGAR AHORA?");
        Add("Testa o caminho até o servidor", "Tests the route to the server", "Prueba la ruta hasta el servidor");
        Add("Do seu PC até a região de referência. Não é o ping oficial do jogo.",
            "From your PC to the reference region. Not the game's official server ping.",
            "Desde tu PC hasta la región de referencia. No es el ping oficial del juego.");
        Add("Rápido ou completo", "Quick or complete", "Rápida o completa");
        Add("O rápido mostra o ping. O completo ocupa a rede e dá o veredito.",
            "Quick shows ping. Complete stresses the network and gives a verdict.",
            "La rápida muestra el ping. La completa carga la red y da un veredicto.");
        Add("Seus 3 jogos em 1 clique", "Your 3 games in 1 click", "Tus 3 juegos en 1 clic");
        Add("Fixe até 3 jogos para o Acesso Rápido. Jogos instalados aparecem na aba Jogos.",
            "Pin up to 3 games to Quick Access. Installed games show under Games.",
            "Fija hasta 3 juegos en Acceso Rápido. Los instalados aparecen en Juegos.");
        Add("Mapa global de regiões de teste", "Global map of test regions", "Mapa global de regiones de prueba");
        Add("Rápido", "Quick", "Rápida");
        Add("Completo", "Complete", "Completa");
        Add("Pular", "Skip", "Saltar");
        Add("Entendi", "Got it", "Entendido");
        Add("TELEMETRIA ANÔNIMA", "ANONYMOUS TELEMETRY", "TELEMETRÍA ANÓNIMA");
        Add("Para melhorar o Lagcheck, estatísticas anônimas de uso vêm ligadas (sem IP, nome do PC ou rede). Você pode desligar quando quiser em Ajustes → Privacidade.",
            "To improve Lagcheck, anonymous usage analytics are on by default (no IP, PC name, or network). You can turn this off anytime in Settings → Privacy.",
            "Para mejorar Lagcheck, las estadísticas anónimas de uso vienen activadas (sin IP, nombre de PC ni red). Puedes desactivarlas en Ajustes → Privacidad.");

        Add("TESTAR AGORA", "TEST NOW", "PROBAR AHORA");
        Add("SEUS TESTES NESTE JOGO", "YOUR TESTS FOR THIS GAME", "TUS PRUEBAS EN ESTE JUEGO");
        Add("EVOLUÇÃO DO PING", "PING HISTORY", "EVOLUCIÓN DEL PING");
        Add("Carregando testes…", "Loading tests…", "Cargando pruebas…");
        Add("Não foi possível carregar os testes", "Could not load tests", "No se pudieron cargar las pruebas");
        Add("Sem testes neste jogo ainda.", "No tests for this game yet.", "Sin pruebas para este juego todavía.");
        Add("Sem testes neste jogo ainda", "No tests for this game yet", "Sin pruebas para este juego todavía");
        Add("Ver no Histórico", "View in History", "Ver en Historial");
        Add("Voltar à tela anterior", "Back to previous screen", "Volver a la pantalla anterior");
        Add("Jogo solo · sem servidor para medir", "Solo game · no server to measure", "Juego individual · sin servidor para medir");
        Add("Testar {0} agora", "Test {0} now", "Probar {0} ahora");
        Add("No Acesso Rápido", "In Quick Access", "En Acceso Rápido");
        Add("Acesso Rápido", "Quick Access", "Acceso Rápido");
        Add("Remover {0} do Acesso Rápido", "Remove {0} from Quick Access", "Quitar {0} de Acceso Rápido");
        Add("Adicionar {0} ao Acesso Rápido", "Add {0} to Quick Access", "Añadir {0} a Acceso Rápido");
        Add("Não foi possível consultar o histórico agora.", "Could not fetch history right now.", "No se pudo consultar el historial ahora.");
        Add("Sem base suficiente", "Not enough data", "Sin base suficiente");
        Add("Faça pelo menos 3 testes na mesma rede para ver a evolução.",
            "Run at least 3 tests on the same network to see the trend.",
            "Haz al menos 3 pruebas en la misma red para ver la evolución.");
        Add("1 inconclusivo", "1 inconclusive", "1 inconcluso");
        Add("{0} inconclusivos", "{0} inconclusive", "{0} inconclusos");
        Add("PING MÉD", "AVG PING", "PING PROM");
        Add("SOB CARGA", "UNDER LOAD", "BAJO CARGA");
        Add("Resultado copiado.", "Result copied.", "Resultado copiado.");
        Add("Não foi possível copiar agora.", "Could not copy right now.", "No se pudo copiar ahora.");
        Add("Não foi possível pedir a abertura do jogo.", "Could not launch the game.", "No se pudo abrir el juego.");
        Add("ERRO NO MOTOR LOCAL", "LOCAL ENGINE ERROR", "ERROR EN EL MOTOR LOCAL");
        Add("Ver página do jogo", "View game page", "Ver página del juego");
        Add("Ver página de {0}", "View {0} page", "Ver página de {0}");
        Add("Detalhes", "Details", "Detalles");

        // -------------------------------------------------------------
        // Etapa 6: Raio-X da Conexão (Internet, Servidor, Minha rede, DX-04)
        // -------------------------------------------------------------
        Add("Internet", "Internet", "Internet");
        Add("Minha rede", "My network", "Mi red");
        Add("Abas do Raio-X", "X-ray tabs", "Pestañas de Rayos X");
        Add("REGIÃO DE MEDIÇÃO", "MEASUREMENT REGION", "REGIÓN DE MEDICIÓN");
        Add("MEDIR", "MEASURE", "MEDIR");
        Add("MEDIR DE NOVO", "MEASURE AGAIN", "MEDIR DE NUEVO");
        Add("RESPOSTAS MEDIDAS NESTA SESSÃO", "MEASURED REPLIES THIS SESSION", "RESPUESTAS MEDIDAS EN ESTA SESIÓN");
        Add("Escolha uma região ou deixe em Mais próxima (automático) e clique em MEDIR para medir a latência UDP até a infraestrutura de referência.",
            "Pick a region or leave Closest (automatic) and click MEASURE to check UDP latency to reference infrastructure.",
            "Elige una región o deja Más cercana (automático) y haz clic en MEDIR para medir la latencia UDP hacia la infraestructura de referencia.");
        Add("Mais próxima (automático)", "Closest (automatic)", "Más cercana (automático)");
        Add("Selecionar região", "Select region", "Seleccionar región");
        Add("Endereço do servidor (IP ou domínio)", "Server address (IP or domain)", "Dirección del servidor (IP o dominio)");
        Add("Porta", "Port", "Puerto");
        Add("Apelido (opcional)", "Label (optional)", "Alias (opcional)");
        Add("Salvar", "Save", "Guardar");
        Add("Salvar servidor", "Save server", "Guardar servidor");
        Add("Remover", "Remove", "Quitar");
        Add("Remover {0}", "Remove {0}", "Quitar {0}");
        Add("Usar {0}", "Use {0}", "Usar {0}");
        Add("Limpar", "Clear", "Limpiar");
        Add("Servidor salvo.", "Server saved.", "Servidor guardado.");
        Add("Servidor removido.", "Server removed.", "Servidor quitado.");
        Add("SEUS SERVIDORES", "YOUR SERVERS", "TUS SERVIDORES");
        Add("Nenhum servidor salvo ainda.", "No saved servers yet.", "Aún no hay servidores guardados.");
        Add("HISTÓRICO DO RAIO-X", "X-RAY HISTORY", "HISTORIAL DE RAYOS X");
        Add("Nenhum teste de servidor registrado ainda.", "No server tests recorded yet.", "Aún no hay pruebas de servidor registradas.");
        Add("Apagar histórico do Raio-X?", "Clear X-ray history?", "¿Borrar historial de Rayos X?");
        Add("Todos os registros de servidores salvos no histórico do Raio-X serão removidos.",
            "All saved server entries in X-ray history will be removed.",
            "Se eliminarán todos los registros de servidores guardados en el historial de Rayos X.");
        Add("Histórico do Raio-X apagado.", "X-ray history cleared.", "Historial de Rayos X borrado.");
        Add("PROTOCOLO MEDIDO: {0}", "MEASURED PROTOCOL: {0}", "PROTOCOLO MEDIDO: {0}");
        Add("PROTOCOLO MEDIDO", "MEASURED PROTOCOL", "PROTOCOLO MEDIDO");
        Add("DESTINO", "TARGET", "DESTINO");
        Add("IP USADO", "USED IP", "IP USADA");
        Add("IPS RESOLVIDOS", "RESOLVED IPS", "IPS RESUELTAS");
        Add("Informe o endereço e a porta do servidor (ex.: 27015) e clique em MEDIR. O app testa UDP (Steam A2S) primeiro e usa TCP se não houver resposta UDP.",
            "Enter the server address and port (e.g. 27015) and click MEASURE. The app tries UDP (Steam A2S) first and falls back to TCP if there is no UDP reply.",
            "Ingresa la dirección y el puerto del servidor (ej.: 27015) y haz clic en MEDIR. La app prueba UDP (Steam A2S) primero y usa TCP si no hay respuesta UDP.");
        Add("O protocolo usado, os IPs resolvidos e o motivo aparecem sempre no resultado.",
            "The protocol used, resolved IPs, and reason always appear in the result.",
            "El protocolo usado, las IPs resueltas y el motivo siempre aparecen en el resultado.");
        Add("MEDIR REDE LOCAL", "MEASURE LOCAL NETWORK", "MEDIR RED LOCAL");
        Add("LER DE NOVO", "READ AGAIN", "LEER DE NUEVO");
        Add("Copiar relatório", "Copy report", "Copiar informe");
        Add("Relatório copiado.", "Report copied.", "Informe copiado.");
        Add("GATEWAY IPV4", "IPV4 GATEWAY", "GATEWAY IPV4");
        Add("LIMITE DE DADOS", "DATA LIMIT", "LÍMITE DE DATOS");
        Add("Limitada", "Metered", "Medida");
        Add("Sem limite informado", "No limit reported", "Sin límite informado");
        Add("O QUE É LIDO AQUI", "WHAT IS READ HERE", "QUÉ SE LEE AQUÍ");
        Add("Tipo de conexão observada pelo Windows (cabo, Wi-Fi, rede móvel ou desconhecida), IP local e gateway IPv4.",
            "Connection type observed by Windows (wired, Wi-Fi, cellular, or unknown), local IP, and IPv4 gateway.",
            "Tipo de conexión observada por Windows (cable, Wi-Fi, red móvil o desconocida), IP local y gateway IPv4.");
        Add("Quando há cabo ou Wi-Fi com gateway IPv4 válido, envia 5 consultas DNS (UDP/53) até o gateway.",
            "When on wired or Wi-Fi with a valid IPv4 gateway, sends 5 DNS (UDP/53) probes to the gateway.",
            "Cuando hay cable o Wi-Fi con una puerta de enlace IPv4 válida, envía 5 consultas DNS (UDP/53) al gateway.");
        Add("O QUE NÃO É MEDIDO", "WHAT IS NOT MEASURED", "QUÉ NO SE MIDE");
        Add("Não mede sinal, banda ou canal Wi-Fi, velocidade da porta de rede, NAT/CGNAT ou rota até o jogo.",
            "Does not measure Wi-Fi signal, band or channel, link speed, NAT/CGNAT, or route to the game.",
            "No mide señal, banda o canal Wi-Fi, velocidad del enlace, NAT/CGNAT ni ruta hasta el juego.");
        Add("Ausência de resposta do gateway nunca é tratada como defeito do roteador.",
            "No reply from the gateway is never treated as a router fault.",
            "La falta de respuesta del gateway nunca se trata como falla del router.");
        Add("MEDIÇÃO EM ANDAMENTO", "MEASUREMENT IN PROGRESS", "MEDICIÓN EN CURSO");
        Add("Amostras ao vivo ({0} de {1})", "Live samples ({0} of {1})", "Muestras en vivo ({0} de {1})");
        Add("SESSÃO ÚNICA", "SINGLE SESSION", "SESIÓN ÚNICA");
        Add("Informe o endereço do servidor (IP ou domínio).", "Enter the server address (IP or domain).", "Ingresa la dirección del servidor (IP o dominio).");
        Add("O endereço do servidor não pode conter espaços.", "Server address cannot contain spaces.", "La dirección del servidor no puede contener espacios.");
        Add("Endereço não especificado não é permitido.", "Unspecified address is not allowed.", "No se permite una dirección no especificada.");
        Add("Informe a porta do servidor (1 a 65535).", "Enter the server port (1 to 65535).", "Ingresa el puerto del servidor (1 a 65535).");
        Add("Porta inválida. Use um número entre 1 e 65535.", "Invalid port. Use a number from 1 to 65535.", "Puerto inválido. Usa un número entre 1 y 65535.");
        Add("Sem gateway IPv4 válido informado pelo Windows. A sonda DNS local fica não observável.",
            "No valid IPv4 gateway reported by Windows. Local DNS probe is unobservable.",
            "Windows no informó una puerta de enlace IPv4 válida. La sonda DNS local queda no observable.");
        Add("A sonda local até o gateway só roda em cabo ou Wi-Fi com gateway IPv4 válido.",
            "Local gateway probing only runs on wired or Wi-Fi with a valid IPv4 gateway.",
            "La sonda local al gateway solo se ejecuta por cable o Wi-Fi con una puerta de enlace IPv4 válida.");
        Add("UDP (Steam A2S)", "UDP (Steam A2S)", "UDP (Steam A2S)");
        Add("TCP Connect", "TCP Connect", "TCP Connect");
        Add("UDP (DNS local · porta 53)", "UDP (local DNS · port 53)", "UDP (DNS local · puerto 53)");
        Add("UDP (GameLift)", "UDP (GameLift)", "UDP (GameLift)");
        Add("Resolvendo endereço (DNS)…", "Resolving address (DNS)…", "Resolviendo dirección (DNS)…");
        Add("Sondando servidor via UDP (Steam A2S)…", "Probing server over UDP (Steam A2S)…", "Sondeando servidor por UDP (Steam A2S)…");
        Add("Sem resposta UDP; testando conexão TCP…", "No UDP reply; testing TCP connect…", "Sin respuesta UDP; probando conexión TCP…");
        Add("Sondando gateway IPv4 via DNS (UDP/53)…", "Probing IPv4 gateway via DNS (UDP/53)…", "Sondeando gateway IPv4 por DNS (UDP/53)…");
        Add("Procurando região de referência mais próxima…", "Finding nearest reference region…", "Buscando región de referencia más cercana…");
        Add("Medindo rota até a região selecionada…", "Measuring route to selected region…", "Midiendo ruta hasta la región seleccionada…");
        Add("Medindo servidor…", "Measuring server…", "Midiendo servidor…");
        Add("Lendo rede local…", "Reading local network…", "Leyendo red local…");
        Add("Medindo rota na internet…", "Measuring internet route…", "Midiendo ruta en internet…");
        Add("MEDIANA ATÉ {0}", "MEDIAN TO {0}", "MEDIANA HASTA {0}");
        Add("Leitura concluída até {0}. Sem nota nem veredito de partida.",
            "Reading completed to {0}. No score or match verdict.",
            "Lectura completada hasta {0}. Sin puntuación ni veredicto de partida.");
        Add("SEM RESPOSTA DA REGIÃO", "NO REPLY FROM REGION", "SIN RESPUESTA DE LA REGIÓN");
        Add("Nenhuma resposta UDP válida chegou de {0}.", "No valid UDP replies arrived from {0}.", "No llegaron respuestas UDP válidas de {0}.");
        Add("Faltaram respostas válidas para resumir a latência até esta região.",
            "Not enough valid replies to summarize latency to this region.",
            "Faltaron respuestas válidas para resumir la latencia hasta esta región.");
        Add("NÃO OBSERVÁVEL", "UNOBSERVABLE", "NO OBSERVABLE");
        Add("Não foi possível medir a rota até esta região agora.",
            "Could not measure the route to this region right now.",
            "No se pudo medir la ruta hasta esta región ahora.");
        Add("Leitura sem nota e sem veredito de ranked. Não mede velocidade em Mbps.",
            "Reading without score or ranked verdict. Does not measure speed in Mbps.",
            "Lectura sin puntuación ni veredicto de ranked. No mide velocidad en Mbps.");
        Add("Nenhum IP respondeu", "No IP replied", "Ninguna IP respondió");
        Add("SEM RESPOSTA", "NO RESPONSE", "SIN RESPUESTA");
        Add("As 5 primeiras tentativas TCP falharam sem resposta; o teste foi encerrado antes das 20 sondas.",
            "The first 5 TCP attempts failed with no reply; the test stopped before 20 probes.",
            "Los primeros 5 intentos TCP fallaron sin respuesta; la prueba terminó antes de las 20 sondas.");
        Add("LEITURA DO SERVIDOR CONCLUÍDA", "SERVER READING COMPLETED", "LECTURA DEL SERVIDOR COMPLETADA");
        Add("O servidor respondeu apenas por conexão TCP.",
            "The server replied only via TCP connection.",
            "El servidor respondió solo por conexión TCP.");
        Add("O servidor respondeu via UDP (Steam A2S).",
            "The server replied via UDP (Steam A2S).",
            "El servidor respondió por UDP (Steam A2S).");
        Add("Nenhum endereço IP foi encontrado para este destino.",
            "No IP address was found for this target.",
            "No se encontró ninguna dirección IP para este destino.");
        Add("O servidor não respondeu às tentativas UDP nem TCP.",
            "The server did not respond to UDP or TCP attempts.",
            "El servidor no respondió a los intentos UDP ni TCP.");
        Add("Faltaram respostas válidas para resumir o tempo de resposta deste servidor.",
            "Not enough valid replies to summarize this server's response time.",
            "Faltaron respuestas válidas para resumir el tiempo de respuesta de este servidor.");
        Add("Não foi possível resolver o endereço DNS deste servidor.",
            "Could not resolve this server's DNS address.",
            "No se pudo resolver la dirección DNS de este servidor.");
        Add("Não foi possível observar a resposta deste destino.",
            "Could not observe a response from this target.",
            "No se pudo observar la respuesta de este destino.");
        Add("Conexão TCP (fallback): mede abertura de porta, não mede a perda de pacotes do jogo.",
            "TCP connection (fallback): measures port reachability, not in-game packet loss.",
            "Conexión TCP (alternativa): mide apertura de puerto, no mide la pérdida de paquetes del juego.");
        Add("Corte automático após 5 falhas seguidas de conexão TCP.",
            "Automatic cutoff after 5 consecutive TCP connection failures.",
            "Corte automático tras 5 fallos seguidos de conexión TCP.");
        Add("Leitura direta até o destino informado. Sem nota, sem veredito e sem acusar roteador ou operadora.",
            "Direct reading to the entered target. No score, no verdict, and no router or ISP blame.",
            "Lectura directa hasta el destino indicado. Sin puntuación, sin veredicto y sin culpar al router ni al proveedor.");
        Add("LEITURA ATÉ O GATEWAY CONCLUÍDA", "GATEWAY READING COMPLETED", "LECTURA AL GATEWAY COMPLETADA");
        Add("Medição via {0} até o gateway {1}.",
            "Measurement over {0} to gateway {1}.",
            "Medición por {0} hasta el gateway {1}.");
        Add("SEM RESPOSTA DO GATEWAY", "NO GATEWAY REPLY", "SIN RESPUESTA DEL GATEWAY");
        Add("O gateway não respondeu às consultas DNS (UDP/53). Isso não indica defeito do roteador.",
            "The gateway did not reply to DNS (UDP/53) probes. This does not indicate a router fault.",
            "El gateway no respondió a las consultas DNS (UDP/53). Esto no indica un fallo del router.");
        Add("Faltaram respostas do gateway para resumir a leitura local.",
            "Not enough gateway replies to summarize the local reading.",
            "Faltaron respuestas del gateway para resumir la lectura local.");
        Add("Não há gateway IPv4 válido ou a conexão atual não permite leitura local.",
            "There is no valid IPv4 gateway or the current connection does not support local probing.",
            "No hay un gateway IPv4 válido o la conexión actual no permite la lectura local.");
        Add("RAIO-X · MINHA REDE", "X-RAY · MY NETWORK", "RAYOS X · MI RED");
        Add("Leitura observacional entre este PC e o gateway via DNS (UDP/53). Não mede Wi-Fi, sinal, NAT ou rota até o jogo.",
            "Observational reading between this PC and the gateway over DNS (UDP/53). Does not measure Wi-Fi, signal, NAT, or game route.",
            "Lectura observacional entre esta PC y el gateway por DNS (UDP/53). No mide Wi-Fi, señal, NAT ni ruta hasta el juego.");
        Add("Sem resposta", "No response", "Sin respuesta");
        Add("Não observável", "Unobservable", "No observable");
        Add("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra.",
            "A measurement is already running. Cancel or wait for it to finish before starting another.",
            "Ya hay una medición en curso. Cancélala o espera a que termine antes de iniciar otra.");
        Add("Endereço ou porta inválidos.", "Invalid address or port.", "Dirección o puerto inválidos.");
        Add("A região escolhida não é válida para esta medição.",
            "The selected region is not valid for this measurement.",
            "La región elegida no es válida para esta medición.");
        Add("A conexão mudou no meio; a medição foi cancelada e a leitura parcial descartada.",
            "The connection changed mid-test; the measurement was cancelled and partial data was discarded.",
            "La conexión cambió a mitad de la prueba; se canceló la medición y se descartaron los datos parciales.");
        Add("O PC entrou em suspensão; a medição foi cancelada e a leitura parcial descartada.",
            "The PC went to sleep; the measurement was cancelled and partial data was discarded.",
            "La PC entró en suspensión; se canceló la medición y se descartaron los datos parciales.");
        Add("Medição cancelada. Nenhuma leitura parcial foi mantida.",
            "Measurement cancelled. No partial reading was kept.",
            "Medición cancelada. No se conservó ninguna lectura parcial.");
        Add("Mediana", "Median", "Mediana");
        Add("Mín", "Min", "Mín");
        Add("Máx", "Max", "Máx");

        // -------------------------------------------------------------
        // Etapa 7: Duelo de Host, Protocolo, Bandeja e Lembrete
        // -------------------------------------------------------------
        Add("Duelo de host", "Host duel", "Duelo de host");
        Add("Meu teste: {0}. {1} ms, {2}% de perda até {3}.", "My test: {0}. {1} ms, {2}% loss to {3}.", "Mi prueba: {0}. {1} ms, {2}% de pérdida hasta {3}.");
        Add("Todos os testes", "All tests", "Todas las pruebas");
        Add("Conexão Geral", "General connection", "Conexión general");
        Add("Faça dois testes do mesmo jogo, no mesmo servidor e na mesma rede.", "Run two tests of the same game, on the same server and network.", "Haz dos pruebas del mismo juego, en el mismo servidor y red.");
        Add("Desafiar o duo", "Challenge duo", "Desafiar al dúo");
        Add("QUEM PUXA A RANKED?", "WHO HOSTS RANKED?", "¿QUIÉN CREA LA SALA?");
        Add("Duelo de host · expira em 30 min", "Host duel · expires in 30 min", "Duelo de host · expira en 30 min");
        Add("Duelo de host · expira em {0} min", "Host duel · expires in {0} min", "Duelo de host · expira en {0} min");
        Add("Duelo de host · expirado (limite de 30 min)", "Host duel · expired (30 min limit)", "Duelo de host · expirado (límite de 30 min)");
        Add("CONVITE DE DUELO", "DUEL INVITATION", "INVITACIÓN DE DUELO");
        Add("Cole o link lagcheck://vs?... ou https://lagcheck.signallq.com/vs?...",
            "Paste the lagcheck://vs?... or https://lagcheck.signallq.com/vs?... link",
            "Pega el enlace lagcheck://vs?... o https://lagcheck.signallq.com/vs?...");
        Add("Link do duelo de host", "Host duel link", "Enlace del duelo de host");
        Add("Colar", "Paste", "Pegar");
        Add("Colar link da área de transferência", "Paste link from clipboard", "Pegar enlace del portapapeles");
        Add("Abrir convite", "Open invite", "Abrir invitación");
        Add("Validar e abrir convite", "Validate and open invitation", "Validar y abrir invitación");
        Add("Validando convite…", "Validating invitation…", "Validando invitación…");
        Add("O convite é um link. Sem conta e sem servidor nosso guardando o placar.",
            "The invitation is just a link. No account and no server storing the score.",
            "La invitación es solo un enlace. Sin cuenta ni servidor guardando el marcador.");
        Add("Área de transferência vazia", "Clipboard is empty", "El portapapeles está vacío");
        Add("Copie um link de duelo do Lagcheck e cole aqui.",
            "Copy a Lagcheck duel link and paste it here.",
            "Copia un enlace de duelo de Lagcheck y pégalo aquí.");
        Add("Não foi possível ler a área de transferência", "Could not read clipboard", "No se pudo leer el portapapeles");
        Add("Cole o link manualmente no campo acima.", "Paste the link manually in the field above.", "Pega el enlace manualmente en el campo de arriba.");
        Add("Cole um link de duelo para começar.", "Paste a duel link to get started.", "Pega un enlace de duelo para empezar.");
        Add("Link de duelo inválido", "Invalid duel link", "Enlace de duelo inválido");
        Add("Link de duelo inválido. Peça um novo link pelo Lagcheck.",
            "Invalid duel link. Ask for a new link from Lagcheck.",
            "Enlace de duelo inválido. Pide un enlace nuevo desde Lagcheck.");
        Add("Este duelo expirou (limite de 30 minutos).",
            "This duel has expired (30-minute limit).",
            "Este duelo expiró (límite de 30 minutos).");
        Add("Só jogos do catálogo ou o teste geral podem participar do duelo.",
            "Only catalog games or the general test can join a duel.",
            "Solo los juegos del catálogo o la prueba general pueden participar en el duelo.");
        Add("Medição inconclusiva não permite declarar vencedor.",
            "An inconclusive measurement cannot declare a winner.",
            "Una medición inconclusa no permite declarar un ganador.");
        Add("Não foi possível validar o convite de duelo agora.",
            "Could not validate the duel invitation right now.",
            "No se pudo validar la invitación de duelo ahora.");
        Add("Não deu pra abrir o duelo", "Could not open duel", "No se pudo abrir el duelo");
        Add("Não deu pra comparar o duelo", "Could not compare duel", "No se pudo comparar el duelo");
        Add("CONVITE DE {0}", "INVITATION FROM {0}", "INVITACIÓN DE {0}");
        Add("Seu duo", "Your duo", "Tu dúo");
        Add("Você", "You", "Tú");
        Add("VOCÊ", "YOU", "TÚ");
        Add("SEU DUO", "YOUR DUO", "TU DÚO");
        Add("Este duelo expirou (limite de 30 minutos). Peça um novo convite antes de testar.",
            "This duel has expired (30-minute limit). Ask for a new invite before testing.",
            "Este duelo expiró (límite de 30 minutos). Pide una nueva invitación antes de probar.");
        Add("O resultado do desafiante é inconclusivo. Não é possível declarar vencedor neste convite.",
            "The challenger's result is inconclusive. No winner can be declared on this invite.",
            "El resultado del retador es inconcluso. No se puede declarar ganador en esta invitación.");
        Add("O teste só começa quando você tocar abaixo.",
            "The test only starts when you tap below.",
            "La prueba solo comienza cuando toques abajo.");
        Add("MEDIR MINHA ROTA", "MEASURE MY ROUTE", "MEDIR MI RUTA");
        Add("Usar meu último teste", "Use my latest test", "Usar mi última prueba");
        Add("HOST DA SALA", "LOBBY HOST", "HOST DE LA SALA");
        Add("PING", "PING", "PING");
        Add("{0}% de perda · {1} ms jitter", "{0}% loss · {1} ms jitter", "{0}% pérdida · {1} ms jitter");
        Add("Faltaram respostas suficientes para comparar.",
            "Not enough replies to compare.",
            "Faltaron respuestas suficientes para comparar.");
        Add("COPIAR VEREDITO PRO DISCORD", "COPY VERDICT FOR DISCORD", "COPIAR VEREDICTO PARA DISCORD");
        Add("Colar outro link", "Paste another link", "Pegar otro enlace");
        Add("CONVITE EXPIRADO", "INVITATION EXPIRED", "INVITACIÓN EXPIRADA");
        Add("Este duelo passou do limite de 30 minutos. Gere um novo link para comparar.",
            "This duel passed the 30-minute limit. Create a new link to compare.",
            "Este duelo superó el límite de 30 minutos. Genera un enlace nuevo para comparar.");
        Add("SEM VENCEDOR · INCONCLUSIVO", "NO WINNER · INCONCLUSIVE", "SIN GANADOR · INCONCLUSO");
        Add("As duas medições foram inconclusivas. Não há vencedor.",
            "Both measurements were inconclusive. There is no winner.",
            "Ambas mediciones fueron inconclusas. No hay ganador.");
        Add("Sua medição foi inconclusiva. Teste de novo para comparar.",
            "Your measurement was inconclusive. Test again to compare.",
            "Tu medición fue inconclusa. Prueba de nuevo para comparar.");
        Add("A medição do desafiante foi inconclusiva. Não há vencedor.",
            "The challenger's measurement was inconclusive. There is no winner.",
            "La medición del retador fue inconclusa. No hay ganador.");
        Add("VOCÊ PUXA A RANKED", "YOU HOST RANKED", "TÚ CREAS LA SALA");
        Add("{0} PUXA A RANKED", "{0} HOSTS RANKED", "{0} CREA LA SALA");
        Add("Você tem rota mais estável sob carga.",
            "You have a more stable route under load.",
            "Tienes una ruta más estable bajo carga.");
        Add("{0} tem rota mais estável sob carga.",
            "{0} has a more stable route under load.",
            "{0} tiene una ruta más estable bajo carga.");
        Add("Você sofreu menos perda de pacotes ({0}% vs {1}%).",
            "You had less packet loss ({0}% vs {1}%).",
            "Tuviste menos pérdida de paquetes ({0}% vs {1}%).");
        Add("{0} sofreu menos perda de pacotes ({1}% vs {2}%).",
            "{0} had less packet loss ({1}% vs {2}%).",
            "{0} tuvo menos pérdida de paquetes ({1}% vs {2}%).");
        Add("Rota {0} ms mais rápida e estável sob carga.",
            "Route is {0} ms faster and stable under load.",
            "Ruta {0} ms más rápida y estable bajo carga.");
        Add("EMPATE NO LOBBY", "LOBBY TIE", "EMPATE EN EL LOBBY");
        Add("Ambas as conexões têm a mesma qualidade e latência.",
            "Both connections have the same quality and latency.",
            "Ambas conexiones tienen la misma calidad y latencia.");
        Add("[DUELO DE HOST · {0}] {1} ({2} ms) vs {3} ({4} ms) — {5}",
            "[HOST DUEL · {0}] {1} ({2} ms) vs {3} ({4} ms) — {5}",
            "[DUELO DE HOST · {0}] {1} ({2} ms) vs {3} ({4} ms) — {5}");
        Add("Aguarde ou cancele a medição atual antes de abrir outro fluxo.",
            "Wait for or cancel the current measurement before opening another flow.",
            "Espera o cancela la medición actual antes de abrir otro flujo.");

        // Bandeja e Lembrete
        Add("Sem teste recente", "No recent test", "Sin prueba reciente");
        Add("Teste expirado", "Test expired", "Prueba expirada");
        Add("Abrir Lagcheck", "Open Lagcheck", "Abrir Lagcheck");
        Add("Testar {0}", "Test {0}", "Probar {0}");
        Add("Sair", "Exit", "Salir");
        Add("HORA DO TESTE", "TIME TO TEST", "HORA DE PROBAR");
        Add("{0} · lembrete das {1}", "{0} · {1} reminder", "{0} · recordatorio de las {1}");
        Add("Abrir para testar", "Open to test", "Abrir para probar");
        Add("Lembrete pré-partida", "Pre-match reminder", "Recordatorio previo a la partida");
        Add("Aviso do Windows no horário escolhido. Não inicia medição sozinho.",
            "Windows notification at the chosen time. Never starts a test automatically.",
            "Aviso de Windows a la hora elegida. Nunca inicia una medición solo.");
        Add("Horário do lembrete", "Reminder time", "Hora del recordatorio");
        Add("Horário local para receber o aviso.", "Local time to receive the reminder.", "Hora local para recibir el aviso.");
        Add("Jogo do lembrete", "Reminder game", "Juego del recordatorio");
        Add("Qual jogo ou teste abrir ao tocar no aviso.",
            "Which game or test to open when tapping the reminder.",
            "Qué juego o prueba abrir al tocar el aviso.");
        Add("Manter na bandeja ao fechar", "Keep in tray on close", "Mantener en la bandeja al cerrar");
        Add("Ao fechar a janela, o app continua na bandeja do sistema.",
            "Closing the window keeps the app running in the system tray.",
            "Al cerrar la ventana, la app sigue en la bandeja del sistema.");
        Add("Confirme o uso de até 50 MB antes de iniciar o teste completo.",
            "Confirm using up to 50 MB before starting the complete test.",
            "Confirma el uso de hasta 50 MB antes de iniciar la prueba completa.");
        Add("Nenhuma medição ativa foi encontrada para cancelar.",
            "No active measurement was found to cancel.",
            "No se encontró ninguna medición activa para cancelar.");
        Add("Nenhuma rota viável respondeu na pré-leitura.",
            "No viable route replied during pre-check.",
            "Ninguna ruta viable respondió en la lectura previa.");
        Add("Nenhuma região disponível para testar este jogo agora.",
            "No region available to test this game right now.",
            "No hay ninguna región disponible para probar este juego ahora.");
        Add("Este jogo ainda não tem medição disponível.",
            "This game does not have a measurement available yet.",
            "Este juego aún no tiene medición disponible.");
        Add("Esse jogo não foi encontrado no catálogo.",
            "That game was not found in the catalog.",
            "No se encontró ese juego en el catálogo.");
        Add("Não foi possível atualizar essas capas agora.",
            "Could not refresh those covers right now.",
            "No se pudieron actualizar esas portadas ahora.");
        Add("Endereço ou porta inválidos.",
            "Invalid server address or port.",
            "Dirección o puerto no válidos.");
        Add("O Acesso Rápido já tem 3 jogos.",
            "Quick Access already has 3 games.",
            "Acceso Rápido ya tiene 3 juegos.");

        // -------------------------------------------------------------
        // Ajustes, Acessibilidade, Gráficos, QR e Copy Revisada
        // -------------------------------------------------------------
        Add("jitter", "jitter", "jitter");
        Add("Gráfico de estabilidade com 1 medição de {0:0.#} ms.",
            "Stability chart with 1 test of {0:0.#} ms.",
            "Gráfico de estabilidad con 1 medición de {0:0.#} ms.");
        Add("Gráfico de estabilidade com {0} medições, de {1:0.#} a {2:0.#} ms.",
            "Stability chart with {0} tests, from {1:0.#} to {2:0.#} ms.",
            "Gráfico de estabilidad con {0} mediciones, de {1:0.#} a {2:0.#} ms.");
        Add("Mapa de rota a partir de {0}",
            "Route map starting from {0}",
            "Mapa de ruta desde {0}");
        Add("Mapa de rota", "Route map", "Mapa de ruta");
        Add("Servidor selecionado: {0}",
            "Selected server: {0}",
            "Servidor seleccionado: {0}");
        Add("{0} servidores disponíveis",
            "{0} servers available",
            "{0} servidores disponibles");
        Add("Use as setas para alternar o servidor",
            "Use arrow keys to switch server",
            "Usa las flechas para cambiar el servidor");

        Add("COPIAR IMAGEM", "COPY IMAGE", "COPIAR IMAGEN");
        Add("Copiar imagem", "Copy image", "Copiar imagen");
        Add("Salvar imagem", "Save image", "Guardar imagen");
        Add("QR Code do resultado", "Result QR code", "Código QR del resultado");
        Add("Não foi possível gerar a imagem agora.",
            "Could not generate the image right now.",
            "No se pudo generar la imagen ahora.");
        Add("Imagem copiada para a área de transferência.",
            "Image copied to clipboard.",
            "Imagen copiada al portapapeles.");
        Add("Imagem copiada.", "Image copied.", "Imagen copiada.");
        Add("Não foi possível copiar a imagem agora.",
            "Could not copy image right now.",
            "No se pudo copiar la imagen ahora.");
        Add("Imagem salva.", "Image saved.", "Imagen guardada.");
        Add("Não foi possível salvar a imagem agora.",
            "Could not save image right now.",
            "No se pudo guardar la imagen ahora.");

        Add("até 35", "up to 35", "hasta 35");
        Add("ESTATÍSTICAS ANÔNIMAS", "ANONYMOUS STATS", "ESTADÍSTICAS ANÓNIMAS");
        Add("Instável em todos os testes", "Unstable in all tests", "Inestable en todas las pruebas");

        Add("O servidor respondeu só por TCP (plano B).",
            "The server replied over TCP only (fallback).",
            "El servidor respondió solo por TCP (plan B).");
        Add("O servidor respondeu pelo caminho padrão do jogo.",
            "The server replied over the game's default path.",
            "El servidor respondió por la ruta estándar del juego.");
        Add("Como só respondeu por TCP, dá pra ver o tempo de resposta, mas não a perda de pacotes do jogo.",
            "Since it only replied over TCP, you can see response time, but not game packet loss.",
            "Como solo respondió por TCP, se ve el tiempo de respuesta, pero no la pérdida de paquetes del juego.");
        Add("Medição direta até esse servidor, sem nota nem palpite sobre roteador ou operadora.",
            "Direct measurement to this server, with no score or guess about router or ISP.",
            "Medición directa a este servidor, sin nota ni suposiciones sobre router u operadora.");
        Add("O roteador não respondeu ao teste local. Isso não quer dizer que ele esteja com defeito.",
            "The router did not reply to the local test. That doesn't mean it's faulty.",
            "El router no respondió a la prueba local. Eso no significa que esté fallando.");
        Add("Faltaram respostas do roteador para fechar a leitura local.",
            "Too few replies from the router to finish the local check.",
            "Faltaron respuestas del router para completar la lectura local.");
        Add("Não dá para testar o roteador nesta conexão agora.",
            "Cannot test the router on this connection right now.",
            "No se puede probar el router en esta conexión ahora.");
        Add("Escolha uma região ou deixe em Mais próxima (automático) e clique em MEDIR para ver a latência até os servidores de referência.",
            "Pick a region or keep Closest (automatic) and click MEASURE to check latency to reference servers.",
            "Elige una región o deja Más cercana (automático) y haz clic en MEDIR para ver la latencia hasta los servidores de referencia.");
        Add("Informe o endereço e a porta do servidor (ex.: 27015) e clique em MEDIR. O app testa o caminho padrão do jogo e tenta TCP se não houver resposta.",
            "Enter the server address and port (e.g. 27015) and click MEASURE. The app tests the game's default path and tries TCP if there's no reply.",
            "Ingresa la dirección y el puerto del servidor (ej.: 27015) y haz clic en MEDIR. La app prueba la ruta estándar del juego e intenta TCP si no hay respuesta.");
        Add("O endereço que respondeu e o tipo de teste aparecem no resultado.",
            "The responding address and test type appear in the result.",
            "La dirección que respondió y el tipo de prueba aparecen en el resultado.");
        Add("ENDEREÇO QUE RESPONDEU", "RESPONDING ADDRESS", "DIRECCIÓN QUE RESPONDIÓ");
        Add("ENDEREÇOS ENCONTRADOS", "ADDRESSES FOUND", "DIRECCIONES ENCONTRADAS");
        Add("Mede só até o seu roteador. Não testa sinal de Wi-Fi, velocidade nem rota até o jogo.",
            "Measures only up to your router. Doesn't test Wi-Fi signal, speed, or game route.",
            "Mide solo hasta tu router. No prueba señal Wi-Fi, velocidad ni ruta al juego.");
        Add("Mostra o tipo de conexão do Windows, o IP deste PC e o endereço do roteador.",
            "Shows Windows connection type, this PC's IP, and the router address.",
            "Muestra el tipo de conexión en Windows, la IP de esta PC y la dirección del router.");
        Add("Em cabo ou Wi-Fi, faz 5 testes curtos até o roteador.",
            "On wired or Wi-Fi, runs 5 quick tests to your router.",
            "Por cable o Wi-Fi, hace 5 pruebas cortas hasta el router.");
        Add("Não mede sinal de Wi-Fi, velocidade da internet nem rota até o jogo.",
            "Doesn't measure Wi-Fi signal, internet speed, or route to the game.",
            "No mide señal Wi-Fi, velocidad de internet ni ruta al juego.");
        Add("Se o roteador não responder, isso não prova defeito nele.",
            "If your router doesn't reply, that doesn't mean it's broken.",
            "Si el router no responde, eso no demuestra fallas en él.");

        Add("Completo (até 35 s)", "Complete (up to 35 s)", "Completa (hasta 35 s)");
        Add("Baixa capas dos jogos. Desligado, só usa o que já está no PC.",
            "Downloads game covers. When off, only uses what is already on this PC.",
            "Descarga portadas de los juegos. Apagado, solo usa lo que ya está en esta PC.");
        Add("Lagcheck no celular", "Lagcheck on mobile", "Lagcheck en el móvil");
        Add("iPhone e Android · mesmas regras de teste",
            "iPhone and Android · same test rules",
            "iPhone y Android · mismas reglas de prueba");
        Add("Ver QR", "Show QR", "Ver QR");
        Add("Aponte a câmera para abrir lagcheck.signallq.com",
            "Point your camera to open lagcheck.signallq.com",
            "Apunta tu cámara para abrir lagcheck.signallq.com");
        Add("Não foi possível gerar o QR Code agora.",
            "Could not generate the QR Code right now.",
            "No se pudo generar el código QR ahora.");
        Add("Medições UDP até servidores de referência. Sem conta e sem anúncios.",
            "UDP measurements to reference servers. No account and no ads.",
            "Mediciones UDP a servidores de referencia. Sin cuenta y sin anuncios.");

        Add("Não foi possível procurar os jogos agora.",
            "Could not scan games right now.",
            "No se pudieron buscar los juegos ahora.");
        Add("A busca continua em segundo plano. Atualize a biblioteca em instantes.",
            "The scan continues in the background. Refresh your library shortly.",
            "La búsqueda continúa en segundo plano. Actualiza la biblioteca en unos instantes.");
        Add("Não foi possível selecionar esse jogo.",
            "Could not select that game.",
            "No se pudo seleccionar ese juego.");
        Add("Este jogo não tem um mapeamento de diagnóstico homologado.",
            "This game does not have a verified diagnostic mapping.",
            "Este juego no tiene una asignación de diagnóstico homologada.");
        Add("O teste manual não está disponível neste momento.",
            "Manual check is unavailable right now.",
            "La prueba manual no está disponible en este momento.");

        // -------------------------------------------------------------
        // Erros INVALID_TARGET e linguagem comum do roteador (Raio-X)
        // -------------------------------------------------------------
        Add("Informe o endereço do servidor.",
            "Enter the server address.",
            "Ingresa la dirección del servidor.");
        Add("O Windows não informou o endereço do roteador. Não foi possível medir a rede local agora.",
            "Windows did not report the router address. Could not measure the local network right now.",
            "Windows no informó la dirección del router. No se pudo medir la red local ahora.");
        Add("O teste até o roteador só roda no cabo ou Wi-Fi quando o Windows informa o endereço dele.",
            "The router test only runs over cable or Wi-Fi when Windows reports its address.",
            "La prueba hasta el router solo funciona por cable o Wi-Fi cuando Windows informa su dirección.");
        Add("Testando resposta até o roteador…",
            "Testing response to router…",
            "Probando respuesta hasta el router…");
        Add("LEITURA ATÉ O ROTEADOR CONCLUÍDA",
            "ROUTER READING COMPLETED",
            "LECTURA AL ROUTER COMPLETADA");
        Add("Medição por {0} até o roteador {1}.",
            "Measurement over {0} to router {1}.",
            "Medición por {0} hasta el router {1}.");
        Add("SEM RESPOSTA DO ROTEADOR",
            "NO ROUTER REPLY",
            "SIN RESPUESTA DEL ROUTER");
    }

    private static string GetConfigFilePath()
    {
        try
        {
            var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LagCheck");
            Directory.CreateDirectory(folder);
            return Path.Combine(folder, "ui_settings.json");
        }
        catch
        {
            return string.Empty;
        }
    }

    private void LoadPreference()
    {
        try
        {
            var file = GetConfigFilePath();
            if (!string.IsNullOrEmpty(file) && File.Exists(file))
            {
                var json = File.ReadAllText(file);
                using var doc = JsonDocument.Parse(json);
                if (doc.RootElement.TryGetProperty("language", out var prop))
                {
                    _selectedLanguage = AppLanguageExtensions.FromCode(prop.GetString());
                }
            }
        }
        catch
        {
            _selectedLanguage = AppLanguage.System;
        }
    }

    private void SavePreference()
    {
        try
        {
            var file = GetConfigFilePath();
            if (string.IsNullOrEmpty(file)) return;

            var json = JsonSerializer.Serialize(new { language = _selectedLanguage.Code() });
            File.WriteAllText(file, json);
        }
        catch
        {
            // Fallback silencioso seguro se permissão de I/O falhar
        }
    }
}
