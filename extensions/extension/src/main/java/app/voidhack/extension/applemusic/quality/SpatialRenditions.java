package app.voidhack.extension.applemusic.quality;

import android.util.LruCache;

/** Track selection also runs for upcoming queue items. Only present evidence for the playing item. */
public final class SpatialRenditions {
    private static final LruCache<String, Boolean> candidates = new LruCache<>(32);
    private static final LruCache<Long, Boolean> playingMix = new LruCache<>(32);
    private static final LruCache<String, Boolean> manifests = new LruCache<>(32);
    private static long currentId = -1;
    private static String storeId;
    private static int traits;

    private SpatialRenditions() {}

    public static synchronized void onCurrentItem(long id, int capabilities, String catalogId) {
        currentId = id;
        traits = capabilities;
        storeId = catalogId;
    }

    public static synchronized void onCandidates(String key, int group, boolean requested) {
        if (key == null || key.isEmpty()) return;
        if (group >= 0) {
            candidates.put(key, true);
        } else if (requested && candidates.get(key) == null) {
            candidates.put(key, false);
        }
    }

    public static synchronized void onManifestWithBinaural(long catalogId) {
        manifests.put(Long.toString(catalogId), true);
    }

    public static synchronized void onPlayingGroup(Object id, String group) {
        if (id instanceof Long key) {
            boolean binaural = group != null && group.contains("binaural");
            playingMix.put(key, binaural);
        }
    }

    static synchronized boolean playingBinaural() {
        return Boolean.TRUE.equals(playingMix.get(currentId));
    }

    static synchronized Boolean binauralAvailable() {
        if (playingBinaural()) return true;
        if (storeId == null) return null;
        Boolean observed = candidates.get(storeId);
        return observed != null ? observed : manifests.get(storeId);
    }

    static synchronized long currentQueueId() {
        return currentId;
    }

    static synchronized boolean trackHasAtmos(long openingId, boolean initial) {
        return (traits & AudioQualityModels.CAP_DOLBY_ATMOS) != 0 || (initial && currentId == openingId);
    }
}
