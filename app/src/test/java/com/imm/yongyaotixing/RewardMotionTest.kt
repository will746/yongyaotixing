package com.imm.yongyaotixing

import com.imm.yongyaotixing.ui.complete.CompletionListSpacing
import com.imm.yongyaotixing.ui.complete.RewardBounds
import com.imm.yongyaotixing.ui.complete.RewardPose
import com.imm.yongyaotixing.ui.complete.completionSpacingPx
import com.imm.yongyaotixing.ui.complete.slideFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardMotionTest {
    private val bounds = RewardBounds(296f, 650f, 208f, 72f, 48f)

    @Test fun shortListsAnchorNearTopBelowTheHeader() {
        val spacing = completionSpacingPx(360, 1, 10)
        assertEquals(10, spacing.rowPadding)
        assertEquals(0, spacing.topInset)
        assertEquals(RewardPose(148f, 36f, 72f), bounds.pose(1f, 0f))
    }

    @Test fun spacingUsesAvailableHeightAndShrinksWithWrappedNamesOrMoreRows() {
        assertEquals(6, completionSpacingPx(132, 8, 10).rowPadding)
        assertEquals(4, completionSpacingPx(88, 8, 10).rowPadding)
        assertEquals(CompletionListSpacing(), completionSpacingPx(360, 0, 10))
        assertEquals(CompletionListSpacing(), completionSpacingPx(0, 12, 10))
        assertEquals(CompletionListSpacing(), completionSpacingPx(-80, 14, 10))
    }

    @Test fun addedSpaceNeverTurnsAFittingListIntoAScrollingOne() {
        for (rows in 1..30) {
            for (free in 0..1600) {
                val spacing = completionSpacingPx(free, rows, 30)
                val below = free - 2 * rows * spacing.rowPadding - spacing.topInset
                assertEquals(0, spacing.topInset)
                assertTrue(below >= 0)
            }
        }
    }

    @Test fun thumbMovesFromCenterToHeaderAndThenPinsToTheLeft() {
        assertEquals(RewardPose(148f, 325f, 208f), bounds.pose(0f, 0f))
        assertEquals(RewardPose(148f, 36f, 72f), bounds.pose(1f, 0f))
        assertEquals(RewardPose(24f, 24f, 48f), bounds.pose(1f, 1f))
    }

    @Test fun collapseIsContinuousAndPreservesTheTouchTarget() {
        for (hero in listOf(72f, 80f, 88f)) {
            val geometry = RewardBounds(296f, 650f, 208f, hero, 48f)
            var previous = geometry.pose(1f, 0f)
            for (step in 1..100) {
                val t = step / 100f
                val pose = geometry.pose(1f, t)
                assertTrue(pose.size in 48f..previous.size)
                assertTrue(pose.x <= previous.x && pose.x >= pose.size / 2f)
                assertTrue(pose.y <= previous.y && pose.y >= pose.size / 2f - 0.001f)
                assertTrue(previous.x - pose.x < 5f)
                assertTrue(slideFraction(t) in 0f..1f)
                previous = pose
            }
        }
    }
}
