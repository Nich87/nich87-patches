package app.voidhack.extension.applemusic.tablet;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import app.voidhack.extension.applemusic.settings.PatchSettings;
import app.voidhack.extension.applemusic.settings.SettingsSection;
import app.voidhack.extension.applemusic.shared.LibraryStrings;

/** Local media volume. The output chooser retains Apple's route and SharePlay behavior. */
public final class SplitVolume extends LinearLayout implements SeekBar.OnSeekBarChangeListener {
    private static final String KEY = "tablet_split_volume";
    private static final int STREAM = AudioManager.STREAM_MUSIC;
    private static final String EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE";

    private final AudioManager audio;
    private final SeekBar slider;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener preference = (store, key) -> {
        if (KEY.equals(key)) updateVisibility();
    };
    private boolean listening;
    private final BroadcastReceiver volume = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent.getIntExtra(EXTRA_STREAM, STREAM) == STREAM) refreshIfIdle();
        }
    };
    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) { refreshIfIdle(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) { refreshIfIdle(); }
    };

    public static void contributeSettings(SettingsSection section) {
        Context context = section.activity;
        SharedPreferences prefs = PatchSettings.appearancePreferences(context);
        int title = LibraryStrings.id(context, "string", "voidhack_split_volume_title");
        section.addSwitch(context.getString(title), null, prefs.getBoolean(KEY, true),
                enabled -> prefs.edit().putBoolean(KEY, enabled).apply());
    }

    public SplitVolume(Context context, AttributeSet attrs) {
        super(context, attrs);
        audio = context.getSystemService(AudioManager.class);
        prefs = PatchSettings.appearancePreferences(context);
        setGravity(Gravity.CENTER_VERTICAL);
        speaker("ic_video_player_volume_low");
        slider = new SeekBar(context);
        slider.setContentDescription(context.getString(LibraryStrings.id(context, "string", "ax_video_player_volume")));
        slider.setPadding(dp(8), 0, dp(8), 0);
        // Keep the full 48dp touch target while drawing a narrow track.
        slider.setMinHeight(dp(6));
        slider.setMaxHeight(dp(6));
        slider.setThumb(null);
        slider.setBackground(null);
        slider.setSplitTrack(false);
        // SeekBar mirrors its canvas for RTL, so the drawable itself fills from the left.
        LayerDrawable track = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                bar(0x40ffffff), new ScaleDrawable(bar(0xccffffff), Gravity.LEFT, 1f, -1f)});
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        slider.setProgressDrawable(track);
        slider.setOnSeekBarChangeListener(this);
        addView(slider, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        speaker("ic_video_player_volume_full");
        updateVisibility();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void speaker(String drawable) {
        ImageView icon = new ImageView(getContext());
        icon.setImageResource(LibraryStrings.id(getContext(), "drawable", drawable));
        icon.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        icon.setAlpha(.7f);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon, new LayoutParams(dp(16), dp(16)));
    }

    private GradientDrawable bar(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setSize(dp(8), dp(6));
        drawable.setCornerRadius(dp(3));
        return drawable;
    }

    private void updateVisibility() {
        setVisibility(prefs.getBoolean(KEY, true) && audio != null && !audio.isVolumeFixed() ? VISIBLE : GONE);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(preference);
        updateVisibility();
    }

    @Override protected void onDetachedFromWindow() {
        setListening(false);
        prefs.unregisterOnSharedPreferenceChangeListener(preference);
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        setListening(visible);
    }

    private void setListening(boolean visible) {
        if (audio == null || visible == listening) return;
        if (visible) {
            IntentFilter filter = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
            if (Build.VERSION.SDK_INT >= 33) {
                getContext().registerReceiver(volume, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                getContext().registerReceiver(volume, filter);
            }
            audio.registerAudioDeviceCallback(devices, null);
            listening = true;
            // Also catch changes missed while the screen or panel was hidden.
            refresh();
        } else {
            listening = false;
            audio.unregisterAudioDeviceCallback(devices);
            getContext().unregisterReceiver(volume);
        }
    }

    private void refreshIfIdle() {
        if (listening && !slider.isPressed()) refresh();
    }

    private void refresh() {
        if (audio == null) return;
        slider.setMin(audio.getStreamMinVolume(STREAM));
        slider.setMax(audio.getStreamMaxVolume(STREAM));
        slider.setProgress(audio.isStreamMute(STREAM) ? slider.getMin() : audio.getStreamVolume(STREAM));
    }

    @Override public void onProgressChanged(SeekBar bar, int step, boolean user) {
        if (!user || audio == null) return;
        try {
            audio.setStreamVolume(STREAM, step, 0);
        } catch (SecurityException ignored) {
            // A device policy or Do Not Disturb can reject a volume change.
        }
        refresh();
    }

    @Override public void onStartTrackingTouch(SeekBar bar) {}
    @Override public void onStopTrackingTouch(SeekBar bar) { refresh(); }
}
