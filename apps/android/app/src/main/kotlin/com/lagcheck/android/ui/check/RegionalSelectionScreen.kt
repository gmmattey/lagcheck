package com.lagcheck.android.ui.check

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.lagcheck.android.ui.RegionalFailureReason
import com.lagcheck.android.ui.Screen
import com.lagcheck.android.ui.tr
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lagcheck.android.ui.MainViewModel
import com.lagcheck.android.ui.components.LagCheckRouteMap
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckSpacing

@Composable
fun RegionalSelectionScreen(
    isConfirming: Boolean,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val language by viewModel.language.collectAsState()
    val selectedGame by viewModel.selectedGame.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val screenState = currentScreen as? Screen.RegionalSelection
    val gameName = screenState?.game?.name ?: selectedGame.name
    val failureReason = screenState?.failureReason

    if (isConfirming && screenState != null) {
        MeasurementLayout(gameName, screenState.connectionType, screenState.mode, viewModel.routeMap,
            viewModel::routeRegionName, onBack, locating = true)
        return
    }

    if (screenState != null && screenState.regionChoices.isNotEmpty()) {
        Box(Modifier.fillMaxSize().background(LagCheckColors.Background))
        com.lagcheck.android.ui.components.RegionSheet(
            title = tr("Escolha o servidor"),
            options = screenState.regionChoices,
            selectedId = screenState.regionChoices.firstOrNull()?.id
                ?.takeIf { it == com.lagcheck.domain.catalog.RemoteRegionRule.SUGGESTED },
            onSelect = viewModel::chooseRegion,
            onDismiss = onBack
        )
        return
    }

    val txtNoViableTitle = when (failureReason) {
        RegionalFailureReason.CATALOG_UNAVAILABLE -> tr("Catálogo de rotas indisponível")
        RegionalFailureReason.NO_CANDIDATES -> tr("Nenhuma rota disponível")
        RegionalFailureReason.NO_VIABLE_ROUTE, null -> tr("Sem rota viável")
    }

    val txtNoViableMsg = when (failureReason) {
        RegionalFailureReason.CATALOG_UNAVAILABLE -> tr("Não foi possível carregar as rotas de referência agora.")
        RegionalFailureReason.NO_CANDIDATES -> tr("Não há rota de referência compatível para este teste agora.")
        RegionalFailureReason.NO_VIABLE_ROUTE, null -> tr("O Lagcheck não conseguiu resposta suficiente das rotas de referência.")
    }

    val txtRetry = tr("Testar novamente")

    val txtBack = tr("Voltar para o Início")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = LagCheckSpacing.space2, end = LagCheckSpacing.space6),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = txtBack, tint = LagCheckColors.TextSecondary)
            }
            Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
            Text(
                text = gameName,
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = LagCheckSpacing.space6),
            contentAlignment = Alignment.Center
        ) {
            if (!isConfirming) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(LagCheckColors.Surface, shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            style = LagCheckTypography.SectionHeader,
                            color = LagCheckColors.TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

                    Text(
                        text = txtNoViableTitle,
                        style = LagCheckTypography.SectionHeader,
                        color = LagCheckColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

                    Text(
                        text = txtNoViableMsg,
                        style = LagCheckTypography.BodyMedium,
                        color = LagCheckColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(48.dp))

                    PrimaryButton(
                        text = txtRetry,
                        onClick = { viewModel.retryCheck() },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = txtBack,
                            style = LagCheckTypography.BodySemibold,
                            color = LagCheckColors.AccentPrimary
                        )
                    }
                }
            }
        }
    }
}
