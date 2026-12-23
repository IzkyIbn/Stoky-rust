package com.stoky.kyy.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorContrastTest {
    @Test fun normalizesHexAndRejectsInvalidValues() {
        assertEquals("#9A6700", ColorContrast.normalizeHex("9a6700"))
        assertEquals("#3557D8", ColorContrast.normalizeHex(" #3557d8 "))
        assertNull(ColorContrast.normalizeHex("#123"))
        assertNull(ColorContrast.normalizeHex("not-a-color"))
    }

    @Test fun presetsMeetContrastInLightAndDark() {
        AccentPreset.entries.forEach { preset ->
            val light = ColorContrast.resolve(preset.hex, dark = false)
            val dark = ColorContrast.resolve(preset.hex, dark = true)
            assertTrue(ColorContrast.ratio(light.adjustedHex, "#FFFFFF") >= 5.0, "${preset.id} light ratio too low")
            assertTrue(ColorContrast.ratio(dark.adjustedHex, "#0F1428") >= 5.4, "${preset.id} dark ratio too low")
        }
    }

    @Test fun extremeCustomColorsAreAdjustedForReadability() {
        val brightYellowLight = ColorContrast.resolve("#FFFF00", dark = false)
        assertTrue(brightYellowLight.wasAdjusted)
        assertTrue(ColorContrast.ratio(brightYellowLight.adjustedHex, "#FFFFFF") >= 5.0)

        val nearBlackDark = ColorContrast.resolve("#050505", dark = true)
        assertTrue(nearBlackDark.wasAdjusted)
        assertTrue(ColorContrast.ratio(nearBlackDark.adjustedHex, "#0F1428") >= 5.4)
    }
}
