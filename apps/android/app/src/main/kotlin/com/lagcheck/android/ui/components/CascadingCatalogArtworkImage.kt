package com.lagcheck.android.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.lagcheck.android.data.ArtworkFetchResult
import com.lagcheck.android.data.CascadingCatalogArtworkLoader
import com.lagcheck.catalog.CatalogArtworkCandidate
import com.lagcheck.core.designsystem.theme.LagCheckColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Estado da cascata de arte — nunca fica preso em `Loading` para sempre: toda falha resolve para `Failed`. */
private sealed class ArtworkLoadState {
    data object Loading : ArtworkLoadState()
    data class Loaded(val bitmap: Bitmap) : ArtworkLoadState()
    data object Failed : ArtworkLoadState()
}

/**
 * Decisão 159 (só Android): capa do catálogo com cascata IGDB → Steam → Apple →
 * arte autoral local. Skeleton discreto enquanto carrega, sem deslocar layout
 * (o `Modifier` já reserva o espaço) e sem nunca mostrar ícone de imagem quebrada —
 * qualquer falha cai silenciosamente para o próximo candidato e, por fim, para
 * `localFallback`.
 */
@Composable
fun CascadingCatalogArtworkImage(
    candidates: List<CatalogArtworkCandidate>,
    localFallback: Painter,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val state by produceState<ArtworkLoadState>(initialValue = ArtworkLoadState.Failed, candidates) {
        if (candidates.isEmpty()) {
            value = ArtworkLoadState.Failed
            return@produceState
        }
        value = ArtworkLoadState.Loading
        val result = withContext(Dispatchers.IO) {
            val loader = CascadingCatalogArtworkLoader(File(context.cacheDir, "lagcheck-artwork-igdb"))
            loader.load(candidates)
        }
        val bitmap = (result as? ArtworkFetchResult.Loaded)?.bytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        }
        value = if (bitmap != null) ArtworkLoadState.Loaded(bitmap) else ArtworkLoadState.Failed
    }

    Surface(modifier = modifier, color = LagCheckColors.Surface) {
        when (val current = state) {
            is ArtworkLoadState.Loading -> ArtworkSkeleton(modifier = Modifier.fillMaxSize())
            is ArtworkLoadState.Loaded -> Image(
                bitmap = current.bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
            is ArtworkLoadState.Failed -> Image(
                painter = localFallback,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        }
    }
}

/** Placeholder discreto alinhado à Dark Competitive UI, visível só enquanto a cascata ainda está em curso. */
@Composable
private fun ArtworkSkeleton(modifier: Modifier = Modifier) {
    val animationLabel = "catalog-artwork-skeleton"
    val transition = rememberInfiniteTransition(label = animationLabel)
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "$animationLabel-alpha"
    )
    AnimatedVisibility(visible = true, enter = fadeIn()) {
        Box(modifier = modifier.background(LagCheckColors.Panel.copy(alpha = alpha)))
    }
}

/** Atalho quando a arte autoral local é um recurso drawable do próprio catálogo. */
@Composable
fun CascadingCatalogArtworkImage(
    candidates: List<CatalogArtworkCandidate>,
    localFallbackDrawableRes: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    CascadingCatalogArtworkImage(
        candidates = candidates,
        localFallback = painterResource(localFallbackDrawableRes),
        modifier = modifier,
        contentScale = contentScale
    )
}
