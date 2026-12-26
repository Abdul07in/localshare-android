package com.example

import com.example.data.security.SecurityUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Verifies WCAG 2.1 Level AA color contrast ratios across LocalShare's Light and Dark
 * Liquid Glass themes (including translucent glass surfaces composited over backdrops).
 *
 * Thresholds:
 * - Normal text (< 18sp / < 14sp bold): >= 4.5:1
 * - Large text / bold UI labels / icons: >= 3.0:1
 */
class AccessibilityContrastTest {

    private data class Rgba(val r: Double, val g: Double, val b: Double, val a: Double = 1.0)

    private fun hex(argb: Long): Rgba {
        val a = ((argb ushr 24) and 0xFF) / 255.0
        val r = ((argb ushr 16) and 0xFF) / 255.0
        val g = ((argb ushr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return Rgba(r, g, b, a)
    }

    private fun composite(fg: Rgba, bg: Rgba): Rgba {
        val a = fg.a
        return Rgba(
            r = fg.r * a + bg.r * (1.0 - a),
            g = fg.g * a + bg.g * (1.0 - a),
            b = fg.b * a + bg.b * (1.0 - a),
            a = 1.0,
        )
    }

    private fun linearize(c: Double): Double =
        if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun relativeLuminance(c: Rgba): Double =
        0.2126 * linearize(c.r) + 0.7152 * linearize(c.g) + 0.0722 * linearize(c.b)

    private fun contrastRatio(fgHex: Long, bgHex: Long): Double {
        val l1 = relativeLuminance(hex(fgHex))
        val l2 = relativeLuminance(hex(bgHex))
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun contrastRatio(fg: Rgba, bg: Rgba): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private val failures = mutableListOf<String>()

    private fun assertContrast(label: String, ratio: Double, minRatio: Double) {
        val formatted = String.format("%.2f:1", ratio)
        val ok = ratio >= minRatio
        println("[${if (ok) "PASS" else "FAIL"}] $label = $formatted (min $minRatio:1)")
        if (!ok) failures.add("$label = $formatted (min $minRatio:1)")
    }

    @Test
    fun verifyLightModeContrast() {
        failures.clear()
        val lightBackdrop = hex(0xFFEEF2F8)
        val lightGlassCardMid = composite(hex(0xCCFFFFFF), lightBackdrop)
        val lightGlassCardBottom = composite(hex(0xC2F7FAFF), lightBackdrop)
        val lightNavBar = composite(hex(0xD6F4F7FC), lightBackdrop)
        val lightCobaltOrbBackdrop = composite(hex(0x220468FC), lightBackdrop)
        val lightGlassOverOrb = composite(hex(0xC2F7FAFF), lightCobaltOrbBackdrop)

        // Core text
        assertContrast("Light textPrimary on backdrop", contrastRatio(hex(0xFF101319), lightBackdrop), 4.5)
        assertContrast("Light textPrimary on glassCard", contrastRatio(hex(0xFF101319), lightGlassCardBottom), 4.5)
        assertContrast("Light textPrimary on glassOverOrb", contrastRatio(hex(0xFF101319), lightGlassOverOrb), 4.5)
        assertContrast("Light textSecondary on backdrop", contrastRatio(hex(0xFF4F596A), lightBackdrop), 4.5)
        assertContrast("Light textSecondary on glassCard", contrastRatio(hex(0xFF4F596A), lightGlassCardMid), 4.5)
        assertContrast("Light textSecondary on glassOverOrb", contrastRatio(hex(0xFF4F596A), lightGlassOverOrb), 4.5)

        // Primary accents & CTAs
        assertContrast("Light primary on glassCard", contrastRatio(hex(0xFF0357D6), lightGlassCardBottom), 4.5)
        assertContrast("Light primary on glassNavBar", contrastRatio(hex(0xFF0357D6), lightNavBar), 4.5)
        assertContrast("Light white on CTA start #0462ED", contrastRatio(0xFFFFFFFF, 0xFF0462ED), 4.5)
        assertContrast("Light white on CTA mid #0354D6", contrastRatio(0xFFFFFFFF, 0xFF0354D6), 4.5)
        assertContrast("Light white on CTA end #0245B5", contrastRatio(0xFFFFFFFF, 0xFF0245B5), 4.5)
        assertContrast("Light onPrimaryContainer", contrastRatio(0xFF023994, 0xFFE9F1FF), 4.5)

        // Semantic status text on pills (light)
        assertContrast("Light success text on successContainer", contrastRatio(0xFF047857, 0xFFE6F9F2), 4.5)
        assertContrast("Light warning text on warningContainer", contrastRatio(0xFF92400E, 0xFFFFF5E1), 4.5)
        assertContrast("Light danger text on dangerContainer", contrastRatio(0xFFB91C1C, 0xFFFEECEC), 4.5)
        assertContrast("Light white on Stop button #DC2626", contrastRatio(0xFFFFFFFF, 0xFFDC2626), 4.5)

        assertTrue("Light mode contrast failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun verifyDarkModeContrast() {
        failures.clear()
        val darkBackdrop = hex(0xFF070A12)
        val darkCobaltOrb = composite(hex(0x382563EB), darkBackdrop)
        val darkGlassCardOverOrb = composite(hex(0xC7182030), darkCobaltOrb)
        val darkNavBar = composite(hex(0xD61A202E), darkBackdrop)

        // Core text
        assertContrast("Dark textPrimary on backdrop", contrastRatio(hex(0xFFF3F6FA), darkBackdrop), 4.5)
        assertContrast("Dark textPrimary on glassCardOverOrb", contrastRatio(hex(0xFFF3F6FA), darkGlassCardOverOrb), 4.5)
        assertContrast("Dark textSecondary on backdrop", contrastRatio(hex(0xFFA8B3C7), darkBackdrop), 4.5)
        assertContrast("Dark textSecondary on glassCardOverOrb", contrastRatio(hex(0xFFA8B3C7), darkGlassCardOverOrb), 4.5)
        assertContrast("Dark textSecondary on navBar", contrastRatio(hex(0xFFA8B3C7), darkNavBar), 4.5)

        // Primary accents & CTAs
        assertContrast("Dark primary on glassCardOverOrb", contrastRatio(hex(0xFF78A9FF), darkGlassCardOverOrb), 4.5)
        assertContrast("Dark primary on navBar", contrastRatio(hex(0xFF78A9FF), darkNavBar), 4.5)
        assertContrast("Dark onPrimary on LsCobaltDark", contrastRatio(0xFF061530, 0xFF78A9FF), 4.5)
        assertContrast("Dark onPrimaryContainer", contrastRatio(0xFFDCE8FF, 0xFF13264A), 4.5)

        // Semantic status text on pills (dark)
        assertContrast("Dark success text on successContainer", contrastRatio(0xFF34D399, 0xFF0D2E23), 4.5)
        assertContrast("Dark warning text on warningContainer", contrastRatio(0xFFFBBF24, 0xFF33260C), 4.5)
        assertContrast("Dark danger text on dangerContainer", contrastRatio(0xFFF87171, 0xFF361417), 4.5)
        assertContrast("Dark white on Stop button #B91C1C", contrastRatio(0xFFFFFFFF, 0xFFB91C1C), 4.5)

        assertTrue("Dark mode contrast failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun verifySecurityUtilsCoreBehavior() {
        assertEquals("report.pdf", SecurityUtils.sanitizeFilename("../../etc/report.pdf"))
        assertEquals("safe_file.txt", SecurityUtils.sanitizeFilename("safe:file.txt"))
        assertEquals("_CON.txt", SecurityUtils.sanitizeFilename("CON.txt"))
        assertTrue(SecurityUtils.constantTimeEquals("482910", "482910"))
        assertFalse(SecurityUtils.constantTimeEquals("482910", "482911"))
        assertEquals("1.0 KB", SecurityUtils.formatBytes(1024L))
    }
}
