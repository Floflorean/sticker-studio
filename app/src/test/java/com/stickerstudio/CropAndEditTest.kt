package com.stickerstudio

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class CropAndEditTest {
    @Test
    fun editDefaultsPreserveUntouchedEquality() {
        val a = Edit()
        val b = Edit(textColor = Color.WHITE)
        assertEquals(a, b)
        assertEquals(0f, a.left, 0.0001f)
        assertEquals(0f, a.top, 0.0001f)
        assertEquals(1f, a.right, 0.0001f)
        assertEquals(1f, a.bottom, 0.0001f)
    }

    @Test
    fun legacyJsonFallbackReturnsDefaultEditOnStubbedJvm() {
        val parsed = Edit.parse("""{"left":0.1,"top":0.2,"right":0.9,"bottom":0.8}""")
        assertEquals(Color.WHITE, parsed.textColor)
    }
}
