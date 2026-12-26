package app.voidhack.extension.applemusic.playback;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BackgroundPlaybackPolicyTest {
    private final BackgroundPlaybackPolicy policy = new BackgroundPlaybackPolicy();
    private final Object controller = new Object();
    private final Object provider = new Object();
    private final Object player = new Object();
    private static final long START = 1_000L;
    private static final long DEADLINE = START + BackgroundPlaybackPolicy.START_TIMEOUT_MS;

    private void state(int value) {
        policy.stateChanged(controller, player, player, value, value);
    }

    @Test public void immediateSwipeAfterPlayOrQueueRequestKeepsPlayback() {
        policy.playRequested(controller, START);
        assertTrue(policy.keepPlaying(true, controller, START));

        Object next = new Object();
        policy.prepare(next, provider, true, START);
        policy.focusResult(next, true, START);
        policy.stateChanged(next, player, player, 0, 0);
        policy.stateChanged(next, player, player, 2, 2);
        assertTrue(policy.keepPlaying(true, next, START + 1));
    }

    @Test public void unconfirmedRequestExpiresEvenWithIntermediateCallbacks() {
        policy.prepare(controller, provider, true, START);
        policy.focusResult(controller, true, START + 100);
        state(2);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE + 99));
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 100));
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 101));
    }

    @Test public void stalePlayingThenPausedCannotConsumeNewRequestBeforeOrAfterFocus() {
        policy.playRequested(controller, START);
        state(1);
        state(2);
        assertTrue(policy.keepPlaying(true, controller, START + 1));
        assertFalse(policy.keepPlaying(true, controller, DEADLINE));

        Object next = new Object();
        policy.prepare(next, provider, true, START);
        policy.focusResult(next, true, START + 50);
        policy.stateChanged(next, player, player, 1, 1);
        policy.stateChanged(next, player, player, 2, 2);
        assertTrue(policy.keepPlaying(true, next, START + 60));
        assertFalse(policy.keepPlaying(true, next, DEADLINE + 50));
    }

    @Test public void postedPlaybackNotificationsMustStillMatchThePlayerAfterDispatch() {
        policy.playRequested(controller, START);
        policy.focusResult(controller, true, START);
        policy.stateChanged(controller, player, player, 1, 2);
        state(2);
        assertTrue(policy.keepPlaying(true, controller, START + 1));
        state(1);
        policy.stateChanged(controller, player, player, 2, 1);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE));
        state(2);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 1));
    }

    @Test public void droppedHandlerPostExpiresCleanlyWithoutStuckCounters() {
        policy.playRequested(controller, START);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE - 1));
        assertFalse(policy.keepPlaying(true, controller, DEADLINE));
        policy.playRequested(controller, DEADLINE);
        policy.focusResult(controller, false, DEADLINE + 10);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 11));
    }

    @Test public void media2CallbacksCannotConfirmOrPauseMedia3DuringHandoff() {
        Object media3 = new Object();
        policy.playRequested(controller, START);
        policy.focusResult(controller, true, START);
        policy.stateChanged(controller, player, media3, 1, 1);
        policy.stateChanged(controller, player, media3, 2, 2);
        assertTrue(policy.keepPlaying(true, controller, START + 1));
        assertFalse(policy.keepPlaying(true, controller, DEADLINE));
        policy.stateChanged(controller, media3, media3, 1, 1);
        policy.stateChanged(controller, player, media3, 2, 2);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE + 1));
        policy.stateChanged(controller, media3, media3, 2, 2);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 2));
    }

    @Test public void pauseStopAndReleaseCancelPostedAndConfirmedPlayback() {
        policy.playRequested(controller, START);
        policy.clear(controller);
        policy.focusResult(controller, true, START);
        state(1);
        assertFalse(policy.keepPlaying(true, controller, START));
        policy.playRequested(controller, START);
        policy.focusResult(controller, true, START);
        state(1);
        assertTrue(policy.keepPlaying(true, controller, START));
        policy.clear(controller);
        assertFalse(policy.keepPlaying(true, controller, START));
    }

    @Test public void successfulRetryRenewsTheWindowWhilePlayerRestarts() {
        policy.playRequested(controller, START);
        policy.focusResult(controller, true, START);
        state(1);
        policy.restart(controller, DEADLINE - 1);
        state(0);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE));
        state(1);
        state(2);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE - 1 + BackgroundPlaybackPolicy.START_TIMEOUT_MS));
    }

    @Test public void queueReplacementPreservesPlayingWhileFatalAndStoppingErrorsClearPlayback() {
        state(1);
        policy.prepare(controller, provider, true, START);
        policy.focusResult(controller, true, START);
        policy.playerError(controller, 1, false);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE));
        policy.playerError(controller, 1, true);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 1));
        policy.playRequested(controller, DEADLINE + 2);
        policy.focusResult(controller, true, DEADLINE + 2);
        policy.playerError(controller, 0, false);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 3));
    }

    @Test public void focusLossClearsImmediatelyAndFocusRegainResumesEvenAfterClear() {
        policy.playRequested(controller, START);
        policy.focusResult(controller, false, START);
        assertFalse(policy.keepPlaying(true, controller, START));
        policy.clear(controller);
        policy.resumingOnFocusGain(controller);
        policy.focusResult(controller, true, START + 10);
        assertTrue(policy.keepPlaying(true, controller, START + 11));
        policy.focusLost(controller);
        assertFalse(policy.keepPlaying(true, controller, START + 12));
    }

    @Test public void clearCancelsInFlightFocusResume() {
        policy.resumingOnFocusGain(controller);
        policy.clear(controller);
        policy.focusResult(controller, true, START + 1);
        assertFalse(policy.keepPlaying(true, controller, START + 2));
    }

    @Test public void alreadyPlayingDoesNotRequireADuplicatePlayingEvent() {
        policy.playRequested(controller, START);
        state(1);
        policy.focusResult(controller, true, START + 1);
        assertTrue(policy.keepPlaying(true, controller, DEADLINE));
        state(0);
        assertFalse(policy.keepPlaying(true, controller, DEADLINE + 1));
    }

    @Test public void preparationWithoutAutoplayCancelsPendingAndIgnoresNullProviders() {
        policy.prepare(controller, null, true, START);
        assertFalse(policy.keepPlaying(true, controller, START));
        policy.playRequested(controller, START);
        policy.prepare(controller, provider, false, START);
        assertFalse(policy.keepPlaying(true, controller, START));
    }

    @Test public void disabledAlwaysUsesNativeCleanup() {
        assertFalse(policy.keepPlaying(false, controller, START));
        policy.playRequested(controller, START);
        assertFalse(policy.keepPlaying(false, controller, START));
        policy.focusResult(controller, true, START);
        state(1);
        assertFalse(policy.keepPlaying(false, controller, START));
    }

    @Test public void playingOrBufferingOutlastsDeadlineUntilInactive() {
        for (int inactive : new int[]{0, 2, 3, -1}) {
            policy.playRequested(controller, START);
            policy.focusResult(controller, true, START);
            state(1);
            assertTrue(policy.keepPlaying(true, controller, DEADLINE + 1));
            state(inactive);
            assertFalse(policy.keepPlaying(true, controller, DEADLINE + 2));
        }
    }

    @Test public void otherControllersCannotKeepServiceAliveOrCancelPlayback() {
        Object other = new Object();
        state(1);
        assertFalse(policy.keepPlaying(true, other, START));
        policy.clear(other);
        assertTrue(policy.keepPlaying(true, controller, START));
    }
}
