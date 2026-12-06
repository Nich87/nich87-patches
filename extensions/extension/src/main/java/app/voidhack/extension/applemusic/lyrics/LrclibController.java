package app.voidhack.extension.applemusic.lyrics;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public final class LrclibController {
    private static final String TAG = "AppleMusicLrclib";
    private static final String LRCLIB_LYRICS_ID_PREFIX = "lrclib:";
    private static final String LOCAL_LYRICS_ID_PREFIX = "local_lrc:";
    private static final String TAG_BADGE_VIEW = "voidhack_lrclib_badge";
    private static final String TAG_PILL_VIEW = "voidhack_lrclib_pill";
    private static final long PREFETCH_DEBOUNCE_MS = 450L;

    // Capsule color presets
    private static final int BADGE_BG_GREEN = 0xEB28B84C;
    private static final int BADGE_STROKE_GREEN = 0x66C7FFD4;
    private static final int BADGE_BG_LOCAL = 0xEB0A84FF;
    private static final int BADGE_STROKE_LOCAL = 0x66A8D8FF;
    private static final int BADGE_BG_LOADING = 0x99555558;
    private static final int BADGE_STROKE_LOADING = 0x44FFFFFF;

    private static final int PILL_BG_GREEN = 0x6630D158;
    private static final int PILL_STROKE_GREEN = 0xB37DFF9B;
    private static final int PILL_BG_LOCAL = 0x660A84FF;
    private static final int PILL_STROKE_LOCAL = 0xB364D2FF;
    private static final int PILL_BG_OFFICIAL = 0x33FFFFFF;
    private static final int PILL_STROKE_OFFICIAL = 0x40FFFFFF;
    private static final int PILL_BG_SEARCH = 0x4DFA2D48;
    private static final int PILL_STROKE_SEARCH = 0x88FF7A8A;
    private static final int PILL_BG_INSTRUMENTAL = 0x4DFF9F0A;
    private static final int PILL_STROKE_INSTRUMENTAL = 0x88FFD080;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "VoidhackLrclib");
        t.setDaemon(true);
        return t;
    });

    private static volatile Context appContext;
    private static volatile WeakReference<Activity> settingsOwner = new WeakReference<>(null);
    private static volatile WeakReference<Object> activeLyricsViewModel = new WeakReference<>(null);
    private static volatile WeakReference<Object> lastMediaBrowser = new WeakReference<>(null);
    private static volatile Object lastPlaybackItem;
    private static volatile LrclibModels.TrackQuery lastTrackQuery;

    private static final Map<Object, Object> vmPlaybackItems =
            Collections.synchronizedMap(new WeakHashMap<Object, Object>());
    private static final Map<Object, AtomicLong> vmGenerations =
            Collections.synchronizedMap(new WeakHashMap<Object, AtomicLong>());
    private static final Map<Object, Long> vmAllowedNativeGen =
            Collections.synchronizedMap(new WeakHashMap<Object, Long>());
    private static final Map<Object, String> vmBypassOfficialTrack =
            Collections.synchronizedMap(new WeakHashMap<Object, String>());
    private static final Map<Object, String> vmBypassLocalFolderTrack =
            Collections.synchronizedMap(new WeakHashMap<Object, String>());
    private static final Map<Object, String> vmForceRefreshTrack =
            Collections.synchronizedMap(new WeakHashMap<Object, String>());

    private static final AtomicLong PROVIDER_EPOCH = new AtomicLong(0L);

    // Bounded LRU of resolved per-track lyrics state.
    private static final Map<String, TrackLyricsState> trackStates =
            Collections.synchronizedMap(new LinkedHashMap<String, TrackLyricsState>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, TrackLyricsState> eldest) {
                    return size() > 128;
                }
            });

    // Tracked UI views (weak references so fragments GC cleanly).
    private static final Map<View, BadgeBinding> badgeBindings = new WeakHashMap<>();
    private static final Map<Object, PillBinding> pillBindings = new WeakHashMap<>();

    private static boolean badgeRefreshScheduled = false;
    private static final Runnable BADGE_REFRESH_TASK = new Runnable() {
        @Override
        public void run() {
            badgeRefreshScheduled = false;
            refreshAllBadgesNow();
        }
    };

    private static String pendingPrefetchKey;
    private static Runnable pendingPrefetchRunnable;
    private static final java.util.Set<String> inFlightPrefetches =
            Collections.synchronizedSet(new java.util.HashSet<String>());

    static final class TrackLyricsState {
        final String trackKey;
        final LrclibModels.LyricsSource source;
        final long lrclibId;
        final boolean rateLimited;
        final String localLabel;
        final boolean localFromFolder;
        final boolean localTtml;

        TrackLyricsState(
                String trackKey,
                LrclibModels.LyricsSource source,
                long lrclibId,
                boolean rateLimited,
                String localLabel,
                boolean localFromFolder,
                boolean localTtml) {
            this.trackKey = trackKey;
            this.source = source;
            this.lrclibId = lrclibId;
            this.rateLimited = rateLimited;
            this.localLabel = localLabel == null ? "" : localLabel;
            this.localFromFolder = localFromFolder;
            this.localTtml = localTtml;
        }
    }

    private static final class BadgeBinding {
        final WeakReference<Object> fragmentRef;
        final WeakReference<View> buttonRef;
        final WeakReference<TextView> badgeRef;

        BadgeBinding(Object fragment, View button, TextView badge) {
            this.fragmentRef = new WeakReference<>(fragment);
            this.buttonRef = new WeakReference<>(button);
            this.badgeRef = new WeakReference<>(badge);
        }
    }

    private static final class PillBinding {
        final WeakReference<Object> fragmentRef;
        final WeakReference<View> rootRef;
        final WeakReference<TextView> pillRef;
        final WeakReference<View> controlsAnchorRef;
        final WeakReference<View> controlsFadeRef;
        int controlsTargetVisibility;
        int lastControlsTop = 0;
        CharSequence originalNoLyricsText;

        PillBinding(Object fragment, View root, TextView pill, View controlsAnchor, View controlsFade) {
            this.fragmentRef = new WeakReference<>(fragment);
            this.rootRef = new WeakReference<>(root);
            this.pillRef = new WeakReference<>(pill);
            this.controlsAnchorRef = new WeakReference<>(controlsAnchor);
            this.controlsFadeRef = new WeakReference<>(controlsFade);
            this.controlsTargetVisibility = controlsFade != null ? controlsFade.getVisibility() : View.VISIBLE;
        }
    }

    private LrclibController() {}

    static Context getAppContext() {
        return appContext;
    }

    public static void captureContext(Context ctx) {
        if (ctx != null && appContext == null) {
            appContext = ctx.getApplicationContext();
            LrclibApiClient.setRequestGate(() -> {
                Context current = appContext;
                return current != null && LrclibPrefs.isLrclibEnabled(current);
            });
        }
    }

    static TrackLyricsState getTrackState(String trackKey) {
        if (trackKey == null || trackKey.isEmpty()) return null;
        return trackStates.get(trackKey);
    }

    static LrclibModels.TrackQuery getCurrentTrackQuery(Object fragment) {
        Object item = fragment != null ? LrclibReflection.getPlaybackItemFromFragment(fragment) : null;
        if (item != null) {
            LrclibModels.TrackQuery q = LrclibReflection.extractTrackQuery(item);
            if (q != null) return q;
        }
        return lastTrackQuery;
    }

    // -------------------------------------------------------------------------
    // Hook 1: Lyrics availability gate (f1.i(PlaybackItem)Z)
    // -------------------------------------------------------------------------

    public static boolean hasLyrics(Object playbackItem, boolean nativeResult) {
        Context ctx = appContext;
        if (playbackItem == null) return nativeResult;
        if (!LyricsFeatures.externalLyrics()) return nativeResult;
        boolean localEnabled = ctx != null ? LrclibPrefs.isLocalLrcEnabled(ctx) : LyricsFeatures.localLyrics();
        boolean lrclibEnabled = ctx != null ? LrclibPrefs.isLrclibEnabled(ctx) : LyricsFeatures.lrclib();
        if (!localEnabled && !lrclibEnabled) {
            return nativeResult;
        }

        LrclibModels.TrackQuery query = LrclibReflection.extractTrackQuery(playbackItem);
        if (query == null) {
            return nativeResult;
        }

        scheduleBadgeRefresh();

        LrclibModels.TrackOverride ov = ctx != null ? LrclibPrefs.getOverride(ctx, query.trackKey) : null;
        return ExternalLyricsPolicy.shouldEnableLyricsButton(
                nativeResult,
                localEnabled,
                lrclibEnabled,
                ov != null ? ov.mode : LrclibModels.OverrideMode.AUTO,
                ov != null ? ov.lrclibId : -1L);
    }

    // -------------------------------------------------------------------------
    // Hook 2: PlayerLyricsViewModel.loadLyrics(PlaybackItem)V
    // -------------------------------------------------------------------------

    public static boolean onLoadLyrics(Object viewModel, Object playbackItem) {
        if (viewModel == null || playbackItem == null) return false;
        if (appContext == null) {
            captureContext(LrclibReflection.getApplicationContext(viewModel));
        }
        activeLyricsViewModel = new WeakReference<>(viewModel);
        vmPlaybackItems.put(viewModel, playbackItem);
        lastPlaybackItem = playbackItem;

        LrclibModels.TrackQuery query = LrclibReflection.extractTrackQuery(playbackItem);
        if (query == null) return false;
        lastTrackQuery = query;

        Context ctx = appContext;
        if (ctx == null) return false;

        if (!LyricsFeatures.externalLyrics()) {
            if ((LyricsFeatures.pronunciation() || LyricsFeatures.editor())
                    && !query.hasOfficialLyrics
                    && loadCustomLyrics(ctx, viewModel, playbackItem, query)) {
                return true;
            }
            return false;
        }

        long gen = nextGeneration(viewModel);
        vmAllowedNativeGen.remove(viewModel);
        boolean localEnabled = LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = LrclibPrefs.isLrclibEnabled(ctx);
        boolean anyExternalEnabled = localEnabled || lrclibEnabled;
        boolean bypassExternal = query.trackKey.equals(vmBypassOfficialTrack.remove(viewModel));
        boolean bypassLocalFolder = query.trackKey.equals(vmBypassLocalFolderTrack.remove(viewModel));
        boolean forceRefresh = query.trackKey.equals(vmForceRefreshTrack.remove(viewModel));
        LrclibModels.TrackOverride override = anyExternalEnabled ? LrclibPrefs.getOverride(ctx, query.trackKey) : null;
        LrclibModels.OverrideMode rawMode = override != null ? override.mode : LrclibModels.OverrideMode.AUTO;
        long pinnedId = override != null ? override.lrclibId : -1L;
        LrclibModels.FallbackMode globalMode = LrclibPrefs.getFallbackMode(ctx);
        boolean folderConfigured = LrclibPrefs.hasLocalFolder(ctx);
        LrclibModels.LocalLrcPriority localPriority = LrclibPrefs.getLocalLrcPriority(ctx);

        boolean useCustomLyrics = ExternalLyricsPolicy.shouldTryCustomLyricsFirst(
                localEnabled, lrclibEnabled, folderConfigured, localPriority, globalMode,
                rawMode, pinnedId, bypassExternal, bypassLocalFolder);
        if (useCustomLyrics && !query.hasOfficialLyrics
                && loadCustomLyrics(ctx, viewModel, playbackItem, query)) {
            return true;
        }

        ExternalLyricsPolicy.LoadDecision decision = ExternalLyricsPolicy.decideOnLoad(
                localEnabled, lrclibEnabled, folderConfigured, localPriority, globalMode,
                rawMode, pinnedId, query.hasOfficialLyrics, query.hasCustomLyrics,
                bypassExternal, bypassLocalFolder);

        switch (decision.action) {
            case LOAD_PER_SONG_LOCAL:
                loadPerSongLocalLrcAsync(ctx, viewModel, playbackItem, query, override, gen);
                return true;
            case FETCH_LOCAL_FOLDER:
                if (decision.markLoadingLocal) {
                    markLoadingIfUnresolved(query.trackKey, LrclibModels.LyricsSource.LOADING_LOCAL, -1L);
                }
                fetchLocalFolderThenAutoAsync(
                        ctx, viewModel, playbackItem, query, gen,
                        decision.fallbackToLrclibOnFolderMiss,
                        decision.fallbackToOfficialOnMiss);
                return true;
            case FETCH_PINNED_LRCLIB:
                markLoadingIfUnresolved(query.trackKey, LrclibModels.LyricsSource.LOADING_LRCLIB, pinnedId);
                fetchPinnedLrclibAsync(ctx, viewModel, playbackItem, query, pinnedId, gen, forceRefresh);
                return true;
            case FETCH_AUTO_LRCLIB:
                markLoadingIfUnresolved(query.trackKey, LrclibModels.LyricsSource.LOADING_LRCLIB, -1L);
                fetchAutoLrclibAsync(
                        ctx, viewModel, playbackItem, query, gen, false, null, null,
                        decision.fallbackToOfficialOnMiss, forceRefresh);
                return true;
            case EMIT_NONE:
                MAIN.post(() -> {
                    if (!isCurrentGen(viewModel, gen)) return;
                    setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
                    LrclibReflection.emitLyricsToViewModel(viewModel, null, null);
                });
                return true;
            case NATIVE_LOAD:
            default:
                vmAllowedNativeGen.put(viewModel, gen);
                if (decision.markNoneOnNative) {
                    setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
                }
                return false;
        }
    }

    // -------------------------------------------------------------------------
    // Hook 3: PlayerLyricsViewModel$f emit interception
    // -------------------------------------------------------------------------

    public static Object prepareNativeLyrics(Object viewModel, Object songInfoPtr) {
        Context ctx = appContext;
        if (ctx == null || songInfoPtr == null) return songInfoPtr;
        LrclibModels.TrackQuery query = LrclibReflection.extractTrackQuery(vmPlaybackItems.get(viewModel));
        if (query == null || LrclibReflection.getSongInfoAdamId(songInfoPtr) != effectiveAdamId(query)) {
            return songInfoPtr;
        }
        return OfficialLyricsPronunciation.prepare(ctx, query, songInfoPtr,
                LrclibReflection.getCurrentSystemLyricsLanguage(viewModel));
    }

    public static boolean onNativeLyricsResult(Object viewModel, Object songInfoPtr, Throwable error) {
        if (viewModel == null) return false;
        if (appContext == null) {
            captureContext(LrclibReflection.getApplicationContext(viewModel));
        }
        if (LyricsFeatures.externalLyrics()) {
            AtomicLong curGen = vmGenerations.get(viewModel);
            Long allowedGen = vmAllowedNativeGen.get(viewModel);
            if (curGen != null && (allowedGen == null || allowedGen.longValue() != curGen.get())) {
                // Drop stale native coroutine result superseded by a newer external/local load or provider toggle.
                return true;
            }
        }
        Object playbackItem = vmPlaybackItems.get(viewModel);
        if (playbackItem == null) playbackItem = lastPlaybackItem;
        LrclibModels.TrackQuery query = LrclibReflection.extractTrackQuery(playbackItem);
        if (query == null) return false;
        if (LyricsFeatures.externalLyrics() && songInfoPtr != null && query.adamId > 0L) {
            long resultAdamId = LrclibReflection.getSongInfoAdamId(songInfoPtr);
            if (resultAdamId > 0L && resultAdamId != query.adamId) {
                // Drop stale native result belonging to a previous track.
                return true;
            }
        }

        Context ctx = appContext;
        if (ctx != null && songInfoPtr == null
                && (LyricsFeatures.externalLyrics() || LyricsFeatures.pronunciation() || LyricsFeatures.editor())
                && loadCustomLyrics(ctx, viewModel, playbackItem, query)) {
            return true;
        }
        boolean localEnabled = ctx != null && LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = ctx != null && LrclibPrefs.isLrclibEnabled(ctx);
        if (!LyricsFeatures.externalLyrics() || ctx == null || (!localEnabled && !lrclibEnabled)) {
            recordOfficialState(query.trackKey, songInfoPtr);
            return false;
        }

        LrclibModels.TrackOverride override = LrclibPrefs.getOverride(ctx, query.trackKey);
        LrclibModels.OverrideMode rawMode = override != null ? override.mode : LrclibModels.OverrideMode.AUTO;
        long pinnedId = override != null ? override.lrclibId : -1L;
        long timing = songInfoPtr != null ? LrclibReflection.getSongInfoTiming(songInfoPtr) : 0L;
        boolean blockLrclibUpgradeForOfficialReading = songInfoPtr != null
                && LrclibPrefs.isRomanizationEnabled(ctx)
                && OfficialLyricsPronunciation.hasOfficialReading(songInfoPtr);

        ExternalLyricsPolicy.NativeFallbackDecision decision = ExternalLyricsPolicy.decideOnNativeResult(
                localEnabled,
                lrclibEnabled,
                LrclibPrefs.hasLocalFolder(ctx),
                LrclibPrefs.getLocalLrcPriority(ctx),
                LrclibPrefs.getFallbackMode(ctx),
                rawMode,
                pinnedId,
                songInfoPtr != null,
                timing,
                blockLrclibUpgradeForOfficialReading);

        if (decision.action == ExternalLyricsPolicy.NativeFallbackAction.DROP_STALE_NATIVE) {
            return true;
        }
        if (decision.action == ExternalLyricsPolicy.NativeFallbackAction.FETCH_LOCAL_FOLDER) {
            long gen = nextGeneration(viewModel);
            vmAllowedNativeGen.remove(viewModel);
            setTrackState(query.trackKey, LrclibModels.LyricsSource.LOADING_LOCAL, -1L, false);
            fetchLocalFolderOnNativeFallbackAsync(
                    ctx, viewModel, playbackItem, query, gen, decision.requireSynced,
                    songInfoPtr, error, decision.continueToLrclibOnFolderMiss);
            return true;
        }
        if (decision.action == ExternalLyricsPolicy.NativeFallbackAction.FETCH_AUTO_LRCLIB) {
            long gen = nextGeneration(viewModel);
            vmAllowedNativeGen.remove(viewModel);
            setTrackState(query.trackKey, LrclibModels.LyricsSource.LOADING_LRCLIB, -1L, false);
            fetchAutoLrclibAsync(
                    ctx, viewModel, playbackItem, query, gen, decision.requireSynced,
                    songInfoPtr, error, false, false);
            return true;
        }

        recordOfficialState(query.trackKey, songInfoPtr);
        return false;
    }

    private static boolean loadCustomLyrics(
            Context ctx, Object viewModel, Object playbackItem, LrclibModels.TrackQuery query) {
        if (!query.hasCustomLyrics) return false;
        String lyrics = LrclibReflection.getCustomLyrics(playbackItem);
        if (lyrics == null || lyrics.trim().isEmpty()) return false;

        long gen = nextGeneration(viewModel);
        EXECUTOR.execute(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            String sysLang = LrclibReflection.getCurrentSystemLyricsLanguage(viewModel);
            long adamId = effectiveAdamId(query);
            String ttml = LrclibParser.buildCustomLyricsTtml(lyrics, query.durationSec, sysLang, null);
            String lyricsId = "custom:" + adamId;
            LyricsLineEditor.Sheet sheet = LyricsLineEditor.prepare(
                    ctx, query.trackKey, query.title, query.artist, "custom", lyrics, ttml, null, false, false);
            Object songInfoPtr = LrclibReflection.parseTtmlToSongInfoPtr(
                    sheet.displayed, adamId, query.queueId, lyricsId, sysLang);
            if (songInfoPtr == null && sheet.displayed != ttml) {
                songInfoPtr = LrclibReflection.parseTtmlToSongInfoPtr(ttml, adamId, query.queueId, lyricsId, sysLang);
                sheet = sheet.withDisplay(ttml);
            }
            LyricsLineEditor.remember(songInfoPtr, sheet);
            Object result = songInfoPtr;
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                setTrackState(query.trackKey, LrclibModels.LyricsSource.OFFICIAL_STATIC, -1L, false);
                LrclibReflection.emitLyricsToViewModel(viewModel, result, null);
            });
        });
        return true;
    }

    // -------------------------------------------------------------------------
    // Hook 4: PlayerLyricsViewFragment.w2 render gate & callback
    // -------------------------------------------------------------------------

    public static boolean shouldAllowRender(Object fragment, Object songInfoPtr, boolean hasCustomLyrics) {
        if (hasCustomLyrics) return true;
        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        if (songInfoPtr == null) {
            // Allow w2(null) to reach Apple Music's native empty-lyrics branch (:cond_19),
            // which cancels R.id.message_show_lyrics_loading, hides the loading spinner,
            // clears stale lines, and shows no_lyrics_available_message.
            if (query != null) {
                TrackLyricsState state = trackStates.get(query.trackKey);
                if (state != null && (state.source == LrclibModels.LyricsSource.NONE
                        || state.source == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL)) {
                    return true;
                }
            }
            return false;
        }
        String lyricsId = LrclibReflection.getSongInfoLyricsId(songInfoPtr);
        if (!isInjectedLyricsId(lyricsId)) return false;
        if (query == null) return true;
        // Verify this injected SongInfoPtr matches the fragment's current trackKey.
        long expectedAdam = effectiveAdamId(query);
        long actualAdam = LrclibReflection.getSongInfoAdamId(songInfoPtr);
        return actualAdam == expectedAdam;
    }

    private static boolean isInjectedLyricsId(String lyricsId) {
        return lyricsId != null
                && (lyricsId.startsWith(LRCLIB_LYRICS_ID_PREFIX) || lyricsId.startsWith(LOCAL_LYRICS_ID_PREFIX));
    }

    static Object getMediaBrowser(Object fragment) {
        Object browser = LrclibReflection.getMediaBrowser(fragment);
        if (browser != null) {
            lastMediaBrowser = new WeakReference<>(browser);
            return browser;
        }
        return lastMediaBrowser.get();
    }

    public static void onLyricsRendered(Object fragment, Object songInfoPtr) {
        if (fragment == null) return;
        LyricsLineEditor.bind(fragment, songInfoPtr);
        LyricsScrollSync.onLyricsRendered(fragment, songInfoPtr);
        Object mb = LrclibReflection.getMediaBrowser(fragment);
        if (mb != null) lastMediaBrowser = new WeakReference<>(mb);
        Activity act = LrclibReflection.getActivity(fragment);
        if (act != null) captureContext(act);
        Object vm = LrclibReflection.getLyricsViewModelFromFragment(fragment);
        if (vm != null) activeLyricsViewModel = new WeakReference<>(vm);

        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        if (query != null && songInfoPtr != null) {
            String lyricsId = LrclibReflection.getSongInfoLyricsId(songInfoPtr);
            if (!isInjectedLyricsId(lyricsId)) {
                recordOfficialState(query.trackKey, songInfoPtr);
            }
        }
        if (LyricsFeatures.externalLyrics()) {
            MAIN.post(() -> {
                refreshPillForFragment(fragment);
                refreshAllBadgesNow();
            });
        }
    }

    public static boolean onEditTimedLyric(Object fragment, View anchor, Object nativeLine, Runnable share) {
        return LyricsLineEditor.onTimedLineHeld(fragment, anchor, nativeLine, share);
    }

    public static boolean onEditStaticLyric(Object fragment, View anchor, int displayedLyricLine) {
        return LyricsLineEditor.onStaticLineHeld(fragment, anchor, displayedLyricLine);
    }

    // -------------------------------------------------------------------------
    // Hook 5: PlayerLyricsViewFragment offline check (q2()Z)
    // -------------------------------------------------------------------------

    public static boolean hasOfflineCachedLyrics(Object fragment, boolean nativeResult) {
        if (nativeResult) return true;
        Context ctx = appContext;
        if (ctx == null || !LrclibPrefs.isAnyExternalEnabled(ctx)) return false;
        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        if (query == null) return false;
        return LrclibPrefs.hasOfflineLyricsForTrack(ctx, query.trackKey, buildAutoCacheKey(query, false))
                || LrclibPrefs.hasOfflineLyricsForTrack(ctx, query.trackKey, buildAutoCacheKey(query, true));
    }

    // -------------------------------------------------------------------------
    // Hook 6: Base player fragment onViewCreated (player_lyrics badge + pill)
    // -------------------------------------------------------------------------

    public static void onPlayerViewCreated(Object fragment, View rootView) {
        if (fragment == null || rootView == null) return;
        if (LrclibReflection.isPreviewFragment(fragment)) return;
        captureContext(rootView.getContext());

        rootView.post(() -> {
            try {
                attachLyricsButtonFeatures(fragment, rootView);
                if (fragment.getClass().getName().endsWith("PlayerLyricsViewFragment")) {
                    attachLyricsPill(fragment, rootView);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed attaching LRCLIB player UI", t);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Hook 7: PlayerLyricsViewFragment controls fade/visibility synchronization
    // -------------------------------------------------------------------------

    public static boolean shouldBlockControlsVisibilityChange(Object fragment, int visibility) {
        if (fragment == null || visibility == View.VISIBLE) return false;
        if (LrclibReflection.isPreviewFragment(fragment)) return false;
        if (!fragment.getClass().getName().endsWith("PlayerLyricsViewFragment")) return false;
        Context ctx = appContext;
        if (ctx == null) return false;
        boolean localEnabled = LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = LrclibPrefs.isLrclibEnabled(ctx);
        if (!localEnabled && !lrclibEnabled) return false;
        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        if (query == null) return false;
        TrackLyricsState state = trackStates.get(query.trackKey);
        return ExternalLyricsPolicy.shouldKeepControlsVisible(
                localEnabled,
                lrclibEnabled,
                state != null ? state.source : null,
                query.hasOfficialLyrics,
                query.hasCustomLyrics);
    }

    public static Animator wrapControlsAnimator(Object fragment, int visibility, Animator original) {
        PillBinding binding = pillBindings.get(fragment);
        if (binding == null) return original;
        TextView pill = binding.pillRef.get();
        if (pill == null || pill.getVisibility() == View.GONE) return original;

        float targetAlpha = (visibility == View.VISIBLE) ? 1.0f : 0.0f;
        ObjectAnimator pillAnim = ObjectAnimator.ofFloat(pill, View.ALPHA, targetAlpha);
        if (original == null) {
            return pillAnim;
        }
        AnimatorSet combined = new AnimatorSet();
        combined.playTogether(original, pillAnim);
        return combined;
    }

    public static void onControlsAnimationStart(Object fragment, int visibility) {
        PillBinding binding = pillBindings.get(fragment);
        if (binding == null) return;
        binding.controlsTargetVisibility = visibility;
        TextView pill = binding.pillRef.get();
        if (pill == null) return;

        Context ctx = pill.getContext();
        if (!LrclibPrefs.isAnyExternalEnabled(ctx) || !LrclibPrefs.isShowLyricsPill(ctx)) {
            pill.setVisibility(View.GONE);
            return;
        }
        if (visibility == View.VISIBLE && pill.getVisibility() != View.GONE) {
            if (pill.getVisibility() != View.VISIBLE) {
                View controlsFade = binding.controlsFadeRef.get();
                pill.setAlpha(controlsFade != null ? controlsFade.getAlpha() : 0.0f);
            }
            pill.setVisibility(View.VISIBLE);
        }
    }

    public static void onControlsAnimationEnd(Object fragment, int visibility, boolean cancelled) {
        if (cancelled) return;
        PillBinding binding = pillBindings.get(fragment);
        if (binding == null) return;
        binding.controlsTargetVisibility = visibility;
        TextView pill = binding.pillRef.get();
        if (pill == null) return;

        Context ctx = pill.getContext();
        if (!LrclibPrefs.isAnyExternalEnabled(ctx) || !LrclibPrefs.isShowLyricsPill(ctx)) {
            pill.setVisibility(View.GONE);
            return;
        }
        if (pill.getVisibility() == View.GONE) return;
        if (visibility == View.VISIBLE) {
            pill.setVisibility(View.VISIBLE);
            pill.setAlpha(1.0f);
        } else {
            pill.setVisibility(View.INVISIBLE);
            pill.setAlpha(0.0f);
        }
    }

    // -------------------------------------------------------------------------
    // Hook 8: Settings integration
    // -------------------------------------------------------------------------

    public static void attachSettings(Object fragment) {
        Activity act = LrclibReflection.getActivity(fragment);
        if (act != null) {
            captureContext(act);
            settingsOwner = new WeakReference<>(act);
        }
    }

    public static List<?> withSettings(List<?> items) {
        Activity act = settingsOwner.get();
        if (act == null || act.isFinishing()) return items;
        boolean hasLrclib = LyricsFeatures.lrclib();
        boolean hasLocal = LyricsFeatures.localLyrics();
        boolean hasPron = LyricsFeatures.pronunciation();
        boolean hasEditor = LyricsFeatures.editor();
        boolean hasBlur = LyricsFeatures.blur() && LyricsBlur.isSupported();
        boolean hasSizeSlider = LyricsFeatures.landscapeLyricSize();
        if (!hasLrclib && !hasLocal && !hasPron && !hasEditor && !hasBlur && !hasSizeSlider) return items;
        captureContext(act);
        try {
            int enabledCount = (hasLrclib ? 1 : 0) + (hasLocal ? 1 : 0) + (hasPron ? 1 : 0) + (hasEditor ? 1 : 0);
            String categoryKey;
            String entryKey;
            if (hasBlur || hasSizeSlider || enabledCount > 1) {
                categoryKey = "settings_category_lyrics";
                entryKey = "settings_entry_lyrics";
            } else if (hasLrclib) {
                categoryKey = "settings_category";
                entryKey = "settings_entry";
            } else if (hasLocal) {
                categoryKey = "settings_category_local";
                entryKey = "settings_entry_local";
            } else if (hasPron) {
                categoryKey = "settings_category_pronunciation";
                entryKey = "settings_entry_pronunciation";
            } else {
                categoryKey = "settings_category_editor";
                entryKey = "settings_entry_editor";
            }
            final WeakReference<Activity> ref = settingsOwner;
            Object category = LrclibReflection.createSettingsCategory(
                    LrclibStrings.text(act, categoryKey),
                    LrclibStrings.text(act, entryKey),
                    () -> {
                        Activity current = ref.get();
                        if (current != null && !current.isFinishing()) {
                            LrclibUi.openSettings(current);
                        }
                    }
            );
            List<Object> result = new ArrayList<>(items);
            result.add(Math.min(1, result.size()), category);
            return result;
        } catch (Throwable t) {
            Log.w(TAG, "Could not add lyrics settings category", t);
            return items;
        }
    }

    // -------------------------------------------------------------------------
    // User actions triggered from LrclibUi
    // -------------------------------------------------------------------------

    static void reloadCurrentTrack(Context ctx, Object fragment, boolean forceNetworkRefresh) {
        Object vm = fragment != null ? LrclibReflection.getLyricsViewModelFromFragment(fragment) : null;
        if (vm == null) vm = activeLyricsViewModel.get();
        Object item = fragment != null ? LrclibReflection.getPlaybackItemFromFragment(fragment) : null;
        if (item == null && vm != null) item = vmPlaybackItems.get(vm);
        if (item == null) item = lastPlaybackItem;

        LrclibModels.TrackQuery query = LrclibReflection.extractTrackQuery(item);
        if (query != null && forceNetworkRefresh && ctx != null) {
            if (LrclibPrefs.isLrclibEnabled(ctx)) {
                LrclibPrefs.deleteTrackCache(ctx, buildAutoCacheKey(query, false));
                LrclibPrefs.deleteTrackCache(ctx, buildAutoCacheKey(query, true));
                if (vm != null) {
                    vmForceRefreshTrack.put(vm, query.trackKey);
                }
            }
            if (LrclibPrefs.isLocalLrcEnabled(ctx)) {
                LocalLrcFolder.invalidateCache();
            }
            trackStates.remove(query.trackKey);
        }
        if (vm != null && item != null) {
            LrclibReflection.callLoadLyrics(vm, item);
        }
        refreshAllUi();
    }

    static void clearResolvedStates() {
        PROVIDER_EPOCH.incrementAndGet();
        trackStates.clear();
        refreshAllUi();
    }

    static void onLocalFolderChanged(Context ctx) {
        LocalLrcFolder.invalidateCache();
        onProviderSettingChanged(ctx);
    }

    static void onProviderSettingChanged(Context ctx) {
        PROVIDER_EPOCH.incrementAndGet();
        if (ctx != null && !LrclibPrefs.isLrclibEnabled(ctx)) {
            LrclibApiClient.cancelActiveRequest();
        }
        MAIN.post(() -> {
            if (pendingPrefetchRunnable != null) {
                MAIN.removeCallbacks(pendingPrefetchRunnable);
                pendingPrefetchRunnable = null;
                pendingPrefetchKey = null;
            }
            trackStates.clear();
            if (ctx != null) {
                reloadCurrentTrack(ctx, null, false);
            } else {
                refreshAllUi();
            }
        });
    }

    static boolean applyLocalLrcFile(
            Context ctx,
            Object fragment,
            LrclibModels.TrackQuery query,
            String fileName,
            String rawText,
            boolean forceUnsynced) {
        if (ctx == null || query == null || rawText == null || rawText.trim().isEmpty()) return false;
        if (!LocalLrcStore.saveTrackLrc(ctx, query.trackKey, rawText)) {
            return false;
        }
        LrclibModels.TrackOverride existing = LrclibPrefs.getOverride(ctx, query.trackKey);
        int offset = existing != null ? existing.offsetMs : 0;
        String safeName = (fileName == null || fileName.trim().isEmpty()) ? "lyrics.lrc" : fileName.trim();
        LrclibModels.TrackOverride updated = new LrclibModels.TrackOverride(
                query.trackKey,
                query.title,
                query.artist,
                LrclibModels.OverrideMode.FORCE_LOCAL_LRC,
                -1L,
                offset,
                System.currentTimeMillis(),
                safeName,
                forceUnsynced
        );
        LrclibPrefs.saveOverride(ctx, updated);
        trackStates.remove(query.trackKey);
        reloadCurrentTrack(ctx, fragment, false);
        return true;
    }

    static void applyPinnedRecord(
            Context ctx,
            Object fragment,
            LrclibModels.TrackQuery query,
            LrclibModels.LyricsRecord record) {
        if (ctx == null || query == null || record == null) return;
        LrclibPrefs.writeRecordByIdCache(ctx, record, true);
        LrclibModels.TrackOverride existing = LrclibPrefs.getOverride(ctx, query.trackKey);
        int offset = existing != null ? existing.offsetMs : 0;
        LrclibModels.TrackOverride updated = new LrclibModels.TrackOverride(
                query.trackKey,
                query.title,
                query.artist,
                LrclibModels.OverrideMode.FORCE_LRCLIB_ID,
                record.id,
                offset,
                System.currentTimeMillis()
        );
        LrclibPrefs.saveOverride(ctx, updated);
        trackStates.remove(query.trackKey);
        reloadCurrentTrack(ctx, fragment, false);
    }

    static void updateOverrideMode(
            Context ctx,
            Object fragment,
            LrclibModels.TrackQuery query,
            LrclibModels.OverrideMode mode) {
        if (ctx == null || query == null) return;
        LrclibModels.TrackOverride existing = LrclibPrefs.getOverride(ctx, query.trackKey);
        int offset = existing != null ? existing.offsetMs : 0;
        long pinnedId = (mode == LrclibModels.OverrideMode.FORCE_LRCLIB_ID && existing != null) ? existing.lrclibId : -1L;
        LrclibModels.TrackOverride updated = new LrclibModels.TrackOverride(
                query.trackKey,
                query.title,
                query.artist,
                mode,
                pinnedId,
                offset,
                System.currentTimeMillis()
        );
        LrclibPrefs.saveOverride(ctx, updated);
        trackStates.remove(query.trackKey);
        reloadCurrentTrack(ctx, fragment, false);
    }

    static void updateSongOffset(
            Context ctx,
            Object fragment,
            LrclibModels.TrackQuery query,
            int newOffsetMs) {
        if (ctx == null || query == null) return;
        int clamped = LrclibPrefs.clampOffset(newOffsetMs);
        LrclibModels.TrackOverride existing = LrclibPrefs.getOverride(ctx, query.trackKey);
        LrclibModels.OverrideMode mode = existing != null ? existing.mode : LrclibModels.OverrideMode.AUTO;
        long pinnedId = existing != null ? existing.lrclibId : -1L;
        String localFile = existing != null ? existing.localFileName : "";
        boolean localUnsynced = existing != null && existing.localForceUnsynced;
        LrclibModels.TrackOverride updated = new LrclibModels.TrackOverride(
                query.trackKey,
                query.title,
                query.artist,
                mode,
                pinnedId,
                clamped,
                System.currentTimeMillis(),
                localFile,
                localUnsynced
        );
        LrclibPrefs.saveOverride(ctx, updated);
        reloadCurrentTrack(ctx, fragment, false);
    }

    static void refreshAllUi() {
        MAIN.post(() -> {
            refreshAllBadgesNow();
            for (Object frag : new ArrayList<>(pillBindings.keySet())) {
                refreshPillForFragment(frag);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Async Local LRC loading & TTML injection
    // -------------------------------------------------------------------------

    private static void loadPerSongLocalLrcAsync(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final LrclibModels.TrackOverride override,
            final long gen) {
        EXECUTOR.execute(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            String rawText = LocalLrcStore.readTrackLrc(ctx, query.trackKey);
            String label = (override != null && !override.localFileName.isEmpty())
                    ? override.localFileName : "lyrics.lrc";
            boolean forceUnsynced = override != null && override.localForceUnsynced;
            if (rawText != null && deliverLocalLrc(
                    ctx, viewModel, query, gen, rawText, label, false, forceUnsynced)) {
                return;
            }
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
                LrclibReflection.emitLyricsToViewModel(viewModel, null, null);
            });
        });
    }

    private static void fetchLocalFolderThenAutoAsync(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long gen,
            final boolean fallbackToLrclibOnMiss,
            final boolean fallbackToOfficialOnMiss) {
        EXECUTOR.execute(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            LocalLrcFolder.FolderMatch match = LocalLrcFolder.findBestMatch(ctx, query, false);
            if (!isCurrentGen(viewModel, gen)) return;
            if (match != null && deliverLocalLrc(
                    ctx, viewModel, query, gen, match.rawText, match.displayName, true, false)) {
                return;
            }

            // No match in local LRC folder -> follow policy-approved fallback chain.
            if (fallbackToLrclibOnMiss) {
                MAIN.post(() -> {
                    if (isCurrentGen(viewModel, gen)) {
                        markLoadingIfUnresolved(query.trackKey, LrclibModels.LyricsSource.LOADING_LRCLIB, -1L);
                    }
                });
                fetchAutoLrclibSyncOnExecutor(
                        ctx, viewModel, playbackItem, query, gen, false, null, null,
                        fallbackToOfficialOnMiss, false);
                return;
            }
            if (fallbackToOfficialOnMiss) {
                MAIN.post(() -> {
                    if (!isCurrentGen(viewModel, gen)) return;
                    if (!query.hasOfficialLyrics && query.hasCustomLyrics
                            && loadCustomLyrics(ctx, viewModel, playbackItem, query)) {
                        return;
                    }
                    vmBypassLocalFolderTrack.put(viewModel, query.trackKey);
                    LrclibReflection.callLoadLyrics(viewModel, playbackItem);
                });
                return;
            }
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
                LrclibReflection.emitLyricsToViewModel(viewModel, null, null);
            });
        });
    }

    private static void fetchLocalFolderOnNativeFallbackAsync(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long gen,
            final boolean requireSynced,
            final Object fallbackOfficialPtr,
            final Throwable fallbackError,
            final boolean continueToLrclibOnMiss) {
        EXECUTOR.execute(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            LocalLrcFolder.FolderMatch match = LocalLrcFolder.findBestMatch(ctx, query, requireSynced);
            if (!isCurrentGen(viewModel, gen)) return;
            if (match != null && deliverLocalLrc(
                    ctx, viewModel, query, gen, match.rawText, match.displayName, true, false)) {
                return;
            }
            if (continueToLrclibOnMiss) {
                MAIN.post(() -> {
                    if (isCurrentGen(viewModel, gen)) {
                        setTrackState(query.trackKey, LrclibModels.LyricsSource.LOADING_LRCLIB, -1L, false);
                    }
                });
                fetchAutoLrclibSyncOnExecutor(
                        ctx, viewModel, playbackItem, query, gen, requireSynced,
                        fallbackOfficialPtr, fallbackError, false, false);
                return;
            }
            if (fallbackOfficialPtr != null) {
                MAIN.post(() -> {
                    if (!isCurrentGen(viewModel, gen)) return;
                    recordOfficialState(query.trackKey, fallbackOfficialPtr);
                    LrclibReflection.emitLyricsToViewModel(viewModel, fallbackOfficialPtr, null);
                });
                return;
            }
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
                LrclibReflection.emitLyricsToViewModel(viewModel, null, fallbackError);
            });
        });
    }

    private static boolean deliverLocalLrc(
            final Context ctx,
            final Object viewModel,
            final LrclibModels.TrackQuery query,
            final long gen,
            final String rawText,
            final String displayName,
            final boolean fromFolder,
            final boolean forceUnsynced) {
        boolean allowWord = LrclibPrefs.isWordSyncEnabled(ctx);
        int offsetMs = computeEffectiveOffsetMs(ctx, query.trackKey);
        String sysLang = LrclibReflection.getCurrentSystemLyricsLanguage(viewModel);

        LrclibParser.PreparedRecord prepared = LocalLrcParser.prepare(
                displayName, rawText, query.durationSec, allowWord, forceUnsynced);
        if (!prepared.sourceType.isLocal()) {
            return false;
        }

        long adamId = effectiveAdamId(query);
        String safeName = (displayName == null || displayName.isEmpty()) ? "lyrics.lrc" : displayName;
        String lyricsId = LOCAL_LYRICS_ID_PREFIX + (fromFolder ? "folder:" : "song:") + safeName;
        String documentKey = LyricsEdits.documentKey(
                query.trackKey, lyricsId + ":" + prepared.sourceType, rawText);
        Map<Integer, LyricsEditTtml.Edit> edits = LyricsEdits.load(ctx, documentKey);
        boolean hasDocEdit = LyricsEdits.loadDocument(ctx, documentKey) != null;
        boolean generateInParser = prepared.localTtml == null && LrclibPrefs.isRomanizationEnabled(ctx)
                && !hasDocEdit && !LyricsLineEditor.hasTextEdits(edits);

        LrclibParser.TtmlResult built = LrclibParser.renderPrepared(
                prepared, offsetMs, sysLang, generateInParser ? LrclibRomanizer::create : null);
        if (built.ttml == null) return false;

        Object imported = null;
        if (prepared.localTtml != null) {
            imported = LrclibReflection.parseTtmlToSongInfoPtr(
                    built.baseTtml, adamId, query.queueId, lyricsId, sysLang);
            if (imported == null) return false;
        }
        boolean hasReading = imported != null && OfficialLyricsPronunciation.hasOfficialReading(imported);
        LyricsLineEditor.Sheet sheet = LyricsLineEditor.prepare(
                ctx, query.trackKey, query.title, query.artist, documentKey, edits,
                built.baseTtml, generateInParser ? built.ttml : null,
                built.hasWordTiming, hasReading);
        Object parsed = imported;
        if (parsed == null || !sheet.displayed.equals(built.baseTtml)) {
            parsed = LrclibReflection.parseTtmlToSongInfoPtr(
                    sheet.displayed, adamId, query.queueId, lyricsId, sysLang);
        }
        if ((parsed == null || (hasReading && !OfficialLyricsPronunciation.hasOfficialReading(parsed)))
                && !sheet.displayed.equals(built.baseTtml)) {
            parsed = imported != null ? imported : LrclibReflection.parseTtmlToSongInfoPtr(
                    built.baseTtml, adamId, query.queueId, lyricsId, sysLang);
            sheet = sheet.withDisplay(built.baseTtml);
        }
        if (parsed == null) {
            Log.w(TAG, "Native TTMLParser rejected local lyrics: " + safeName);
            return false;
        }
        final Object songInfoPtr = parsed;
        LyricsLineEditor.remember(songInfoPtr, sheet);
        LrclibModels.LyricsSource resolvedSource = built.sourceType;
        if (resolvedSource == LrclibModels.LyricsSource.LOCAL_PLAIN
                && LrclibReflection.getSongInfoTiming(songInfoPtr) == 1L) {
            resolvedSource = LrclibModels.LyricsSource.LOCAL_LINE;
        }
        final LrclibModels.LyricsSource finalSource = resolvedSource;
        MAIN.post(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            setTrackState(query.trackKey, finalSource, -1L, false, safeName, fromFolder, prepared.localTtml != null);
            LrclibReflection.emitLyricsToViewModel(viewModel, songInfoPtr, null);
        });
        return true;
    }

    // -------------------------------------------------------------------------
    // Async LRCLIB fetching & TTML injection
    // -------------------------------------------------------------------------

    private static void fetchPinnedLrclibAsync(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long lrclibId,
            final long gen,
            final boolean forceRefresh) {
        EXECUTOR.execute(() -> {
            if (!isCurrentGen(viewModel, gen) || !LrclibPrefs.isLrclibEnabled(ctx)) return;
            LrclibModels.LyricsRecord cachedRecord = LrclibPrefs.readRecordById(ctx, lrclibId);
            LrclibModels.LyricsRecord record = forceRefresh ? null : cachedRecord;
            boolean rateLimited = false;
            if (record == null) {
                try {
                    record = LrclibApiClient.getById(lrclibId);
                    if (record != null) {
                        LrclibPrefs.writeRecordByIdCache(ctx, record, true);
                    }
                } catch (LrclibApiClient.DisabledException e) {
                    return;
                } catch (LrclibApiClient.RateLimitException e) {
                    rateLimited = true;
                    Log.w(TAG, "LRCLIB rate limited for id=" + lrclibId);
                    if (forceRefresh && cachedRecord != null) {
                        record = cachedRecord;
                        rateLimited = false;
                    }
                } catch (IOException e) {
                    Log.w(TAG, "LRCLIB fetch by id failed: " + lrclibId, e);
                    if (forceRefresh && cachedRecord != null) {
                        record = cachedRecord;
                    }
                }
            }
            if (!isCurrentGen(viewModel, gen) || !LrclibPrefs.isLrclibEnabled(ctx)) return;
            deliverLrclibRecord(ctx, viewModel, playbackItem, query, gen, record, null, null, false, rateLimited);
        });
    }

    private static void fetchAutoLrclibAsync(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long gen,
            final boolean requireSynced,
            final Object fallbackOfficialPtr,
            final Throwable fallbackError,
            final boolean fallbackToOfficialLoadOnMiss,
            final boolean forceRefresh) {
        EXECUTOR.execute(() -> fetchAutoLrclibSyncOnExecutor(
                ctx, viewModel, playbackItem, query, gen, requireSynced,
                fallbackOfficialPtr, fallbackError, fallbackToOfficialLoadOnMiss, forceRefresh));
    }

    private static void fetchAutoLrclibSyncOnExecutor(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long gen,
            final boolean requireSynced,
            final Object fallbackOfficialPtr,
            final Throwable fallbackError,
            final boolean fallbackToOfficialLoadOnMiss,
            final boolean forceRefresh) {
        if (!isCurrentGen(viewModel, gen) || !LrclibPrefs.isLrclibEnabled(ctx)) return;
        String cacheKey = buildAutoCacheKey(query, requireSynced);
        LrclibModels.LyricsRecord record = null;
        boolean fromCache = false;
        boolean rateLimited = false;

        if (!forceRefresh) {
            LrclibPrefs.CacheLookup cached = LrclibPrefs.readTrackCache(ctx, cacheKey);
            if (cached.found) {
                fromCache = true;
                record = cached.hit ? cached.record : null;
            }
        }

        if (!fromCache) {
            try {
                record = LrclibApiClient.resolveAutoMatch(
                        query,
                        requireSynced,
                        LrclibPrefs.isWordSyncEnabled(ctx),
                        LrclibPrefs.isAllowPlainEnabled(ctx),
                        LrclibPrefs.isSearchFallbackEnabled(ctx)
                );
                if (!LrclibPrefs.isLrclibEnabled(ctx)) return;
                LrclibPrefs.writeTrackCache(ctx, cacheKey, record);
            } catch (LrclibApiClient.DisabledException e) {
                return;
            } catch (LrclibApiClient.RateLimitException e) {
                rateLimited = true;
                Log.w(TAG, "LRCLIB rate limited for " + query.title);
            } catch (IOException e) {
                Log.w(TAG, "LRCLIB auto-match network error for " + query.title, e);
            }
        }

        if (!isCurrentGen(viewModel, gen) || !LrclibPrefs.isLrclibEnabled(ctx)) return;
        deliverLrclibRecord(
                ctx, viewModel, playbackItem, query, gen, record,
                fallbackOfficialPtr, fallbackError, fallbackToOfficialLoadOnMiss, rateLimited
        );
    }

    private static void deliverLrclibRecord(
            final Context ctx,
            final Object viewModel,
            final Object playbackItem,
            final LrclibModels.TrackQuery query,
            final long gen,
            final LrclibModels.LyricsRecord record,
            final Object fallbackOfficialPtr,
            final Throwable fallbackError,
            final boolean fallbackToOfficialLoadOnMiss,
            final boolean rateLimited) {
        boolean allowWord = LrclibPrefs.isWordSyncEnabled(ctx);
        boolean allowPlain = LrclibPrefs.isAllowPlainEnabled(ctx);
        int offsetMs = computeEffectiveOffsetMs(ctx, query.trackKey);
        String sysLang = LrclibReflection.getCurrentSystemLyricsLanguage(viewModel);

        LrclibParser.PreparedRecord prepared = LrclibParser.prepareRecord(
                record, query.durationSec, allowWord, allowPlain);

        // If we required synced lyrics to upgrade official static lyrics, ignore non-synced LRCLIB results.
        boolean rejectedPlainUpgrade = fallbackOfficialPtr != null
                && prepared.sourceType != LrclibModels.LyricsSource.LRCLIB_WORD
                && prepared.sourceType != LrclibModels.LyricsSource.LRCLIB_LINE;

        if (!rejectedPlainUpgrade
                && prepared.sourceType == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL
                && record != null) {
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                setTrackState(query.trackKey, LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL, record.id, false);
                LrclibReflection.emitLyricsToViewModel(viewModel, null, null);
            });
            return;
        }

        if (!rejectedPlainUpgrade && prepared.parsed != null && record != null) {
            long adamId = effectiveAdamId(query);
            String lyricsId = LRCLIB_LYRICS_ID_PREFIX + record.id;
            String sourceLyrics = record.lyricsfile + "\u0000" + record.syncedLyrics + "\u0000" + record.plainLyrics;
            String documentKey = LyricsEdits.documentKey(query.trackKey, lyricsId + ":" + prepared.sourceType, sourceLyrics);
            Map<Integer, LyricsEditTtml.Edit> edits = LyricsEdits.load(ctx, documentKey);
            boolean hasDocEdit = LyricsEdits.loadDocument(ctx, documentKey) != null;
            boolean generateInParser = LrclibPrefs.isRomanizationEnabled(ctx)
                    && !hasDocEdit && !LyricsLineEditor.hasTextEdits(edits);
            LrclibParser.TtmlResult built = LrclibParser.renderPrepared(
                    prepared, offsetMs, sysLang, generateInParser ? LrclibRomanizer::create : null);
            if (built.ttml != null) {
                LyricsLineEditor.Sheet sheet = LyricsLineEditor.prepare(
                        ctx, query.trackKey, query.title, query.artist, documentKey, edits,
                        built.baseTtml, generateInParser ? built.ttml : null,
                        built.sourceType == LrclibModels.LyricsSource.LRCLIB_WORD, false);
                Object parsed = LrclibReflection.parseTtmlToSongInfoPtr(
                        sheet.displayed, adamId, query.queueId, lyricsId, sysLang);
                if (parsed == null && !sheet.displayed.equals(built.baseTtml)) {
                    parsed = LrclibReflection.parseTtmlToSongInfoPtr(
                            built.baseTtml, adamId, query.queueId, lyricsId, sysLang);
                    sheet = sheet.withDisplay(built.baseTtml);
                }
                final Object songInfoPtr = parsed;
                if (songInfoPtr != null) {
                    LyricsLineEditor.remember(songInfoPtr, sheet);
                    final LrclibModels.LyricsSource finalSource = built.sourceType;
                    MAIN.post(() -> {
                        if (!isCurrentGen(viewModel, gen)) return;
                        setTrackState(query.trackKey, finalSource, record.id, false);
                        LrclibReflection.emitLyricsToViewModel(viewModel, songInfoPtr, null);
                    });
                    return;
                }
                Log.w(TAG, "Native TTMLParser rejected generated TTML for LRCLIB #" + record.id);
            }
        }

        // LRCLIB miss or parse failure -> handle graceful fallback.
        if (fallbackOfficialPtr != null) {
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                recordOfficialState(query.trackKey, fallbackOfficialPtr);
                LrclibReflection.emitLyricsToViewModel(viewModel, fallbackOfficialPtr, null);
            });
            return;
        }

        if (fallbackToOfficialLoadOnMiss && (query.hasOfficialLyrics || query.hasCustomLyrics)) {
            MAIN.post(() -> {
                if (!isCurrentGen(viewModel, gen)) return;
                vmBypassOfficialTrack.put(viewModel, query.trackKey);
                LrclibReflection.callLoadLyrics(viewModel, playbackItem);
            });
            return;
        }

        MAIN.post(() -> {
            if (!isCurrentGen(viewModel, gen)) return;
            setTrackState(query.trackKey, LrclibModels.LyricsSource.NONE, -1L, rateLimited);
            LrclibReflection.emitLyricsToViewModel(viewModel, null, fallbackError);
        });
    }

    private static void recordOfficialState(String trackKey, Object songInfoPtr) {
        if (songInfoPtr == null) {
            setTrackState(trackKey, LrclibModels.LyricsSource.NONE, -1L, false);
            return;
        }
        long timing = LrclibReflection.getSongInfoTiming(songInfoPtr);
        LrclibModels.LyricsSource src;
        if (timing == 2L) src = LrclibModels.LyricsSource.OFFICIAL_WORD;
        else if (timing == 1L) src = LrclibModels.LyricsSource.OFFICIAL_LINE;
        else src = LrclibModels.LyricsSource.OFFICIAL_STATIC;
        setTrackState(trackKey, src, -1L, false);
    }

    private static void markLoadingIfUnresolved(
            String trackKey, LrclibModels.LyricsSource loadingSource, long lrclibId) {
        TrackLyricsState existing = trackStates.get(trackKey);
        if (existing == null || !existing.source.hasUsableExternalLyrics()) {
            setTrackState(trackKey, loadingSource, lrclibId, false);
        }
    }

    private static void setTrackState(String trackKey, LrclibModels.LyricsSource source, long lrclibId, boolean rateLimited) {
        setTrackState(trackKey, source, lrclibId, rateLimited, "", false, false);
    }

    private static void setTrackState(
            String trackKey,
            LrclibModels.LyricsSource source,
            long lrclibId,
            boolean rateLimited,
            String localLabel,
            boolean localFromFolder,
            boolean localTtml) {
        if (trackKey == null || trackKey.isEmpty()) return;
        trackStates.put(trackKey, new TrackLyricsState(
                trackKey, source, lrclibId, rateLimited, localLabel, localFromFolder, localTtml));
        refreshAllUi();
    }

    private static long effectiveAdamId(LrclibModels.TrackQuery query) {
        if (query.adamId > 0L) return query.adamId;
        long hash = (query.trackKey.hashCode() & 0x7FFFFFFFL);
        return hash == 0L ? 1L : hash;
    }

    static int computeEffectiveOffsetMs(Context ctx, String trackKey) {
        int def = LrclibPrefs.getDefaultOffsetMs(ctx);
        LrclibModels.TrackOverride ov = LrclibPrefs.getOverride(ctx, trackKey);
        int song = ov != null ? ov.offsetMs : 0;
        return LrclibPrefs.clampOffset(def + song);
    }

    private static String buildAutoCacheKey(LrclibModels.TrackQuery query, boolean requireSynced) {
        return (requireSynced ? "sync|" : "any|")
                + query.trackKey + "|"
                + LrclibMatcher.normalize(query.title) + "|"
                + LrclibMatcher.normalize(query.artist) + "|"
                + query.durationSec;
    }

    private static long nextGeneration(Object viewModel) {
        AtomicLong counter = vmGenerations.get(viewModel);
        if (counter == null) {
            synchronized (vmGenerations) {
                counter = vmGenerations.get(viewModel);
                if (counter == null) {
                    counter = new AtomicLong(0L);
                    vmGenerations.put(viewModel, counter);
                }
            }
        }
        return counter.incrementAndGet();
    }

    private static boolean isCurrentGen(Object viewModel, long gen) {
        AtomicLong counter = vmGenerations.get(viewModel);
        return counter == null || counter.get() == gen;
    }

    // -------------------------------------------------------------------------
    // UI attachment: LRC corner badge on player_lyrics + frosted pill in lyrics view
    // -------------------------------------------------------------------------

    private static void attachLyricsButtonFeatures(final Object fragment, final View rootView) {
        Context ctx = rootView.getContext();
        int btnId = LrclibStrings.id(ctx, "id", "player_lyrics");
        if (btnId == 0) return;
        final View lyricsButton = rootView.findViewById(btnId);
        if (lyricsButton == null) return;

        // Long-press on player_lyrics opens the Lyrics Source & Override sheet from any player page.
        lyricsButton.setLongClickable(true);
        lyricsButton.setOnLongClickListener(v -> {
            if (!LrclibPrefs.isAnyExternalEnabled(v.getContext())) {
                return false;
            }
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            Activity act = LrclibReflection.getActivity(fragment);
            if (act != null && !act.isFinishing()) {
                LrclibUi.openSourceSheet(act, fragment);
                return true;
            }
            return false;
        });

        ViewParent parent = lyricsButton.getParent();
        if (!(parent instanceof ViewGroup)) return;
        final ViewGroup container = (ViewGroup) parent;

        TextView badge = container.findViewWithTag(TAG_BADGE_VIEW);
        if (badge == null) {
            badge = createButtonBadgeView(ctx);
            container.addView(badge, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            final TextView finalBadge = badge;
            View.OnLayoutChangeListener positioner = (v, l, t, r, b, ol, ot, or2, ob) ->
                    positionButtonBadge(lyricsButton, finalBadge);
            lyricsButton.addOnLayoutChangeListener(positioner);
            badge.addOnLayoutChangeListener(positioner);
        }

        badgeBindings.put(lyricsButton, new BadgeBinding(fragment, lyricsButton, badge));
        positionButtonBadge(lyricsButton, badge);
        refreshBadge(badgeBindings.get(lyricsButton));
    }

    private static TextView createButtonBadgeView(Context ctx) {
        TextView tv = new TextView(ctx);
        tv.setTag(TAG_BADGE_VIEW);
        tv.setText(LrclibStrings.text(ctx, "badge_short"));
        tv.setTextSize(8.5f);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(loadSemiboldFont(ctx));
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(false);
        tv.setFocusable(false);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int padH = dp(ctx, 4);
        int padV = dp(ctx, 1.5f);
        tv.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = makeButtonBadgeBackground(ctx, BADGE_BG_LOADING, BADGE_STROKE_LOADING);
        tv.setBackground(bg);
        tv.setElevation(dp(ctx, 2));
        tv.setVisibility(View.GONE);
        return tv;
    }

    private static GradientDrawable makeButtonBadgeBackground(Context ctx, int bgColor, int strokeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(ctx, 6));
        bg.setStroke(Math.max(1, dp(ctx, 0.75f)), strokeColor);
        return bg;
    }

    private static void positionButtonBadge(View button, TextView badge) {
        if (button == null || badge == null || button.getWidth() == 0 || badge.getWidth() == 0) return;
        Context ctx = button.getContext();
        float x = button.getRight() - badge.getWidth() - dp(ctx, 4);
        float y = button.getTop() + dp(ctx, 6);
        badge.setX(x);
        badge.setY(y);
    }

    private static void attachLyricsPill(final Object fragment, final View rootView) {
        if (!(rootView instanceof ViewGroup)) return;
        final ViewGroup container = (ViewGroup) rootView;
        Context ctx = container.getContext();
        int controlsId = LrclibStrings.id(ctx, "id", "controls");
        final View controlsAnchor = controlsId != 0 ? container.findViewById(controlsId) : null;
        final View controlsFade = resolveControlsFadeTarget(container, controlsAnchor);
        int footerId = LrclibStrings.id(ctx, "id", "voidhack_split_lyrics_footer");
        FrameLayout footer = footerId == 0 ? null : container.findViewById(footerId);

        TextView pill = container.findViewWithTag(TAG_PILL_VIEW);
        if (pill == null) {
            pill = createLyricsPillView(ctx);
            int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;
            if (footer != null) {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER);
                lp.topMargin = dp(ctx, 4);
                lp.bottomMargin = dp(ctx, 8);
                footer.addView(pill, lp);
            } else {
                container.addView(pill, new ViewGroup.LayoutParams(wrap, wrap));
            }
        }

        final PillBinding binding = new PillBinding(fragment, rootView, pill, controlsAnchor, controlsFade);
        int noLyricsId = LrclibStrings.id(ctx, "id", "no_lyrics_available_message");
        if (noLyricsId != 0) {
            View msg = rootView.findViewById(noLyricsId);
            if (msg instanceof TextView) {
                binding.originalNoLyricsText = ((TextView) msg).getText();
            }
        }
        pillBindings.put(fragment, binding);

        pill.setOnClickListener(v -> {
            Activity act = LrclibReflection.getActivity(fragment);
            if (act != null && !act.isFinishing()) {
                LrclibUi.openSourceSheet(act, fragment);
            }
        });

        if (footer == null) {
            final TextView finalPill = pill;
            View.OnLayoutChangeListener layoutListener = (v, l, t, r, b, ol, ot, or2, ob) ->
                    positionLyricsPill(container, controlsAnchor, finalPill, binding);
            container.addOnLayoutChangeListener(layoutListener);
            if (controlsAnchor != null) controlsAnchor.addOnLayoutChangeListener(layoutListener);
            pill.addOnLayoutChangeListener(layoutListener);
            positionLyricsPill(container, controlsAnchor, pill, binding);
        }
        refreshPillForFragment(fragment);
    }

    private static View resolveControlsFadeTarget(ViewGroup container, View controlsAnchor) {
        Context ctx = container.getContext();
        int playerControlsId = LrclibStrings.id(ctx, "id", "player_controls");
        if (playerControlsId != 0) {
            if (controlsAnchor != null) {
                View nested = controlsAnchor.findViewById(playerControlsId);
                if (nested != null) return nested;
            }
            View inContainer = container.findViewById(playerControlsId);
            if (inContainer != null) return inContainer;
        }
        if (controlsAnchor instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) controlsAnchor;
            if (group.getChildCount() > 0) {
                return group.getChildAt(0);
            }
        }
        return controlsAnchor;
    }

    private static TextView createLyricsPillView(Context ctx) {
        TextView tv = new TextView(ctx);
        tv.setTag(TAG_PILL_VIEW);
        tv.setTextSize(12f);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(loadSemiboldFont(ctx));
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setFocusable(true);
        int padH = dp(ctx, 12);
        int padV = dp(ctx, 6);
        tv.setPadding(padH, padV, padH, padV);
        tv.setBackground(makePillBackground(ctx, PILL_BG_OFFICIAL, PILL_STROKE_OFFICIAL));
        tv.setVisibility(View.GONE);
        return tv;
    }

    private static GradientDrawable makePillBackground(Context ctx, int fillColor, int strokeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillColor);
        bg.setStroke(Math.max(1, dp(ctx, 0.75f)), strokeColor);
        bg.setCornerRadius(dp(ctx, 16));
        return bg;
    }

    private static void positionLyricsPill(ViewGroup container, View controls, TextView pill, PillBinding binding) {
        if (container == null || pill == null || container.getWidth() == 0 || pill.getWidth() == 0) return;
        Context ctx = container.getContext();
        int controlsTop = binding.lastControlsTop;
        if (controls != null && controls.getTop() > 0 && controls.getHeight() > 0) {
            controlsTop = controls.getTop();
            binding.lastControlsTop = controlsTop;
        }
        if (controlsTop <= 0) {
            controlsTop = Math.round(container.getHeight() * 0.70f);
        }
        int marginBottom = dp(ctx, 10);
        int dimenId = LrclibStrings.id(ctx, "dimen", "lyrics_vocal_attenuation_margin_bottom");
        if (dimenId != 0) {
            try {
                marginBottom = Math.max(dp(ctx, 8), ctx.getResources().getDimensionPixelSize(dimenId));
            } catch (RuntimeException ignored) {
            }
        }
        float x = (container.getWidth() - pill.getWidth()) / 2f;
        float y = controlsTop - pill.getHeight() - marginBottom;
        pill.setX(Math.max(dp(ctx, 12), x));
        pill.setY(Math.max(dp(ctx, 64), y));
    }

    private static void scheduleBadgeRefresh() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!badgeRefreshScheduled) {
                badgeRefreshScheduled = true;
                MAIN.post(BADGE_REFRESH_TASK);
            }
        } else {
            MAIN.post(() -> {
                if (!badgeRefreshScheduled) {
                    badgeRefreshScheduled = true;
                    MAIN.post(BADGE_REFRESH_TASK);
                }
            });
        }
    }

    private static void refreshAllBadgesNow() {
        Iterator<Map.Entry<View, BadgeBinding>> it = badgeBindings.entrySet().iterator();
        while (it.hasNext()) {
            BadgeBinding binding = it.next().getValue();
            if (binding == null || binding.buttonRef.get() == null || binding.badgeRef.get() == null) {
                it.remove();
                continue;
            }
            refreshBadge(binding);
        }
    }

    private static void refreshBadge(BadgeBinding binding) {
        if (binding == null) return;
        View button = binding.buttonRef.get();
        TextView badge = binding.badgeRef.get();
        Object fragment = binding.fragmentRef.get();
        if (button == null || badge == null) return;

        Context ctx = button.getContext();
        boolean localEnabled = LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = LrclibPrefs.isLrclibEnabled(ctx);
        if ((!localEnabled && !lrclibEnabled) || button.getVisibility() != View.VISIBLE) {
            badge.setVisibility(View.GONE);
            return;
        }

        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        if (query == null) {
            badge.setVisibility(View.GONE);
            return;
        }

        // Automatically start background local/LRCLIB check for eligible tracks even before opening lyrics.
        maybeSchedulePrefetch(ctx, query);

        if (!LrclibPrefs.isShowButtonBadge(ctx)) {
            badge.setVisibility(View.GONE);
            return;
        }

        TrackLyricsState state = trackStates.get(query.trackKey);
        if (localEnabled && state != null && state.source.isLocal()) {
            badge.setText(LrclibStrings.text(ctx, state.localTtml ? "badge_ttml_short" : "badge_short"));
            badge.setBackground(makeButtonBadgeBackground(ctx, BADGE_BG_LOCAL, BADGE_STROKE_LOCAL));
            badge.setVisibility(View.VISIBLE);
            badge.setAlpha(Math.max(0.65f, button.getAlpha()));
            positionButtonBadge(button, badge);
            return;
        }
        if (lrclibEnabled && state != null && state.source.hasUsableLrclibLyrics()) {
            badge.setText(LrclibStrings.text(ctx, "badge_short"));
            badge.setBackground(makeButtonBadgeBackground(ctx, BADGE_BG_GREEN, BADGE_STROKE_GREEN));
            badge.setVisibility(View.VISIBLE);
            badge.setAlpha(Math.max(0.65f, button.getAlpha()));
            positionButtonBadge(button, badge);
            return;
        }

        boolean loading = (state != null
                && state.source.isLoading()
                && ExternalLyricsPolicy.isStateFromEnabledProvider(state.source, localEnabled, lrclibEnabled))
                || inFlightPrefetches.contains(prefetchFlightKey(PROVIDER_EPOCH.get(), query.trackKey))
                || (query.trackKey.equals(pendingPrefetchKey) && pendingPrefetchRunnable != null);
        if (loading) {
            badge.setText(LrclibStrings.text(ctx, "badge_short"));
            badge.setBackground(makeButtonBadgeBackground(ctx, BADGE_BG_LOADING, BADGE_STROKE_LOADING));
            badge.setVisibility(View.VISIBLE);
            badge.setAlpha(Math.max(0.45f, button.getAlpha() * 0.85f));
            positionButtonBadge(button, badge);
            return;
        }

        badge.setVisibility(View.GONE);
    }

    private static ExternalLyricsPolicy.PrefetchDecision computePrefetchPlan(
            Context ctx, LrclibModels.TrackQuery query) {
        if (ctx == null || query == null) return null;
        boolean localEnabled = LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = LrclibPrefs.isLrclibEnabled(ctx);
        if (!localEnabled && !lrclibEnabled) return null;

        LrclibModels.TrackOverride ov = LrclibPrefs.getOverride(ctx, query.trackKey);
        return ExternalLyricsPolicy.computePrefetchPlan(
                localEnabled,
                lrclibEnabled,
                query.title.isEmpty(),
                LrclibPrefs.hasLocalFolder(ctx),
                LrclibPrefs.getLocalLrcPriority(ctx),
                LrclibPrefs.getFallbackMode(ctx),
                ov != null ? ov.mode : LrclibModels.OverrideMode.AUTO,
                ov != null ? ov.lrclibId : -1L,
                query.hasOfficialLyrics,
                query.hasCustomLyrics,
                query.hasTimeSyncedLyrics);
    }

    private static String prefetchFlightKey(long epoch, String trackKey) {
        return epoch + ":" + trackKey;
    }

    private static void maybeSchedulePrefetch(final Context ctx, final LrclibModels.TrackQuery query) {
        final ExternalLyricsPolicy.PrefetchDecision plan = computePrefetchPlan(ctx, query);
        if (plan == null) return;

        final long epoch = PROVIDER_EPOCH.get();
        final String flightKey = prefetchFlightKey(epoch, query.trackKey);
        TrackLyricsState existing = trackStates.get(query.trackKey);
        if (existing != null && existing.source != LrclibModels.LyricsSource.UNKNOWN) {
            return;
        }
        if (inFlightPrefetches.contains(flightKey)) {
            return;
        }
        if (query.trackKey.equals(pendingPrefetchKey) && pendingPrefetchRunnable != null) {
            return;
        }

        if (pendingPrefetchRunnable != null) {
            MAIN.removeCallbacks(pendingPrefetchRunnable);
        }
        pendingPrefetchKey = query.trackKey;
        pendingPrefetchRunnable = new Runnable() {
            @Override
            public void run() {
                pendingPrefetchRunnable = null;
                if (PROVIDER_EPOCH.get() != epoch) return;
                TrackLyricsState cur = trackStates.get(query.trackKey);
                if (cur != null && cur.source != LrclibModels.LyricsSource.UNKNOWN) return;
                if (!inFlightPrefetches.add(flightKey)) return;
                refreshAllBadgesNow();
                runPrefetchAsync(ctx.getApplicationContext(), query, plan, epoch, flightKey);
            }
        };
        MAIN.postDelayed(pendingPrefetchRunnable, PREFETCH_DEBOUNCE_MS);
    }

    private static void runPrefetchAsync(
            final Context ctx,
            final LrclibModels.TrackQuery query,
            final ExternalLyricsPolicy.PrefetchDecision plan,
            final long epoch,
            final String flightKey) {
        EXECUTOR.execute(() -> {
            try {
                if (PROVIDER_EPOCH.get() != epoch) return;
                // Skip if lyrics view already resolved this track while waiting in the executor queue.
                TrackLyricsState cur = trackStates.get(query.trackKey);
                if (cur != null
                        && cur.source != LrclibModels.LyricsSource.UNKNOWN
                        && !cur.source.isLoading()) {
                    return;
                }

                if (plan.checkLocalFile && LrclibPrefs.isLocalLrcEnabled(ctx)) {
                    LrclibModels.TrackOverride ov = LrclibPrefs.getOverride(ctx, query.trackKey);
                    String raw = LocalLrcStore.readTrackLrc(ctx, query.trackKey);
                    if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLocalLrcEnabled(ctx)) return;
                    boolean forceUnsynced = ov != null && ov.localForceUnsynced;
                    String label = (ov != null && !ov.localFileName.isEmpty()) ? ov.localFileName : "lyrics.lrc";
                    LrclibParser.PreparedRecord prep = LocalLrcParser.prepare(
                            label, raw, query.durationSec, LrclibPrefs.isWordSyncEnabled(ctx), forceUnsynced);
                    final LrclibModels.LyricsSource resolvedSource = prep.sourceType.isLocal()
                            ? prep.sourceType : LrclibModels.LyricsSource.NONE;
                    final String resolvedLabel = prep.sourceType.isLocal() ? label : "";
                    MAIN.post(() -> {
                        if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLocalLrcEnabled(ctx)) return;
                        TrackLyricsState latest = trackStates.get(query.trackKey);
                        if (latest == null
                                || latest.source == LrclibModels.LyricsSource.UNKNOWN
                                || latest.source.isLoading()) {
                            setTrackState(query.trackKey, resolvedSource, -1L, false, resolvedLabel, false, prep.localTtml != null);
                        } else {
                            refreshAllUi();
                        }
                    });
                    return;
                }

                if (plan.checkLocalFolder && LrclibPrefs.isLocalLrcEnabled(ctx)) {
                    LocalLrcFolder.FolderMatch match = LocalLrcFolder.findBestMatch(ctx, query, plan.requireSyncedLocal);
                    if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLocalLrcEnabled(ctx)) return;
                    if (match != null) {
                        LrclibParser.PreparedRecord prep = LocalLrcParser.prepare(
                                match.displayName, match.rawText, query.durationSec, LrclibPrefs.isWordSyncEnabled(ctx), false);
                        if (prep.sourceType.isLocal()) {
                            final LrclibModels.LyricsSource resolvedSource = prep.sourceType;
                            final String resolvedLabel = match.displayName;
                            MAIN.post(() -> {
                                if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLocalLrcEnabled(ctx)) return;
                                TrackLyricsState latest = trackStates.get(query.trackKey);
                                if (latest == null
                                        || latest.source == LrclibModels.LyricsSource.UNKNOWN
                                        || latest.source.isLoading()) {
                                    setTrackState(query.trackKey, resolvedSource, -1L, false, resolvedLabel, true, prep.localTtml != null);
                                } else {
                                    refreshAllUi();
                                }
                            });
                            return;
                        }
                    }
                    if (!plan.checkLrclib) {
                        final LrclibModels.LyricsSource fallbackSource = (plan.fallbackToOfficialOnMiss
                                && (query.hasOfficialLyrics || query.hasCustomLyrics))
                                ? (query.hasTimeSyncedLyrics
                                        ? LrclibModels.LyricsSource.OFFICIAL_LINE
                                        : LrclibModels.LyricsSource.OFFICIAL_STATIC)
                                : LrclibModels.LyricsSource.NONE;
                        MAIN.post(() -> {
                            if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLocalLrcEnabled(ctx)) return;
                            TrackLyricsState latest = trackStates.get(query.trackKey);
                            if (latest == null
                                    || latest.source == LrclibModels.LyricsSource.UNKNOWN
                                    || latest.source.isLoading()) {
                                setTrackState(query.trackKey, fallbackSource, -1L, false);
                            } else {
                                refreshAllUi();
                            }
                        });
                        return;
                    }
                }

                if (PROVIDER_EPOCH.get() != epoch || !plan.checkLrclib || !LrclibPrefs.isLrclibEnabled(ctx)) return;

                LrclibModels.LyricsRecord record = null;
                boolean rateLimited = false;
                if (plan.pinnedId > 0L) {
                    record = LrclibPrefs.readRecordById(ctx, plan.pinnedId);
                    if (record == null) {
                        try {
                            record = LrclibApiClient.getById(plan.pinnedId);
                            if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLrclibEnabled(ctx)) return;
                            if (record != null) {
                                LrclibPrefs.writeRecordByIdCache(ctx, record, true);
                            }
                        } catch (LrclibApiClient.DisabledException e) {
                            return;
                        } catch (LrclibApiClient.RateLimitException e) {
                            rateLimited = true;
                        } catch (IOException e) {
                            Log.w(TAG, "LRCLIB prefetch by id failed: " + plan.pinnedId, e);
                        }
                    }
                } else {
                    String cacheKey = buildAutoCacheKey(query, plan.requireSyncedLrclib);
                    LrclibPrefs.CacheLookup cached = LrclibPrefs.readTrackCache(ctx, cacheKey);
                    if (cached.found) {
                        record = cached.hit ? cached.record : null;
                    } else {
                        try {
                            record = LrclibApiClient.resolveAutoMatch(
                                    query,
                                    plan.requireSyncedLrclib,
                                    LrclibPrefs.isWordSyncEnabled(ctx),
                                    LrclibPrefs.isAllowPlainEnabled(ctx),
                                    LrclibPrefs.isSearchFallbackEnabled(ctx)
                            );
                            if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLrclibEnabled(ctx)) return;
                            LrclibPrefs.writeTrackCache(ctx, cacheKey, record);
                        } catch (LrclibApiClient.DisabledException e) {
                            return;
                        } catch (LrclibApiClient.RateLimitException e) {
                            rateLimited = true;
                        } catch (IOException e) {
                            Log.w(TAG, "LRCLIB prefetch network error for " + query.title, e);
                        }
                    }
                }

                if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLrclibEnabled(ctx)) return;

                boolean allowWord = LrclibPrefs.isWordSyncEnabled(ctx);
                boolean allowPlain = LrclibPrefs.isAllowPlainEnabled(ctx);
                LrclibParser.TtmlResult built = LrclibParser.buildTtml(
                        record, query.durationSec, allowWord, allowPlain, 0, null
                );
                if (plan.requireSyncedLrclib
                        && built.sourceType != LrclibModels.LyricsSource.LRCLIB_WORD
                        && built.sourceType != LrclibModels.LyricsSource.LRCLIB_LINE) {
                    built = LrclibParser.TtmlResult.none();
                }

                final LrclibModels.LyricsSource resolvedSource;
                final long resolvedId;
                if (built.sourceType.hasUsableLrclibLyrics() && record != null) {
                    resolvedSource = built.sourceType;
                    resolvedId = record.id;
                } else if (built.sourceType == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL && record != null) {
                    resolvedSource = LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL;
                    resolvedId = record.id;
                } else if (plan.fallbackToOfficialOnMiss && (query.hasOfficialLyrics || query.hasCustomLyrics)) {
                    resolvedSource = query.hasTimeSyncedLyrics
                            ? LrclibModels.LyricsSource.OFFICIAL_LINE
                            : LrclibModels.LyricsSource.OFFICIAL_STATIC;
                    resolvedId = -1L;
                } else {
                    resolvedSource = LrclibModels.LyricsSource.NONE;
                    resolvedId = -1L;
                }

                final boolean finalRateLimited = rateLimited;
                MAIN.post(() -> {
                    if (PROVIDER_EPOCH.get() != epoch || !LrclibPrefs.isLrclibEnabled(ctx)) return;
                    TrackLyricsState latest = trackStates.get(query.trackKey);
                    if (latest == null
                            || latest.source == LrclibModels.LyricsSource.UNKNOWN
                            || latest.source.isLoading()) {
                        setTrackState(query.trackKey, resolvedSource, resolvedId, finalRateLimited);
                    } else {
                        refreshAllUi();
                    }
                });
            } finally {
                inFlightPrefetches.remove(flightKey);
                MAIN.post(LrclibController::refreshAllBadgesNow);
            }
        });
    }

    private static void refreshPillForFragment(Object fragment) {
        PillBinding binding = pillBindings.get(fragment);
        if (binding == null) return;
        TextView pill = binding.pillRef.get();
        View root = binding.rootRef.get();
        if (pill == null || root == null) return;

        Context ctx = pill.getContext();
        boolean localEnabled = LrclibPrefs.isLocalLrcEnabled(ctx);
        boolean lrclibEnabled = LrclibPrefs.isLrclibEnabled(ctx);
        boolean anyExternalEnabled = localEnabled || lrclibEnabled;
        LrclibModels.TrackQuery query = getCurrentTrackQuery(fragment);
        TrackLyricsState state = query != null ? trackStates.get(query.trackKey) : null;
        if (state != null && !ExternalLyricsPolicy.isStateFromEnabledProvider(
                state.source, localEnabled, lrclibEnabled)) {
            state = null;
        }
        LrclibModels.LyricsSource src = state != null ? state.source : LrclibModels.LyricsSource.UNKNOWN;

        // Synchronize loading spinner and empty-state message with lyrics resolution state
        // so the spinner never keeps spinning after resolution finishes with no match or instrumental.
        int loadingId = LrclibStrings.id(ctx, "id", "loading_progress");
        View loadingView = loadingId != 0 ? root.findViewById(loadingId) : null;
        int noLyricsId = LrclibStrings.id(ctx, "id", "no_lyrics_available_message");
        View noLyricsView = noLyricsId != 0 ? root.findViewById(noLyricsId) : null;

        if (anyExternalEnabled && (src == LrclibModels.LyricsSource.NONE || src == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL)) {
            LrclibReflection.cancelShowLyricsLoadingMessage(fragment, ctx);
            LrclibReflection.cancelControlsFadeTimer(fragment, ctx);
            if (loadingView != null) {
                loadingView.setVisibility(View.GONE);
            }
            View controlsForRestore = binding.controlsFadeRef.get();
            boolean hasControlsForRestore = controlsForRestore != null;
            if (LyricsPillVisibilityPolicy.shouldRestoreControls(
                    hasControlsForRestore,
                    hasControlsForRestore ? controlsForRestore.getVisibility() : View.VISIBLE,
                    hasControlsForRestore ? controlsForRestore.getAlpha() : 1.0f,
                    binding.controlsTargetVisibility)) {
                LrclibReflection.showPlayerControls(fragment);
            }
            if (noLyricsView instanceof TextView) {
                TextView msgTv = (TextView) noLyricsView;
                LrclibModels.TrackOverride ov = query != null ? LrclibPrefs.getOverride(ctx, query.trackKey) : null;
                boolean forcedOfficial = ov != null && ov.mode == LrclibModels.OverrideMode.FORCE_OFFICIAL;
                if (lrclibEnabled && src == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL) {
                    msgTv.setText(LrclibStrings.text(ctx, "instrumental_message"));
                } else if (lrclibEnabled && state != null && state.rateLimited) {
                    msgTv.setText(LrclibStrings.text(ctx, "rate_limited"));
                } else if (forcedOfficial && binding.originalNoLyricsText != null) {
                    msgTv.setText(binding.originalNoLyricsText);
                } else {
                    msgTv.setText(LrclibStrings.text(
                            ctx, ExternalLyricsPolicy.resolveNotFoundMessageKey(localEnabled, lrclibEnabled)));
                }
                msgTv.setVisibility(View.VISIBLE);
                msgTv.setClickable(true);
                msgTv.setOnClickListener(v -> {
                    Activity act = LrclibReflection.getActivity(fragment);
                    if (act != null && !act.isFinishing()) {
                        LrclibUi.openSourceSheet(act, fragment);
                    }
                });
            }
        } else if (src.isLrclib() || src.isOfficial() || src.isLocal()) {
            LrclibReflection.cancelShowLyricsLoadingMessage(fragment, ctx);
            if (loadingView != null) {
                loadingView.setVisibility(View.GONE);
            }
            if (noLyricsView instanceof TextView) {
                TextView msgTv = (TextView) noLyricsView;
                if (binding.originalNoLyricsText != null) {
                    msgTv.setText(binding.originalNoLyricsText);
                }
                msgTv.setOnClickListener(null);
                msgTv.setClickable(false);
                msgTv.setVisibility(View.GONE);
            }
        } else if (src.isLoading()) {
            if (noLyricsView instanceof TextView) {
                noLyricsView.setVisibility(View.GONE);
            }
        } else if (noLyricsView instanceof TextView && binding.originalNoLyricsText != null) {
            TextView msgTv = (TextView) noLyricsView;
            msgTv.setText(binding.originalNoLyricsText);
            msgTv.setOnClickListener(null);
            msgTv.setClickable(false);
        }

        if (!anyExternalEnabled || !LrclibPrefs.isShowLyricsPill(ctx) || query == null) {
            pill.setVisibility(View.GONE);
            return;
        }

        String label;
        int pillBg;
        int pillStroke;
        if (src == LrclibModels.LyricsSource.LOADING_LOCAL) {
            label = LrclibStrings.text(ctx, "pill_loading_local");
            pillBg = PILL_BG_OFFICIAL;
            pillStroke = PILL_STROKE_OFFICIAL;
        } else if (src == LrclibModels.LyricsSource.LOADING_LRCLIB) {
            label = LrclibStrings.text(ctx, "pill_loading");
            pillBg = PILL_BG_OFFICIAL;
            pillStroke = PILL_STROKE_OFFICIAL;
        } else if (src.isLocal()) {
            label = LrclibStrings.text(ctx, "pill_local");
            pillBg = PILL_BG_LOCAL;
            pillStroke = PILL_STROKE_LOCAL;
        } else if (src.hasUsableLrclibLyrics()) {
            label = LrclibStrings.text(ctx, "pill_lrclib");
            pillBg = PILL_BG_GREEN;
            pillStroke = PILL_STROKE_GREEN;
        } else if (src == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL) {
            label = LrclibStrings.text(ctx, "pill_lrclib");
            pillBg = PILL_BG_INSTRUMENTAL;
            pillStroke = PILL_STROKE_INSTRUMENTAL;
        } else if (src.isOfficial()) {
            label = LrclibStrings.text(ctx, "pill_official");
            pillBg = PILL_BG_OFFICIAL;
            pillStroke = PILL_STROKE_OFFICIAL;
        } else if (src == LrclibModels.LyricsSource.NONE) {
            label = LrclibStrings.text(ctx, ExternalLyricsPolicy.resolveEmptyPillKey(localEnabled, lrclibEnabled));
            pillBg = PILL_BG_SEARCH;
            pillStroke = PILL_STROKE_SEARCH;
        } else {
            // Unknown yet (e.g. fragment just created before first load finishes)
            boolean hasOff = query.hasOfficialLyrics || query.hasCustomLyrics;
            if (hasOff) {
                label = LrclibStrings.text(ctx, "pill_official");
                pillBg = PILL_BG_OFFICIAL;
                pillStroke = PILL_STROKE_OFFICIAL;
            } else if (lrclibEnabled) {
                label = LrclibStrings.text(ctx, "pill_loading");
                pillBg = PILL_BG_OFFICIAL;
                pillStroke = PILL_STROKE_OFFICIAL;
            } else if (localEnabled && LrclibPrefs.hasLocalFolder(ctx)) {
                label = LrclibStrings.text(ctx, "pill_loading_local");
                pillBg = PILL_BG_OFFICIAL;
                pillStroke = PILL_STROKE_OFFICIAL;
            } else {
                label = LrclibStrings.text(ctx, "pill_add_local");
                pillBg = PILL_BG_SEARCH;
                pillStroke = PILL_STROKE_SEARCH;
            }
        }

        pill.setText(label);
        pill.setBackground(makePillBackground(ctx, pillBg, pillStroke));
        pill.setContentDescription(LrclibStrings.text(ctx, "sheet_title") + ": " + label);

        View controlsAnchor = binding.controlsAnchorRef.get();
        View controlsFade = binding.controlsFadeRef.get();
        boolean hasControlsFade = controlsFade != null;
        LyricsPillVisibilityPolicy.Decision decision = LyricsPillVisibilityPolicy.resolveForRefresh(
                hasControlsFade,
                hasControlsFade ? controlsFade.getVisibility() : View.VISIBLE,
                hasControlsFade ? controlsFade.getAlpha() : 1.0f,
                binding.controlsTargetVisibility,
                pill.getVisibility(),
                pill.getAlpha());
        pill.setVisibility(decision.visibility);
        pill.setAlpha(decision.alpha);

        if (pill.getParent() instanceof ViewGroup parent && parent != root) {
            boolean alwaysVisible = src == LrclibModels.LyricsSource.NONE
                    || src == LrclibModels.LyricsSource.LRCLIB_INSTRUMENTAL
                    || src.isLoading()
                    || (src == LrclibModels.LyricsSource.UNKNOWN && !query.hasOfficialLyrics && !query.hasCustomLyrics);
            app.voidhack.extension.applemusic.tablet.SplitControls.syncSplitPill(root, alwaysVisible);
        }

        if (root instanceof ViewGroup && pill.getParent() == root) {
            positionLyricsPill((ViewGroup) root, controlsAnchor, pill, binding);
        }
    }

    private static Typeface loadSemiboldFont(Context ctx) {
        int fontId = LrclibStrings.id(ctx, "font", "semibold");
        if (fontId != 0) {
            try {
                return ctx.getResources().getFont(fontId);
            } catch (RuntimeException ignored) {
            }
        }
        return Typeface.DEFAULT_BOLD;
    }

    private static int dp(Context ctx, float value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}
