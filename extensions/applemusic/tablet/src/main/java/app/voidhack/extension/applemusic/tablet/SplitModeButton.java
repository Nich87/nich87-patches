package app.voidhack.extension.applemusic.tablet;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** Apple sets the normal icon and selection independently, in a different order for each mode. */
public final class SplitModeButton extends ImageView {
    private int normal;
    private int selected;

    public SplitModeButton(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override public void setImageResource(int icon) {
        if (icon == normal) return;
        normal = icon;
        selected = icon == 0 ? 0 : getResources().getIdentifier(
                getResources().getResourceEntryName(icon) + "on", "drawable", getContext().getPackageName());
        if (selected == 0) selected = normal;
        super.setImageResource(isSelected() ? selected : normal);
    }

    @Override public void setSelected(boolean active) {
        if (active == isSelected()) return;
        super.setSelected(active);
        if (normal != 0) super.setImageResource(active ? selected : normal);
    }
}
