package app.voidhack.extension.applemusic.glass;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class GlassPlayerGestureTest {
    @Test public void downwardDragOverEitherListStaysWithTheListDespiteFullWidthControls() {
        assertFalse(collapsesFrom(true, true, false));
        assertFalse(collapsesFrom(true, false, true));
    }

    @Test public void sameDragCanCollapseFromTransportButNotFromOutsideControls() {
        assertTrue(collapsesFrom(true, false, false));
        assertFalse(collapsesFrom(false, false, false));
    }

    private static boolean collapsesFrom(boolean controls, boolean lyrics, boolean queue) {
        if (!GlassPlayerGesture.startsInSplitControls(controls, lyrics, queue)) return false;
        GlassPlayerGesture gesture = new GlassPlayerGesture(11, 1.35f);
        gesture.start(0, 500, 820, 380);
        gesture.sample(150, 500, 880);
        return gesture.wantsDrag() && gesture.shouldCollapse();
    }
}
