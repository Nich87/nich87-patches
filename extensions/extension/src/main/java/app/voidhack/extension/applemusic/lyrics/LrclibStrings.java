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
