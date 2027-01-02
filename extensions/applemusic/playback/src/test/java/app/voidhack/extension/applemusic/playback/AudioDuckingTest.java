package app.voidhack.extension.applemusic.playback;

import android.content.SharedPreferences;
import android.media.AudioManager;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AudioDuckingTest {
    @Test
    public void onlyDuckRequestsFollowTheLiveSwitch() throws Exception {
        Map<String, Boolean> settings = new HashMap<>();
        SharedPreferences store = (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    assertEquals("getBoolean", method.getName());
                    return settings.getOrDefault(args[0], (Boolean) args[1]);
                });
        Field preferences = AudioDucking.class.getDeclaredField("preferences");
        preferences.setAccessible(true);
        Object previous = preferences.get(null);
        try {
            preferences.set(null, store);
            int duck = AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK;
            assertTrue(AudioDucking.shouldIgnore(duck));
            assertFalse(AudioDucking.shouldIgnore(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT));
            assertFalse(AudioDucking.shouldIgnore(AudioManager.AUDIOFOCUS_LOSS));
            assertFalse(AudioDucking.shouldIgnore(AudioManager.AUDIOFOCUS_GAIN));
            settings.put("disable_audio_ducking", false);
            assertFalse(AudioDucking.shouldIgnore(duck));
            settings.put("disable_audio_ducking", true);
            assertTrue(AudioDucking.shouldIgnore(duck));
        } finally {
            preferences.set(null, previous);
        }
    }
}
