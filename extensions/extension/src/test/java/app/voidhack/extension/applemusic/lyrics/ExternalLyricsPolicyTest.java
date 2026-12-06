package app.voidhack.extension.applemusic.lyrics;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ExternalLyricsPolicyTest {

    @Test
    public void effectiveOverrideModeDegradesDisabledProviderToAuto() {
        assertEquals(
                LrclibModels.OverrideMode.AUTO,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LRCLIB_AUTO, -1L, true, false));
        assertEquals(
                LrclibModels.OverrideMode.AUTO,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 42L, true, false));
        assertEquals(
                LrclibModels.OverrideMode.FORCE_LOCAL_LRC,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LOCAL_LRC, -1L, true, false));

        assertEquals(
                LrclibModels.OverrideMode.AUTO,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LOCAL_LRC, -1L, false, true));
        assertEquals(
                LrclibModels.OverrideMode.FORCE_LRCLIB_ID,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 42L, false, true));
        assertEquals(
                LrclibModels.OverrideMode.AUTO,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 0L, false, true));

        assertEquals(
                LrclibModels.OverrideMode.FORCE_OFFICIAL,
                ExternalLyricsPolicy.effectiveOverrideMode(
                        LrclibModels.OverrideMode.FORCE_OFFICIAL, -1L, true, false));
    }

    @Test
    public void lyricsButtonUnlockedWheneverAnyProviderIsEnabledExceptForceOfficial() {
        assertFalse(ExternalLyricsPolicy.shouldEnableLyricsButton(
                false, false, false, LrclibModels.OverrideMode.AUTO, -1L));
        assertTrue(ExternalLyricsPolicy.shouldEnableLyricsButton(
                true, false, false, LrclibModels.OverrideMode.AUTO, -1L));

        assertTrue(ExternalLyricsPolicy.shouldEnableLyricsButton(
                false, true, false, LrclibModels.OverrideMode.AUTO, -1L));
        assertTrue(ExternalLyricsPolicy.shouldEnableLyricsButton(
                false, false, true, LrclibModels.OverrideMode.AUTO, -1L));
        assertFalse(ExternalLyricsPolicy.shouldEnableLyricsButton(
                false, true, false, LrclibModels.OverrideMode.FORCE_OFFICIAL, -1L));
        assertTrue(ExternalLyricsPolicy.shouldEnableLyricsButton(
                true, true, false, LrclibModels.OverrideMode.FORCE_OFFICIAL, -1L));
    }

    @Test
    public void localOnlyNeverTriggersLrclibOnLoadInAnyMode() {
        for (LrclibModels.LocalLrcPriority prio : LrclibModels.LocalLrcPriority.values()) {
            for (LrclibModels.FallbackMode mode : LrclibModels.FallbackMode.values()) {
                for (LrclibModels.OverrideMode ov : LrclibModels.OverrideMode.values()) {
                    for (boolean folder : new boolean[]{false, true}) {
                        for (boolean hasOfficial : new boolean[]{false, true}) {
                            for (boolean hasCustom : new boolean[]{false, true}) {
                                ExternalLyricsPolicy.LoadDecision d = ExternalLyricsPolicy.decideOnLoad(
                                        true, false, folder, prio, mode, ov, 99L,
                                        hasOfficial, hasCustom, false, false);
                                assertFalse("LRCLIB action must never occur when LRCLIB is disabled",
                                        d.action == ExternalLyricsPolicy.LoadAction.FETCH_AUTO_LRCLIB
                                                || d.action == ExternalLyricsPolicy.LoadAction.FETCH_PINNED_LRCLIB);
                                assertFalse("Folder miss must never fall back to LRCLIB when disabled",
                                        d.fallbackToLrclibOnFolderMiss);
                                assertFalse("Loading state must never claim LRCLIB when disabled",
                                        d.markLoadingLrclib);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void localOnlyNeverTriggersLrclibOnNativeFallbackOrPrefetch() {
        for (LrclibModels.LocalLrcPriority prio : LrclibModels.LocalLrcPriority.values()) {
            for (LrclibModels.FallbackMode mode : LrclibModels.FallbackMode.values()) {
                for (LrclibModels.OverrideMode ov : LrclibModels.OverrideMode.values()) {
                    for (boolean folder : new boolean[]{false, true}) {
                        for (boolean hasSong : new boolean[]{false, true}) {
                            for (long timing : new long[]{0L, 1L, 2L}) {
                                ExternalLyricsPolicy.NativeFallbackDecision n =
                                        ExternalLyricsPolicy.decideOnNativeResult(
                                                true, false, folder, prio, mode, ov, 77L,
                                                hasSong, timing, false);
                                assertFalse(n.action == ExternalLyricsPolicy.NativeFallbackAction.FETCH_AUTO_LRCLIB);
                                assertFalse(n.continueToLrclibOnFolderMiss);
                            }
                        }

                        for (boolean hasOfficial : new boolean[]{false, true}) {
                            for (boolean hasSynced : new boolean[]{false, true}) {
                                ExternalLyricsPolicy.PrefetchDecision p =
                                        ExternalLyricsPolicy.computePrefetchPlan(
                                                true, false, false, folder, prio, mode, ov, 77L,
                                                hasOfficial, false, hasSynced);
                                if (p != null) {
                                    assertFalse("Prefetch must never query LRCLIB when disabled", p.checkLrclib);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void lrclibOnlyNeverTouchesLocalFilesOrFolder() {
        for (LrclibModels.LocalLrcPriority prio : LrclibModels.LocalLrcPriority.values()) {
            for (LrclibModels.FallbackMode mode : LrclibModels.FallbackMode.values()) {
                for (LrclibModels.OverrideMode ov : LrclibModels.OverrideMode.values()) {
                    for (boolean hasOfficial : new boolean[]{false, true}) {
                        ExternalLyricsPolicy.LoadDecision d = ExternalLyricsPolicy.decideOnLoad(
                                false, true, true, prio, mode, ov, 55L,
                                hasOfficial, false, false, false);
                        assertFalse(d.action == ExternalLyricsPolicy.LoadAction.LOAD_PER_SONG_LOCAL);
                        assertFalse(d.action == ExternalLyricsPolicy.LoadAction.FETCH_LOCAL_FOLDER);
                        assertFalse(d.markLoadingLocal);

                        ExternalLyricsPolicy.NativeFallbackDecision n =
                                ExternalLyricsPolicy.decideOnNativeResult(
                                        false, true, true, prio, mode, ov, 55L,
                                        hasOfficial, 0L, false);
                        assertFalse(n.action == ExternalLyricsPolicy.NativeFallbackAction.FETCH_LOCAL_FOLDER);

                        ExternalLyricsPolicy.PrefetchDecision p =
                                ExternalLyricsPolicy.computePrefetchPlan(
                                        false, true, false, true, prio, mode, ov, 55L,
                                        hasOfficial, false, false);
                        if (p != null) {
                            assertFalse(p.checkLocalFile);
                            assertFalse(p.checkLocalFolder);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void localOnlyMissingOfficialWithoutFolderEmitsNoneImmediately() {
        ExternalLyricsPolicy.LoadDecision d = ExternalLyricsPolicy.decideOnLoad(
                true, false, false,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, false, false, false);
        assertEquals(ExternalLyricsPolicy.LoadAction.EMIT_NONE, d.action);

        assertNull(ExternalLyricsPolicy.computePrefetchPlan(
                true, false, false, false,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, false, false));
    }

    @Test
    public void localOnlyWithFolderChecksFolderAndFallsBackToOfficial() {
        ExternalLyricsPolicy.LoadDecision prefer = ExternalLyricsPolicy.decideOnLoad(
                true, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, false, false, false);
        assertEquals(ExternalLyricsPolicy.LoadAction.FETCH_LOCAL_FOLDER, prefer.action);
        assertFalse(prefer.fallbackToLrclibOnFolderMiss);
        assertTrue(prefer.fallbackToOfficialOnMiss);

        // Missing & unsynced official -> native load first, then folder synced upgrade on unsynced official.
        ExternalLyricsPolicy.LoadDecision loadFirst = ExternalLyricsPolicy.decideOnLoad(
                true, false, true,
                LrclibModels.LocalLrcPriority.MISSING_AND_UNSYNCED,
                LrclibModels.FallbackMode.MISSING_AND_UNSYNCED,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, false, false, false);
        assertEquals(ExternalLyricsPolicy.LoadAction.NATIVE_LOAD, loadFirst.action);

        ExternalLyricsPolicy.NativeFallbackDecision upgrade = ExternalLyricsPolicy.decideOnNativeResult(
                true, false, true,
                LrclibModels.LocalLrcPriority.MISSING_AND_UNSYNCED,
                LrclibModels.FallbackMode.MISSING_AND_UNSYNCED,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, 0L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.FETCH_LOCAL_FOLDER, upgrade.action);
        assertTrue(upgrade.requireSynced);
        assertFalse(upgrade.continueToLrclibOnFolderMiss);

        // Prefetch scans folder locally with checkLrclib=false.
        ExternalLyricsPolicy.PrefetchDecision pf = ExternalLyricsPolicy.computePrefetchPlan(
                true, false, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, false, true);
        assertNotNull(pf);
        assertTrue(pf.checkLocalFolder);
        assertFalse(pf.checkLrclib);
        assertTrue(pf.fallbackToOfficialOnMiss);
    }

    @Test
    public void bothEnabledPreservesLocalFolderThenLrclibChain() {
        ExternalLyricsPolicy.LoadDecision d = ExternalLyricsPolicy.decideOnLoad(
                true, true, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, false, false, false);
        assertEquals(ExternalLyricsPolicy.LoadAction.FETCH_LOCAL_FOLDER, d.action);
        assertTrue(d.fallbackToLrclibOnFolderMiss);
        assertTrue(d.fallbackToOfficialOnMiss);

        ExternalLyricsPolicy.NativeFallbackDecision n = ExternalLyricsPolicy.decideOnNativeResult(
                true, true, true,
                LrclibModels.LocalLrcPriority.MISSING_AND_UNSYNCED,
                LrclibModels.FallbackMode.MISSING_AND_UNSYNCED,
                LrclibModels.OverrideMode.AUTO, -1L,
                true, 0L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.FETCH_LOCAL_FOLDER, n.action);
        assertTrue(n.requireSynced);
        assertTrue(n.continueToLrclibOnFolderMiss);
    }

    @Test
    public void customLyricsRespectedWhenActiveProvidersDoNotOverride() {
        assertTrue(ExternalLyricsPolicy.shouldTryCustomLyricsFirst(
                true, false, false,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, false));
        // Even though lrclibMode is PREFER_LRCLIB, LRCLIB is disabled so custom lyrics win!
        assertFalse(ExternalLyricsPolicy.shouldTryCustomLyricsFirst(
                true, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.MISSING_ONLY,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, false));
        assertTrue(ExternalLyricsPolicy.shouldTryCustomLyricsFirst(
                true, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.MISSING_ONLY,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, true));
    }

    @Test
    public void bothDisabledReturnsNativeAndNoPrefetch() {
        ExternalLyricsPolicy.LoadDecision d = ExternalLyricsPolicy.decideOnLoad(
                false, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.FORCE_LOCAL_LRC, 10L,
                false, false, false, false);
        assertEquals(ExternalLyricsPolicy.LoadAction.NATIVE_LOAD, d.action);

        ExternalLyricsPolicy.NativeFallbackDecision n = ExternalLyricsPolicy.decideOnNativeResult(
                false, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.AUTO, -1L,
                false, 0L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.KEEP_NATIVE, n.action);

        assertNull(ExternalLyricsPolicy.computePrefetchPlan(
                false, false, false, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.FORCE_LRCLIB_AUTO, -1L,
                false, false, false));

        assertFalse(ExternalLyricsPolicy.shouldKeepControlsVisible(
                false, false, LrclibModels.LyricsSource.NONE, false, false));
    }

    @Test
    public void emptyStateAndPillStringsReflectActiveProviders() {
        assertEquals("not_found_message", ExternalLyricsPolicy.resolveNotFoundMessageKey(true, true));
        assertEquals("not_found_message_lrclib_only", ExternalLyricsPolicy.resolveNotFoundMessageKey(false, true));
        assertEquals("not_found_message_local_only", ExternalLyricsPolicy.resolveNotFoundMessageKey(true, false));

        assertEquals("pill_search", ExternalLyricsPolicy.resolveEmptyPillKey(true, true));
        assertEquals("pill_search", ExternalLyricsPolicy.resolveEmptyPillKey(false, true));
        assertEquals("pill_add_local", ExternalLyricsPolicy.resolveEmptyPillKey(true, false));
    }

    @Test
    public void nativeResultDroppedWhenExternalOverrideActive() {
        ExternalLyricsPolicy.NativeFallbackDecision localOv = ExternalLyricsPolicy.decideOnNativeResult(
                true, false, false,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.MISSING_AND_UNSYNCED,
                LrclibModels.OverrideMode.FORCE_LOCAL_LRC, -1L,
                true, 2L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.DROP_STALE_NATIVE, localOv.action);

        ExternalLyricsPolicy.NativeFallbackDecision lrclibOv = ExternalLyricsPolicy.decideOnNativeResult(
                false, true, false,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.MISSING_AND_UNSYNCED,
                LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 123L,
                true, 2L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.DROP_STALE_NATIVE, lrclibOv.action);

        ExternalLyricsPolicy.NativeFallbackDecision officialOv = ExternalLyricsPolicy.decideOnNativeResult(
                true, true, true,
                LrclibModels.LocalLrcPriority.PREFER_LOCAL,
                LrclibModels.FallbackMode.PREFER_LRCLIB,
                LrclibModels.OverrideMode.FORCE_OFFICIAL, -1L,
                true, 2L, false);
        assertEquals(ExternalLyricsPolicy.NativeFallbackAction.KEEP_NATIVE, officialOv.action);
    }

    @Test
    public void overrideVisibilityAndStateFilteringIsolateProviders() {
        LrclibModels.TrackOverride pinnedLrclib = new LrclibModels.TrackOverride(
                "k1", "Song", "Artist", LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 42L, 0, 1L);
        LrclibModels.TrackOverride pinnedLrclibWithOffset = new LrclibModels.TrackOverride(
                "k2", "Song", "Artist", LrclibModels.OverrideMode.FORCE_LRCLIB_ID, 42L, 300, 1L);
        LrclibModels.TrackOverride localFile = new LrclibModels.TrackOverride(
                "k3", "Song", "Artist", LrclibModels.OverrideMode.FORCE_LOCAL_LRC, -1L, 0, 1L, "a.lrc", false);

        // Local-only APK hides pure LRCLIB pins but keeps offsets and local overrides.
        assertFalse(ExternalLyricsPolicy.isOverrideVisibleForInstalledPatches(pinnedLrclib, true, false));
        assertTrue(ExternalLyricsPolicy.isOverrideVisibleForInstalledPatches(pinnedLrclibWithOffset, true, false));
        assertTrue(ExternalLyricsPolicy.isOverrideVisibleForInstalledPatches(localFile, true, false));

        // LRCLIB-only APK hides pure Local LRC overrides but keeps LRCLIB pins.
        assertFalse(ExternalLyricsPolicy.isOverrideVisibleForInstalledPatches(localFile, false, true));
        assertTrue(ExternalLyricsPolicy.isOverrideVisibleForInstalledPatches(pinnedLrclib, false, true));

        // State filtering rejects stale disabled-provider states.
        assertFalse(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.LRCLIB_LINE, true, false));
        assertFalse(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.LOADING_LRCLIB, true, false));
        assertTrue(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.LOCAL_LINE, true, false));
        assertFalse(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.LOCAL_LINE, false, true));
        assertFalse(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.LOADING_LOCAL, false, true));
        assertTrue(ExternalLyricsPolicy.isStateFromEnabledProvider(
                LrclibModels.LyricsSource.OFFICIAL_WORD, true, false));
    }

    @Test
    public void apiClientRequestGateBlocksHttpImmediatelyWhenDisabled() {
        LrclibApiClient.setRequestGate(() -> false);
        try {
            LrclibModels.TrackQuery q = new LrclibModels.TrackQuery(
                    "k1", 1L, 1L, "Track", "Artist", "Album", 200, false, false, false);
            boolean threwExact = false;
            try {
                LrclibApiClient.getExact("Track", "Artist", "Album", 200);
            } catch (LrclibApiClient.DisabledException expected) {
                threwExact = true;
            } catch (Exception unexpected) {
                throw new AssertionError(unexpected);
            }
            assertTrue(threwExact);

            boolean threwAuto = false;
            try {
                LrclibApiClient.resolveAutoMatch(q, false, true, true, true);
            } catch (LrclibApiClient.DisabledException expected) {
                threwAuto = true;
            } catch (Exception unexpected) {
                throw new AssertionError(unexpected);
            }
            assertTrue(threwAuto);

            boolean threwSearch = false;
            try {
                LrclibApiClient.search("Track", "Artist", null, null);
            } catch (LrclibApiClient.DisabledException expected) {
                threwSearch = true;
            } catch (Exception unexpected) {
                throw new AssertionError(unexpected);
            }
            assertTrue(threwSearch);

            boolean threwId = false;
            try {
                LrclibApiClient.getById(42L);
            } catch (LrclibApiClient.DisabledException expected) {
                threwId = true;
            } catch (Exception unexpected) {
                throw new AssertionError(unexpected);
            }
            assertTrue(threwId);

            // Dynamic opt-out: gate flips false right before getResponseCode() -> still blocks before network I/O.
            final int[] checks = new int[]{0};
            LrclibApiClient.setRequestGate(() -> (++checks[0]) <= 3);
            boolean threwLate = false;
            try {
                LrclibApiClient.getById(42L);
            } catch (LrclibApiClient.DisabledException expected) {
                threwLate = true;
            } catch (Exception unexpected) {
                throw new AssertionError(unexpected);
            }
            assertTrue(threwLate);
            assertEquals(4, checks[0]);
            LrclibApiClient.cancelActiveRequest();
        } finally {
            LrclibApiClient.setRequestGate(null);
        }
    }
}
