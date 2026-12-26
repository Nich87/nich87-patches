package app.voidhack.extension.applemusic.analysis;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class TempoKeyPolicyTest {
    private static final class Session implements TempoKeyPolicy.Session {
        boolean valid = true;
        boolean playing;

        @Override public boolean eligible() { return valid; }
        @Override public boolean playing() { return playing; }
    }

    @Test public void olderMetadataAndDestructionCannotDisplaceNewerPlayingSession() {
        Session old = new Session(), active = new Session();
        old.playing = active.playing = true;
        List<Session> sessions = new ArrayList<>(List.of(old, active));
        old.valid = false;
        assertSame(active, TempoKeyPolicy.activeSession(sessions));
        old.valid = true;
        assertSame(active, TempoKeyPolicy.activeSession(sessions));
        sessions.remove(old);
        assertSame(active, TempoKeyPolicy.activeSession(sessions));
        sessions.remove(active);
        assertNull(TempoKeyPolicy.activeSession(sessions));
    }

    @Test public void prefersPlayingThenNewestValidPausedSession() {
        Session old = new Session(), recent = new Session();
        List<Session> sessions = List.of(old, recent);
        assertSame(recent, TempoKeyPolicy.activeSession(sessions));
        old.playing = true;
        assertSame(old, TempoKeyPolicy.activeSession(sessions));
        recent.playing = true;
        recent.valid = false;
        assertSame(old, TempoKeyPolicy.activeSession(sessions));
        old.valid = false;
        assertNull(TempoKeyPolicy.activeSession(sessions));
    }

    @Test public void switchBackOrDisableInvalidatesOldResultsAndRetryTimers() {
        TempoKeyPolicy.Lookup lookup = new TempoKeyPolicy.Lookup();
        long first = lookup.start();
        long second = lookup.start();
        long again = lookup.start();
        assertFalse(lookup.current(first));
        assertFalse(lookup.current(second));
        assertEquals(0, lookup.retryDelay(first));
        assertTrue(lookup.current(again));
        assertEquals(15_000, lookup.retryDelay(again));
        lookup.start();
        assertFalse(lookup.current(again));
        assertEquals(0, lookup.retryDelay(again));
    }

    @Test public void retriesAtMostTwiceAndRestartsTheBudgetForANewTrack() {
        TempoKeyPolicy.Lookup lookup = new TempoKeyPolicy.Lookup();
        long first = lookup.start();
        assertEquals(15_000, lookup.retryDelay(first));
        long second = lookup.retry(first);
        assertFalse(lookup.current(first));
        assertEquals(45_000, lookup.retryDelay(second));
        long last = lookup.retry(second);
        assertFalse(lookup.current(second));
        assertEquals(0, lookup.retryDelay(last));
        assertEquals(15_000, lookup.retryDelay(lookup.start()));
    }

    @Test public void tightensMarginBeforeHidingLabelInCompactLayouts() {
        assertEquals(6, TempoKeyPolicy.labelGap(60, 26, 2), 0);
        assertEquals(2, TempoKeyPolicy.labelGap(32, 26, 2), 0);
        assertEquals(-1, TempoKeyPolicy.labelGap(31, 26, 2), 0);
    }
}
