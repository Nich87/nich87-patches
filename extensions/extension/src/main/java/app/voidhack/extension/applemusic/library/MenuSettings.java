package app.voidhack.extension.applemusic.library;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;

import app.voidhack.extension.applemusic.menus.MenuVisibility;

final class MenuSettings {
    // Each preference key is paired with Apple's localized label for that destination.
    private static final String[][] NAVIGATION = {
            {"nav_home", "listen_now"}, {"nav_new", "new_tab_name"}, {"nav_radio", "radio"},
            {"nav_library", "setting_library"}, {"nav_search", "search"}
    };
    private MenuSettings() {}

    static String title(Activity activity) {
        return text(activity, "navigation");
    }

    private static String text(Activity activity, String key) {
        return activity.getString(LibraryStrings.id(activity, "string", "voidhack_menu_" + key));
    }

    static void open(Activity activity) {
        String[] keys = new String[NAVIGATION.length];
        boolean[] visible = new boolean[keys.length];
        String[] labels = new String[keys.length];
        for (int index = 0; index < keys.length; index++) {
            keys[index] = NAVIGATION[index][0];
            labels[index] = activity.getString(LibraryStrings.id(activity, "string", NAVIGATION[index][1]));
            visible[index] = !MenuVisibility.hidden(keys[index]);
        }
        new AlertDialog.Builder(activity)
                .setTitle(title(activity))
                .setMultiChoiceItems(labels, visible, (dialog, index, checked) -> {
                    visible[index] = checked;
                    if (!anyVisible(visible)) {
                        visible[index] = true;
                        ((AlertDialog) dialog).getListView().setItemChecked(index, true);
                        Toast.makeText(activity, text(activity, "keep_one"), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    MenuVisibility.save(activity, keys, visible);
                    Toast.makeText(activity, text(activity, "restart"), Toast.LENGTH_LONG).show();
                })
                .show();
    }

    private static boolean anyVisible(boolean[] visible) {
        for (boolean item : visible) if (item) return true;
        return false;
    }
}
