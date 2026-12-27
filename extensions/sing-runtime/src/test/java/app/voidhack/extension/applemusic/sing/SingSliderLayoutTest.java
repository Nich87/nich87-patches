package app.voidhack.extension.applemusic.sing;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SingSliderLayoutTest {
    @Test
    public void portraitKeepsNativeMarginsAndCentersTouchTargetOnPhonesAndTablets() {
        for (float density : new float[] {1f, 2f, 2.625f, 3f, 3.5f}) {
            int size = Math.round(36 * density);
            int touch = Math.round(48 * density);
            int end = Math.round(32 * density);
            int bottom = Math.round(27 * density);
            for (boolean tablet : new boolean[] {false, true}) {
                SingSliderLayout layout = SingSliderLayout.fromSlot(size, size, 0, 0, 0, 0,
                        end, bottom, density, tablet);
                assertEquals(size, layout.restingSize);
                assertEquals(touch, layout.restingViewWidth);
                assertEquals(touch, layout.restingViewHeight);
                assertEquals((touch - size) / 2, layout.endInset);
                assertEquals((touch - size) / 2, layout.bottomInset);
                assertTrue(Math.abs(layout.startInset - layout.endInset) <= 1);
                assertTrue(Math.abs(layout.topInset - layout.bottomInset) <= 1);
                assertEquals(Math.round(72 * density), layout.expandedTrackWidth);
                assertEquals(Math.round(156 * density), layout.expandedTrackHeight);
                assertAnchored(layout, end, bottom);
            }
        }
    }

    @Test
    public void landscapeUsesPaddingAndPreservesMargins() {
        checkPaddedSlot(48, 6, 36, false);
        checkPaddedSlot(52, 7, 38, true);
        checkPaddedSlot(54, 7, 40, true);
        checkPaddedSlot(56, 8, 40, true);
        checkPaddedSlot(44, 5, 34, true);
    }

    private static void checkPaddedSlot(int slot, int padding, int size, boolean tablet) {
        SingSliderLayout layout = SingSliderLayout.fromSlot(slot, slot, padding, padding, padding, padding,
                8, 4, 1f, tablet);
        assertEquals(size, layout.restingSize);
        assertEquals(Math.max(48, slot), layout.restingViewWidth);
        assertEquals(Math.max(48, slot), layout.restingViewHeight);
        assertEquals(8, layout.adjustedMarginEnd);
        assertEquals(4, layout.adjustedMarginBottom);
        assertEquals(padding, layout.endInset);
        assertEquals(padding, layout.bottomInset);
        assertEquals(size > 36 ? 88 : 72, layout.expandedTrackWidth);
        assertEquals(size > 36 ? 184 : 156, layout.expandedTrackHeight);
        assertAnchored(layout, 8 + padding, 4 + padding);
    }

    @Test
    public void limitedMarginsMoveExtraTouchAreaToStartAndTop() {
        SingSliderLayout layout = SingSliderLayout.fromSlot(36, 36, 0, 0, 0, 0, 2, 0, 1f, false);
        assertEquals(0, layout.adjustedMarginEnd);
        assertEquals(0, layout.adjustedMarginBottom);
        assertEquals(10, layout.startInset);
        assertEquals(12, layout.topInset);
        assertEquals(48, layout.restingViewWidth);
        assertEquals(48, layout.restingViewHeight);
        assertAnchored(layout, 2, 0);
    }

    @Test
    public void invalidSlotFallsBackToStandardSizeAndRectangularSlotUsesShorterSide() {
        assertEquals(72, SingSliderLayout.fromSlot(-2, 0, 0, 0, 0, 0, 0, 0, 2f, true).restingSize);
        assertEquals(36, SingSliderLayout.fromSlot(52, 48, 6, 6, 6, 6, 0, 0, 1f, false).restingSize);
    }

    private static void assertAnchored(SingSliderLayout layout, int end, int bottom) {
        assertEquals(layout.restingViewWidth, layout.viewWidth(0f));
        assertEquals(layout.restingViewHeight, layout.viewHeight(0f));
        assertEquals(Math.round(layout.restingSize * (66f / 36f)), layout.activeTrackHeight);
        for (int step = 0; step <= 200; step++) {
            float shape = step / 100f;
            int width = layout.viewWidth(shape);
            int height = layout.viewHeight(shape);
            assertTrue(width <= layout.slotWidth);
            assertTrue(height <= layout.slotHeight);
            for (boolean rtl : new boolean[] {false, true}) {
                // FrameLayout places the slider at BOTTOM | END within the expanded slot.
                int x = rtl ? 0 : layout.slotWidth - width;
                int y = layout.slotHeight - height;
                layout.trackBounds(shape, width, height, rtl, (left, top, right, base) -> {
                    assertTrue(left >= 0 && top >= 0 && right <= width && base <= height);
                    float endGap = rtl ? x + left : layout.slotWidth - (x + right);
                    assertEquals(end, layout.adjustedMarginEnd + endGap, 0f);
                    assertEquals(bottom, layout.adjustedMarginBottom + layout.slotHeight - (y + base), 0f);
                    if (shape == 0f || shape == 1f || shape == 2f) {
                        assertEquals(shape == 2f ? layout.expandedTrackWidth : layout.restingSize, right - left, 0f);
                        assertEquals(shape == 0f ? layout.restingSize : shape == 1f
                                ? layout.activeTrackHeight : layout.expandedTrackHeight, base - top, 0f);
                    }
                });
            }
        }
    }
}
