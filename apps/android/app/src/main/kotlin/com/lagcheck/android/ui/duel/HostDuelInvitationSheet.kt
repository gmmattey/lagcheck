package com.lagcheck.android.ui.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.HostDuelPayload
import kotlin.math.roundToInt

/**
 * Sheet de Confirmação em 1 Toque quando o usuário abre um link de Duelo de Host (Decisão 112).
 * Dá a chance do jogador conferir o Wi-Fi antes de iniciar a medição do jogo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostDuelInvitationSheet(
    duel: HostDuelPayload,
    gameName: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val challengerName = duel.challengerNick.ifBlank { tr("Seu Duo") }

    ModalBottomSheet(
        onDismissRequest = onDecline,
        sheetState = sheetState,
        containerColor = LagCheckColors.Background,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = LagCheckSpacing.space2_5, bottom = LagCheckSpacing.space3)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.xs))
                    .background(LagCheckColors.Border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LagCheckSpacing.space6)
                .padding(bottom = LagCheckSpacing.space9),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space4_5)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)) {
                Text(
                    text = "${gameName.uppercase(AppLocale.javaLocale)} • ${tr("DUELO DE HOST")}",
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.AccentPrimaryLight,
                    letterSpacing = 1.sp
                )
                Text(
                    text = tr("Quem puxa a ranked?"),
                    style = LagCheckTypography.SectionHeader.copy(fontSize = 26.sp),
                    color = LagCheckColors.TextPrimary
                )
                Text(
                    text = trf("%s quer decidir quem cria a sala no lobby.", challengerName),
                    fontSize = 14.sp,
                    color = LagCheckColors.TextSecondary
                )
            }

            // Card do desafiante com elevação e profundidade tonal (sem linhas de bordas)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LagCheckRadius.lg))
                    .background(LagCheckColors.Panel)
                    .padding(LagCheckSpacing.space4_5)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(LagCheckColors.AccentPrimary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = challengerName.take(1).uppercase(AppLocale.javaLocale),
                                    style = LagCheckTypography.MonoSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = challengerName,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = LagCheckColors.TextPrimary
                            )
                        }

                        val (verdictLabel, verdictColor) = when (duel.verdict) {
                            GameReadinessVerdict.READY -> "● " + tr("PRONTO") to LagCheckColors.Good
                            GameReadinessVerdict.CAUTION -> "▲ " + tr("INSTÁVEL") to LagCheckColors.SemanticCaution
                            GameReadinessVerdict.NOT_READY -> "▲ " + tr("EVITAR") to LagCheckColors.CoralWarning
                            GameReadinessVerdict.INCONCLUSIVE -> "— " + tr("INCONCLUSIVO") to LagCheckColors.TextSecondary
                        }
                        Text(
                            text = verdictLabel,
                            style = LagCheckTypography.MonoSmall,
                            fontWeight = FontWeight.Bold,
                            color = verdictColor
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "${duel.p50Ms.roundToInt()}",
                                style = LagCheckTypography.ScoreNumber.copy(fontSize = 36.sp),
                                color = LagCheckColors.TextPrimary
                            )
                            Text(
                                text = " ms",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LagCheckColors.TextSecondary,
                                modifier = Modifier.padding(bottom = LagCheckSpacing.space1_5)
                            )
                        }

                        Text(
                            text = trf(
                                "%s%% perda · %dms jitter",
                                String.format(AppLocale.javaLocale, "%.1f", duel.packetLossPercent),
                                duel.jitterMs.roundToInt()
                            ),
                            style = LagCheckTypography.MonoData,
                            fontSize = 11.sp,
                            color = LagCheckColors.TextSecondary,
                            modifier = Modifier.padding(bottom = LagCheckSpacing.space1_5)
                        )
                    }
                }
            }

            // Linha de tempo restante
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LagCheckSpacing.space1),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val remainingMin = duel.remainingSeconds() / 60
                Text(
                    text = trf("Válido por mais %d min", maxOf(1L, remainingMin)),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextTertiary
                )
                Text(
                    text = tr("Regra de host v1"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextTertiary
                )
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))

            // Ações
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)
            ) {
                PrimaryButton(
                    text = tr("Aceitar e Medir Minha Rota"),
                    onClick = onAccept,
                    height = 54.dp
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .clickable { onDecline() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Recusar Desafio"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LagCheckColors.TextSecondary
                    )
                }
            }
        }
    }
}
