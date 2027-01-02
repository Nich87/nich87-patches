package app.voidhack.extension.applemusic.immersive;

import org.junit.Test;

import static app.voidhack.extension.applemusic.immersive.ImmersivePolicy.Artwork.*;
import static app.voidhack.extension.applemusic.immersive.ImmersivePolicy.Media.*;
import static org.junit.Assert.assertEquals;

public class ImmersivePolicyTest {
    @Test public void wideStackedPlayerDoesNotSplitEvenWithAnInteriorGuideline() {
        // A 2408px player with the cover and controls both spanning x=882..1526.
        assertEquals(0f, ImmersivePolicy.splitFraction(2408, 2252, 1526, 882, false), 0f);
        assertEquals(0f, ImmersivePolicy.splitFraction(2408, 1204, 1526, 882, false), 0f);
        assertEquals(0f, ImmersivePolicy.splitFraction(2408, 1204, 882, 1526, true), 0f);
    }

    @Test public void dividerAloneCannotEstablishColumnsBeforeLayout() {
        assertEquals(0f, ImmersivePolicy.splitFraction(0, 0, 0, 0, false), 0f);
        assertEquals(0f, ImmersivePolicy.splitFraction(1000, 500, Float.NaN, 550, false), 0f);
        assertEquals(0f, ImmersivePolicy.splitFraction(1000, 500, 550, Float.NaN, true), 0f);
    }

    @Test public void separateColumnsKeepTheirDividerOrUseTheGapInEitherDirection() {
        assertEquals(1268f / 2400, ImmersivePolicy.splitFraction(2400, 1268, 1162, 1310, false), 0f);
        assertEquals(1132f / 2400, ImmersivePolicy.splitFraction(2400, 1132, 1238, 1090, true), 0f);
        assertEquals(.53f, ImmersivePolicy.splitFraction(1000, Float.NaN, 500, 560, false), 0f);
        assertEquals(.47f, ImmersivePolicy.splitFraction(1000, 20, 500, 440, true), 0f);
        assertEquals(.5f, ImmersivePolicy.splitFraction(1000, 500, 500, 500, false), 0f);
    }

    @Test public void stackedCoverFollowsInsetControlsWithoutLeavingThePlayer() {
        assertEquals(451f, ImmersivePolicy.coverLeft(2408, 1506, .5f), .001f);
        assertEquals(519f, ImmersivePolicy.coverLeft(2408, 1506, 1272f / 2408), .001f);
        assertEquals(383f, ImmersivePolicy.coverLeft(2408, 1506, 1136f / 2408), .001f);
        assertEquals(0f, ImmersivePolicy.coverLeft(1080, 1080, .5f), 0f);
        assertEquals(0f, ImmersivePolicy.coverLeft(1100, 1080, .4f), 0f);
        assertEquals(20f, ImmersivePolicy.coverLeft(1100, 1080, .6f), 0f);
    }

    @Test public void onlyReadyStaticArtworkUsesTheMeasuredLayout() {
        assertEquals(COVER, ImmersivePolicy.artwork(true, true, STATIC, false));
        assertEquals(SPLIT_COVER, ImmersivePolicy.artwork(true, true, STATIC, true));
        for (boolean split : new boolean[]{false, true}) {
            assertEquals(NATIVE, ImmersivePolicy.artwork(false, true, STATIC, split));
            assertEquals(NATIVE, ImmersivePolicy.artwork(true, false, STATIC, split));
            assertEquals(NATIVE, ImmersivePolicy.artwork(true, true, SQUARE_MOTION, split));
            assertEquals(NATIVE, ImmersivePolicy.artwork(true, true, TALL_MOTION, split));
            assertEquals(NATIVE, ImmersivePolicy.artwork(true, true, MUSIC_VIDEO, split));
        }
    }
}
