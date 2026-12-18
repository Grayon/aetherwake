package io.aetherwake.sky

import org.junit.Assert.*
import org.junit.Test

class GameIceSurfaceTest {
    @Test fun draftIsIndependentOfTheLogicalHeight() {
        val ice = GameObject(7, GameKind.ICE, 20f).apply { place(0f, 8f, -50f) }
        val surface = GameIceSurface.height(ice, 0f)
        assertEquals(-9.99f, surface, .0001f)
        assertEquals(8f, ice.y, 0f)
        ice.y = -11f
        assertEquals(surface, GameIceSurface.height(ice, 0f), 0f)
        assertTrue(GameIceSurface.height(ice, 1f) > surface)
        ice.pitch = 3.14159f
        assertTrue(GameIceSurface.height(ice, 0f) < surface)
    }

    @Test fun bothBanksShareTheSameChannelAndDive() {
        val ice = GameObject(11, GameKind.ICE, 56f, slot = 16).apply { z = -210f }
        for (dive in floatArrayOf(0f, .5f, 1f)) {
            ice.x = 0f
            val center = GameIceSurface.height(ice, dive)
            ice.x = -116f
            val left = GameIceSurface.height(ice, dive)
            ice.x = 116f
            assertEquals(left, GameIceSurface.height(ice, dive), 0f)
            assertTrue(left < center)
        }
    }
}
