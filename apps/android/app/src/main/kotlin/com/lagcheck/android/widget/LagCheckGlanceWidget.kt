package com.lagcheck.android.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.lagcheck.android.MainActivity
import com.lagcheck.android.R
import com.lagcheck.android.data.toAppLanguage
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.presentation.ReadinessLanguage
import kotlin.math.roundToInt

private object WidgetPalette {
    val Deep = ColorProvider(Color(0xFF0B0D10))
    val Surface = ColorProvider(Color(0xFF15181E))
    val TextPrimary = ColorProvider(Color(0xFFF4F5F7))
    val TextSecondary = ColorProvider(Color(0xFF8A93A0))
    val MetaOverCover = ColorProvider(Color(0xC7F4F5F7))
    val TextTertiary = ColorProvider(Color(0xFF606873))
    val Ready = ColorProvider(Color(0xFF22C55E))
    val Caution = ColorProvider(Color(0xFFF59E0B))
    val NotReady = ColorProvider(Color(0xFFFF5A36))
    val CoverTitle = ColorProvider(Color(0xD9F4F5F7))
}

class LagCheckGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SIZE_2x1, SIZE_2x2, SIZE_4x1, SIZE_4x2, SIZE_4x3, SIZE_4x4)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val result = WidgetSnapshotStore(context).loadState()
        val freshState = (result as? WidgetReadResult.Fresh)?.state
        val artwork = if (freshState != null) {
            WidgetExpiryScheduler.schedule(context, freshState.capturedAt + WidgetSnapshotStore.FOUR_HOURS)
            LagCheckWidgetProvider.decodeSafeWidgetBitmap(freshState.artworkPath)
        } else {
            WidgetExpiryScheduler.cancel(context)
            null
        }

        val language = context.getSharedPreferences("lagcheck_prefs", Context.MODE_PRIVATE)
            .getString("pref_language", "Português (Brasil)")
            ?.toAppLanguage()
            ?: ReadinessLanguage.PT_BR
        val localized = localizedContext(context, language)
        val isLargeFont = context.resources.configuration.fontScale >= 1.3f
        val clickAction = actionStartActivity(buildLaunchIntent(context, freshState))
        val a11yText = buildAccessibilityLabel(localized, result, language)

        provideContent {
            val size = LocalSize.current
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPalette.Deep)
                    .cornerRadius(20.dp)
                    .clickable(clickAction)
                    .semantics { contentDescription = a11yText }
            ) {
                if (freshState != null) {
                    FreshWidgetContent(
                        localized = localized,
                        language = language,
                        state = freshState,
                        artwork = artwork,
                        size = size,
                        isLargeFont = isLargeFont
                    )
                } else {
                    NeutralWidgetContent(
                        localized = localized,
                        isExpired = result is WidgetReadResult.Expired,
                        size = size,
                        isLargeFont = isLargeFont
                    )
                }
            }
        }
    }

    private fun localizedContext(base: Context, language: ReadinessLanguage): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(WidgetPresentation.javaLocaleFor(language))
        return base.createConfigurationContext(config)
    }

    private fun buildLaunchIntent(context: Context, state: WidgetSnapshotState?): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = "com.lagcheck.app.WIDGET_CHECK"
            data = Uri.parse(WidgetPresentation.launchUriString(state))
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            state?.let {
                putExtra(MainActivity.EXTRA_WIDGET_GAME_ID, it.gameId)
                putExtra(MainActivity.EXTRA_WIDGET_PLATFORM, it.platform)
                putExtra(MainActivity.EXTRA_WIDGET_EXTERNAL_LINK, it.declaredExternalLink)
            }
        }

    companion object {
        private val SIZE_2x1 = DpSize(110.dp, 40.dp)
        private val SIZE_2x2 = DpSize(110.dp, 110.dp)
        private val SIZE_4x1 = DpSize(250.dp, 40.dp)
        private val SIZE_4x2 = DpSize(250.dp, 110.dp)
        private val SIZE_4x3 = DpSize(250.dp, 190.dp)
        private val SIZE_4x4 = DpSize(250.dp, 270.dp)
    }
}

// MARK: - Estado Válido

@Composable
private fun FreshWidgetContent(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    artwork: Bitmap?,
    size: DpSize,
    isLargeFont: Boolean
) {
    val isWide = size.width >= 200.dp
    when {
        !isWide && size.height < 90.dp -> Fresh2x1(localized, language, state, isLargeFont)
        !isWide -> Fresh2x2(localized, language, state, artwork, isLargeFont)
        size.height < 90.dp -> Fresh4x1(localized, language, state, artwork, isLargeFont)
        size.height < 165.dp -> Fresh4x2(localized, language, state, artwork, isLargeFont)
        else -> FreshLarge(
            localized = localized,
            language = language,
            state = state,
            artwork = artwork,
            isCompactLarge = size.height < 240.dp,
            isLargeFont = isLargeFont
        )
    }
}

@Composable
private fun Fresh2x1(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    isLargeFont: Boolean
) {
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language).uppercase(
        WidgetPresentation.javaLocaleFor(language)
    )
    val ping = state.pingMs.roundToInt()
    val time = WidgetPresentation.formattedClockTime(state.capturedAt, language)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_deep))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(verdictBadgeDrawable(state.verdict)),
                contentDescription = null,
                modifier = GlanceModifier.size(14.dp)
            )
            Spacer(modifier = GlanceModifier.width(5.dp))
            Text(
                text = title,
                style = TextStyle(
                    color = WidgetPalette.TextPrimary,
                    fontSize = if (isLargeFont) 11.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = "$ping ${localized.getString(R.string.widget_unit_ms)}",
                style = TextStyle(
                    color = WidgetPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.defaultWeight())
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = verdictLabel(localized, state.verdict),
                style = TextStyle(
                    color = verdictColor(state.verdict),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                ),
                maxLines = 2,
                modifier = GlanceModifier.defaultWeight()
            )
            if (!isLargeFont) {
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = time,
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.width(4.dp))
            RefreshCircleChip(size = 18.dp, fontSize = 10f)
        }
    }
}

@Composable
private fun Fresh2x2(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    artwork: Bitmap?,
    isLargeFont: Boolean
) {
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language).uppercase(
        WidgetPresentation.javaLocaleFor(language)
    )
    val ping = state.pingMs.roundToInt()
    val meta = WidgetPresentation.metaLineShort(state, language)

    Box(modifier = GlanceModifier.fillMaxSize()) {
        FullBleedBackdrop(artwork = artwork, markWidth = 42.dp, markHeight = 29.dp)
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = if (isLargeFont) 14.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                    if (!isLargeFont) {
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        Text(
                            text = meta,
                            style = TextStyle(
                                color = if (artwork != null) WidgetPalette.MetaOverCover else WidgetPalette.TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.width(4.dp))
                Image(
                    provider = ImageProvider(verdictBadgeDrawable(state.verdict)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(16.dp)
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.defaultWeight(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "$ping",
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = if (isLargeFont) 24.sp else 26.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(2.dp))
                    Text(
                        text = localized.getString(R.string.widget_unit_ms),
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                }
                if (isLargeFont) {
                    RefreshCircleChip(size = 24.dp, fontSize = 11f)
                } else {
                    RefreshTestPill(localized.getString(R.string.widget_cta_test_pill))
                }
            }

            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = verdictLabel(localized, state.verdict),
                style = TextStyle(
                    color = verdictColor(state.verdict),
                    fontSize = if (isLargeFont) 11.5.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                ),
                maxLines = 2
            )
        }
    }
}

@Composable
private fun Fresh4x1(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    artwork: Bitmap?,
    isLargeFont: Boolean
) {
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language).uppercase(
        WidgetPresentation.javaLocaleFor(language)
    )
    val ping = state.pingMs.roundToInt()
    val meta = WidgetPresentation.metaLineShort(state, language)

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_deep))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isLargeFont) {
            ThumbnailCard(
                artwork = artwork,
                width = 32.dp,
                height = 42.dp,
                markWidth = 18.dp,
                markHeight = 12.dp
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = WidgetPalette.TextPrimary,
                        fontSize = if (isLargeFont) 13.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1
                )
                if (!isLargeFont) {
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = "· $meta",
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(verdictBadgeDrawable(state.verdict)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(13.dp)
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = verdictLabel(localized, state.verdict),
                    style = TextStyle(
                        color = verdictColor(state.verdict),
                        fontSize = if (isLargeFont) 11.sp else 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 2
                )
            }
        }
        Spacer(modifier = GlanceModifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$ping",
                    style = TextStyle(
                        color = WidgetPalette.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.width(2.dp))
                Text(
                    text = localized.getString(R.string.widget_unit_ms),
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.height(3.dp))
            if (isLargeFont) {
                RefreshCircleChip(size = 20.dp, fontSize = 10f)
            } else {
                RefreshTestPill(localized.getString(R.string.widget_cta_test_pill), compact = true)
            }
        }
    }
}

@Composable
private fun Fresh4x2(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    artwork: Bitmap?,
    isLargeFont: Boolean
) {
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language).uppercase(
        WidgetPresentation.javaLocaleFor(language)
    )
    val ping = state.pingMs.roundToInt()
    val meta = WidgetPresentation.metaLineLong(state, language, withRefreshGlyph = true)
    val jitterText = WidgetPresentation.formattedJitter(state.jitterMs)
    val lossText = WidgetPresentation.formattedPacketLoss(state.packetLossPercent, language)

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_deep))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isLargeFont) {
            ThumbnailCard(
                artwork = artwork,
                width = 90.dp,
                height = 124.dp,
                markWidth = 38.dp,
                markHeight = 26.dp
            )
            Spacer(modifier = GlanceModifier.width(12.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = WidgetPalette.TextPrimary,
                        fontSize = if (isLargeFont) 16.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Image(
                    provider = ImageProvider(verdictBadgeDrawable(state.verdict)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(16.dp)
                )
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = meta,
                style = TextStyle(
                    color = WidgetPalette.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = verdictLabel(localized, state.verdict),
                style = TextStyle(
                    color = verdictColor(state.verdict),
                    fontSize = if (isLargeFont) 14.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                ),
                maxLines = 2
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$ping",
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(2.dp))
                    Text(
                        text = localized.getString(R.string.widget_unit_ms),
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .background(ImageProvider(R.drawable.widget_surface_card))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = localized.getString(R.string.widget_label_jitter),
                            style = TextStyle(
                                color = WidgetPalette.TextSecondary,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = jitterText,
                            style = TextStyle(
                                color = WidgetPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = localized.getString(R.string.widget_label_loss),
                            style = TextStyle(
                                color = WidgetPalette.TextSecondary,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = lossText,
                            style = TextStyle(
                                color = WidgetPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FreshLarge(
    localized: Context,
    language: ReadinessLanguage,
    state: WidgetSnapshotState,
    artwork: Bitmap?,
    isCompactLarge: Boolean,
    isLargeFont: Boolean
) {
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language).uppercase(
        WidgetPresentation.javaLocaleFor(language)
    )
    val ping = state.pingMs.roundToInt()
    val meta = WidgetPresentation.metaLineLong(state, language, withRefreshGlyph = false)
    val jitterText = WidgetPresentation.formattedJitter(state.jitterMs)
    val lossText = WidgetPresentation.formattedPacketLoss(state.packetLossPercent, language)
    val heroHeight = when {
        isLargeFont -> 78.dp
        isCompactLarge -> 88.dp
        else -> 114.dp
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetPalette.Deep)
    ) {
        // Zona 1: Hero
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(heroHeight),
            contentAlignment = Alignment.BottomStart
        ) {
            if (artwork != null) {
                Image(
                    provider = ImageProvider(artwork),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize()
                )
                Image(
                    provider = ImageProvider(R.drawable.widget_scrim_hero),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize()
                )
            } else {
                Image(
                    provider = ImageProvider(R.drawable.widget_bg_neutral),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxSize()
                )
                Box(
                    modifier = GlanceModifier.fillMaxSize().padding(top = 12.dp, end = 16.dp),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_mark_watermark),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(56.dp, 39.dp)
                    )
                }
            }

            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = if (isLargeFont) 18.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = meta,
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Image(
                    provider = ImageProvider(verdictBadgeDrawable(state.verdict)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(18.dp)
                )
            }
        }

        // Zona 2: Veredito + 3 células
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = verdictLabel(localized, state.verdict),
                style = TextStyle(
                    color = verdictColor(state.verdict),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif
                ),
                maxLines = 2
            )
            if (!isCompactLarge && !isLargeFont) {
                Spacer(modifier = GlanceModifier.height(3.dp))
                Text(
                    text = verdictSummary(localized, state.verdict),
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 2
                )
            }
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                MetricCell(
                    label = localized.getString(R.string.widget_label_ping_p50),
                    value = "$ping",
                    unit = localized.getString(R.string.widget_unit_ms),
                    compact = isCompactLarge,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                MetricCell(
                    label = localized.getString(R.string.widget_label_jitter),
                    value = jitterText,
                    unit = null,
                    compact = isCompactLarge,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                MetricCell(
                    label = localized.getString(R.string.widget_label_loss),
                    value = lossText,
                    unit = null,
                    compact = isCompactLarge,
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        }

        // Zona 3: Faixa CTA discreta
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(if (isCompactLarge) 34.dp else 38.dp)
                    .background(ImageProvider(R.drawable.widget_cta_elevated))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "↻  ${localized.getString(R.string.widget_cta_tap_to_retest)}",
                    style = TextStyle(
                        color = WidgetPalette.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )
                Text(
                    text = "›",
                    style = TextStyle(
                        color = WidgetPalette.TextTertiary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    unit: String?,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    Column(
        modifier = modifier
            .background(ImageProvider(R.drawable.widget_surface_card))
            .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp)
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = WidgetPalette.TextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = TextStyle(
                    color = WidgetPalette.TextPrimary,
                    fontSize = if (compact) 16.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1
            )
            if (unit != null) {
                Spacer(modifier = GlanceModifier.width(2.dp))
                Text(
                    text = unit,
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

// MARK: - Estado Neutro / Expirado

@Composable
private fun NeutralWidgetContent(
    localized: Context,
    isExpired: Boolean,
    size: DpSize,
    isLargeFont: Boolean
) {
    val title = localized.getString(
        if (isExpired) R.string.widget_test_expired else R.string.widget_no_recent_check
    )
    val shortSub = localized.getString(
        if (isExpired) R.string.widget_expired_subtitle_short else R.string.widget_tap_to_measure
    )
    val longSub = localized.getString(
        if (isExpired) R.string.widget_expired_subtitle_long else R.string.widget_empty_subtitle_long
    )

    val isWide = size.width >= 200.dp
    when {
        !isWide && size.height < 90.dp -> {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg_deep))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.lagcheck_mark),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(26.dp, 18.dp)
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = shortSub,
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                }
            }
        }
        !isWide -> {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg_neutral))
                    .padding(12.dp)
            ) {
                Text(
                    text = "LAGCHECK",
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Box(
                    modifier = GlanceModifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.lagcheck_mark),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(36.dp, 25.dp)
                    )
                }
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = title,
                    style = TextStyle(
                        color = WidgetPalette.TextPrimary,
                        fontSize = if (isLargeFont) 12.5.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 2
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = shortSub,
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = if (isLargeFont) 10.5.sp else 10.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1
                )
            }
        }
        size.height < 90.dp -> {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg_deep))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(32.dp, 42.dp)
                        .background(ImageProvider(R.drawable.widget_surface_card)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.lagcheck_mark),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(18.dp, 12.dp)
                    )
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = longSub,
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 2
                    )
                }
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = "›",
                    style = TextStyle(
                        color = WidgetPalette.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    ),
                    maxLines = 1
                )
            }
        }
        size.height < 165.dp -> {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg_deep))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isLargeFont) {
                    Box(
                        modifier = GlanceModifier
                            .size(90.dp, 124.dp)
                            .background(ImageProvider(R.drawable.widget_surface_card)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.lagcheck_mark),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = GlanceModifier.size(38.dp, 26.dp)
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(12.dp))
                }
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Text(
                        text = "LAGCHECK",
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = if (isLargeFont) 17.sp else 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = longSub,
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 2
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(ImageProvider(R.drawable.widget_cta_elevated_sm))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = localized.getString(R.string.widget_cta_run_test),
                            style = TextStyle(
                                color = WidgetPalette.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Text(
                            text = "›",
                            style = TextStyle(
                                color = WidgetPalette.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
        else -> {
            val isCompactLarge = size.height < 240.dp
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg_neutral))
                    .padding(14.dp)
            ) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.lagcheck_mark),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.size(
                            if (isCompactLarge) 44.dp else 56.dp,
                            if (isCompactLarge) 30.dp else 39.dp
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(10.dp))
                    Text(
                        text = "LAGCHECK",
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = title,
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = if (isLargeFont) 20.sp else 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            textAlign = TextAlign.Center
                        ),
                        maxLines = 2
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = longSub,
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = FontFamily.SansSerif,
                            textAlign = TextAlign.Center
                        ),
                        maxLines = 2
                    )
                }
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(ImageProvider(R.drawable.widget_cta_elevated))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localized.getString(R.string.widget_cta_run_test_now),
                        style = TextStyle(
                            color = WidgetPalette.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "›",
                        style = TextStyle(
                            color = WidgetPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// MARK: - Componentes compartilhados Glance

@Composable
private fun FullBleedBackdrop(artwork: Bitmap?, markWidth: Dp, markHeight: Dp) {
    if (artwork != null) {
        Image(
            provider = ImageProvider(artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = GlanceModifier.fillMaxSize()
        )
        Image(
            provider = ImageProvider(R.drawable.widget_scrim_vertical),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize()
        )
    } else {
        Image(
            provider = ImageProvider(R.drawable.widget_bg_neutral),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize()
        )
        Box(
            modifier = GlanceModifier.fillMaxSize().padding(top = 12.dp, end = 12.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_mark_watermark),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(markWidth, markHeight)
            )
        }
    }
}

@Composable
private fun ThumbnailCard(
    artwork: Bitmap?,
    width: Dp,
    height: Dp,
    markWidth: Dp,
    markHeight: Dp
) {
    if (artwork != null) {
        Box(
            modifier = GlanceModifier
                .size(width, height)
                .cornerRadius(8.dp)
                .background(WidgetPalette.Surface),
            contentAlignment = Alignment.BottomStart
        ) {
            Image(
                provider = ImageProvider(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize()
            )
            Image(
                provider = ImageProvider(R.drawable.widget_scrim_thumb),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxSize()
            )
        }
    } else {
        Box(
            modifier = GlanceModifier
                .size(width, height)
                .background(ImageProvider(R.drawable.widget_surface_card)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.lagcheck_mark),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.size(markWidth, markHeight)
            )
        }
    }
}

@Composable
private fun RefreshTestPill(label: String, compact: Boolean = false) {
    Box(
        modifier = GlanceModifier
            .height(if (compact) 20.dp else 24.dp)
            .background(ImageProvider(R.drawable.widget_pill_elevated))
            .padding(horizontal = if (compact) 8.dp else 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "↻ $label",
            style = TextStyle(
                color = WidgetPalette.TextPrimary,
                fontSize = if (compact) 9.5.sp else 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun RefreshCircleChip(size: Dp, fontSize: Float) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(ImageProvider(R.drawable.widget_pill_elevated)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "↻",
            style = TextStyle(
                color = WidgetPalette.TextPrimary,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif
            ),
            maxLines = 1
        )
    }
}

private fun verdictBadgeDrawable(verdict: String): Int = when (verdict) {
    GameReadinessVerdict.READY.name -> R.drawable.ic_widget_badge_ready
    GameReadinessVerdict.CAUTION.name -> R.drawable.ic_widget_badge_caution
    else -> R.drawable.ic_widget_badge_not_ready
}

private fun verdictLabel(localized: Context, verdict: String): String = when (verdict) {
    GameReadinessVerdict.READY.name -> localized.getString(R.string.widget_ready)
    GameReadinessVerdict.CAUTION.name -> localized.getString(R.string.widget_caution)
    GameReadinessVerdict.NOT_READY.name -> localized.getString(R.string.widget_not_ready)
    else -> localized.getString(R.string.widget_inconclusive)
}

private fun verdictSummary(localized: Context, verdict: String): String = when (verdict) {
    GameReadinessVerdict.READY.name -> localized.getString(R.string.widget_summary_ready)
    GameReadinessVerdict.CAUTION.name -> localized.getString(R.string.widget_summary_caution)
    GameReadinessVerdict.NOT_READY.name -> localized.getString(R.string.widget_summary_not_ready)
    else -> ""
}

private fun verdictColor(verdict: String): ColorProvider = when (verdict) {
    GameReadinessVerdict.READY.name -> WidgetPalette.Ready
    GameReadinessVerdict.CAUTION.name -> WidgetPalette.Caution
    GameReadinessVerdict.NOT_READY.name -> WidgetPalette.NotReady
    else -> WidgetPalette.TextSecondary
}

private fun buildAccessibilityLabel(
    localized: Context,
    result: WidgetReadResult,
    language: ReadinessLanguage
): String {
    val state = (result as? WidgetReadResult.Fresh)?.state
    if (state == null) {
        return localized.getString(
            if (result is WidgetReadResult.Expired) R.string.widget_a11y_expired else R.string.widget_a11y_empty
        )
    }
    val title = WidgetPresentation.displayGameTitle(state.gameId, state.gameName, language)
    val platformEstimate = if (WidgetPresentation.isMobilePlatform(state.platform)) {
        ""
    } else {
        localized.getString(
            R.string.widget_a11y_estimated_for,
            WidgetPresentation.estimatedPlatformLongLabel(state.platform)
        )
    }
    val unavailable = localized.getString(R.string.widget_a11y_unavailable)
    val jitterReadable = state.jitterMs?.takeIf { it.isFinite() && it >= 0.0 }?.let { "${it.roundToInt()} ms" } ?: unavailable
    val lossReadable = state.packetLossPercent?.takeIf { it.isFinite() && it >= 0.0 }?.let {
        WidgetPresentation.formattedPacketLoss(it, language)
    } ?: unavailable
    val timeReadable = WidgetPresentation.formattedClockTime(state.capturedAt, language)
    return localized.getString(
        R.string.widget_a11y_result_full,
        title,
        platformEstimate,
        state.regionLabel,
        verdictLabel(localized, state.verdict),
        state.pingMs.roundToInt(),
        jitterReadable,
        lossReadable,
        timeReadable
    )
}
