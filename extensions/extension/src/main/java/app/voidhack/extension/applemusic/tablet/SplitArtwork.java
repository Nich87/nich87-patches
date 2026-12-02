package app.voidhack.extension.applemusic.tablet;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

public final class SplitArtwork extends FrameLayout {
    private final int side;

    public SplitArtwork(Context context, AttributeSet attrs) {
        super(context, attrs);
        side = splitSize(getResources());
    }

    public static int size(Resources resources, int nativeDimension) {
        Configuration config = resources.getConfiguration();
        if (config.smallestScreenWidthDp < 320 || config.screenWidthDp < 480 ||
                config.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            return resources.getDimensionPixelSize(nativeDimension);
        }
        return splitSize(resources);
    }

    private static int splitSize(Resources resources) {
        Configuration config = resources.getConfiguration();
        float density = resources.getDisplayMetrics().density;
        if (config.smallestScreenWidthDp < 600 || config.screenWidthDp < 720) {
            // Request enough pixels before the timeline and metadata have been measured.
            // onMeasure fits the cover to the space those controls actually leave.
            return Math.round(Math.min(config.screenWidthDp * 0.5f, config.screenHeightDp) * density);
        }
        // Music 26 regularExtended reserves 60pt above, 267pt for controls,
        // 38/50pt between regions and 56pt below. Android supplies window dp.
        float gutter = config.screenWidthDp <= 1194 ? 38 : 50;
        float height = config.screenHeightDp - 60 - 267 - gutter - 56;
        float width = config.screenWidthDp * 0.5f - 146;
        return Math.round(Math.max(1f, Math.min(width, height)) * density);
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        // Glide can request the artwork before the first layout. The card and
        // both of its native image targets must already advertise the full size.
        ViewGroup card = (ViewGroup) getChildAt(0);
        setSquare(card);
        for (int i = 0; i < card.getChildCount(); i++) setSquare(card.getChildAt(i));
    }

    private void setSquare(View view) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.width = side;
        params.height = side;
        view.setLayoutParams(params);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        View card = getChildAt(0);
        float scale = Math.min(1f, (float) Math.min(getMeasuredWidth(), getMeasuredHeight()) / side);
        card.setScaleX(scale);
        card.setScaleY(scale);
    }
}
