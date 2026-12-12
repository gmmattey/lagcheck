package com.lagcheck.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.ApproxLocationClient
import com.lagcheck.android.ui.MainViewModel
import com.lagcheck.core.designsystem.components.map.MapGeoPoint
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import kotlinx.coroutines.delay

/** A mesma folha de região usada em Ajustes, antes e durante o teste. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegionSheet(
    title: String,
    options: List<MainViewModel.RegionCandidate>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LagCheckColors.Surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = LagCheckSpacing.space2_5, bottom = LagCheckSpacing.space4_5)
                    .size(width = 35.dp, height = 4.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .background(LagCheckColors.Border)
            )
        }
    ) {
        RegionPicker(title, options, selectedId, onSelect)
    }
}

/** Continentes; o toque desliza para as cidades. O mapa aproxima o continente e traça a rota até a escolhida. */
@Composable
private fun RegionPicker(
    title: String,
    options: List<MainViewModel.RegionCandidate>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val map = remember { RouteMapController() }
    val groups = remember(options) { options.filter { it.group != null }.groupBy { it.group!! } }
    var openGroup by remember { mutableStateOf(options.firstOrNull { it.id == selectedId }?.group) }
    var chosenId by remember { mutableStateOf<String?>(null) }

    fun show(name: String?) {
        if (chosenId != null) return
        map.clearSelection()
        map.focus(groups[name].orEmpty().map { it.id })
        openGroup = name
    }

    LaunchedEffect(Unit) {
        map.focus(groups[openGroup].orEmpty().map { it.id })
        if (openGroup != null && selectedId != null) map.selectRegion(selectedId)
        val here = ApproxLocationClient.location()
        if (here != null) map.setUser(MapGeoPoint(here.lat, here.lon), here.city)
        else map.setUser(RouteMapSupport.countryPoint())
    }
    // O mapa mostra a rota antes de a folha fechar.
    LaunchedEffect(chosenId) {
        val id = chosenId ?: return@LaunchedEffect
        delay(CONFIRM_DELAY_MS)
        onSelect(id)
    }
    BackHandler(enabled = openGroup != null) { show(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .padding(horizontal = LagCheckSpacing.space6)
    ) {
        Text(
            text = title,
            style = LagCheckTypography.SectionHeader.copy(fontSize = 24.sp),
            color = LagCheckColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
        LagCheckRouteMap(
            controller = map,
            regionName = { id -> options.firstOrNull { it.id == id }?.label ?: id },
            modifier = Modifier.fillMaxWidth().height(210.dp)
        )
        Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
        AnimatedContent(
            targetState = openGroup,
            transitionSpec = {
                val direction = if (targetState != null) 1 else -1
                slideInHorizontally(tween(250)) { it * direction } togetherWith
                    slideOutHorizontally(tween(250)) { -it * direction }
            },
            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
            label = "region-level"
        ) { open ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = LagCheckSpacing.space8),
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                if (open == null) {
                    options.filter { it.group == null }.forEach { option ->
                        RegionRow(option.label, selected = selectedId == option.id, highlighted = true) { onSelect(option.id) }
                    }
                    groups.forEach { (name, cities) ->
                        RegionRow(name, selected = cities.any { it.id == selectedId }, opens = true) { show(name) }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { show(null) }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = LagCheckColors.TextSecondary)
                        Text(text = open, style = LagCheckTypography.BodySemibold, color = LagCheckColors.TextSecondary)
                    }
                    groups[open].orEmpty().forEach { city ->
                        RegionRow(city.label, selected = city.id == (chosenId ?: selectedId)) {
                            if (chosenId == null) {
                                chosenId = city.id
                                map.selectRegion(city.id)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegionRow(
    label: String,
    selected: Boolean,
    highlighted: Boolean = false,
    opens: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(
                if (highlighted) LagCheckColors.AccentPrimary.copy(alpha = 0.18f) else LagCheckColors.Panel
            )
            .selectable(selected = selected, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = LagCheckSpacing.space4),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = LagCheckTypography.BodySemibold,
            color = if (selected || highlighted) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2), verticalAlignment = Alignment.CenterVertically) {
            if (selected) Text(text = "✓", style = LagCheckTypography.BodySemibold, color = LagCheckColors.AccentPrimaryLight)
            if (opens) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = LagCheckColors.TextSecondary)
        }
    }
}

private const val CONFIRM_DELAY_MS = 900L
