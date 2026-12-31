package com.neko.music.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocalButtonMotionTest {
    @Test
    fun openingLightsCircleThenExtendsAndSettlesAtSavedLevel() {
        val start = VocalButtonFrame.Off
        val circle = start.transition(true, 166f)
        assertTrue(circle.light > 0.7f)
        assertEquals(0f, circle.extension, 0f)
        assertEquals(0.47f, start.transition(true, 300f).extension, 0.04f)
        val capsule = start.transition(true, 533f)
        assertEquals(1f, capsule.extension, 0.01f)
        assertEquals(0.81f, capsule.fill(0.4f), 0.03f)
        assertEquals(0.49f, start.transition(true, 800f).fill(0.4f), 0.03f)
        assertEquals(VocalButtonFrame.On, start.transition(true, VOCAL_ON_MS.toFloat()))
    }

    @Test
    fun closingRefillsBeforeCollapseAndDimsLast() {
        val start = VocalButtonFrame.On
        val refill = start.transition(false, 200f)
        assertEquals(0.86f, refill.fill(0.4f), 0.03f)
        assertEquals(1f, refill.extension, 0f)
        val collapse = start.transition(false, 566f)
        assertEquals(1f, collapse.fill(0.4f), 0f)
        assertEquals(0.36f, collapse.extension, 0.04f)
        assertEquals(1f, collapse.light, 0f)
        assertEquals(VocalButtonFrame.Off, start.transition(false, VOCAL_OFF_MS.toFloat()))
    }

    @Test
    fun reversingMidAnimationContinuesFromVisibleFrame() {
        for (elapsed in 0..VOCAL_ON_MS step 16) {
            val frame = VocalButtonFrame.Off.transition(true, elapsed.toFloat())
            assertEquals(frame, frame.transition(false, 0f))
            val reversed = frame.transition(false, 180f)
            assertEquals(reversed, reversed.transition(true, 0f))
            assertTrue(reversed.fill(0f) in 0f..1f)
            assertEquals(1f, reversed.fill(1f), 0f)
        }
    }
}
