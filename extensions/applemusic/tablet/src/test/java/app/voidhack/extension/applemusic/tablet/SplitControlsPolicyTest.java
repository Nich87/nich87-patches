package app.voidhack.extension.applemusic.tablet;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SplitControlsPolicyTest {
    @Test public void bottomPointerTracksTranslationsInPhysicalCardCoordinates() {
        // 960x600dp at 2x, including the player's leading inset and the card's outer padding.
        assertEquals(344f, SplitControlsPolicy.pointerCenter(false, 1047, 841, 20, 26, 1524), 0f);
        // Mirror the same card and button in a 1920px window.
        assertEquals(457f, SplitControlsPolicy.pointerCenter(false, 32, 841, 20, 26, 396), 0f);
        assertEquals(344f, SplitControlsPolicy.pointerCenter(false, 547, 841, 20, 26, 1024), 0f);
    }

    @Test public void topPointerTracksSingAndKeepsItsBaseInsideBothCorners() {
        assertEquals(320f, SplitControlsPolicy.pointerCenter(true, 500, 400, 10, 13, 830), 0f);
        assertEquals(60f, SplitControlsPolicy.pointerCenter(true, 100, 400, 10, 13, 170), 0f);
        assertEquals(354f, SplitControlsPolicy.pointerCenter(true, 500, 400, 10, 13, 915), 0f);
        assertEquals(26f, SplitControlsPolicy.pointerCenter(false, 500, 400, 10, 13, 915), 0f);
        assertEquals(15f, SplitControlsPolicy.pointerCenter(false, 500, 50, 10, 13, 515), 0f);
    }

    @Test public void splitColumnUsesTheSameIntegerGuttersAtFractionalDensities() {
        for (int width : new int[] {753, 754, 803, 804}) {
            for (int limit : new int[] {408, 585, 586, width}) {
                int side = SplitControlsPolicy.centeredSide(width, limit);
                assertTrue(side <= limit && side >= limit - 1);
                int left = (width - side) / 2;
                assertEquals(left, width - left - side);
            }
        }
    }

    @Test public void provisionalMeasurementsDoNotGrowOrCollapse() {
        assertEquals(0, SplitControlsPolicy.centeredSide(904, 0));
        assertEquals(1, SplitControlsPolicy.centeredSide(904, 1));
    }

    @Test public void artworkAndTimelineAlignInEitherColumnAfterIndependentPixelRounding() {
        for (float density : new float[] {1.35f, 1.75f, 2.625f}) {
            int gutter = Math.round(38 * density);
            for (int widthDp : new int[] {720, 901, 1422}) {
                int page = Math.round(widthDp * density) - Math.round(41 * density);
                for (int column : new int[] {page / 2, page - page / 2}) {
                    int artworkWidth = column - 2 * gutter;
                    int limit = Math.min(artworkWidth, Math.round(204 * density));
                    int side = SplitControlsPolicy.centeredSide(artworkWidth, limit);
                    int artworkStart = gutter + (artworkWidth - side) / 2;
                    int timelineStart = Math.round((column - side) / 2f);
                    assertEquals(artworkStart, timelineStart);
                    assertEquals(artworkStart, column - timelineStart - side);
                }
            }
        }
    }

    @Test public void tabletLyricInsetRequiresBothSplitLayoutQualifiers() {
        assertEquals(0.08f, SplitControlsPolicy.lyricsTopInsetFraction(false, 600, 720), 0f);
        assertEquals(0.015625f, SplitControlsPolicy.lyricsTopInsetFraction(true, 599, 720), 0f);
        assertEquals(0.015625f, SplitControlsPolicy.lyricsTopInsetFraction(true, 600, 719), 0f);
        assertEquals(0.24f, SplitControlsPolicy.lyricsTopInsetFraction(true, 600, 720), 0f);
    }
}
