package com.lagcheck.android.ui.diagnostics

import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.Icons
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import com.lagcheck.domain.catalog.RegionArea
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.android.ui.components.RegionSheet
import com.lagcheck.android.ui.MainViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.DiagnosticsHistoryEntry
import com.lagcheck.android.data.SavedDiagnosticsTarget
import com.lagcheck.android.data.toTargetKey
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTargetError
import com.lagcheck.domain.rules.DiagnosticsTargetValidator
import com.lagcheck.network.diagnostics.ResolvedIp
import com.lagcheck.session.DiagnosticsInternetCoordinator
import kotlin.math.roundToInt

enum class DiagnosticsTab {
    MY_NETWORK,
    INTERNET,
    SERVER
}

enum class DiagnosticsStageLabel {
    IDLE,
    PROBING_LOCAL_DNS,
    SELECTING_CLOSEST_REGION,
    PROBING_UDP_GAMELIFT,
    RESOLVING_ADDRESS,
    PROBING_UDP_STEAM_A2S,
    FALLBACK_TCP_CONNECT
}

data class DiagnosticsUiState(
    val activeTab: DiagnosticsTab = DiagnosticsTab.MY_NETWORK,
    val transportType: RadioTelemetrySnapshot.TransportType = RadioTelemetrySnapshot.TransportType.OTHER,
    val isVpnActive: Boolean = false,
    val gatewayAddress: String? = null,
    val isRunning: Boolean = false,
    val stage: DiagnosticsStageLabel = DiagnosticsStageLabel.IDLE,
    val progressCompleted: Int = 0,
    val progressPlanned: Int = 0,
    val latestPingMs: Double? = null,
    val cancelledMessage: Boolean = false,
    val localReading: DiagnosticsReadingResult? = null,
    val localUnsupportedTransport: Boolean = false,
    val selectedInternetRegion: String = DiagnosticsInternetCoordinator.CLOSEST_OPTION_ID,
    val resolvedInternetRegionId: String? = null,
    val internetReading: DiagnosticsReadingResult? = null,
    val serverHostInput: String = "",
    val serverPortInput: String = "",
    val validationError: DiagnosticsTargetError? = null,
    val dnsFailed: Boolean = false,
    val resolvedIps: List<ResolvedIp> = emptyList(),
    val usedIp: ResolvedIp? = null,
    val serverReading: DiagnosticsReadingResult? = null
)

/** Há resultado concluído na aba em vista: só então o Raio-X pode exibir anúncio (Decisão 180). */
val DiagnosticsUiState.hasCompletedReading: Boolean
    get() = !isRunning && !cancelledMessage && when (activeTab) {
        DiagnosticsTab.MY_NETWORK -> localReading
        DiagnosticsTab.INTERNET -> internetReading
        DiagnosticsTab.SERVER -> serverReading
    }?.status == com.lagcheck.domain.rules.DiagnosticsReadingStatus.COMPLETED

private data class InternetRegionChip(
    val id: String,
    val labelPt: String
)

private val INTERNET_REGION_CHIPS = listOf(
    InternetRegionChip(DiagnosticsInternetCoordinator.CLOSEST_OPTION_ID, "Mais próxima"),
    InternetRegionChip("sa-east-1", "São Paulo"),
    InternetRegionChip("us-east-1", "Virgínia"),
    InternetRegionChip("eu-central-1", "Frankfurt"),
    InternetRegionChip("ap-northeast-1", "Tóquio")
)

/**
 * Tela Diagnostics Core (Decisão 178):
 * - Leituras neutras (`diagnostics-reading-v1`) sem score 0–100, sem veredito Ranked, sem Mbps e sem anúncios.
 * - Três segmentos: Minha rede (DX-02), Internet (DX-03) e Servidor (DX-01 + DX-04).
 */
@Composable
fun DiagnosticsScreen(
    state: DiagnosticsUiState,
    savedTargets: List<SavedDiagnosticsTarget>,
    history: List<DiagnosticsHistoryEntry>,
    onBack: (() -> Unit)?,
    showNativeAd: Boolean = false,
    onSelectTab: (DiagnosticsTab) -> Unit,
    onRefreshNetwork: () -> Unit,
    onStartMyNetwork: () -> Unit,
    onSelectInternetRegion: (String) -> Unit,
    onStartInternet: () -> Unit,
    onServerHostChange: (String) -> Unit,
    onServerPortChange: (String) -> Unit,
    onStartServer: () -> Unit,
    onSaveServerTarget: () -> Unit,
    onRemoveSavedTarget: (String) -> Unit,
    onSelectTarget: (host: String, port: Int) -> Unit,
    onClearHistory: () -> Unit,
    onCancelActive: () -> Unit,
    regionLabel: (String) -> String = ::regionDisplayName,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val isHeaderCollapsed by remember { derivedStateOf { scrollState.value > 24 } }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = LagCheckColors.Panel,
            titleContentColor = LagCheckColors.TextPrimary,
            textContentColor = LagCheckColors.TextSecondary,
            title = {
                Text(
                    text = tr("Limpar histórico de diagnóstico?"),
                    style = LagCheckTypography.SectionHeader
                )
            },
            text = {
                Text(
                    text = tr("Isso apaga apenas os testes de diagnóstico salvos neste aparelho."),
                    style = LagCheckTypography.BodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        onClearHistory()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = tr("Limpar"),
                        style = LagCheckTypography.BodySemibold,
                        color = LagCheckColors.CoralWarning
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearHistoryDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = tr("Cancelar"),
                        style = LagCheckTypography.BodySemibold,
                        color = LagCheckColors.TextSecondary
                    )
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        CollapsibleScreenTopBar(
            title = tr("RAIO-X DA CONEXÃO"),
            isCollapsed = isHeaderCollapsed,
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = LagCheckSpacing.space6)
        ) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

            DiagnosticsSegmentBar(
                activeTab = state.activeTab,
                onSelectTab = onSelectTab
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

            when (state.activeTab) {
                DiagnosticsTab.MY_NETWORK -> MyNetworkContent(
                    state = state,
                    onRefreshNetwork = onRefreshNetwork,
                    onStart = onStartMyNetwork,
                    onCancel = onCancelActive
                )
                DiagnosticsTab.INTERNET -> InternetContent(
                    state = state,
                    onSelectRegion = onSelectInternetRegion,
                    onStart = onStartInternet,
                    onCancel = onCancelActive,
                    regionLabel = regionLabel
                )
                DiagnosticsTab.SERVER -> ServerContent(
                    state = state,
                    savedTargets = savedTargets,
                    history = history,
                    onHostChange = onServerHostChange,
                    onPortChange = onServerPortChange,
                    onStart = onStartServer,
                    onSaveTarget = onSaveServerTarget,
                    onRemoveSavedTarget = onRemoveSavedTarget,
                    onSelectTarget = onSelectTarget,
                    onRequestClearHistory = { showClearHistoryDialog = true },
                    onCancel = onCancelActive
                )
            }

            // Fora da vista enquanto o teclado está aberto, para não encostar nos botões.
            val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val nativeAd = if (showNativeAd && state.hasCompletedReading && !imeVisible) {
                com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.XRAY)
            } else null
            if (nativeAd != null) {
                Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                com.lagcheck.android.ads.NativeAdSlot(nativeAd)
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space8))
        }
    }
}

@Composable
private fun DiagnosticsSegmentBar(
    activeTab: DiagnosticsTab,
    onSelectTab: (DiagnosticsTab) -> Unit
) {
    val tabs = listOf(
        DiagnosticsTab.MY_NETWORK to tr("Meu WiFi"),
        DiagnosticsTab.INTERNET to tr("Internet"),
        DiagnosticsTab.SERVER to tr("Servidor")
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space1)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (tab, label) ->
            val isSelected = tab == activeTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .background(if (isSelected) LagCheckColors.Panel else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelectTab(tab) }
                    )
                    .padding(horizontal = LagCheckSpacing.space2, vertical = LagCheckSpacing.space2),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                    color = if (isSelected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MyNetworkContent(
    state: DiagnosticsUiState,
    onRefreshNetwork: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    val transport = state.transportType
    val isSupportedMobileTransport =
        transport == RadioTelemetrySnapshot.TransportType.WIFI ||
            transport == RadioTelemetrySnapshot.TransportType.CELLULAR

    SectionKicker(tr("REDE ATUAL"))
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
    ) {
        if (isSupportedMobileTransport) {
            val connectionLabel = if (transport == RadioTelemetrySnapshot.TransportType.WIFI) {
                tr("Wi-Fi")
            } else {
                tr("Dados móveis")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = connectionLabel,
                    style = LagCheckTypography.BodySemibold,
                    color = LagCheckColors.TextPrimary
                )
                ProtocolBadge(label = "${tr("UDP DNS local")} · ${tr("Porta 53")}")
            }

            if (transport == RadioTelemetrySnapshot.TransportType.WIFI) {
                InfoPairRow(
                    label = tr("Gateway local"),
                    value = state.gatewayAddress ?: "—"
                )
            } else {
                Text(
                    text = tr("Sem medição local disponível em dados móveis."),
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextSecondary
                )
            }
        } else {
            val label = if (transport == RadioTelemetrySnapshot.TransportType.ETHERNET) {
                tr("Ethernet")
            } else {
                "—"
            }
            Text(
                text = label,
                style = LagCheckTypography.BodySemibold,
                color = LagCheckColors.TextPrimary
            )
            Text(
                text = tr("A leitura de rede local no celular mede apenas Wi-Fi ou dados móveis."),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        }

        if (state.isVpnActive) {
            AmberWarningBlock(
                badge = tr("VPN ativa"),
                message = tr("A VPN está ligada e pode mudar a rota e o ping.")
            )
        }
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

    if (!isSupportedMobileTransport) {
        SecondaryNeutralButton(
            text = tr("Atualizar rede"),
            onClick = onRefreshNetwork
        )
        return
    }

    if (state.isRunning) {
        ActiveProbeProgressBlock(
            stageLabel = tr("Consultando gateway local…"),
            completed = state.progressCompleted,
            planned = state.progressPlanned,
            onCancel = onCancel
        )
    } else {
        if (state.cancelledMessage) {
            CancelledBanner()
            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
        }
        val reading = state.localReading
        PrimaryButton(
            text = if (reading != null) tr("Repetir") else tr("Medir meu WiFi"),
            onClick = onStart,
            height = 52.dp,
            contentColor = Color.White
        )
        if (reading != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            DiagnosticsReadingBlock(
                reading = reading,
                protocolLabel = "${tr("UDP DNS local")} · ${tr("Porta 53")}",
                unobservableHint = when {
                    reading.status == DiagnosticsReadingStatus.NO_RESPONSE ->
                        tr("O gateway local não respondeu às consultas DNS. Isso não indica falha do equipamento.")
                    reading.status == DiagnosticsReadingStatus.UNOBSERVABLE &&
                        transport == RadioTelemetrySnapshot.TransportType.CELLULAR ->
                        tr("Sem medição local disponível em dados móveis.")
                    reading.status == DiagnosticsReadingStatus.UNOBSERVABLE ->
                        tr("Nenhum gateway IPv4 observável nesta rede.")
                    else -> null
                }
            )
        }
    }
}

@Composable
private fun InternetContent(
    state: DiagnosticsUiState,
    onSelectRegion: (String) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    regionLabel: (String) -> String
) {
    var showRegionSheet by remember { mutableStateOf(false) }
    val otherSelected = INTERNET_REGION_CHIPS.none { it.id == state.selectedInternetRegion }
    if (showRegionSheet) {
        val language = AppLocale.javaLocale.language
        val options = remember(language) {
            RegionArea.group(GlobalProbeRegions.allowedRegionIds.toList(), language).flatMap { group ->
                group.regionIds.map { MainViewModel.RegionCandidate(it, GlobalProbeRegions.label(it, language), group.name) }
            }
        }
        RegionSheet(
            title = tr("Escolha o servidor"),
            options = options,
            selectedId = state.selectedInternetRegion,
            onSelect = {
                showRegionSheet = false
                onSelectRegion(it)
            },
            onDismiss = { showRegionSheet = false }
        )
    }
    SectionKicker(tr("REGIÃO DE REFERÊNCIA"))
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        items(items = INTERNET_REGION_CHIPS, key = { it.id }) { chip ->
            val isSelected = state.selectedInternetRegion == chip.id
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.pill))
                    .background(if (isSelected) LagCheckColors.Panel else LagCheckColors.Surface)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelectRegion(chip.id) }
                    )
                    .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr(chip.labelPt),
                    style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                    color = if (isSelected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(LagCheckRadius.pill))
            .background(if (otherSelected) LagCheckColors.Panel else LagCheckColors.Surface)
            .selectable(selected = otherSelected, role = Role.Tab, onClick = { showRegionSheet = true })
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (otherSelected) regionLabel(state.selectedInternetRegion.orEmpty()) else tr("Outras regiões"),
            style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
            color = if (otherSelected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary,
            maxLines = 1
        )
    }
    Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProtocolBadge(label = tr("UDP GameLift"))
        val resolvedId = state.resolvedInternetRegionId
        if (resolvedId != null) {
            Text(
                text = trf("Região medida: %s", regionLabel(resolvedId)),
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

    Text(
        text = tr("Referência AWS GameLift em UDP. Não mede velocidade (Mbps) nem substitui o servidor real do jogo."),
        style = LagCheckTypography.Subtext,
        color = LagCheckColors.TextSecondary
    )

    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

    if (state.isRunning) {
        val stageText = when (state.stage) {
            DiagnosticsStageLabel.SELECTING_CLOSEST_REGION -> tr("Buscando a região mais próxima…")
            else -> tr("Testando UDP GameLift…")
        }
        ActiveProbeProgressBlock(
            stageLabel = stageText,
            completed = state.progressCompleted,
            planned = state.progressPlanned,
            onCancel = onCancel
        )
    } else {
        if (state.cancelledMessage) {
            CancelledBanner()
            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
        }
        val reading = state.internetReading
        PrimaryButton(
            text = if (reading != null) tr("Repetir") else tr("Medir internet"),
            onClick = onStart,
            height = 52.dp,
            contentColor = Color.White
        )
        if (reading != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            DiagnosticsReadingBlock(
                reading = reading,
                protocolLabel = tr("UDP GameLift"),
                unobservableHint = null
            )
        }
    }
}

@Composable
private fun ServerContent(
    state: DiagnosticsUiState,
    savedTargets: List<SavedDiagnosticsTarget>,
    history: List<DiagnosticsHistoryEntry>,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onStart: () -> Unit,
    onSaveTarget: () -> Unit,
    onRemoveSavedTarget: (String) -> Unit,
    onSelectTarget: (host: String, port: Int) -> Unit,
    onRequestClearHistory: () -> Unit,
    onCancel: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val validationPreview = remember(state.serverHostInput, state.serverPortInput) {
        DiagnosticsTargetValidator.validate(
            state.serverHostInput,
            state.serverPortInput,
            defaultPort = DiagnosticsTargetValidator.suggestedPort(state.serverHostInput)
        )
    }
    val currentTargetKey = validationPreview.target?.toTargetKey()
    val isCurrentTargetSaved = currentTargetKey != null && savedTargets.any { it.targetKey == currentTargetKey }

    SectionKicker(tr("DESTINO DO SERVIDOR"))
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(0.68f),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Text(
                text = tr("Endereço (IP ou hostname)"),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
            DiagnosticsTextField(
                value = state.serverHostInput,
                onValueChange = onHostChange,
                placeholder = tr("Ex.: 192.168.1.1 ou play.exemplo.com"),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { focusManager.clearFocus() })
            )
        }

        Column(
            modifier = Modifier.weight(0.32f),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Text(
                text = tr("Porta"),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
            DiagnosticsTextField(
                value = state.serverPortInput,
                onValueChange = onPortChange,
                placeholder = tr("Opcional"),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus()
                    if (!state.isRunning) onStart()
                })
            )
        }
    }

    val validationError = state.validationError
    if (validationError != null) {
        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
        Text(
            text = if (ADDRESS_RANGE.matches(state.serverHostInput.trim())) {
                tr("Isso é uma faixa de endereços. Digite um IP só.")
            } else {
                validationErrorMessage(validationError)
            },
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.CoralWarning
        )
    }

    if (state.dnsFailed) {
        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
        Text(
            text = tr("Não foi possível resolver este endereço."),
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.CoralWarning
        )
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

    if (state.isRunning) {
        val stageText = when (state.stage) {
            DiagnosticsStageLabel.RESOLVING_ADDRESS -> tr("Resolvendo endereço…")
            DiagnosticsStageLabel.PROBING_UDP_STEAM_A2S -> tr("Testando UDP Steam A2S…")
            DiagnosticsStageLabel.FALLBACK_TCP_CONNECT -> tr("Sem resposta UDP. Testando conexão TCP…")
            else -> tr("Testando UDP Steam A2S…")
        }
        ActiveProbeProgressBlock(
            stageLabel = stageText,
            completed = state.progressCompleted,
            planned = state.progressPlanned,
            onCancel = onCancel
        )
    } else {
        if (state.cancelledMessage) {
            CancelledBanner()
            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrimaryButton(
                text = if (state.serverReading != null) tr("Repetir") else tr("Testar servidor"),
                onClick = {
                    focusManager.clearFocus()
                    onStart()
                },
                height = 52.dp,
                contentColor = Color.White,
                modifier = Modifier.weight(1f)
            )

            if (isCurrentTargetSaved && currentTargetKey != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Panel)
                        .clickable { onRemoveSavedTarget(currentTargetKey) }
                        .semantics { role = Role.Button }
                        .padding(horizontal = LagCheckSpacing.space3_5, vertical = LagCheckSpacing.space2),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = tr("Destino salvo"),
                            style = LagCheckTypography.MonoData,
                            color = LagCheckColors.TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = tr("Remover"),
                            style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                            color = LagCheckColors.CoralWarning,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Panel)
                        .clickable {
                            focusManager.clearFocus()
                            onSaveTarget()
                        }
                        .semantics { role = Role.Button }
                        .padding(horizontal = LagCheckSpacing.space3_5, vertical = LagCheckSpacing.space3),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Salvar destino"),
                        style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                        color = LagCheckColors.TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (state.resolvedIps.isNotEmpty()) {
        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
        ResolvedIpsBlock(
            resolvedIps = state.resolvedIps,
            usedIp = state.usedIp
        )
    }

    val serverReading = state.serverReading
    if (!state.isRunning && serverReading != null) {
        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
        val protocolLabel = if (serverReading.protocol == DiagnosticsProtocol.TCP_CONNECT) {
            tr("TCP Connect")
        } else {
            tr("UDP Steam A2S")
        }
        DiagnosticsReadingBlock(
            reading = serverReading,
            protocolLabel = protocolLabel,
            unobservableHint = if (serverReading.status == DiagnosticsReadingStatus.NO_RESPONSE) {
                tr("Esse endereço não respondeu como servidor de jogo. Confira o IP e a porta.")
            } else null
        )
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

    SectionKicker(tr("DESTINOS SALVOS"))
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))

    if (savedTargets.isEmpty()) {
        Text(
            text = tr("Nenhum destino salvo ainda."),
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary
        )
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            savedTargets.forEach { target ->
                SavedTargetRow(
                    target = target,
                    onSelect = { onSelectTarget(target.host, target.port) },
                    onRemove = { onRemoveSavedTarget(target.targetKey) }
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

    var historyExpanded by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable(enabled = history.isNotEmpty()) { historyExpanded = !historyExpanded }
                .semantics {
                    role = Role.Button
                    if (history.isNotEmpty()) {
                        if (historyExpanded) collapse { historyExpanded = false; true }
                        else expand { historyExpanded = true; true }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            SectionKicker(tr("HISTÓRICO RECENTE"))
            if (history.isNotEmpty()) {
                Icon(
                    imageVector = if (historyExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = LagCheckColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (history.isNotEmpty() && historyExpanded) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .clickable { onRequestClearHistory() }
                    .semantics { role = Role.Button }
                    .padding(horizontal = LagCheckSpacing.space2),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Limpar histórico"),
                    style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                    color = LagCheckColors.CoralWarning
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

    if (history.isEmpty()) {
        Text(
            text = tr("Nenhum teste de servidor ainda."),
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary
        )
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            history.take(if (historyExpanded) 20 else 0).forEach { entry ->
                DiagnosticsHistoryRow(
                    entry = entry,
                    onSelect = { onSelectTarget(entry.host, entry.port) }
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(horizontal = LagCheckSpacing.space3_5, vertical = LagCheckSpacing.space3),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = LagCheckTypography.BodyMedium.copy(fontSize = 14.sp),
                color = LagCheckColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = LagCheckTypography.BodyMedium.copy(
                fontSize = 15.sp,
                color = LagCheckColors.TextPrimary
            ),
            cursorBrush = SolidColor(LagCheckColors.TextPrimary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ActiveProbeProgressBlock(
    stageLabel: String,
    completed: Int,
    planned: Int,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
    ) {
        Text(
            text = stageLabel,
            style = LagCheckTypography.BodySemibold,
            color = LagCheckColors.TextPrimary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )

        if (planned > 0) {
            val ratio = (completed.toFloat() / planned.toFloat()).coerceIn(0.05f, 1f)
            LinearProgressIndicator(
                progress = { ratio },
                color = LagCheckColors.AccentPrimary,
                trackColor = LagCheckColors.Panel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.pill))
            )
        } else {
            LinearProgressIndicator(
                color = LagCheckColors.AccentPrimary,
                trackColor = LagCheckColors.Panel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.pill))
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.md))
                .background(LagCheckColors.Panel)
                .clickable { onCancel() }
                .semantics { role = Role.Button },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("Cancelar"),
                style = LagCheckTypography.BodySemibold,
                color = LagCheckColors.CoralWarning
            )
        }
    }
}

@Composable
private fun ResolvedIpsBlock(
    resolvedIps: List<ResolvedIp>,
    usedIp: ResolvedIp?
) {
    SectionKicker(tr("IPs RESOLVIDOS"))
    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space3),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        resolvedIps.forEach { ip ->
            val isUsed = usedIp != null && ip.address == usedIp.address
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .background(if (isUsed) LagCheckColors.Panel else Color.Transparent)
                    .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space2),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ip.address,
                    style = LagCheckTypography.MonoData,
                    color = LagCheckColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ip.kind == DiagnosticsHostKind.IPV6) tr("IPv6") else tr("IPv4"),
                        style = LagCheckTypography.MonoData,
                        color = LagCheckColors.TextSecondary
                    )
                    if (isUsed) {
                        Text(
                            text = tr("Em uso"),
                            style = LagCheckTypography.MonoData,
                            color = LagCheckColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsReadingBlock(
    reading: DiagnosticsReadingResult,
    protocolLabel: String,
    unobservableHint: String?
) {
    val isTcpConnect = reading.protocol == DiagnosticsProtocol.TCP_CONNECT
    val statusText = when (reading.status) {
        DiagnosticsReadingStatus.COMPLETED -> tr("Leitura concluída")
        DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES -> tr("Amostras insuficientes")
        DiagnosticsReadingStatus.NO_RESPONSE -> {
            if (reading.protocol == DiagnosticsProtocol.UDP_DNS_LOCAL) {
                tr("Não observável")
            } else {
                tr("Sem resposta")
            }
        }
        DiagnosticsReadingStatus.UNOBSERVABLE -> tr("Não observável")
    }
    val statusColor = when (reading.status) {
        DiagnosticsReadingStatus.COMPLETED -> LagCheckColors.Good
        DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES -> LagCheckColors.SemanticCaution
        DiagnosticsReadingStatus.NO_RESPONSE,
        DiagnosticsReadingStatus.UNOBSERVABLE -> LagCheckColors.TextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space4),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3_5)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = statusText,
                    style = LagCheckTypography.BodySemibold,
                    color = LagCheckColors.TextPrimary
                )
            }
            ProtocolBadge(label = protocolLabel)
        }

        if (isTcpConnect) {
            AmberWarningBlock(
                badge = tr("TCP Connect"),
                message = tr("Conexão TCP, não mede a perda do jogo")
            )
        }

        if (unobservableHint != null) {
            Text(
                text = unobservableHint,
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        }

        // Grade de métricas neutras (`diagnostics-reading-v1`)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            MetricTile(
                label = tr("P50"),
                value = formatDiagnosticsMs(reading.p50Ms),
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = tr("P95"),
                value = formatDiagnosticsMs(reading.p95Ms),
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = tr("Jitter"),
                value = formatDiagnosticsMs(reading.jitterMs),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            MetricTile(
                label = tr("Mín"),
                value = formatDiagnosticsMs(reading.minMs),
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = tr("Máx"),
                value = formatDiagnosticsMs(reading.maxMs),
                modifier = Modifier.weight(1f)
            )
            if (isTcpConnect) {
                MetricTile(
                    label = tr("Conexões"),
                    value = trf("%d válidas · %d falhas", reading.validCount, reading.failureCount),
                    modifier = Modifier.weight(1f)
                )
            } else {
                MetricTile(
                    label = tr("Perda"),
                    value = formatDiagnosticsLoss(reading.packetLossPercentage),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!isTcpConnect) {
            InfoPairRow(
                label = tr("Amostras"),
                value = trf("%d válidas · %d falhas", reading.validCount, reading.failureCount)
            )
        }

        if (reading.p95Ms == null && reading.validCount in 1 until reading.p95MinSamples) {
            Text(
                text = tr("P95 exige pelo menos 10 amostras válidas."),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextTertiary
            )
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(LagCheckRadius.sm))
            .background(LagCheckColors.Panel)
            .padding(horizontal = LagCheckSpacing.space2_5, vertical = LagCheckSpacing.space2_5),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
    ) {
        Text(
            text = label,
            style = LagCheckTypography.MonoKicker,
            color = LagCheckColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = LagCheckTypography.MonoData.copy(fontSize = 14.sp),
            color = LagCheckColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SavedTargetRow(
    target: SavedDiagnosticsTarget,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .clickable { onSelect() }
            .padding(start = LagCheckSpacing.space4, end = LagCheckSpacing.space2, top = LagCheckSpacing.space2, bottom = LagCheckSpacing.space2),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = target.targetKey,
                style = LagCheckTypography.BodySemibold.copy(fontSize = 15.sp),
                color = LagCheckColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hostKindLabel(target.kind),
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextSecondary
            )
        }

        val removeDescription = trf("Remover %s", target.targetKey)
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable { onRemove() }
                .semantics {
                    role = Role.Button
                    contentDescription = removeDescription
                }
                .padding(horizontal = LagCheckSpacing.space2_5),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("Remover"),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                color = LagCheckColors.CoralWarning
            )
        }
    }
}

@Composable
private fun DiagnosticsHistoryRow(
    entry: DiagnosticsHistoryEntry,
    onSelect: () -> Unit
) {
    val protocolText = when (entry.protocol) {
        DiagnosticsProtocol.TCP_CONNECT -> tr("TCP Connect")
        DiagnosticsProtocol.UDP_STEAM_A2S -> tr("UDP Steam A2S")
        DiagnosticsProtocol.UDP_DNS_LOCAL -> tr("UDP DNS local")
        DiagnosticsProtocol.UDP_GAMELIFT -> tr("UDP GameLift")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .clickable { onSelect() }
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.targetKey,
                    style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                    color = LagCheckColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
                Text(
                    text = protocolText,
                    style = LagCheckTypography.MonoData,
                    color = LagCheckColors.TextSecondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppLocale.dayAndClock(entry.timestampMillis),
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextSecondary
                )
                Text(
                    text = "${trf("P50 %s", formatDiagnosticsMs(entry.p50Ms))} · ${trf("%d válidas · %d falhas", entry.validCount, entry.failureCount)}",
                    style = LagCheckTypography.MonoData,
                    color = LagCheckColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SectionKicker(text: String) {
    Text(
        text = text,
        style = LagCheckTypography.MonoKicker,
        color = LagCheckColors.TextSecondary
    )
}

@Composable
private fun ProtocolBadge(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(LagCheckRadius.pill))
            .background(LagCheckColors.Panel)
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space1)
    ) {
        Text(
            text = label,
            style = LagCheckTypography.MonoData,
            color = LagCheckColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun AmberWarningBlock(
    badge: String,
    message: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.sm))
            .background(LagCheckColors.Panel)
            .padding(LagCheckSpacing.space3),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(LagCheckColors.SemanticCaution)
            )
            Text(
                text = badge,
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.SemanticCaution
            )
        }
        Text(
            text = message,
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextPrimary
        )
    }
}

@Composable
private fun CancelledBanner() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space3_5),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
    ) {
        Text(
            text = tr("Teste cancelado"),
            style = LagCheckTypography.BodySemibold,
            color = LagCheckColors.TextPrimary
        )
        Text(
            text = tr("O teste foi cancelado."),
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary
        )
    }
}

@Composable
private fun SecondaryNeutralButton(
    text: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Panel)
            .clickable { onClick() }
            .semantics { role = Role.Button }
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = LagCheckTypography.BodySemibold,
            color = LagCheckColors.TextPrimary
        )
    }
}

@Composable
private fun InfoPairRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary
        )
        Text(
            text = value,
            style = LagCheckTypography.MonoData,
            color = LagCheckColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val ADDRESS_RANGE = Regex("^[0-9A-Fa-f.:]+/[0-9]{1,3}$")

private fun validationErrorMessage(error: DiagnosticsTargetError): String = when (error) {
    DiagnosticsTargetError.EMPTY_HOST -> tr("Informe um IP ou hostname.")
    DiagnosticsTargetError.INVALID_HOST -> tr("Endereço inválido. Use IPv4, IPv6 ou hostname válido.")
    DiagnosticsTargetError.UNSPECIFIED_HOST -> tr("Endereço não especificado não pode ser medido.")
    DiagnosticsTargetError.INVALID_PORT -> tr("Porta inválida. Use um valor entre 1 e 65535.")
}

private fun hostKindLabel(kind: DiagnosticsHostKind): String = when (kind) {
    DiagnosticsHostKind.IPV4 -> tr("IPv4")
    DiagnosticsHostKind.IPV6 -> tr("IPv6")
    DiagnosticsHostKind.HOSTNAME -> tr("Hostname")
}

private fun regionDisplayName(regionId: String): String =
    GlobalProbeRegions.label(regionId, AppLocale.javaLocale.language)

private fun formatDiagnosticsMs(ms: Double?): String {
    if (ms == null || !ms.isFinite()) return "—"
    return if (ms < 10.0) {
        String.format(AppLocale.javaLocale, "%.1f ms", ms)
    } else {
        "${ms.roundToInt()} ms"
    }
}

private fun formatDiagnosticsLoss(loss: Double?): String {
    if (loss == null || !loss.isFinite()) return "—"
    return String.format(AppLocale.javaLocale, "%.1f%%", loss)
}
