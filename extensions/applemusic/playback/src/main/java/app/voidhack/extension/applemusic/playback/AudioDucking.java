package app.voidhack.extension.applemusic.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import app.voidhack.extension.applemusic.settings.PatchSettings;
import app.voidhack.extension.applemusic.settings.SettingsSection;

public final class AudioDucking {
    private static final String DISABLE_DUCKING = "disable_audio_ducking";
    private static volatile SharedPreferences preferences;

    private AudioDucking() {}

    public static void initialize(Context context) {
        preferences = context.getSharedPreferences("voidhack_playback", Context.MODE_PRIVATE);
    }

    public static void requestCallbacks(AudioFocusRequest.Builder builder) {
        // Android can duck without notifying the player. Always route these requests to
        // Apple's listener so the switch works even while the controller holds focus.
        builder.setWillPauseWhenDucked(true);
    }

    public static boolean shouldIgnore(int focusChange) {
        SharedPreferences store = preferences;
        return focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                && store != null && store.getBoolean(DISABLE_DUCKING, true);
    }

    public static void contributeSettings(SettingsSection section) {
        SharedPreferences store = preferences;
        if (store == null) return;
        section.addSwitch(PatchSettings.label(section.activity, DISABLE_DUCKING),
                PatchSettings.label(section.activity, DISABLE_DUCKING + "_summary"),
                store.getBoolean(DISABLE_DUCKING, true),
                checked -> store.edit().putBoolean(DISABLE_DUCKING, checked).apply());
    }
}
