package com.archnote.core.sketch

import com.archnote.core.model.PaperType
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * Pure JVM deterministic OKLCH color transform for Smart Dark Paper (DESIGN_SYSTEM §3.2, Law D-1).
 *
 * Stored stroke data ALWAYS keeps true ink color; this is a display-only luminance transform:
 * 1. If paper != SMART_DARK -> return trueColorArgb unchanged.
 * 2. Convert sRGB -> OKLCH (L in [0, 1]).
 * 3. If L >= 0.62 -> return trueColorArgb unchanged (already legible on #1A1B1E).
 * 4. Else L' = clamp(1.0 - 0.85 * L, 0.62, 0.93), C' = 0.9 * C, h' = h;
 *    gamut-clip to sRGB by binary-searching chroma C' down to 0; preserve alpha.
 */
object DisplayInkMath {
    const val SMART_DARK_BACKGROUND_ARGB: Int = 0xFF1A1B1E.toInt()
    private const val MIN_DARK_PAPER_L: Double = 0.62
    private const val MAX_DARK_PAPER_L: Double = 0.93

    fun mapArgb(trueColorArgb: Int, paper: PaperType): Int {
        if (paper != PaperType.SMART_DARK) return trueColorArgb

        val alpha = (trueColorArgb ushr 24) and 0xFF
        val r = ((trueColorArgb ushr 16) and 0xFF) / 255.0
        val g = ((trueColorArgb ushr 8) and 0xFF) / 255.0
        val b = (trueColorArgb and 0xFF) / 255.0

        val (l, c, h) = srgbToOklch(r, g, b)
        if (l >= MIN_DARK_PAPER_L && contrastRatio(trueColorArgb, SMART_DARK_BACKGROUND_ARGB) >= 4.5) {
            return trueColorArgb
        }

        var lPrime = if (l >= MIN_DARK_PAPER_L) l else (1.0 - 0.85 * l).coerceIn(MIN_DARK_PAPER_L, MAX_DARK_PAPER_L)
        val targetC = 0.9 * c

        var argb = encodeOklch(alpha, lPrime, targetC, h)
        // Guarantee WCAG AA >= 4.5:1 against #1A1B1E even for high-chroma blues/reds (DESIGN_SYSTEM §3.2)
        while (contrastRatio(argb, SMART_DARK_BACKGROUND_ARGB) < 4.5 && lPrime < MAX_DARK_PAPER_L) {
            lPrime = (lPrime + 0.015).coerceAtMost(MAX_DARK_PAPER_L)
            argb = encodeOklch(alpha, lPrime, targetC, h)
        }
        return argb
    }

    private fun encodeOklch(alpha: Int, okL: Double, targetC: Double, h: Double): Int {
        val (outR, outG, outB) = oklchToGamutClippedSrgb(okL, targetC, h)
        val ri = (outR.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        val gi = (outG.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        val bi = (outB.coerceIn(0.0, 1.0) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * WCAG 2.1 contrast ratio between two opaque ARGB colors.
     */
    fun contrastRatio(argb1: Int, argb2: Int): Double {
        val lum1 = relativeLuminance(argb1)
        val lum2 = relativeLuminance(argb2)
        val lighter = maxOf(lum1, lum2)
        val darker = minOf(lum1, lum2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun relativeLuminance(argb: Int): Double {
        val r = srgbToLinear(((argb ushr 16) and 0xFF) / 255.0)
        val g = srgbToLinear(((argb ushr 8) and 0xFF) / 255.0)
        val b = srgbToLinear((argb and 0xFF) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun srgbToOklch(r: Double, g: Double, b: Double): Triple<Double, Double, Double> {
        val lr = srgbToLinear(r)
        val lg = srgbToLinear(g)
        val lb = srgbToLinear(b)

        val lCone = 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb
        val mCone = 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb
        val sCone = 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb

        val lCbrt = cbrt(lCone)
        val mCbrt = cbrt(mCone)
        val sCbrt = cbrt(sCone)

        val okL = 0.2104542553 * lCbrt + 0.7936177850 * mCbrt - 0.0040720468 * sCbrt
        val okA = 1.9779984951 * lCbrt - 2.4285922050 * mCbrt + 0.4505937099 * sCbrt
        val okB = 0.0259040371 * lCbrt + 0.7827717662 * mCbrt - 0.8086757660 * sCbrt

        val chroma = kotlin.math.hypot(okA, okB)
        val hue = kotlin.math.atan2(okB, okA)
        return Triple(okL, chroma, hue)
    }

    private fun oklchToLinearSrgb(okL: Double, chroma: Double, hue: Double): Triple<Double, Double, Double> {
        val okA = chroma * kotlin.math.cos(hue)
        val okB = chroma * kotlin.math.sin(hue)

        val lCbrt = okL + 0.3963377774 * okA + 0.2158037573 * okB
        val mCbrt = okL - 0.1055613458 * okA - 0.0638541728 * okB
        val sCbrt = okL - 0.0894841775 * okA - 1.2914855480 * okB

        val lCone = lCbrt * lCbrt * lCbrt
        val mCone = mCbrt * mCbrt * mCbrt
        val sCone = sCbrt * sCbrt * sCbrt

        val lr = +4.0767416621 * lCone - 3.3077115913 * mCone + 0.2309699292 * sCone
        val lg = -1.2684380046 * lCone + 2.6097574011 * mCone - 0.3413193965 * sCone
        val lb = -0.0041960863 * lCone - 0.7034186147 * mCone + 1.7076147010 * sCone
        return Triple(lr, lg, lb)
    }

    private fun oklchToGamutClippedSrgb(okL: Double, targetChroma: Double, hue: Double): Triple<Double, Double, Double> {
        fun inGamut(c: Double): Boolean {
            val (lr, lg, lb) = oklchToLinearSrgb(okL, c, hue)
            return lr in 0.0..1.0 && lg in 0.0..1.0 && lb in 0.0..1.0
        }

        val finalC = if (inGamut(targetChroma)) {
            targetChroma
        } else {
            var lo = 0.0
            var hi = targetChroma
            repeat(18) {
                val mid = (lo + hi) * 0.5
                if (inGamut(mid)) lo = mid else hi = mid
            }
            lo
        }

        val (lr, lg, lb) = oklchToLinearSrgb(okL, finalC, hue)
        return Triple(
            linearToSrgb(lr.coerceIn(0.0, 1.0)),
            linearToSrgb(lg.coerceIn(0.0, 1.0)),
            linearToSrgb(lb.coerceIn(0.0, 1.0)),
        )
    }

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double =
        if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
}
