package app.voidhack.extension.applemusic.lyrics;

import android.content.Context;

import java.util.concurrent.ConcurrentHashMap;

final class LrclibStrings {
    private static final ConcurrentHashMap<String, Integer> ID_CACHE = new ConcurrentHashMap<>();

    private LrclibStrings() {}

    static int id(Context context, String type, String name) {
        if (context == null || type == null || name == null) return 0;
        String key = type + ':' + name;
        Integer cached = ID_CACHE.get(key);
        if (cached != null) return cached;
        int resolved = context.getResources().getIdentifier(name, type, context.getPackageName());
        ID_CACHE.putIfAbsent(key, resolved);
        return resolved;
    }

    static String text(Context context, String key, Object... args) {
        if (context == null) return key;
        int resId = id(context, "string", "voidhack_lrclib_" + key);
        if (resId == 0) {
            return fallback(key, args);
        }
        try {
            return args.length == 0 ? context.getString(resId) : context.getString(resId, args);
        } catch (RuntimeException ignored) {
            return fallback(key, args);
        }
    }

    private static String fallback(String key, Object... args) {
        switch (key) {
            case "playback_scope": return "Playback scope";
            case "predetermined_only": return "Only predetermined tracks";
            case "scope_both": return "Use local lyrics and LRCLIB only for tracks you choose. Other tracks use Apple Music lyrics. External warnings, pills, badges and source menus are hidden during playback.";
            case "scope_local": return "Use local lyrics only for tracks you choose. Other tracks use Apple Music lyrics. External warnings, pills, badges and source menus are hidden during playback.";
            case "scope_lrclib": return "Use LRCLIB only for tracks you choose. Other tracks use Apple Music lyrics. External warnings, pills, badges and source menus are hidden during playback.";
            case "predetermined_tracks": return "Predetermined tracks";
            case "tracks_unset": return "No tracks set";
            case "one_track": return "1 track";
            case "track_count": return String.format("%1$d tracks", args);
            case "predetermined_tip": return "Change the lyrics source for each song in Predetermined tracks.";
            case "add_track": return "Add track…";
            case "predetermined_empty": return "Tap Add track to choose a recording or enter a title.";
            case "clear_predetermined": return "Clear all predetermined tracks";
            case "match_recording": return "This recording";
            case "match_metadata": return "Matches title and artist";
            case "match_title": return "Matches title only";
            case "source_unavailable": return "No active source for this assignment";
            case "auto_folder": return "Automatic (local folder)";
            case "override_external_auto": return "Automatic (available external sources)";
            case "auto_external": return "Automatic (local folder / LRCLIB)";
            case "currently_playing": return "Currently playing";
            case "manual_track": return "Enter track manually";
            case "next_track": return "Next…";
            case "title_required": return "Enter a track title.";
            case "artist_invalid": return "Enter an artist name or leave it blank.";
            case "recent_tracks": return "Recently played";
            case "filter_tracks": return "Filter recently played tracks";
            case "already_set": return "Already predetermined";
            case "track_settings": return "Track lyrics settings";
            case "settings_category": return "LRCLIB lyrics";
            case "settings_entry": return "LRCLIB lyrics settings";
            case "settings_title": return "LRCLIB lyrics";
            case "settings_category_local": return "Local lyrics";
            case "settings_entry_local": return "Local lyrics settings";
            case "settings_title_local": return "Local lyrics";
            case "badge_short": return "LRC";
            case "badge_ttml_short": return "TTML";
            case "pill_official": return "Official";
            case "pill_lrclib": return "LRCLIB";
            case "pill_local": return "Local lyrics";
            case "pill_loading": return "LRCLIB…";
            case "pill_loading_local": return "Local…";
            case "pill_search": return "Search LRCLIB";
            case "pill_add_local": return "Load lyrics";
            case "instrumental_message": return "Instrumental track (LRCLIB)";
            case "not_found_message": return "No lyrics found on LRCLIB\nTap to search, paste lyrics, or load a file";
            case "not_found_message_lrclib_only": return "No lyrics found on LRCLIB\nTap to search manually";
            case "not_found_message_local_only": return "No local lyrics found\nTap to paste lyrics or load a file";
            case "local_invalid_ttml": return "Could not read the Apple TTML, or it contains no lyrics.";
            case "paste_lyrics_status_ttml": return args.length == 0 ? "TTML" : String.format("TTML · %1$d lines", args);
            case "sheet_title": return "Lyrics source";
            case "back": return "Back";
            case "close": return "Close";
            default: return key;
        }
    }
}
