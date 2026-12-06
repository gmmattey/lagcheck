package com.lagcheck.android.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.R
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.components.map.RouteMeasurementMap
import com.lagcheck.core.designsystem.theme.LagCheckColors as C
import com.lagcheck.core.designsystem.theme.LagCheckTypography as T
import com.lagcheck.core.designsystem.theme.LagCheckSpacing as S
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.domain.presentation.ReadinessLanguage

@Composable
fun GamingOnboardingScreen(language: ReadinessLanguage, onDismiss: () -> Unit) {
    val copy = remember(language) { onboardingCopy(language) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = page > 0) { page-- }
    Column(
        Modifier.fillMaxSize().background(C.Background).safeDrawingPadding().testTag("gaming-onboarding"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = S.screenMarginHorizontal),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Image(painterResource(R.drawable.lagcheck_wordmark_official), "Lagcheck", Modifier.height(S.space6))
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding-skip")) {
                Text(copy.skip, style = T.BodySemibold, color = C.TextPrimary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = S.screenMarginHorizontal, vertical = S.space3)
            .semantics { contentDescription = copy.step.format(page + 1) }, horizontalArrangement = Arrangement.spacedBy(S.space2)) {
            repeat(3) { index ->
                Spacer(Modifier.weight(1f).height(S.space1).background(if (index <= page) C.AccentPrimaryLight else C.Panel, CircleShape))
            }
        }
        key(page) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (page == 0) ReferenceRoute()
                if (page == 2) QuickAccessCovers()
                Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(S.screenMarginHorizontal),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(S.space4)) {
                    val title = when (page) { 0 -> copy.overviewTitle; 1 -> copy.modes; else -> copy.access }
                    Text(title, style = T.VerdictHero, lineHeight = 45.sp, color = C.TextPrimary,
                        textAlign = TextAlign.Center, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
                    when (page) {
                        0 -> Description(copy.body)
                        1 -> {
                            ModeRow(copy.quick, copy.quickBody, timer = true)
                            ModeRow(copy.full, copy.fullBody, timer = false)
                            Description(copy.defaultHint)
                        }
                        else -> Description(copy.accessBody)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(S.screenMarginHorizontal), horizontalArrangement = Arrangement.spacedBy(S.space3),
            verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) {
                IconButton(onClick = { if (page > 0) page-- }, modifier = Modifier.size(56.dp)
                    .background(C.Surface, RoundedCornerShape(LagCheckRadius.md)).testTag("onboarding-back")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, copy.back, tint = C.TextPrimary)
                }
            }
            Button(
                onClick = { if (page == 2) onDismiss() else page++ },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag(if (page == 2) "onboarding-understood" else "onboarding-next"),
                shape = RoundedCornerShape(LagCheckRadius.md), colors = ButtonDefaults.buttonColors(containerColor = C.AccentPrimary)
            ) { Text((if (page == 2) copy.done else copy.next).uppercase(), style = T.CtaPrimary, color = C.TextPrimary) }
        }
    }
}

@Composable
private fun Description(value: String) {
    Text(value, style = T.BodyMedium, fontSize = 17.sp, lineHeight = 24.sp, color = C.TextSecondary, textAlign = TextAlign.Center)
}

@Composable
private fun ModeRow(title: String, detail: String, timer: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = S.space2).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(S.space4)) {
        Canvas(Modifier.size(S.space7)) {
            val ink = C.AccentPrimaryLight
            val pen = 2.dp.toPx()
            if (timer) {
                drawCircle(ink, size.width * .38f, style = Stroke(pen))
                drawLine(ink, center, Offset(size.width * .72f, size.height * .28f), pen)
                drawLine(ink, Offset(center.x, 0f), Offset(center.x, size.height * .12f), pen)
            } else {
                val points = listOf(0f to .86f, .32f to .42f, .55f to .64f, .95f to .16f)
                points.map { Offset(it.first * size.width, it.second * size.height) }.zipWithNext { a, b ->
                    drawLine(ink, a, b, pen, StrokeCap.Round)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(S.space2)) {
            Text(title, style = T.HomeGameTitle, fontSize = 22.sp, lineHeight = 26.sp, color = C.TextPrimary)
            Text(detail, style = T.BodyMedium, fontSize = 17.sp, lineHeight = 24.sp, color = C.TextSecondary)
        }
    }
}

@Composable
private fun ReferenceRoute() {
    Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1.8f).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        RouteMeasurementMap(remember { RouteMapController(animate = false) }, "", "", "", { "" },
            modifier = Modifier.fillMaxSize(), reduceMotion = true, backdropMode = true, framed = false)
        Canvas(Modifier.widthIn(max = 320.dp).fillMaxWidth().height(64.dp)) {
            val y = center.y
            val x = size.width * .2f
            val target = Offset(size.width - x, y)
            val ink = C.AccentPrimaryLight
            val pen = 2.dp.toPx()
            drawCircle(C.Panel, y, Offset(x,y))
            drawCircle(C.Panel, y, target)
            drawRoundRect(C.TextPrimary, Offset(x - 9.dp.toPx(), y - 17.dp.toPx()), Size(18.dp.toPx(), 34.dp.toPx()),
                CornerRadius(4.dp.toPx()), style = Stroke(pen))
            drawCircle(C.TextPrimary, pen / 2, Offset(x, y + 13.dp.toPx()))
            for (i in 1..12) drawCircle(ink, pen, Offset(x + y + (target.x - x - y * 2) * i / 13, y))
            drawCircle(ink, 15.dp.toPx(), target, style = Stroke(pen))
            drawCircle(ink, 6.dp.toPx(), target)
        }
    }
}

@Composable
private fun QuickAccessCovers() {
    Row(Modifier.padding(horizontal = S.screenMarginHorizontal).widthIn(max = 320.dp).fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(S.space3)) {
        listOf(C.AccentPrimaryLight, C.TextSecondary, C.AccentPrimary).forEachIndexed { index, color ->
            Box(Modifier.weight(1f).aspectRatio(.75f).background(
                Brush.linearGradient(listOf(color.copy(alpha = .65f), C.Panel, C.Surface)), RoundedCornerShape(LagCheckRadius.sm))) {
                Canvas(Modifier.size(S.space10).align(Alignment.Center)) {
                    val pen = 3.dp.toPx()
                    repeat(index + 2) { n ->
                        drawLine(C.TextPrimary.copy(alpha = .6f), Offset(size.width * .18f * n, size.height * .8f),
                            Offset(size.width * (.18f * n + .4f), size.height * .2f), pen, StrokeCap.Round)
                    }
                }
                Icon(if (index == 2) Icons.Filled.Add else Icons.Filled.Check, null, tint = C.TextPrimary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(S.space2).size(S.space8)
                        .background(if (index == 2) C.Background else C.AccentPrimary, CircleShape).padding(S.space1))
            }
        }
    }
}

private data class OnboardingCopy(
    val skip: String,
    val next: String,
    val done: String,
    val back: String,
    val overviewTitle: String,
    val body: String,
    val modes: String,
    val quick: String,
    val quickBody: String,
    val full: String,
    val fullBody: String,
    val defaultHint: String,
    val access: String,
    val accessBody: String,
    val step: String,
)

private fun onboardingCopy(language: ReadinessLanguage) = when (language) {
    ReadinessLanguage.PT_BR -> OnboardingCopy(
        skip = "Pular",
        next = "Continuar",
        done = "Entendi",
        back = "Voltar",
        overviewTitle = "ANTES DA RANKED, TESTE A CONEXÃO.",
        body = "Escolha um jogo e veja se a conexão aguenta a partida. O Lagcheck testa a rota até um servidor de referência para jogos. A sua partida pode usar outra rota.",
        modes = "QUAL TESTE FAZER?",
        quick = "Rápido · 20 s",
        quickBody = "Veja o ping agora e se ele deu algum pico.",
        full = "Completo",
        fullBody = "Veja como a conexão reage com a rede ocupada e se vale entrar na ranked. Acompanhe a evolução no Histórico.",
        defaultHint = "Escolha o modo padrão nos Ajustes.",
        access = "ACESSO RÁPIDO",
        accessBody = "Em Jogos, toque no + da capa para adicionar até três jogos. No Início, um toque na capa já começa o teste no modo padrão.",
        step = "Etapa %d de 3",
    )
    ReadinessLanguage.EN -> OnboardingCopy(
        skip = "Skip",
        next = "Continue",
        done = "Got it",
        back = "Back",
        overviewTitle = "CHECK YOUR CONNECTION BEFORE RANKED.",
        body = "Pick a game to see how your connection holds up. Lagcheck tests the route to a reference server for gaming. Your match may use a different route.",
        modes = "WHICH TEST SHOULD I RUN?",
        quick = "Quick · 20 s",
        quickBody = "Check your ping and spot any spikes.",
        full = "Full",
        fullBody = "See how your connection holds up on a busy network and whether to queue for ranked. Track changes in History.",
        defaultHint = "Set your default mode in Settings.",
        access = "QUICK ACCESS",
        accessBody = "In Games, tap the + on a cover to add up to three games. On Home, tap a cover to start a test in your default mode.",
        step = "Step %d of 3",
    )
    ReadinessLanguage.ES -> OnboardingCopy(
        skip = "Omitir",
        next = "Continuar",
        done = "Entendido",
        back = "Volver",
        overviewTitle = "ANTES DE JUGAR RANKED, PRUEBA TU CONEXIÓN.",
        body = "Elige un juego para ver cómo responde tu conexión. Lagcheck prueba la ruta hasta un servidor de referencia para juegos. Tu partida puede usar otra ruta.",
        modes = "¿QUÉ PRUEBA ELEGIR?",
        quick = "Rápido · 20 s",
        quickBody = "Revisa tu ping y comprueba si hubo picos.",
        full = "Completo",
        fullBody = "Mira cómo responde tu conexión con la red ocupada y si conviene jugar ranked. Sigue la evolución en el Historial.",
        defaultHint = "Elige el modo predeterminado en Ajustes.",
        access = "ACCESO RÁPIDO",
        accessBody = "En Juegos, toca el + de la portada para añadir hasta tres juegos. En Inicio, toca una portada para iniciar la prueba en el modo predeterminado.",
        step = "Paso %d de 3",
    )
}
