package app.voidhack.extension.applemusic.glass;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

public final class TabletGlass implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener {
    private final View surface;
    private final View target;
    private final LiquidGlass.Backdrop backdrop;
    private final RectF bounds = new RectF();
    private final int[] surfaceLocation = new int[2];
    private final int[] targetLocation = new int[2];
    private final float radius;
    private final boolean isDrawer;
    private ViewTreeObserver observer;
    private int lastDx = Integer.MIN_VALUE;
    private int lastDy = Integer.MIN_VALUE;
    private boolean drawerBackgroundCleared;

    private TabletGlass(View surface, View target, LiquidGlass.Backdrop backdrop, float radius, boolean isDrawer) {
        this.surface = surface;
        this.target = target;
        this.backdrop = backdrop;
        this.radius = radius;
        this.isDrawer = isDrawer;
    }

    public static void bind(View surface, View target) {
        if (Build.VERSION.SDK_INT < 33 || surface.getId() == View.NO_ID) return;
        boolean wide = surface.getResources().getConfiguration().screenWidthDp >= 600;
        String name = surface.getResources().getResourceEntryName(surface.getId());
        float density = surface.getResources().getDisplayMetrics().density;
        float radius;
        boolean isDrawer = false;
        switch (name) {
            case "drawer_blur":
                if (!wide) return;
                radius = 24 * density;
                isDrawer = true;
                break;
            case "floating_search_bar_blur":
                radius = 10 * density;
                break;
            case "mini_player_blur":
            case "top_nav_blur":
                if (!wide) return;
                radius = Float.MAX_VALUE;
                break;
            case "option_button_blur":
                radius = Float.MAX_VALUE;
                break;
            default:
                return;
        }
        if (surface.getTag(surface.getId()) instanceof TabletGlass old) {
            old.detach();
            old.backdrop.release();
            surface.removeOnAttachStateChangeListener(old);
            surface.setTag(surface.getId(), null);
        }
        LiquidGlass.Backdrop backdrop = LiquidGlass.backdrop(target, surface);
        if (backdrop == null) return;
        // BlurView skips super.draw() when TabletGlass draws, leaving its outline drawable
        // bounds empty; disable outline clipping so the AGSL squircle and soft shadow render.
        surface.setClipToOutline(false);
        disableParentClipping(surface);
        TabletGlass glass = new TabletGlass(surface, target, backdrop, radius, isDrawer);
        surface.setTag(surface.getId(), glass);
        surface.addOnAttachStateChangeListener(glass);
        if (surface.isAttachedToWindow()) glass.attach();
        if (isDrawer) glass.clearDrawerBackground();
    }

    public static boolean draw(View surface, Canvas canvas) {
        if (surface.getId() <= 0 || !(surface.getTag(surface.getId()) instanceof TabletGlass glass)) return false;
        int w = surface.getWidth();
        int h = surface.getHeight();
        if (w <= 0 || h <= 0) return false;
        if (surface.getClipToOutline()) surface.setClipToOutline(false);
        int opacity = 255;
        if (glass.isDrawer) {
            float open = Math.max(0f, Math.min(1f, 1f - Math.abs(surface.getTranslationX()) / w));
            if (open <= 0.002f) return true;
            opacity = Math.round(255f * Math.min(1f, open * 6f));
            float r = Math.min(glass.radius, Math.min(w, h) / 2f);
            boolean rtl = surface.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            glass.bounds.set(rtl ? 0f : -r, 0f, rtl ? w + r : w, h);
        } else {
            glass.bounds.set(0f, 0f, w, h);
        }
        float radius = Math.min(glass.radius, Math.min(glass.bounds.width(), glass.bounds.height()) / 2f);
        boolean dark = (surface.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return glass.backdrop.draw(canvas, glass.bounds, radius, dark, 0, 0, opacity);
    }

    private void attach() {
        if (observer != null) return;
        observer = surface.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        lastDx = Integer.MIN_VALUE;
        lastDy = Integer.MIN_VALUE;
        surface.setClipToOutline(false);
        disableParentClipping(surface);
        if (isDrawer) clearDrawerBackground();
    }

    private void detach() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        lastDx = Integer.MIN_VALUE;
        lastDy = Integer.MIN_VALUE;
    }

    private void clearDrawerBackground() {
        if (drawerBackgroundCleared) return;
        View root = surface.getRootView();
        if (root == null) return;
        View drawer = LiquidGlass.find(root, "drawer_nav_view");
        if (drawer != null) {
            drawer.setBackground(null);
            drawerBackgroundCleared = true;
        }
    }

    private static void disableParentClipping(View surface) {
        int depth = 0;
        for (ViewParent parent = surface.getParent();
                parent instanceof ViewGroup group && depth < 2;
                parent = parent.getParent(), depth++) {
            group.setClipChildren(false);
            group.setClipToPadding(false);
        }
    }

    @Override public boolean onPreDraw() {
        if (!surface.isShown()) return true;
        if (surface.getClipToOutline()) surface.setClipToOutline(false);
        if (isDrawer && !drawerBackgroundCleared) clearDrawerBackground();
        surface.getLocationOnScreen(surfaceLocation);
        target.getLocationOnScreen(targetLocation);
        int dx = surfaceLocation[0] - targetLocation[0];
        int dy = surfaceLocation[1] - targetLocation[1];
        if (dx != lastDx || dy != lastDy) {
            lastDx = dx;
            lastDy = dy;
            surface.invalidate();
        }
        return true;
    }

    @Override public void onViewAttachedToWindow(View view) { attach(); }

    @Override public void onViewDetachedFromWindow(View view) {
        detach();
        backdrop.release();
    }
}
