package app.voidhack.extension.applemusic.tablet;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.constraintlayout.widget.ConstraintLayout;

/** The artwork, metadata and timeline share one measured square in the regular tablet layout. */
public final class SplitSheet extends ConstraintLayout {
    private View card, metadata, more, content, timeline, radio;
    private int morePadding;
    private Tip translations, vocal;

    public SplitSheet(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private View named(String name) {
        return findViewById(getResources().getIdentifier(name, "id", getContext().getPackageName()));
    }

    // A negative center asks Apple's phone layout listener to position a bottom pointer.
    // Leave the card edge plain until both views have their final split-column bounds.
    public static boolean deferPointer(View card, float height, float center, boolean wide) {
        if (center >= 0 || !(card.getParent() instanceof View tip)
                || !(tip.getParent() instanceof SplitSheet sheet)) return false;
        if (tip == sheet.named("translations_bubble_tip")) {
            sheet.translations = new Tip(card, tip, sheet.named("translations_button"), height, wide, false);
        } else if (tip == sheet.named("va_bubble_tip")) {
            sheet.vocal = new Tip(card, tip, sheet.named("vocal_ctrl"), height, wide, true);
        } else return false;
        return true;
    }

    // Linked to the native MaterialCardView edge renderer by the tablet patch.
    private static void renderPointer(View card, float height, float center, boolean top, boolean wide) {}

    private static final class Tip {
        final View card, container, anchor;
        final float height, radius;
        final boolean wide, top;
        float lastCenter = Float.NaN;

        Tip(View card, View container, View anchor, float height, boolean wide, boolean top) {
            this.card = card;
            this.container = container;
            this.anchor = anchor;
            this.height = height;
            this.wide = wide;
            this.top = top;
            radius = card.getResources().getDimension(card.getResources().getIdentifier(
                    "corner_radius_l", "dimen", card.getContext().getPackageName()));
        }

        void align() {
            if (container.getVisibility() == GONE || card.getWidth() == 0) return;
            float center = SplitControlsPolicy.pointerCenter(top, container.getLeft() + card.getLeft(),
                    card.getWidth(), radius, height, anchor.getLeft() + anchor.getWidth() / 2f);
            if (center == lastCenter) return;
            renderPointer(card, height, center, top, wide);
            lastCenter = center;
        }
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        card = (View) named("thumbnail").getParent();
        metadata = named("voidhack_split_metadata");
        more = named("list_left_icon");
        morePadding = more.getPaddingStart();
        content = named("voidhack_split_content");
        timeline = named("seek_bar_controls");
        radio = named("live_radio_container");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // Apple reapplies phone padding to More and both timelines when the media binding changes.
        if (more.getPaddingStart() != morePadding) {
            more.setPaddingRelative(morePadding, more.getPaddingTop(), 0, more.getPaddingBottom());
        }
        removeGutters(timeline);
        removeGutters(radio);
        if (vocal != null) {
            // Data binding reserves arrow space below both cards. Sing now points up.
            View tip = vocal.container;
            if (tip.getPaddingBottom() > tip.getPaddingTop()) {
                tip.setPadding(tip.getPaddingLeft(), tip.getPaddingBottom(), tip.getPaddingRight(), tip.getPaddingTop());
            }
        }
        super.onMeasure(widthSpec, heightSpec);
        int side = card.getMeasuredWidth();
        if (side <= 0 || (metadata.getLayoutParams().width == side && content.getLayoutParams().width == side)) return;
        // Row height is independent of width (two single-line labels). Fit once after insets,
        // font scaling and the native transport have determined the space left for artwork.
        setWidth(metadata, side);
        setWidth(content, side);
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (translations != null) translations.align();
        if (vocal != null) vocal.align();
    }

    private static void setWidth(View view, int width) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = width;
        view.setLayoutParams(params);
    }

    private static void removeGutters(View view) {
        if (view.getPaddingLeft() != 0 || view.getPaddingRight() != 0) {
            view.setPadding(0, view.getPaddingTop(), 0, view.getPaddingBottom());
        }
    }
}
