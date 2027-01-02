package app.voidhack.extension.applemusic.sing;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SingSliderLayoutTest {
    private static SingSliderLayout tablet(boolean topAnchored) {
        return SingSliderLayout.fromSlot(56, 56, 8, 8, 8, 8, 0, 0, 1f, true, topAnchored);
    }

    @Test
    public void tabletTrackStaysInsideItsSlotAndAgainstTheSameCornerThroughoutTheMorph() {
        for (boolean topAnchored : new boolean[] {true, false}) {
            SingSliderLayout layout = tablet(topAnchored);
            assertEquals(56, layout.restingViewHeight);
            assertEquals(192, layout.slotHeight);
            for (float shape : new float[] {0f, 0.35f, 1f, 1.75f, 2f}) {
                int width = layout.viewWidth(shape);
                int height = layout.viewHeight(shape);
                assertTrue(width <= layout.slotWidth);
                assertTrue(height <= layout.slotHeight);
                for (boolean rtl : new boolean[] {true, false}) {
                    layout.trackBounds(shape, width, height, rtl, (left, top, right, bottom) -> {
                        assertTrue(left >= 0 && right <= width);
                        assertTrue(top >= 0 && bottom <= height);
                        assertEquals(8f, topAnchored ? top : height - bottom, 0.001f);
                        assertEquals(8f, rtl ? left : width - right, 0.001f);
                        if (shape == 0f) assertEquals(40f, bottom - top, 0.001f);
                        if (shape == 1f) assertEquals(73f, bottom - top, 0.001f);
                        if (shape == 2f) assertEquals(184f, bottom - top, 0.001f);
                    });
                }
            }
        }
    }

    @Test
    public void phoneKeepsVisualMarginsAndMinimumTouchTarget() {
        SingSliderLayout layout = SingSliderLayout.fromSlot(36, 36, 0, 0, 0, 0, 20, 4, 1f, false, false);
        assertEquals(48, layout.restingViewWidth);
        assertEquals(48, layout.restingViewHeight);
        assertEquals(20, layout.adjustedMarginEnd + layout.endInset);
        assertEquals(4, layout.adjustedAnchorMargin + layout.anchorInset);
        assertEquals(156, layout.expandedTrackHeight);
    }

    @Test
    public void popupOpensBeyondTheVisibleTrackOnTheExpansionSide() {
        assertEquals(48 + 10, tablet(true).panelEdge(56, 10));
        assertEquals(8 - 10, tablet(false).panelEdge(56, 10));
    }

    @Test
    public void topDragStartsAtTheCurrentMixInBothDirections() {
        SingSliderLayout layout = tablet(true);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        for (int mix : new int[] {-100, 0, 100}) {
            for (int slop : new int[] {-8, 8}) {
                drag.reset(48, 28, mix);
                drag.consumeSlop(slop);
                assertEquals(mix, drag.mixAt(layout, 48 - slop, 28 - slop));
                int delta = slop + Integer.signum(slop);
                int first = drag.mixAt(layout, 48 - delta, 28 - delta);
                assertTrue(Math.abs(first - mix) <= 10);
                if (mix == -100 && slop < 0) assertEquals(-100, first);
            }
        }
    }

    @Test
    public void topDragUsesTheRemainingDistanceAndMixOnEachSideOfTheTouch() {
        SingSliderLayout layout = tablet(true);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        drag.reset(48, 28, -40);
        assertEquals(30, drag.mixAt(layout, 38, 18));
        assertEquals(-70, drag.mixAt(layout, 130, 110));
        assertEquals(100, drag.mixAt(layout, 28, 8));
        assertEquals(-100, drag.mixAt(layout, 212, 192));
        assertEquals(100, drag.mixAt(layout, 28, 8));
    }

    @Test
    public void replacingThePointerDoesNotJumpToTheNewFingerPosition() {
        SingSliderLayout layout = tablet(true);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        drag.reset(48, 28, -100);
        int mix = drag.mixAt(layout, 43, 23);
        assertEquals(-50, mix);
        drag.reset(168, 148, mix);
        assertEquals(mix, drag.mixAt(layout, 168, 148));
        assertEquals(-75, drag.mixAt(layout, 190, 170));
        assertEquals(25, drag.mixAt(layout, 98, 78));
    }

    @Test
    public void reversalStartsImmediatelyEvenAfterRepeatedOvershootAtEitherEnd() {
        SingSliderLayout layout = tablet(true);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        drag.reset(48, 28, 0);
        assertEquals(100, drag.mixAt(layout, 24, 4));
        assertEquals(100, drag.mixAt(layout, 10, -10));
        assertTrue(drag.mixAt(layout, 11, -9) < 100);
        assertEquals(-100, drag.mixAt(layout, 240, 220));
        assertEquals(-100, drag.mixAt(layout, 280, 260));
        assertTrue(drag.mixAt(layout, 279, 259) > -100);
    }

    @Test
    public void touchesNearAndBeyondTrackEdgesHaveUsableTravelOnScreen() {
        SingSliderLayout layout = tablet(true);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        for (float start : new float[] {0f, 8f, 8.01f}) {
            drag.reset(20 + start, start, -100);
            drag.consumeSlop(8);
            int first = drag.mixAt(layout, 11 + start, start - 9);
            assertTrue(first > -100 && first <= -83);
            assertEquals(100, drag.mixAt(layout, 0, -20));
        }
        for (float start : new float[] {191.99f, 192f, 210f}) {
            drag.reset(20 + start, start, 100);
            assertEquals(90, drag.mixAt(layout, 21 + start, start + 1));
            assertEquals(-100, drag.mixAt(layout, 40 + start, start + 20));
        }
    }

    @Test
    public void expandedTrackKeepsItsWidthInsideTheSlotAtEitherAnchor() {
        for (float density : new float[] {1f, 1.35f, 1.5f, 2f, 2.625f}) {
            for (boolean topAnchored : new boolean[] {true, false}) {
                for (int sizeDp : new int[] {36, 52, 54, 56}) {
                    boolean tablet = sizeDp != 36;
                    int size = Math.round(sizeDp * density);
                    int pad = tablet ? Math.round((sizeDp == 56 ? 8 : 7) * density) : 0;
                    SingSliderLayout layout = SingSliderLayout.fromSlot(size, size, pad, pad, pad, pad,
                            Math.round(24 * density), Math.round(20 * density), density, tablet, topAnchored);
                    int expected = Math.round((tablet ? 88 : 72) * density);
                    int width = layout.viewWidth(2);
                    assertEquals(expected, layout.expandedTrackWidth);
                    assertTrue(width <= layout.slotWidth);
                    for (boolean rtl : new boolean[] {false, true}) {
                        layout.trackBounds(2, width, layout.viewHeight(2), rtl, (left, top, right, bottom) -> {
                            assertEquals(expected, right - left, 0f);
                            assertTrue(left >= 0 && right <= width);
                        });
                    }
                }
            }
        }
    }

    @Test
    public void bottomSlotStillAdjustsRelativeToTheInitialTouchAndMix() {
        SingSliderLayout layout = tablet(false);
        SingMixSlider.Drag drag = new SingMixSlider.Drag();
        drag.reset(300, 28, -50);
        assertEquals(50, drag.mixAt(layout, 208, 10));
        drag.reset(300, 28, 50);
        assertEquals(-50, drag.mixAt(layout, 392, 10));
        assertEquals(88, layout.expandedTrackWidth);
    }
}
