package com.lagcheck.android.ads

import android.os.SystemClock
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.lagcheck.android.BuildConfig
import com.lagcheck.android.ui.tr
import com.lagcheck.session.ads.AdPlacement
import com.lagcheck.session.ads.NativeAdFrequency
import com.lagcheck.core.designsystem.theme.LagCheckColors

private val frequency = NativeAdFrequency()

/** Ausência de slot indica que não há espaço a reservar (bloqueio ou falha). */
internal sealed interface NativeAdState {
    data object Loading : NativeAdState
    class Ready(val ad: NativeAd) : NativeAdState
}

/** Mantém a requisição e o NativeAd vivos enquanto a tela está composta, inclusive fora da janela da LazyColumn. */
@Composable
internal fun rememberNativeAd(placement: AdPlacement): NativeAdState? {
    val context = LocalContext.current
    val unitId = when (placement) {
        AdPlacement.HOME -> BuildConfig.ADMOB_NATIVE_HOME_UNIT_ID
        AdPlacement.HISTORY -> BuildConfig.ADMOB_NATIVE_HISTORY_UNIT_ID
        AdPlacement.GAMES -> BuildConfig.ADMOB_NATIVE_GAMES_UNIT_ID
        AdPlacement.RESULT -> BuildConfig.ADMOB_NATIVE_RESULT_UNIT_ID
        AdPlacement.XRAY -> BuildConfig.ADMOB_NATIVE_XRAY_UNIT_ID
    }
    if (placement == AdPlacement.XRAY) return rememberXrayAd(context.applicationContext, unitId)
    var slot by remember(placement, unitId) { mutableStateOf<NativeAdState?>(null) }
    DisposableEffect(placement, unitId) {
        if (!frequency.claim(placement, SystemClock.elapsedRealtime())) {
            return@DisposableEffect onDispose {}
        }
        slot = NativeAdState.Loading
        var active = true
        requestNativeAd(
            context = context,
            unitId = unitId,
            onLoaded = { loaded ->
                if (active && slot === NativeAdState.Loading) slot = NativeAdState.Ready(loaded) else loaded.destroy()
            },
            onFailed = { if (active && slot === NativeAdState.Loading) slot = null }
        )
        onDispose {
            active = false
            (slot as? NativeAdState.Ready)?.ad?.destroy()
            slot = null
        }
    }
    return slot
}

/** Um só no Raio-X: trocar de aba ou medir de novo não joga fora o anúncio já pedido. */
private var xraySlot by mutableStateOf<NativeAdState?>(null)

@Composable
private fun rememberXrayAd(context: android.content.Context, unitId: String): NativeAdState? {
    DisposableEffect(unitId) {
        if (frequency.claim(AdPlacement.XRAY, SystemClock.elapsedRealtime())) {
            (xraySlot as? NativeAdState.Ready)?.ad?.destroy()
            xraySlot = NativeAdState.Loading
            requestNativeAd(
                context = context,
                unitId = unitId,
                onLoaded = { xraySlot = NativeAdState.Ready(it) },
                onFailed = { xraySlot = null }
            )
        }
        onDispose {}
    }
    return xraySlot
}

private fun requestNativeAd(
    context: android.content.Context,
    unitId: String,
    onLoaded: (NativeAd) -> Unit,
    onFailed: () -> Unit
) {
    val loader = AdLoader.Builder(context, unitId)
        .forNativeAd(onLoaded)
        .withAdListener(object : AdListener() {
            override fun onAdFailedToLoad(error: LoadAdError) = onFailed()
        })
        .build()
    // Só o tema do app, nunca dado da pessoa nem da medição (Decisão 181).
    val request = AdRequest.Builder()
    AD_KEYWORDS.forEach(request::addKeyword)
    request.setContentUrl(AD_CONTENT_URL)
    loader.loadAd(request.build())
}

private const val AD_CONTENT_URL = "https://lagcheck.signallq.com/"

private val AD_KEYWORDS = listOf(
    "internet provider", "fiber internet", "broadband", "wifi router", "mesh wifi", "home network", "internet banda larga", "provedor de internet", "roteador wifi", "online games", "esports", "gaming"
)

/** A View pode ser descartada ao rolar sem perder o anúncio carregado. */
@Composable
internal fun NativeAdSlot(state: NativeAdState, modifier: Modifier = Modifier) {
    // Mesmo espaço durante a espera e a exibição, sem alvo de toque vazio.
    Box(modifier.fillMaxWidth().heightIn(min = 104.dp)) {
        if (state is NativeAdState.Ready) NativeAdContent(state.ad)
    }
}

@Composable
private fun NativeAdContent(ad: NativeAd) {
    val label = tr("Anúncio")
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { ctx -> createNativeAdView(ctx, label, ad) },
        update = { view ->
            (view.tag as? TextView)?.apply {
                text = label
                contentDescription = label
            }
        },
        onRelease = { it.destroy() }
    )
}

private fun createNativeAdView(context: android.content.Context, label: String, ad: NativeAd): NativeAdView {
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density + 0.5f).toInt()
    fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        this.text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    val primary = LagCheckColors.TextPrimary.toArgb()
    val secondary = LagCheckColors.TextMuted.toArgb()
    val view = NativeAdView(context)
    view.background = GradientDrawable().apply {
        setColor(LagCheckColors.Surface.toArgb())
        cornerRadius = dp(12).toFloat()
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(12))
    }
    view.addView(content, FrameLayout.LayoutParams(-1, -2))

    // O SDK insere AdChoices no canto superior direito do NativeAdView; a faixa superior reserva essa margem.
    val attributionRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val badge = text(label, 11f, secondary, true).apply {
        contentDescription = label
        setPadding(dp(6), dp(2), dp(6), dp(2))
        background = GradientDrawable().apply {
            setColor(LagCheckColors.Panel.toArgb())
            cornerRadius = dp(4).toFloat()
        }
    }
    attributionRow.addView(badge, LinearLayout.LayoutParams(-2, -2))
    view.tag = badge
    ad.advertiser?.let { advertiser ->
        val advertiserView = text(advertiser, 11f, LagCheckColors.TextTertiary.toArgb()).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        attributionRow.addView(
            advertiserView,
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) }
        )
        view.advertiserView = advertiserView
    }
    content.addView(
        attributionRow,
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
            rightMargin = dp(24)
        }
    )

    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    content.addView(row, LinearLayout.LayoutParams(-1, -2))
    if (ad.icon != null) {
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(ad.icon!!.drawable)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(10) })
        view.iconView = icon
    }
    val headline = text(ad.headline.orEmpty(), 14f, primary, true).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    row.addView(headline, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
    view.headlineView = headline

    ad.callToAction?.let { callToAction ->
        val cta = text(callToAction, 12f, primary, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = callToAction
            background = GradientDrawable().apply {
                setColor(LagCheckColors.Panel.toArgb())
                cornerRadius = dp(8).toFloat()
            }
        }
        row.addView(cta, LinearLayout.LayoutParams(-2, dp(44)))
        view.callToActionView = cta
    }
    view.setNativeAd(ad)
    return view
}
