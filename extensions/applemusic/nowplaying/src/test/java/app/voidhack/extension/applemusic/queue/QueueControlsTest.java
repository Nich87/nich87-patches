package app.voidhack.extension.applemusic.queue;

import android.view.View;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class QueueControlsTest {
    private int viewReads;
    private final QueueControls.Host queue = new QueueControls.Host() {
        @Override public View getView() { viewReads++; return null; }
        @Override public boolean isHidden() { return false; }
        @Override public boolean isResumed() { return true; }
        @Override public void voidhackRefreshQueueControls() { throw new AssertionError("No controls to refresh"); }
    };

    @Test public void sharedFadeIgnoresOtherFragmentsAndNonHideRequests() {
        assertFalse(QueueControls.shouldBlockFade(new Object(), View.INVISIBLE));
        assertFalse(QueueControls.shouldBlockFade(queue, View.VISIBLE));
        assertFalse(QueueControls.shouldBlockFade(queue, View.GONE));
        assertEquals(0, viewReads);
    }

    @Test public void detachedQueueFallsThroughToNativeFade() {
        QueueControls.onResume(queue);
        assertFalse(QueueControls.shouldBlockFade(queue, View.INVISIBLE));
        assertEquals(1, viewReads);
    }
}
