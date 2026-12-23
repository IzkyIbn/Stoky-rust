package com.stoky.kyy.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class AccentPreset(val id: String, val label: String, val subtitle: String, val hex: String) {
    CYBER("cyber", "Cyber Blue", "Neon · obsidian", "#4F6EFF"),
    VIOLET("ungu", "Neon Violet", "Lembut · kreatif", "#7C3AED"),
    TEAL("teal", "Cyber Teal", "Segar · digital", "#0D9488"),
    BLUE("biru", "Electric Blue", "Bersih · fokus", "#3557D8"),
    GOLD("emas", "Solar Gold", "Premium · hangat", "#9A6700"),
    GREEN("hijau", "Matrix Green", "Alami · tajam", "#167A52"),
}

data class ResolvedAccent(
    val primary: Color,
    val primaryStrong: Color,
    val secondary: Color,
    val onPrimary: Color,
    val softContainer: Color,
    val border: Color,
    val gradStart: Color,
    val gradEnd: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val adjustedHex: String,
    val wasAdjusted: Boolean,
)

/**
 * Perhitungan kontras WCAG 2.2 murni (tanpa dependensi Android) agar preset dan warna HEX kustom
 * selalu memenuhi ambang keterbacaan di mode terang maupun gelap.
 */
object ColorContrast {
    private val hexRegex = Regex("^#?[0-9a-fA-F]{6}$")
    fun normalizeHex(raw: String): String? {
        val cleaned = raw.trim()
        if (!hexRegex.matches(cleaned)) return null
        return "#" + cleaned.removePrefix("#").uppercase()
    }

    fun parseRgb(hex: String): IntArray {
        val s = (normalizeHex(hex) ?: "#9A6700").removePrefix("#")
        return intArrayOf(
            s.substring(0, 2).toInt(16),
            s.substring(2, 4).toInt(16),
            s.substring(4, 6).toInt(16),
        )
    }

    fun toHex(r: Int, g: Int, b: Int): String =
        "#%02X%02X%02X".format(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

    fun mix(hexA: String, hexB: String, t: Float): String {
        val a = parseRgb(hexA)
        val b = parseRgb(hexB)
        val p = t.coerceIn(0f, 1f)
        return toHex(
            (a[0] * (1f - p) + b[0] * p).toInt(),
            (a[1] * (1f - p) + b[1] * p).toInt(),
            (a[2] * (1f - p) + b[2] * p).toInt(),
        )
    }

    private fun channel(v: Int): Double {
        val n = v / 255.0
        return if (n <= 0.03928) n / 12.92 else ((n + 0.055) / 1.055).pow(2.4)
    }

    fun luminance(hex: String): Double {
        val rgb = parseRgb(hex)
        return 0.2126 * channel(rgb[0]) + 0.7152 * channel(rgb[1]) + 0.0722 * channel(rgb[2])
    }

    fun ratio(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun shiftHue(hex: String, degrees: Float): String {
        val rgb = parseRgb(hex)
        val r = rgb[0] / 255f
        val g = rgb[1] / 255f
        val b = rgb[2] / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val l = (mx + mn) / 2f
        val s = if (d == 0f) 0f else d / (1f - kotlin.math.abs(2f * l - 1f))
        var h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        h = (h + degrees + 360f) % 360f
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return toHex(((r1 + m) * 255).toInt(), ((g1 + m) * 255).toInt(), ((b1 + m) * 255).toInt())
    }

    fun ensureContrast(hex: String, surface: String, target: String, minRatio: Double): String {
        var t = 0f
        while (t <= 1.001f) {
            val candidate = mix(hex, target, t)
            if (ratio(candidate, surface) >= minRatio) return candidate
            t += 0.03f
        }
        return target
    }

    fun toColor(hex: String, alpha: Float = 1f): Color {
        val rgb = parseRgb(hex)
        return Color(rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f, alpha)
    }

    fun resolve(baseHex: String, dark: Boolean): ResolvedAccent {
        val clean = normalizeHex(baseHex) ?: AccentPreset.CYBER.hex
        val surface = if (dark) "#0F1428" else "#FFFFFF"
        val safeDir = if (dark) "#FFFFFF" else "#000000"
        val onPrimaryHex = if (dark) "#FFFFFF" else "#FFFFFF"

        val primaryHex = ensureContrast(clean, surface, safeDir, if (dark) 5.4 else 5.0)
        val softHex = mix(surface, primaryHex, if (dark) 0.19f else 0.11f)
        val strongHex = ensureContrast(primaryHex, softHex, safeDir, 4.6)
        val secondaryHex = if (dark) {
            ensureContrast(shiftHue(primaryHex, 36f), surface, safeDir, 4.6)
        } else {
            ensureContrast(shiftHue(primaryHex, 24f), surface, safeDir, 4.6)
        }

        val gradStartHex = if (dark) {
            mix(clean, "#38BDF8", 0.35f)
        } else {
            ensureContrast(mix(primaryHex, "#000000", 0.04f), onPrimaryHex, "#000000", 4.6)
        }
        val gradEndHex = if (dark) {
            mix(shiftHue(clean, 38f), "#7C3AED", 0.55f)
        } else {
            ensureContrast(mix(primaryHex, "#000000", 0.24f), onPrimaryHex, "#000000", 4.6)
        }

        val heroStartHex = if (dark) "#0D1633" else mix("#0F172A", primaryHex, 0.28f)
        val heroMidHex = if (dark) mix("#121B3A", primaryHex, 0.28f) else mix("#1E293B", primaryHex, 0.52f)
        val heroEndHex = if (dark) mix("#1B143D", secondaryHex, 0.30f) else mix(primaryHex, "#4F46E5", 0.28f)

        return ResolvedAccent(
            primary = toColor(primaryHex),
            primaryStrong = toColor(strongHex),
            secondary = toColor(secondaryHex),
            onPrimary = toColor(onPrimaryHex),
            softContainer = toColor(softHex),
            border = toColor(primaryHex, alpha = if (dark) 0.38f else 0.26f),
            gradStart = toColor(gradStartHex),
            gradEnd = toColor(gradEndHex),
            heroStart = toColor(heroStartHex),
            heroMid = toColor(heroMidHex),
            heroEnd = toColor(heroEndHex),
            adjustedHex = primaryHex,
            wasAdjusted = !primaryHex.equals(clean, ignoreCase = true),
        )
    }
}
