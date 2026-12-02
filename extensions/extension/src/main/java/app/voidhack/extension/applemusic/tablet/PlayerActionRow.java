package app.voidhack.extension.applemusic.tablet;

import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.PopupWindow;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Coordinates the 5-button controls row across Now Playing Song, Lyrics, and Up Next screens,
 * and positions the pronunciation/translation popup menu above bottom-anchored buttons.
 */
public final class PlayerActionRow {
    public interface TranslationsHost {
        void voidhackOpenTranslationsMenu(View anchor);
    }

    private static final Set<ImageView> BOUND_BUTTONS =
            Collections.newSetFromMap(new WeakHashMap<>());

    private static volatile WeakReference<TranslationsHost> activeHost = new WeakReference<>(null);
    private static volatile WeakReference<View> pendingMenuAnchor = new WeakReference<>(null);
    private static volatile boolean pronAvailable;
    private static volatile boolean transAvailable;
    private static volatile boolean pronSelected;
    private static volatile boolean transSelected;
    private static volatile Boolean liveSelectedOverride;

    private static volatile boolean singLookupDone;
    private static volatile Method singAttachMethod;

    private PlayerActionRow() {}

    /** Binds the extra action buttons on Song and Up Next pages when the 5-button layout is active. */
    public static void bindPage(View root) {
        if (root == null) return;
        View view = namedView(root, "voidhack_translations_button");
        if (!(view instanceof ImageView button)) return;

        BOUND_BUTTONS.add(button);
        button.setOnClickListener(PlayerActionRow::openTranslationsMenu);
        applyState(button);
        attachSingControls(root);
    }

    /** Called after PlayerLyricsViewFragment updates translation/pronunciation availability for a track. */
    public static void onTranslationsUpdated(
            TranslationsHost host,
            View pageRoot,
            boolean isPreview,
            boolean pronAvail,
            boolean transAvail,
            boolean pronSel,
            boolean transSel) {
        if (host != null) {
            activeHost = new WeakReference<>(host);
        }
        pronAvailable = pronAvail;
        transAvailable = transAvail;
        pronSelected = pronSel;
        transSelected = transSel;
        liveSelectedOverride = null;

        if (isPreview) {
            LandscapeLyricsPreview.hideChrome(pageRoot);
        } else if (pageRoot != null && SplitControls.isInstalled(pageRoot)) {
            View nativeBtn = namedView(pageRoot, "translations_button");
            if (nativeBtn != null) {
                boolean available = isAvailable();
                nativeBtn.setVisibility(available || hasSing() ? View.VISIBLE : View.INVISIBLE);
                nativeBtn.setEnabled(available);
                nativeBtn.setSelected(available && isSelected());
            }
        }
        syncAllBoundButtons();
    }

    /** Called when PlayerLyricsViewModel's combined selection LiveData emits a new value. */
    public static void onSelectionLiveDataChanged(View pageRoot, Boolean selected) {
        boolean sel = Boolean.TRUE.equals(selected);
        liveSelectedOverride = sel;
        if (pageRoot != null && SplitControls.isInstalled(pageRoot)) {
            View nativeBtn = namedView(pageRoot, "translations_button");
            if (nativeBtn != null && !nativeBtn.isEnabled()) {
                nativeBtn.setSelected(false);
            }
        }
        syncAllBoundButtons();
    }

    /** Called immediately when the user toggles pronunciation in the translations popup menu. */
    public static void onPronunciationWasSelected(boolean wasSelected) {
        pronSelected = !wasSelected;
        liveSelectedOverride = null;
        syncAllBoundButtons();
    }

    /** Called immediately when the user toggles translation in the translations popup menu. */
    public static void onTranslationWasSelected(boolean wasSelected) {
        transSelected = !wasSelected;
        liveSelectedOverride = null;
        syncAllBoundButtons();
    }

    /** Records the actual clicked button before Z.onClick builds and displays the popup menu. */
    public static void setPendingMenuAnchor(View anchor) {
        pendingMenuAnchor = new WeakReference<>(anchor);
    }

    /**
     * Shows the native pronunciation/translation PopupWindow. Opens above the anchor when there is
     * insufficient space below (such as the bottom controls row in landscape/tablet layouts), while
     * preserving stock drop-down placement in portrait.
     */
    public static void showTranslationsMenu(PopupWindow popup, View fallbackAnchor, int xoff, int yoff) {
        if (popup == null) return;
        View pending = pendingMenuAnchor.get();
        View anchor = (pending != null && pending.isAttachedToWindow()) ? pending : fallbackAnchor;
        if (anchor == null || !anchor.isAttachedToWindow()) return;

        int[] anchorLoc = new int[2];
        anchor.getLocationInWindow(anchorLoc);
        Rect visible = new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);

        int spaceBelow = visible.bottom - (anchorLoc[1] + anchor.getHeight());
        int minDropDownSpace = dp(anchor, 160f);
        if (spaceBelow >= minDropDownSpace) {
            popup.showAsDropDown(anchor, xoff, yoff);
            return;
        }

        View content = popup.getContentView();
        if (content == null) {
            popup.showAsDropDown(anchor, xoff, yoff);
            return;
        }

        content.setVisibility(View.VISIBLE);
        content.setAlpha(0f);

        final int gap = dp(anchor, 8f);
        final boolean rtl = anchor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        final View.OnLayoutChangeListener layoutListener = new View.OnLayoutChangeListener() {
            private int lastW;
            private int lastH;

            @Override
            public void onLayoutChange(
                    View v, int l, int t, int r, int b, int ol, int ot, int or2, int ob) {
                int w = r - l;
                int h = b - t;
                if (w <= 0 || h <= 0) return;
                if (!popup.isShowing() || !anchor.isAttachedToWindow()) return;
                if (w == lastW && h == lastH && v.getAlpha() >= 1f) return;
                lastW = w;
                lastH = h;

                int[] loc = new int[2];
                anchor.getLocationInWindow(loc);
                Rect vis = new Rect();
                anchor.getWindowVisibleDisplayFrame(vis);

                int desiredX = rtl ? (loc[0] + anchor.getWidth() - w) : loc[0];
                int minX = vis.left + gap;
                int maxX = Math.max(minX, vis.right - w - gap);
                int x = Math.max(minX, Math.min(desiredX, maxX));
                int y = Math.max(vis.top + gap, loc[1] - h - gap);

                popup.update(x, y, -1, -1);
                if (v.getAlpha() < 1f) {
                    v.setAlpha(1f);
                }
            }
        };
        content.addOnLayoutChangeListener(layoutListener);
        content.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.removeOnLayoutChangeListener(layoutListener);
                v.removeOnAttachStateChangeListener(this);
            }
        });
        content.postDelayed(() -> {
            if (content.getAlpha() < 1f) {
                content.setAlpha(1f);
            }
        }, 80L);

        int initX = Math.max(visible.left + gap, anchorLoc[0]);
        int initY = Math.max(visible.top + gap, anchorLoc[1] - dp(anchor, 240f));
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, initX, initY);
    }

    private static void openTranslationsMenu(View anchor) {
        if (!isAvailable() || anchor == null || !anchor.isAttachedToWindow()) return;
        TranslationsHost host = activeHost.get();
        if (host == null) return;
        try {
            host.voidhackOpenTranslationsMenu(anchor);
        } catch (Throwable ignored) {
        }
    }

    private static boolean isAvailable() {
        return pronAvailable || transAvailable;
    }

    private static boolean isSelected() {
        if (!isAvailable()) return false;
        Boolean override = liveSelectedOverride;
        if (override != null) return override;
        return (pronAvailable && pronSelected) || (transAvailable && transSelected);
    }

    private static void syncAllBoundButtons() {
        for (ImageView button : BOUND_BUTTONS) {
            if (button != null) {
                applyState(button);
            }
        }
    }

    private static void applyState(ImageView button) {
        boolean available = isAvailable();
        button.setVisibility(available || hasSing() ? View.VISIBLE : View.INVISIBLE);
        button.setEnabled(available);
        button.setSelected(available && isSelected());
    }

    private static boolean hasSing() {
        ensureSingLookup();
        return singAttachMethod != null;
    }

    private static void ensureSingLookup() {
        if (!singLookupDone) {
            singLookupDone = true;
            try {
                Class<?> cls = Class.forName("app.voidhack.extension.applemusic.sing.SingControls");
                singAttachMethod = cls.getMethod("attach", View.class);
            } catch (Throwable ignored) {
                singAttachMethod = null;
            }
        }
    }

    private static void attachSingControls(View root) {
        ensureSingLookup();
        Method attach = singAttachMethod;
        if (attach != null) {
            try {
                attach.invoke(null, root);
            } catch (Throwable ignored) {
            }
        }
    }

    private static int dp(View view, float dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }

    private static View namedView(View root, String name) {
        Context context = root.getContext();
        int id = root.getResources().getIdentifier(name, "id", context.getPackageName());
        return id == 0 ? null : root.findViewById(id);
    }
}
