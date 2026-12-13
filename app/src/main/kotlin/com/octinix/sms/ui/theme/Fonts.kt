package com.octinix.sms.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.octinix.sms.R

/** Bundled fonts (SIL OFL, Latin subset, licences in assets/licenses). Variable files give each weight from one resource. */
@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int): FontFamily = FontFamily(
    weights.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

private val allWeights = intArrayOf(400, 500, 600, 700, 800)

object Fonts {
    val PlexSans: FontFamily by lazy { variable(R.font.ibmplexsans, 400, 500, 600, 700) }
    val PlexMono: FontFamily by lazy {
        FontFamily(
            Font(R.font.ibmplexmono_regular, FontWeight.Normal),
            Font(R.font.ibmplexmono_semibold, FontWeight.SemiBold),
        )
    }
    val Archivo: FontFamily by lazy { variable(R.font.archivo, *allWeights) }
    val Manrope: FontFamily by lazy { variable(R.font.manrope, *allWeights) }
    val Mukta: FontFamily by lazy {
        FontFamily(
            Font(R.font.mukta_regular, FontWeight.Normal),
            Font(R.font.mukta_semibold, FontWeight.SemiBold),
            Font(R.font.mukta_bold, FontWeight.Bold),
        )
    }
    val JakartaSans: FontFamily by lazy { variable(R.font.plusjakartasans, *allWeights) }
    val Nunito: FontFamily by lazy { variable(R.font.nunito, *allWeights) }
    val SpaceGrotesk: FontFamily by lazy { variable(R.font.spacegrotesk, 400, 500, 600, 700) }
    val Inter: FontFamily by lazy { variable(R.font.inter, *allWeights) }
    /** Fraunces at its display optical size, for large titles and amounts. */
    @OptIn(ExperimentalTextApi::class)
    val FrauncesDisplay: FontFamily by lazy {
        FontFamily(
            listOf(400, 500, 600, 700).map { w ->
                Font(
                    R.font.fraunces, FontWeight(w),
                    variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 48f)),
                )
            },
        )
    }
    val JetBrainsMono: FontFamily by lazy { variable(R.font.jetbrainsmono, 400, 500, 600, 700) }
    /** DM Sans at the 14pt optical size, for text; its default instance is the looser 9pt one. */
    @OptIn(ExperimentalTextApi::class)
    val DmSans: FontFamily by lazy {
        FontFamily(
            allWeights.map { w ->
                Font(
                    R.font.dmsans, FontWeight(w),
                    variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 14f)),
                )
            },
        )
    }
}

/** The same type scale with [family] on every style. [bodyWeight] and [nameWeight] override weights when given (Clay). */
fun Typography.withFamily(family: FontFamily, bodyWeight: FontWeight? = null, nameWeight: FontWeight? = null): Typography {
    fun TextStyle.f(w: FontWeight? = null) = copy(fontFamily = family, fontWeight = w ?: fontWeight)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(nameWeight), titleMedium = titleMedium.f(nameWeight), titleSmall = titleSmall.f(nameWeight),
        bodyLarge = bodyLarge.f(bodyWeight), bodyMedium = bodyMedium.f(bodyWeight), bodySmall = bodySmall.f(bodyWeight),
        labelLarge = labelLarge.f(bodyWeight), labelMedium = labelMedium.f(bodyWeight), labelSmall = labelSmall.f(bodyWeight),
    )
}
