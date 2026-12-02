package app.voidhack.extension.applemusic.tablet;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

public final class SplitControls extends FrameLayout {
    private View lyrics;
    private View queue;
    private boolean spansBothColumns;

    public SplitControls(Context context, AttributeSet attrs) { super(context, attrs); }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        lyrics = namedView(this, "player_lyrics");
        queue = namedView(this, "player_queue");
        spansBothColumns = namedView(this, "artwork_guideline_end") != null;
    }

    private static View namedView(View root, String name) {
        int id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        return root.findViewById(id);
    }

    public static boolean isInstalled(View page) {
        return page != null && namedView(page, "controls") instanceof SplitControls;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (spansBothColumns && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            boolean panel = getLayoutDirection() == LAYOUT_DIRECTION_RTL
                    ? event.getX() < getWidth() / 2f : event.getX() >= getWidth() / 2f;
            if (panel && !hits(lyrics, event) && !hits(queue, event)) return false;
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean hits(View button, MotionEvent event) {
        if (button == null || !button.isShown()) return false;
        android.graphics.Rect bounds = new android.graphics.Rect();
        button.getDrawingRect(bounds);
        offsetDescendantRectToMyCoords(button, bounds);
        return bounds.contains((int) event.getX(), (int) event.getY());
    }
}
