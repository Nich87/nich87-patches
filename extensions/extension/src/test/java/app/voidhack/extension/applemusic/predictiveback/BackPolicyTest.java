package app.voidhack.extension.applemusic.predictiveback;

import org.junit.Test;

import static app.voidhack.extension.applemusic.predictiveback.BackPolicy.PageHandoff.Action.*;
import static org.junit.Assert.*;

public class BackPolicyTest {
    @Test public void requiresSelectedPatchAndGestureProgressSupport() {
        assertFalse(BackPolicy.enabled(false, 34));
        assertFalse(BackPolicy.enabled(false, 36));
        assertFalse(BackPolicy.enabled(true, 33));
        assertTrue(BackPolicy.enabled(true, 34));
        assertTrue(BackPolicy.enabled(true, 36));
    }

    @Test public void clampsProgressAndRestoresCancelledMotion() {
        assertEquals(0f, BackPolicy.progress(-0.3f), 0f);
        assertEquals(0.3f, BackPolicy.progress(0.3f), 0f);
        assertEquals(1f, BackPolicy.progress(1.5f), 0f);
        assertEquals(0f, BackPolicy.slide(1080, 1, 0f), 0f);
        assertEquals(0f, BackPolicy.playerOffset(2400, 0f), 0f);
    }

    @Test public void physicalEdgeOverridesLayoutForBothPageAndBackdrop() {
        for (boolean rtl : new boolean[]{false, true}) {
            for (int edge : new int[]{BackPolicy.EDGE_LEFT, BackPolicy.EDGE_RIGHT}) {
                int direction = BackPolicy.direction(edge, rtl);
                int expected = edge == 0 ? 1 : -1;
                assertEquals(expected, direction);
                assertEquals(expected * 540f, BackPolicy.slide(1080, direction, 0.5f), 0f);
                assertEquals(-expected * 135f, BackPolicy.parallax(1080, direction, 0.5f), 0f);
                assertEquals(expected * 1080f, BackPolicy.slide(1080, direction, 1f), 0f);
                assertEquals(0f, BackPolicy.parallax(1080, direction, 1f), 0f);
            }
        }
    }

    @Test public void toolbarAndNonEdgeBackUseLayoutDirection() {
        for (int edge : new int[]{-1, BackPolicy.EDGE_NONE, 99}) {
            assertEquals(1, BackPolicy.direction(edge, false));
            assertEquals(-1, BackPolicy.direction(edge, true));
        }
    }

    @Test public void buttonSlidesFromRestToTheLayoutEndAndDispatchesOnce() {
        for (boolean rtl : new boolean[]{false, true}) {
            BackPolicy.Gesture gesture = new BackPolicy.Gesture();
            assertTrue(gesture.beginButton(7, true));
            int direction = BackPolicy.direction(BackPolicy.EDGE_NONE, rtl);
            assertEquals(0f, BackPolicy.slide(1080, direction, 0f), 0f);
            assertEquals(rtl ? -1080f : 1080f, BackPolicy.slide(1080, direction, 1f), 0f);
            assertTrue(gesture.closing());
            assertFalse(gesture.beginButton(7, true));
            assertFalse(gesture.beginClose(7));
            assertFalse(gesture.start(7));
            assertTrue(gesture.claimDispatch(7, true));
            assertFalse(gesture.beginButton(7, true));
            assertFalse(gesture.claimDispatch(7, true));
        }
    }

    @Test public void buttonCannotPopAReplacementOrDetachedPage() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.beginButton(1, true));
        gesture.invalidate();
        assertFalse(gesture.claimDispatch(1, true));
        assertTrue(gesture.beginButton(2, true));
        assertFalse(gesture.claimDispatch(3, true));
        assertFalse(gesture.claimDispatch(2, false));
    }

    @Test public void missingButtonPreviewLeavesNativeBackAvailable() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertFalse(gesture.beginButton(1, BackPolicy.canSlide(0, 0, 1080, 2400, false)));
        assertTrue(gesture.idle());
        assertTrue(gesture.beginClose(1));
        assertTrue(gesture.claimDispatch(1, true));
        gesture.reset();
        assertTrue(gesture.beginButton(2, BackPolicy.canSlide(0, 0, 1080, 2400, true)));
    }

    @Test public void horizontalExitRequiresUsableFrameOrVerifiedLivePage() {
        assertFalse(BackPolicy.canSlide(0, 0, 1080, 2400, false));
        assertFalse(BackPolicy.canSlide(540, 0, 1080, 2400, false));
        assertFalse(BackPolicy.canSlide(1200, 540, 1080, 2400, false));
        assertFalse(BackPolicy.canSlide(543, 1200, 1080, 2400, false));
        assertTrue(BackPolicy.canSlide(540, 1200, 1080, 2400, false));
        assertTrue(BackPolicy.canSlide(542, 1200, 1080, 2400, false));
        assertTrue(BackPolicy.canSlide(0, 0, 1080, 2400, true));
        assertTrue(BackPolicy.canSlide(1200, 540, 1080, 2400, true));
        assertFalse(BackPolicy.canSlide(540, 1200, 0, 0, true));
    }

    @Test public void previewRequiresExactHostSizeEvenAtTheSameAspectRatio() {
        assertTrue(BackPolicy.matchesHost(1080, 2200, 1080, 2200));
        assertFalse(BackPolicy.matchesHost(1080, 2200, 1080, 2199));
        assertFalse(BackPolicy.matchesHost(1080, 2200, 1080, 2400));
        assertFalse(BackPolicy.matchesHost(1080, 2200, 1079, 2200));
        assertFalse(BackPolicy.matchesHost(1080, 2200, 540, 1100));
        assertFalse(BackPolicy.matchesHost(1080, 0, 1080, 0));
        assertFalse(BackPolicy.matchesHost(0, 2200, 0, 2200));
    }

    @Test public void coversHostRejectsSmallOverlaySiblings() {
        assertTrue(BackPolicy.coversHost(1080, 2400, 1080, 2400));
        assertTrue(BackPolicy.coversHost(1080, 1680, 1080, 2400));
        assertFalse(BackPolicy.coversHost(1080, 1679, 1080, 2400));
        assertFalse(BackPolicy.coversHost(200, 40, 1080, 2400));
        assertFalse(BackPolicy.coversHost(0, 2400, 1080, 2400));
        assertFalse(BackPolicy.coversHost(1080, 2400, 0, 2400));
    }

    @Test public void consumedBackRestoresBeforeCoverRemovalOnSecondFrameOrTimeout() {
        BackPolicy.PageHandoff handoff = new BackPolicy.PageHandoff();
        assertEquals(WAIT, handoff.step(true, null, false));
        assertEquals(RESTORE, handoff.step(true, null, false));
        assertEquals(RESTORE, new BackPolicy.PageHandoff().step(true, null, true));
    }

    @Test public void delayedPopWaitsForTheSameLaidOutPageForOneMoreFrame() {
        BackPolicy.PageHandoff handoff = new BackPolicy.PageHandoff();
        Object first = new Object(), second = new Object();
        assertEquals(WAIT, handoff.step(true, null, false));
        assertEquals(WAIT, handoff.step(false, null, false));
        assertEquals(WAIT, handoff.step(false, first, false));
        assertEquals(WAIT, handoff.step(false, second, false));
        assertEquals(WAIT, handoff.step(false, null, false));
        assertEquals(WAIT, handoff.step(false, second, false));
        assertEquals(FADE, handoff.step(false, second, false));
    }

    @Test public void returningPageCanDisappearOrTimeOutBeforeItSettles() {
        BackPolicy.PageHandoff handoff = new BackPolicy.PageHandoff();
        assertEquals(WAIT, handoff.step(false, new Object(), false));
        assertEquals(WAIT, handoff.step(true, null, false));
        assertEquals(RESTORE, handoff.step(true, null, false));
        assertEquals(FADE, new BackPolicy.PageHandoff().step(false, null, true));
    }

    private static final int MIB = 1024 * 1024;

    private static void capture(BackPolicy.Previews<Integer> previews, int key, int bytes) {
        assertTrue(previews.beginCapture());
        previews.finishCapture(key, bytes);
    }

    @Test public void pendingCaptureIsPerWindowAndReleasedOnFailure() {
        BackPolicy.Previews<Integer> first = new BackPolicy.Previews<>(Integer::intValue);
        BackPolicy.Previews<Integer> second = new BackPolicy.Previews<>(Integer::intValue);
        assertTrue(first.beginCapture());
        assertFalse(first.beginCapture());
        capture(second, 7, MIB);
        first.finishCapture(1, null);
        assertNull(first.get(1));
        capture(first, 2, MIB);
        assertTrue(first.beginCapture());
        first.allocationFailed();
        assertNull(first.get(2));
        assertEquals(Integer.valueOf(MIB), second.get(7));
        capture(first, 3, 8 * MIB);
        assertEquals(Integer.valueOf(8 * MIB), first.get(3));
    }

    @Test public void cacheEvictsOldestByBytesAndRejectsOversizedFrames() {
        BackPolicy.Previews<Integer> previews = new BackPolicy.Previews<>(Integer::intValue);
        capture(previews, 1, 3 * MIB);
        capture(previews, 2, 5 * MIB);
        assertEquals(Integer.valueOf(3 * MIB), previews.get(1));
        capture(previews, 3, 8 * MIB + 1);
        assertNull(previews.get(3));
        assertNotNull(previews.get(1));
        capture(previews, 4, 4 * MIB);
        assertNull(previews.get(1));
        assertNull(previews.get(2));
        assertEquals(Integer.valueOf(4 * MIB), previews.get(4));
    }

    @Test public void cacheCapsEntriesAndAccountsForReplacement() {
        BackPolicy.Previews<Integer> previews = new BackPolicy.Previews<>(Integer::intValue);
        for (int key = 1; key <= 4; key++) capture(previews, key, MIB);
        assertNull(previews.get(1));
        assertNotNull(previews.get(2));
        capture(previews, 2, 6 * MIB);
        assertNotNull(previews.get(3));
        assertNotNull(previews.get(4));
        capture(previews, 5, MIB);
        assertNull(previews.get(3));
        assertNotNull(previews.get(4));
        assertNotNull(previews.get(2));
        assertNotNull(previews.get(5));
    }

    @Test public void completionAbsorbsRepeatedGesturesAndDispatchesExactlyOnce() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.start(7));
        assertTrue(gesture.tracking());
        assertTrue(gesture.beginClose(7));
        assertTrue(gesture.closing());
        assertFalse(gesture.tracking());
        assertFalse(gesture.start(7));
        assertFalse(gesture.beginClose(7));
        assertTrue(gesture.claimDispatch(7, true));
        assertFalse(gesture.claimDispatch(7, true));
        assertFalse(gesture.beginClose(7));
        gesture.reset();
        assertTrue(gesture.start(8));
    }

    @Test public void detachedTargetCannotTurnIntoInvocationOnlyBack() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.start(3));
        gesture.invalidate();
        assertFalse(gesture.tracking());
        assertFalse(gesture.beginClose(3));
        assertTrue(gesture.start(4));
        assertTrue(gesture.beginClose(4));
        gesture.invalidate();
        assertFalse(gesture.claimDispatch(4, true));
        assertTrue(gesture.idle());
    }

    @Test public void replacementBeforeOrDuringCompletionSuppressesNativeBack() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.start(3));
        assertFalse(gesture.beginClose(4));
        assertTrue(gesture.start(4));
        assertTrue(gesture.beginClose(4));
        assertFalse(gesture.claimDispatch(5, true));
        gesture.reset();
        assertTrue(gesture.start(5));
        assertTrue(gesture.beginClose(5));
        assertFalse(gesture.claimDispatch(5, false));
    }

    @Test public void invocationOnlyAndUnanimatedBackStillDispatch() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.beginClose(12));
        assertTrue(gesture.claimDispatch(12, true));
        gesture.reset();
        assertTrue(gesture.start(13));
        assertTrue(gesture.beginClose(13));
        assertTrue(gesture.claimDispatch(13, true));
    }

    @Test public void onlyAllowlistedNavigationPagesCanSlide() {
        String music = "com.apple.android.music.";
        assertTrue(BackPolicy.supportsPage(music + "collection2.fragment.AlbumPageFragment"));
        assertTrue(BackPolicy.supportsPage(music + "settings2.fragment.SettingsFragment"));
        assertTrue(BackPolicy.supportsPage(music + "settings2.fragment.AudioQualitySettingsFragment"));
        for (String name : new String[]{"AudioQualityOptionsSettingsFragment", "CrossfadeSettingsFragment",
                "MotionSettingsFragment", "NotificationsSettingsFragment", "SDKLinkedAppsSettingsFragment",
                "ListPreferenceFragment", "DiagnosticsFragment", "InternalDebugSettingsFragment",
                "AccountSettingsSubscriptionFragment"}) {
            assertTrue(BackPolicy.supportsPage(music + "settings2.fragment." + name));
        }
        for (String name : new String[]{"DolbyAtmosSettingsFragment", "KaraokeSettingsFragment",
                "UserDebugSettingsFragment"}) {
            assertTrue(BackPolicy.supportsPage(music + "settings.fragment." + name));
        }
        for (String name : new String[]{"DownloadedMusicFragment", "RestrictionsSettingsFragment",
                "DownloadLocationSettingsFragment", "UnknownSettingsFragment"}) {
            assertFalse(BackPolicy.supportsPage(music + "settings2.fragment." + name));
        }
        assertFalse(BackPolicy.supportsPage(music + "settings.fragment.SettingsDetailWebviewFragment"));
        for (String name : new String[]{"PlaylistEditFragment", "PlaylistEditCoverFragment",
                "NewPlaylistFragment", "AddMusicPickerSheetFragment"}) {
            assertFalse(BackPolicy.supportsPage(music + "collection.mediaapi.fragment." + name));
        }
    }

    @Test public void playlistSearchConsumesBackUntilClosed() {
        String playlist = "com.apple.android.music.collection.mediaapi.fragment.PlaylistFragment";
        assertTrue(BackPolicy.supportsPage(playlist));
        assertTrue(BackPolicy.supportsPage(playlist, false));
        assertFalse(BackPolicy.supportsPage(playlist, true));
        assertTrue(BackPolicy.supportsPage(playlist, false));
    }

    @Test public void commitRevealsUndimmedPage() {
        assertEquals(51, BackPolicy.scrim(0f));
        assertEquals(26, BackPolicy.scrim(0.5f));
        assertEquals(0, BackPolicy.scrim(1f));
    }

    @Test public void onlyExpandedPortraitSheetParticipates() {
        for (int state = 1; state <= 6; state++) {
            assertEquals(state == 3, BackPolicy.previewPlayer(state, 1080, 2400));
            assertFalse(BackPolicy.previewPlayer(state, 2400, 1080));
        }
        assertFalse(BackPolicy.previewPlayer(3, 0, 0));
    }

    @Test public void playerEasesOutAndNeverCollapsesDuringPreview() {
        assertEquals(90f, BackPolicy.playerOffset(1000, 0.5f), 0.001f);
        assertEquals(120f, BackPolicy.playerOffset(1000, 1f), 0.001f);
    }

    @Test public void playerStaysAtReleasePositionUntilSheetCatchesUp() {
        float origin = 7.5f;
        int startTop = 40;
        float offset = 90.5f;
        BackPolicy.PlayerHandoff handoff = new BackPolicy.PlayerHandoff(offset, startTop);
        for (int moved : new int[]{0, 3, 25, 67, 89}) {
            float translation = origin + handoff.step(2, startTop + moved, moved);
            assertEquals(startTop + origin + offset, startTop + moved + translation, 0f);
        }
        assertEquals(0f, handoff.step(2, startTop + 90, 100), 0f);
        assertEquals(0f, handoff.step(2, startTop + 400, 120), 0f);
    }

    @Test public void playerReleasesWhenDraggedExpandedCollapsedOrHidden() {
        for (int state : new int[]{1, 3, 4, 5, -1}) {
            BackPolicy.PlayerHandoff handoff = new BackPolicy.PlayerHandoff(80f, 40);
            assertEquals(75f, handoff.step(2, 45, 16), 0f);
            assertEquals(0f, handoff.step(state, 55, 32), 0f);
            assertEquals(0f, handoff.step(2, 60, 48), 0f);
        }
    }

    @Test public void upwardReversalNeverIncreasesOrRestartsCompensation() {
        BackPolicy.PlayerHandoff handoff = new BackPolicy.PlayerHandoff(80f, 40);
        assertEquals(60f, handoff.step(2, 60, 16), 0f);
        assertEquals(60f, handoff.step(2, 60, 32), 0f);
        assertEquals(0f, handoff.step(2, 59, 48), 0f);
        assertEquals(0f, handoff.step(2, 61, 64), 0f);
    }

    @Test public void handoffAbsorbsRepeatedButtonsAndGesturesUntilCompletion() {
        BackPolicy.Gesture gesture = new BackPolicy.Gesture();
        assertTrue(gesture.beginButton(10, true));
        assertTrue(gesture.claimDispatch(10, true));
        gesture.beginHandoff();
        assertTrue(gesture.closing());
        assertFalse(gesture.idle());
        assertFalse(gesture.beginButton(11, true));
        assertFalse(gesture.beginClose(11));
        assertFalse(gesture.start(11));
        gesture.endHandoff();
        assertFalse(gesture.closing());
        assertTrue(gesture.idle());
        assertTrue(gesture.beginButton(11, true));
    }

    @Test public void playerReleasesAfterConsecutiveStallsOrTimeoutEvenWhileMoving() {
        BackPolicy.PlayerHandoff handoff = new BackPolicy.PlayerHandoff(80f, 40);
        assertEquals(80f, handoff.step(2, 40, 0), 0f);
        assertEquals(80f, handoff.step(2, 40, 16), 0f);
        assertEquals(70f, handoff.step(2, 50, 32), 0f);
        assertEquals(70f, handoff.step(2, 50, 48), 0f);
        assertEquals(70f, handoff.step(2, 50, 64), 0f);
        assertEquals(0f, handoff.step(2, 50, 80), 0f);
        handoff = new BackPolicy.PlayerHandoff(80f, 40);
        assertEquals(70f, handoff.step(2, 50, 249), 0f);
        assertEquals(0f, handoff.step(2, 51, 250), 0f);
    }
}
