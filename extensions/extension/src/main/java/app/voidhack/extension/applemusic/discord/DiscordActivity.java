package app.voidhack.extension.applemusic.discord;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONArray;

final class DiscordActivity {
    private static final String PLAY_ICON = "https://assets.voidhack.app/am/play.png";
    private static final String PAUSE_ICON = "https://assets.voidhack.app/am/pause.png";
    private DiscordActivity() {}

    static String track(String title, String artist, String album, String artwork, String storeId,
                        long persistentId, boolean playing, long positionMs, long durationMs,
                        float speed, long updatedMs, long elapsedMs, long nowMs,
                        String listenButton, boolean projectButton) throws JSONException {
        String details = text(title);
        if (details == null) return null;

        JSONObject assets = new JSONObject()
                .put("small_image", playing ? PLAY_ICON : PAUSE_ICON)
                .put("small_text", playing ? "Playing" : "Paused")
                .put("large_text", text(album));
        if (artwork != null) assets.put("large_image", artwork).put("large_url", artwork);

        JSONObject activity = new JSONObject().put("name", "Apple Music").put("type", 2).put("details", details)
                .put("state", text(artist)).put("assets", assets);
        JSONArray buttons = new JSONArray();
        // Apple also puts a local library persistent ID in this field for non-catalog tracks.
        if (storeId != null && storeId.matches("[1-9][0-9]{0,18}")
                && !storeId.equals(Long.toString(persistentId))) {
            String song = "https://music.apple.com/song/" + storeId;
            activity.put("details_url", song);
            if (listenButton != null) buttons.put(new JSONObject().put("label", listenButton).put("url", song));
        }
        if (projectButton) buttons.put(new JSONObject().put("label", "Morphe-patches")
                .put("url", "https://github.com/Nich87/nich87-patches"));
        if (buttons.length() != 0) activity.put("buttons", buttons);
        if (playing && positionMs >= 0 && updatedMs > 0 && updatedMs <= elapsedMs
                && speed > 0 && Float.isFinite(speed)) {
            double playedMs = positionMs / (double) speed + (elapsedMs - updatedMs);
            if (durationMs > 0) playedMs = Math.min(playedMs, durationMs / (double) speed);
            long startMs = nowMs - Math.round(playedMs);
            if (startMs > 0) {
                JSONObject timestamps = new JSONObject().put("start", startMs / 1000);
                if (durationMs > 0) timestamps.put("end", (startMs + Math.round(durationMs / (double) speed)) / 1000);
                activity.put("timestamps", timestamps);
            }
        }
        return activity.toString();
    }

    private static String text(String value) {
        if (value == null) return null;
        String clean = value.replace("\u0000", "").trim();
        if (clean.isEmpty()) return null;
        int count = clean.codePointCount(0, clean.length());
        if (count == 1) return clean + " ";
        return count <= 128 ? clean : clean.substring(0, clean.offsetByCodePoints(0, 128));
    }
}
