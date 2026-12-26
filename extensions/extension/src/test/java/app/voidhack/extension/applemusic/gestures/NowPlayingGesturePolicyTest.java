package app.voidhack.extension.applemusic.gestures;

import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static app.voidhack.extension.applemusic.gestures.NowPlayingGesturePolicy.Action.*;
import static org.junit.Assert.*;

public class NowPlayingGesturePolicyTest {
    private final NowPlayingGesturePolicy gesture = new NowPlayingGesturePolicy(8, 1f, 500);

    @Before public void down() {
        start(true, "lyrics");
    }

    private void start(boolean tracks, String up) {
        gesture.start(100, 500, 1000, tracks, true, up);
    }

    private boolean move(float dx, float dy) {
        return gesture.move(100 + dx, 500 + dy, 1020, target -> true);
    }

    private NowPlayingGesturePolicy.Action up(float dx, float dy, int elapsed) {
        return gesture.release(100 + dx, 500 + dy, 1000 + elapsed, target -> true);
    }

    @Test public void leftClaimsOnceAndCommitsNextOnce() {
        assertFalse(move(-8, 0));
        assertFalse(gesture.claimed());
        assertTrue(move(-16, 0));
        assertTrue(gesture.claimed());
        assertFalse(move(-40, 2));
        assertEquals(NEXT, up(-48, 5, 300));
        assertEquals(NONE, up(-80, 0, 310));
    }

    @Test public void rightCommitsPrevious() {
        assertTrue(move(16, 2));
        assertEquals(PREVIOUS, up(70, 10, 250));
    }

    @Test public void upOpensOnlyTheConfiguredPage() {
        assertTrue(move(1, -16));
        assertEquals(LYRICS, up(4, -80, 150));
        start(false, "queue");
        assertTrue(move(-1, -16));
        assertEquals(QUEUE, up(0, -80, 150));
    }

    @Test public void disabledActionsPassThroughWithoutSwitchingAxes() {
        start(true, "off");
        assertFalse(move(1, -20));
        assertFalse(move(70, 0));
        assertFalse(gesture.claimed());
        start(false, "lyrics");
        assertFalse(move(-25, 0));
        assertFalse(move(0, -70));
        assertFalse(gesture.claimed());
        start(false, "off");
        assertFalse(move(50, 0));
        assertFalse(move(0, -50));
    }

    @Test public void downwardMovementPermanentlyYieldsToCollapse() {
        assertFalse(move(2, 9));
        assertFalse(move(0, -80));
        assertFalse(gesture.claimed());
        assertEquals(NONE, up(0, -120, 100));
    }

    @Test public void lateralJitterDoesNotCancelDownwardCollapse() {
        assertFalse(move(9, 4));
        assertTrue(gesture.pending());
        assertEquals(NONE, up(10, 89, 120));
        assertFalse(gesture.claimed());
    }

    @Test public void horizontalBatchToleratesSubordinateDownwardDrift() {
        assertTrue(move(-45, 9));
        assertFalse(gesture.pending());
        assertEquals(NEXT, up(-75, 15, 120));
    }

    @Test public void firstDecisiveHistorySampleWinsOverLaterPoints() {
        assertFalse(move(13, 9));
        assertFalse(gesture.pending());
        assertFalse(move(-45, 9));
        assertEquals(NONE, up(-75, 15, 120));
        assertFalse(gesture.claimed());
        down();
        assertTrue(move(-18, 12));
        assertFalse(move(0, -50));
        assertEquals(NONE, up(0, -70, 90));
    }

    @Test public void fastFlickCanFirstClaimOnRelease() {
        assertFalse(move(0, -2));
        assertFalse(gesture.claimed());
        assertEquals(LYRICS, up(0, -70, 90));
        assertTrue(gesture.claimed());
        assertEquals(NONE, up(0, -70, 90));
        down();
        assertEquals(NEXT, up(-32, 0, 64));
        assertTrue(gesture.claimed());
    }

    @Test public void pendingReleaseMustMeetEveryCommitConditionBeforeClaiming() {
        assertEquals(NONE, up(-32, 0, 65));
        assertFalse(gesture.claimed());
        down();
        assertEquals(NONE, up(60, -41, 80));
        assertFalse(gesture.claimed());
        down();
        assertEquals(NONE, up(0, -70, 500));
        assertFalse(gesture.claimed());
        down();
        gesture.checkInput(true, false, true);
        assertEquals(NONE, up(0, -70, 90));
        assertFalse(gesture.claimed());
        down();
        assertEquals(NONE, gesture.release(30, 500, 1090, target -> target != NEXT));
        assertFalse(gesture.claimed());
    }

    @Test public void controlsHiddenAfterClaimCannotBeClickedOnRelease() {
        assertTrue(move(-30, 0));
        assertEquals(NONE, gesture.release(30, 500, 1090, target -> false));
        assertTrue(gesture.claimed());
    }

    @Test public void upperArtworkAllowsTracksButNotUpwardSwipes() {
        gesture.start(100, 500, 1000, true, false, "lyrics");
        assertFalse(move(0, -30));
        assertEquals(NONE, up(0, -70, 90));
        assertFalse(gesture.claimed());
        gesture.start(100, 500, 1000, true, false, "queue");
        assertEquals(NONE, up(0, -70, 90));
        assertFalse(gesture.claimed());
        gesture.start(100, 500, 1000, true, false, "lyrics");
        assertTrue(move(-30, 0));
        assertEquals(NEXT, up(-70, 0, 90));
    }

    @Test public void upwardZoneIncludesLowerHalfAndOnlyTheControlsBesideUpperArtwork() {
        assertFalse(NowPlayingGesturePolicy.inUpwardZone(399, 400, false));
        assertTrue(NowPlayingGesturePolicy.inUpwardZone(400, 400, false));
        assertTrue(NowPlayingGesturePolicy.inUpwardZone(150, 200, true));
        assertFalse(NowPlayingGesturePolicy.inUpwardZone(150, 200, false));
    }

    @Test public void queueSettingUsesQueueLabels() throws Exception {
        try (var en = getClass().getResourceAsStream("/applemusic/settings/values/strings.xml");
             var ja = getClass().getResourceAsStream("/applemusic/settings/values-ja/strings.xml")) {
            assertNotNull(en);
            assertNotNull(ja);
            assertTrue(new String(en.readAllBytes(), StandardCharsets.UTF_8)
                    .contains("<string name=\"voidhack_settings_queue\">Queue</string>"));
            assertTrue(new String(ja.readAllBytes(), StandardCharsets.UTF_8)
                    .contains("<string name=\"voidhack_settings_queue\">キュー</string>"));
        }
    }

    @Test public void ambiguousDiagonalCannotClaimOrCommit() {
        assertFalse(move(17, -12));
        assertFalse(move(40, -15));
        assertFalse(gesture.claimed());
        down();
        assertTrue(move(18, -12));
        assertEquals(NONE, up(60, -41, 100));
        down();
        assertTrue(move(12, -18));
        assertEquals(NONE, up(41, -60, 100));
    }

    @Test public void reversingDirectionCannotTriggerTheOppositeAction() {
        assertTrue(move(-20, 0));
        assertEquals(NONE, up(80, 0, 120));
        down();
        assertTrue(move(0, -16));
        assertEquals(NONE, up(0, 80, 100));
    }

    @Test public void shortFlickRequiresBothDistanceAndVelocity() {
        assertTrue(move(16, 0));
        assertEquals(NONE, up(31, 0, 35));
        down();
        assertTrue(move(16, 0));
        assertEquals(PREVIOUS, up(32, 0, 64));
        down();
        assertTrue(move(16, 0));
        assertEquals(NONE, up(47, 0, 300));
        down();
        assertTrue(move(0, -16));
        assertEquals(LYRICS, up(0, -33, 45));
    }

    @Test public void distanceScalesWithDensityAndTouchSlop() {
        NowPlayingGesturePolicy dense = new NowPlayingGesturePolicy(16, 2f, 500);
        dense.start(0, 0, 0, true, true, "lyrics");
        assertFalse(dense.move(31, 0, 20, target -> true));
        assertTrue(dense.move(32, 0, 25, target -> true));
        assertEquals(NONE, dense.release(95, 0, 300, target -> true));
        NowPlayingGesturePolicy largeSlop = new NowPlayingGesturePolicy(20, 1f, 500);
        largeSlop.start(0, 0, 0, true, true, "lyrics");
        assertFalse(largeSlop.move(39, 0, 20, target -> true));
        assertTrue(largeSlop.move(40, 0, 25, target -> true));
        assertEquals(NONE, largeSlop.release(59, 0, 300, target -> true));
    }

    @Test public void unavailableTargetsDoNotCancelNativeTouches() {
        assertFalse(gesture.move(100, 475, 1050, target -> target != LYRICS));
        assertFalse(move(0, -80));
        assertFalse(gesture.claimed());
        down();
        assertFalse(gesture.move(70, 500, 1050, target -> target != NEXT));
        assertFalse(gesture.claimed());
    }

    @Test public void secondPointerDisarmsUntilTheNextDown() {
        gesture.checkInput(false, false, false);
        gesture.checkInput(true, false, false);
        assertFalse(move(-80, 0));
        assertFalse(gesture.claimed());
        down();
        assertTrue(move(0, -20));
        gesture.checkInput(false, false, false);
        assertTrue(gesture.claimed());
        assertEquals(NONE, up(0, -90, 100));
        down();
        assertFalse(gesture.claimed());
        assertTrue(move(16, 0));
        assertEquals(PREVIOUS, up(80, 0, 100));
    }

    @Test public void actionCancelAndCanceledFlagEachAbortAClaim() {
        assertTrue(move(-16, 0));
        gesture.checkInput(true, true, false);
        assertEquals(NONE, up(-90, 0, 100));
        down();
        assertTrue(move(-16, 0));
        gesture.checkInput(true, false, true);
        assertEquals(NONE, up(-90, 0, 100));
    }

    @Test public void tapsAndLongPressesCannotCommit() {
        assertFalse(move(2, 2));
        assertEquals(NONE, up(3, 2, 80));
        down();
        assertFalse(gesture.move(100, 430, 1500, target -> true));
        assertFalse(gesture.claimed());
        down();
        assertTrue(move(-16, 0));
        assertEquals(NONE, up(-80, 0, 500));
    }

    @Test public void systemEdgesStayNativeAndLowerPlayerRemainsReachable() {
        assertFalse(inside(19, 200));
        assertFalse(inside(370, 200));
        assertFalse(inside(200, 776));
        assertFalse(inside(200, 9));
        assertTrue(inside(20, 10));
        assertTrue(inside(369, 775));
        assertTrue(inside(200, 750));
    }

    private static boolean inside(int x, int y) {
        return NowPlayingGesturePolicy.outsideSystemGestures(x, y, 400, 800, 20, 10, 30, 24);
    }
}
