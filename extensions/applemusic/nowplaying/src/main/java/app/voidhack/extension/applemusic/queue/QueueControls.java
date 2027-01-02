package app.voidhack.extension.applemusic.queue;

import android.content.Context;
import android.view.View;

import java.lang.ref.WeakReference;

import app.voidhack.extension.applemusic.settings.PatchSettings;
import app.voidhack.extension.applemusic.settings.SettingsSection;
import app.voidhack.extension.applemusic.shared.PlayerUiBridge;

public final class QueueControls {
    private static final String KEY = "keep_queue_controls_visible";
    private static WeakReference<Host> active = new WeakReference<>(null);
    private static boolean pendingRefresh;

    public interface Host {
        View getView();
        boolean isHidden();
        boolean isResumed();
        void voidhackRefreshQueueControls();
    }

    private QueueControls() {}

    public static void contributeSettings(SettingsSection section) {
        section.addSwitch(PatchSettings.label(section.activity, KEY),
                PatchSettings.label(section.activity, KEY + "_summary"),
                isEnabled(section.activity), checked -> setEnabled(section.activity, checked));
    }

    private static boolean isEnabled(Context context) {
        return PatchSettings.appearancePreferences(context).getBoolean(KEY, false);
    }

    private static void setEnabled(Context context, boolean enabled) {
        PatchSettings.appearancePreferences(context).edit().putBoolean(KEY, enabled).apply();
        Host host = active.get();
        // Settings usually pauses Queue. Its native onResume does not reveal hidden controls.
        pendingRefresh = enabled && host != null;
        if (pendingRefresh && host.isResumed() && !host.isHidden() && hasPlaybackControls(host)) {
            pendingRefresh = false;
            host.voidhackRefreshQueueControls();
        }
    }

    public static void onResume(Object fragment) {
        if (!(fragment instanceof Host host)) return;
        active = new WeakReference<>(host);
        if (pendingRefresh && !host.isHidden() && hasPlaybackControls(host)
                && isEnabled(host.getView().getContext())) {
            pendingRefresh = false;
            host.voidhackRefreshQueueControls();
        }
    }

    public static boolean shouldBlockFade(Object fragment, int visibility) {
        if (visibility != View.INVISIBLE || !(fragment instanceof Host host) || !hasPlaybackControls(host)) {
            return false;
        }
        if (active.get() != host) active = new WeakReference<>(host);
        return isEnabled(host.getView().getContext());
    }

    private static boolean hasPlaybackControls(Host host) {
        View root = host.getView();
        return root != null && !PlayerUiBridge.isSplitControlsInstalled(root);
    }
}
