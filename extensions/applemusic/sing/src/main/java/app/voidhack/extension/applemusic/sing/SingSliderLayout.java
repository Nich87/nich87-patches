package app.voidhack.extension.applemusic.sing;

/** Pixel geometry for a slider that grows away from its anchored corner. */
final class SingSliderLayout {
    interface TrackBounds {
        void set(float left, float top, float right, float bottom);
    }

    final int restingSize;
    final int startInset;
    final boolean topAnchored;
    final int anchorInset;
    final int oppositeInset;
    final int endInset;
    final int adjustedMarginEnd;
    final int adjustedAnchorMargin;
    final int activeTrackHeight;
    final int expandedTrackWidth;
    final int expandedTrackHeight;
    final int restingViewWidth;
    final int restingViewHeight;
    final int slotWidth;
    final int slotHeight;

    static SingSliderLayout fromSlot(int slotWidth, int slotHeight, int padStart, int padTop,
            int padEnd, int padBottom, int marginEnd, int anchorMargin, float density, boolean tablet,
            boolean topAnchored) {
        int width = slotWidth > 0 ? slotWidth - padStart - padEnd : 0;
        int height = slotHeight > 0 ? slotHeight - padTop - padBottom : 0;
        int size = width > 0 && height > 0 ? Math.min(width, height) : Math.round(36 * density);
        int extra = Math.max(0, Math.round(48 * density) - size);
        int anchor = topAnchored ? padTop : padBottom;
        int opposite = topAnchored ? padBottom : padTop;
        if (padStart == 0 && padTop == 0 && padEnd == 0 && padBottom == 0) {
            // The standard layout specifies the visual margins. Borrow space for the touch target.
            padEnd = Math.min(extra / 2, Math.max(0, marginEnd));
            anchor = Math.min(extra / 2, Math.max(0, anchorMargin));
            marginEnd -= padEnd;
            anchorMargin -= anchor;
        }
        return new SingSliderLayout(size, Math.max(padStart, extra - padEnd),
                Math.max(opposite, extra - anchor), padEnd, anchor,
                marginEnd, anchorMargin, density, tablet, topAnchored);
    }

    private SingSliderLayout(int size, int start, int opposite, int end, int anchor,
            int marginEnd, int anchorMargin, float density, boolean tablet, boolean topAnchored) {
        restingSize = size;
        startInset = start;
        this.topAnchored = topAnchored;
        anchorInset = anchor;
        oppositeInset = opposite;
        endInset = end;
        adjustedMarginEnd = marginEnd;
        adjustedAnchorMargin = anchorMargin;
        boolean large = tablet && size > Math.round(36 * density);
        activeTrackHeight = Math.round(size * (66f / 36f));
        expandedTrackWidth = Math.max(size, Math.round((large ? 88 : 72) * density));
        expandedTrackHeight = Math.max(activeTrackHeight, Math.round((large ? 184 : 156) * density));
        restingViewWidth = size + start + end;
        restingViewHeight = size + opposite + anchor;
        slotWidth = Math.max(restingViewWidth, expandedTrackWidth + end);
        slotHeight = Math.max(activeTrackHeight + opposite + anchor, expandedTrackHeight + anchor);
    }

    private float trackWidth(float shape) {
        return restingSize + (expandedTrackWidth - restingSize) * Math.max(0f, shape - 1f);
    }

    private float trackHeight(float shape) {
        return shape <= 1f ? restingSize + (activeTrackHeight - restingSize) * shape
                : activeTrackHeight + (expandedTrackHeight - activeTrackHeight) * (shape - 1f);
    }

    int viewWidth(float shape) {
        float expansion = Math.max(0f, shape - 1f);
        return (int) Math.ceil(trackWidth(shape) + startInset * (1f - expansion) + endInset);
    }

    int viewHeight(float shape) {
        float expansion = Math.max(0f, shape - 1f);
        return (int) Math.ceil(trackHeight(shape) + oppositeInset * (1f - expansion) + anchorInset);
    }

    void trackBounds(float shape, int viewWidth, int viewHeight, boolean rtl, TrackBounds out) {
        float width = trackWidth(shape);
        float height = trackHeight(shape);
        float bottom = topAnchored ? anchorInset + height : viewHeight - anchorInset;
        float top = topAnchored ? anchorInset : bottom - height;
        float end = rtl ? endInset : viewWidth - endInset;
        out.set(rtl ? end : end - width, top, rtl ? end + width : end, bottom);
    }

    /** Edge of the popup nearest the track, relative to the top of the button. */
    int panelEdge(int buttonHeight, int gap) {
        return topAnchored ? buttonHeight - oppositeInset + gap : oppositeInset - gap;
    }
}
