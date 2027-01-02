package app.voidhack.extension.applemusic.gestures;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.text.TextUtils;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.AbsSeekBar;

import app.voidhack.extension.applemusic.gestures.NowPlayingGesturePolicy.Action;
import app.voidhack.extension.applemusic.immersive.ImmersivePlayerController;
import app.voidhack.extension.applemusic.settings.PatchSettings;
import app.voidhack.extension.applemusic.settings.SettingsSection;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.WeakHashMap;
import java.util.function.Predicate;

public final class NowPlayingGestures implements View.OnAttachStateChangeListener {
    private static final String[] EXCLUDED = {
            "seek_bar_controls", "progress", "live_radio_container", "voidhack_landscape_lyrics",
            "lyrics_main_content", "queue_main_content", "vocal_ctrl", "vocal_ctrl_drag_limits",
            "voidhack_sing_slot", "voidhack_translations_button", "enter_full_screen"
    };
    private static final String[] MINI_BUTTONS = {"buttons_container", "overflow_button", "lyrics_button", "queue_button"};
    private static final String[] HEADER_BUTTONS = {"list_favorite_icon", "list_left_icon"};
    private static final HashMap<String, Integer> ids = new HashMap<>();
    private static final WeakHashMap<Activity, NowPlayingGestures> active = new WeakHashMap<>();

    private final WeakReference<View> surface;
    private final WeakReference<Activity> owner;
    private final NowPlayingGesturePolicy policy;
    private TrackSwipeMotion motion;
    private boolean sendingCancel, released;

    public static void contributeSettings(SettingsSection section) {
        section.addEntry(PatchSettings.label(section.activity, "now_playing_gestures"),
                () -> new GestureSettingsPage(section.activity));
    }

    private NowPlayingGestures(Activity activity, View page, MotionEvent event, SharedPreferences prefs, boolean allowUp) {
        owner = new WeakReference<>(activity);
        surface = new WeakReference<>(page);
        page.addOnAttachStateChangeListener(this);
        policy = new NowPlayingGesturePolicy(ViewConfiguration.get(page.getContext()).getScaledTouchSlop(),
                page.getResources().getDisplayMetrics().density, ViewConfiguration.getLongPressTimeout());
        policy.start(event.getX(), event.getY(), event.getEventTime(),
                prefs.getBoolean(PatchSettings.SWIPE_TRACKS, true), allowUp,
                prefs.getString(PatchSettings.SWIPE_UP, "lyrics"));
    }

    public static void clear(Activity activity) {
        NowPlayingGestures current = active.get(activity);
        if (current != null) current.finish(activity, false);
    }

    public static void cancelForChrome(Activity activity, View page) {
        NowPlayingGestures current = active.get(activity);
        if (current == null || current.surface.get() != page) return;
        current.policy.cancel();
        if (current.motion != null) current.motion.stop(false);
    }

    private void finish(Activity activity, boolean commit) {
        if (!active.remove(activity, this)) return;
        View page = surface.get();
        if (page != null) page.removeOnAttachStateChangeListener(this);
        if (motion != null) motion.stop(commit);
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { finish(owner.get(), false); }

    public static boolean onTouch(Activity activity, MotionEvent event) {
        int action = event.getActionMasked();
        boolean single = event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) && event.getPointerCount() == 1
                && action != MotionEvent.ACTION_POINTER_DOWN;
        boolean flagged = (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
        if (action == MotionEvent.ACTION_DOWN) {
            NowPlayingGestures prior = active.get(activity);
            if (prior != null) prior.finish(activity, single && !flagged);
            if (!single || flagged) return false;
            NowPlayingGestures gesture = start(activity, event);
            if (gesture != null) active.put(activity, gesture);
            return false;
        }

        NowPlayingGestures current = active.get(activity);
        if (current == null || current.sendingCancel) return false;
        NowPlayingGesturePolicy policy = current.policy;
        policy.checkInput(single, action == MotionEvent.ACTION_CANCEL, flagged);
        if (!single || flagged || action == MotionEvent.ACTION_CANCEL) {
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) current.finish(activity, false);
            else if (current.motion != null) current.motion.stop(false);
            return policy.claimed();
        }
        if (current.released) return false;
        boolean release = action == MotionEvent.ACTION_UP;
        if (!release && (action != MotionEvent.ACTION_MOVE || !policy.pending())) {
            if (action == MotionEvent.ACTION_MOVE && current.motion != null) current.motion.drag(event.getX());
            return policy.claimed();
        }

        boolean wasClaimed = policy.claimed();
        Predicate<Action> available = target -> current.button(activity, target) != null;
        for (int i = 0; i < event.getHistorySize() && policy.pending(); i++) {
            policy.move(event.getHistoricalX(i), event.getHistoricalY(i), event.getHistoricalEventTime(i), available);
        }
        if (!release && policy.pending()) policy.move(event.getX(), event.getY(), event.getEventTime(), available);
        Action target = release ? policy.release(event.getX(), event.getY(), event.getEventTime(), available) : Action.NONE;
        // Keep the gesture registered until the reentrant CANCEL has reached the native target.
        if (!wasClaimed && policy.claimed()) {
            current.cancelNativeTouch(activity, event);
            View page = current.surface.get();
            if (active.get(activity) != current || page == null || !page.isAttachedToWindow()) return true;
            if (policy.trackDirection() != 0 && ValueAnimator.areAnimatorsEnabled()
                    && !ImmersivePlayerController.ownsChrome(page)) {
                current.motion = new TrackSwipeMotion(page, policy, () -> {
                    current.motion = null;
                    if (current.released) current.finish(activity, false);
                    else current.policy.cancel();
                });
                if (!release) current.motion.drag(event.getX());
            }
        }
        if (release) {
            current.released = true;
            if (current.motion != null) {
                current.motion.release(target == Action.NONE ? null : () -> current.click(activity, target));
            } else {
                current.finish(activity, false);
                if (target != Action.NONE) current.click(activity, target);
            }
        }
        return policy.claimed();
    }

    private boolean click(Activity activity, Action target) {
        View button = button(activity, target);
        return button != null && button.isAttachedToWindow() && button.performClick();
    }

    private void cancelNativeTouch(Activity activity, MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtainNoHistory(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        sendingCancel = true;
        try {
            activity.dispatchTouchEvent(cancel);
        } finally {
            sendingCancel = false;
            cancel.recycle();
        }
    }

    // Bound to BottomSheetBehavior.from(sheet) and its state field by the patch.
    private static int sheetState(View sheet) { return 4; }

    private static int id(View root, String name) {
        return ids.computeIfAbsent(name, key ->
                root.getResources().getIdentifier(key, "id", root.getContext().getPackageName()));
    }

    static View find(View root, String name) {
        if (root == null) return null;
        int key = id(root, name);
        return key == 0 ? null : root.findViewById(key);
    }

    static float opacity(View view) {
        return view.getAlpha() * (Build.VERSION.SDK_INT >= 29 ? view.getTransitionAlpha() : 1f);
    }

    static boolean isMini(View view) {
        return view.getId() == id(view, "mini_player_content");
    }

    static boolean isSong(View view) {
        return view.getId() == id(view, "player_container");
    }

    private static boolean settled(View view) {
        return view != null && view.isShown() && opacity(view) >= .99f;
    }

    // Apple's full-screen network error covers the player without changing isShown() or sheet state.
    private static boolean coveredByNetworkError(View decor) {
        if (!(find(decor, "main_container") instanceof ViewGroup main)) return false;
        for (int i = main.getChildCount() - 1; i >= 0; i--) {
            View child = main.getChildAt(i);
            if ("NETWORK_ERROR_TAG".equals(child.getTag()) && child.isShown() && opacity(child) > .01f) return true;
        }
        return false;
    }

    // Keep the exact view identity so a sheet drag or page change cancels a pending skip.
    private static View activeSurface(Activity activity) {
        if (!activity.hasWindowFocus() || activity.isFinishing() || activity.isDestroyed()) return null;
        View decor = activity.getWindow().peekDecorView();
        View sheet = find(decor, "player_sheet_container");
        if (!settled(sheet) || coveredByNetworkError(decor)) return null;
        if (sheet.getParent() instanceof View parent && !settled(parent)) return null;
        AccessibilityManager accessibility = activity.getSystemService(AccessibilityManager.class);
        if (accessibility != null && accessibility.isTouchExplorationEnabled()) return null;
        View root = find(sheet, "player_root");
        if (!settled(root)) return null;
        int state = sheetState(sheet);
        if (state == 4) { // Collapsed. The outer mini_player touch panel fills the sheet.
            View mini = find(root, "mini_player");
            View content = find(mini, "mini_player_content");
            return settled(mini) && settled(content) ? content : null;
        }
        if (state != 3) return null;
        View host = find(root, "player_fragments_host");
        if (!(host instanceof ViewGroup pages) || !host.isShown() || opacity(root) * opacity(host) < .99f) return null;

        // The host also contains a divider. During crossfades neither page should own a swipe.
        View page = null;
        for (int i = 0; i < pages.getChildCount(); i++) {
            View child = pages.getChildAt(i);
            if (!(child instanceof ViewGroup) || !child.isShown() || opacity(child) <= .01f) continue;
            if (page != null || opacity(child) < .99f) return null;
            page = child;
        }
        if (page == null || isSong(page)) return page;
        View header = find(page, "current_player_item");
        if (!settled(header) || header.getParent() != page) return null;
        return find(header, "lyrics_thumbnail_container") != null || find(header, "queue_thumbnail_container") != null
                ? header : null;
    }

    private static View controls(View surface) {
        if (isMini(surface)) return surface;
        // Lyrics can fade its controls while the track header is still visible.
        if (!isSong(surface)) return find((View) surface.getParent(), "player_controls");
        View controls = find(surface, "player_controls");
        if (controls == null || !controls.isShown() || opacity(controls) <= .01f
                || ImmersivePlayerController.ownsChrome(surface)) return null;
        return controls;
    }

    private View button(Activity activity, Action target) {
        View page = surface.get();
        if (page == null || page != activeSurface(activity)) return null;
        View controls = controls(page);
        if (controls == null) return null;
        String name, description = null;
        switch (target) {
            case NEXT:
                name = isMini(page) ? "mini_player_next_btn" : "next_fast_forward";
                description = "upnext_button_next_track";
                break;
            case PREVIOUS:
                name = isMini(page) ? "mini_player_back_btn" : "previous_rewind";
                description = "upnext_button_previous_track";
                break;
            case LYRICS: name = "player_lyrics"; break;
            case QUEUE: name = "player_queue"; break;
            default: return null;
        }
        View button = find(controls, name);
        // The phone mini-player binds a hidden Previous button. The compact bar can hide both.
        if (button == null || !button.isEnabled() || !button.isClickable() || !button.hasOnClickListeners()) return null;
        if (isSong(page) && !button.isShown()) return null;
        if (description != null) {
            // The same views can be rebound to 30-second jumps.
            int label = button.getResources().getIdentifier(description, "string", activity.getPackageName());
            if (label == 0 || !TextUtils.equals(button.getContentDescription(), button.getContext().getString(label))) {
                return null;
            }
        }
        return button;
    }

    private static NowPlayingGestures start(Activity activity, MotionEvent event) {
        View page = activeSurface(activity);
        if (page == null) return null;
        View controls = controls(page);
        if (controls == null) return null;
        float x = event.getX(), y = event.getY();
        View decor = page.getRootView();
        WindowInsets insets = decor.getRootWindowInsets();
        int margin = Math.round(24f * page.getResources().getDisplayMetrics().density);
        int left = margin, top = 0, right = margin, bottom = margin;
        if (Build.VERSION.SDK_INT >= 29 && insets != null) {
            Insets edges = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.systemGestures()) : insets.getSystemGestureInsets();
            left = edges.left;
            top = edges.top;
            right = edges.right;
            bottom = edges.bottom;
        }
        if (!NowPlayingGesturePolicy.outsideSystemGestures(x, y, decor.getWidth(), decor.getHeight(),
                left, top, right, bottom)) {
            return null;
        }
        Rect hit = new Rect();
        if (!page.getGlobalVisibleRect(hit) || !hit.contains((int) x, (int) y)) return null;
        boolean allowUp = false;
        if (isSong(page)) {
            int centerY = hit.centerY();
            if (excluded(page, (int) x, (int) y, hit) || !controls.getGlobalVisibleRect(hit)) return null;
            allowUp = NowPlayingGesturePolicy.inUpwardZone(y, centerY, hit.contains((int) x, (int) y));
        } else if (overButton(page, (int) x, (int) y, hit)) {
            return null;
        }
        return new NowPlayingGestures(activity, page, event, PatchSettings.appearancePreferences(activity), allowUp);
    }

    private static boolean overButton(View surface, int x, int y, Rect hit) {
        String[] names = isMini(surface) ? MINI_BUTTONS : HEADER_BUTTONS;
        for (String name : names) {
            View button = find(surface, name);
            if (button != null && button.isShown() && button.getGlobalVisibleRect(hit) && hit.contains(x, y)) return true;
        }
        return false;
    }

    private static boolean excluded(View view, int x, int y, Rect hit) {
        if (view.getVisibility() != View.VISIBLE || opacity(view) <= .01f
                || !view.getGlobalVisibleRect(hit) || !hit.contains(x, y)) return false;
        if (view instanceof AbsSeekBar || view.canScrollHorizontally(-1) || view.canScrollHorizontally(1)
                || view.canScrollVertically(-1) || view.canScrollVertically(1)
                || "app.voidhack.sing.controls".equals(view.getTag())) return true;
        if (view.getId() != View.NO_ID) {
            for (String name : EXCLUDED) if (view.getId() == id(view, name)) return true;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (excluded(group.getChildAt(i), x, y, hit)) return true;
            }
        }
        return false;
    }
}
