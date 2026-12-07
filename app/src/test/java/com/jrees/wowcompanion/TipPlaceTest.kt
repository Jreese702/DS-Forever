package com.jrees.wowcompanion

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * feat/disenchant-rework (the user, 2026-12-06: "when hovering an item to dienchant the tooltip offset needs to move down a bit and to the
 * right, its covering the other items too much (in general the tooltips should be offset like this so they aren't covering the super
 * nearby stuff)"): [TipPlace], the bottom screen's one rule for a tooltip beside the cursor. Down and right of the anchor by half its size
 * (plus the gap), the neighbours right of and under it left clear; mirrored left at the right edge; clamped inside the room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TipPlaceTest {
    private val tile = RectF(100f, 200f, 200f, 300f)          // a 100 px tile
    private val gapX = 10f                                     // the grid's gap: the right neighbour starts at 210, the row under at 310

    @Test fun downAndRightOfTheAnchor() {
        val (x, right) = TipPlace.x(tile, 400f, 0f, 1240f)
        assertTrue(right)
        assertEquals("past the right edge by the gap and half the tile", 200f + TipPlace.GAP + 50f, x, 0.01f)
        assertEquals("its top half a tile under the tile's top", 250f, TipPlace.y(tile), 0.01f)
        // the neighbours: the right one keeps its near half, the one under the tile all of it
        val rightNeighbour = RectF(tile.right + gapX, tile.top, tile.right + gapX + 100f, tile.bottom)
        assertTrue("the right neighbour's near half is clear", x >= rightNeighbour.centerX() - 0.01f)
        val box = TipPlace.box(tile, 400f, 300f, RectF(0f, 0f, 1240f, 1007f))
        val under = RectF(tile.left, tile.bottom + gapX, tile.right, tile.bottom + gapX + 100f)
        assertFalse("the tile under it is never covered", RectF.intersects(box, under))
        assertFalse("the anchor itself is never covered", RectF.intersects(box, tile))
    }

    @Test fun theOldPlaceWasLevelAndTouching() {
        // what changed: the old Bags rule stood level with the tile, 18 px past it - over the whole right neighbour
        val old = RectF(tile.right + 18f, tile.top, tile.right + 18f + 400f, tile.top + 300f)
        val now = TipPlace.box(tile, 400f, 300f, RectF(0f, 0f, 1240f, 1007f))
        assertTrue(now.left > old.left && now.top > old.top)
    }

    @Test fun mirroredLeftAtTheRightEdge() {
        val atEdge = RectF(1100f, 200f, 1200f, 300f)
        val (x, right) = TipPlace.x(atEdge, 400f, 16f, 1224f)
        assertFalse(right)
        assertEquals("the mirror: left of the tile by the same offset", 1100f - TipPlace.GAP - 50f - 400f, x, 0.01f)
    }

    @Test fun clampedWhenNeitherSideFits() {
        val mid = RectF(500f, 200f, 600f, 300f)
        val (x, _) = TipPlace.x(mid, 900f, 16f, 1024f)
        assertTrue("inside the room", x >= 16f && x + 900f <= 1024f + 0.01f)
    }

    @Test fun liftedAtTheFootNeverOffTheScreen() {
        val low = RectF(100f, 900f, 200f, 1000f)
        assertEquals("a tall one lifted to end at the room's foot", 1007f - 400f, TipPlace.y(low, 400f, 0f, 1007f), 0.01f)
        assertEquals("taller than the room: its top at the room's top", 0f, TipPlace.y(low, 2000f, 0f, 1007f), 0.01f)
    }
}
