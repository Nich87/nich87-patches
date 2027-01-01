package app.voidhack.extension.applemusic.gestures;

import app.voidhack.extension.applemusic.gestures.NowPlayingGesturePolicy.Action;

import org.junit.Test;

import java.util.function.Predicate;

import static app.voidhack.extension.applemusic.gestures.NowPlayingGesturePolicy.Action.*;
import static org.junit.Assert.*;

public class NowPlayingGesturePolicyTest {
    private static final Predicate<Action> AVAILABLE = action -> true;
    private final NowPlayingGesturePolicy gesture = new NowPlayingGesturePolicy(8, 1f, 500);

    private void startCompact() {
        gesture.start(100, 100, 0, true, false, "lyrics");
    }

    @Test public void compactSurfacesAcceptBothPhysicalDirectionsAndFastFlicks() {
        startCompact();
        assertTrue(gesture.move(78, 104, 40, AVAILABLE));
        assertEquals(NEXT, gesture.release(40, 106, 180, AVAILABLE));
        assertEquals(NONE, gesture.release(40, 106, 181, AVAILABLE));

        startCompact();
        assertEquals(PREVIOUS, gesture.release(137, 100, 60, AVAILABLE));
    }

    @Test public void nativeSheetDragsStayNativeEvenIfTheFingerLaterMovesSideways() {
        for (int y : new int[]{89, 111}) {
            startCompact();
            // Past touch slop, before direction lock. The sheet can already be dragging.
            assertFalse(gesture.move(102, y, 20, AVAILABLE));
            assertFalse(gesture.pending());
            assertEquals(NONE, gesture.release(40, y, 100, AVAILABLE));
            assertFalse(gesture.claimed());
        }
    }

    @Test public void horizontalDriftDoesNotBlockAConfiguredUpwardSwipeOnTheSong() {
        gesture.start(100, 100, 0, true, true, "queue");
        assertFalse(gesture.move(104, 89, 20, AVAILABLE));
        assertTrue(gesture.move(107, 78, 50, AVAILABLE));
        assertEquals(QUEUE, gesture.release(109, 42, 140, AVAILABLE));
    }

    @Test public void trackPreferenceAppliesToCompactSurfacesWithoutEnablingUpwardActions() {
        gesture.start(100, 100, 0, false, false, "lyrics");
        assertFalse(gesture.pending());
        assertEquals(NONE, gesture.release(30, 100, 100, AVAILABLE));
        startCompact();
        assertEquals(NONE, gesture.release(100, 30, 100, AVAILABLE));
    }

    @Test public void unavailableControlsDoNotStealTouchesOrCommitAfterAPageChange() {
        startCompact();
        assertFalse(gesture.move(124, 100, 40, action -> action != PREVIOUS));
        assertEquals(NONE, gesture.release(170, 100, 100, AVAILABLE));

        startCompact();
        assertTrue(gesture.move(76, 100, 40, AVAILABLE));
        assertEquals(NONE, gesture.release(30, 100, 100, action -> false));
    }

    @Test public void longPressesAndInterruptedSwipesCannotSkip() {
        startCompact();
        assertFalse(gesture.move(30, 100, 510, AVAILABLE));
        assertEquals(NONE, gesture.release(30, 100, 530, AVAILABLE));

        startCompact();
        assertTrue(gesture.move(75, 100, 50, AVAILABLE));
        gesture.checkInput(false, false, false);
        assertTrue(gesture.claimed());
        assertEquals(NONE, gesture.release(35, 100, 110, AVAILABLE));
    }
}
