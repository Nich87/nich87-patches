package app.voidhack.extension.applemusic.glass;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;
import android.util.LruCache;

import java.util.List;

public final class GlassHaze {
    private static final LruCache<List<?>, RenderEffect> effects = new LruCache<>(16);

    private GlassHaze() {}

    public static RenderEffect create(Context context, float blurDp, float scale, long size, long offset) {
        if (Build.VERSION.SDK_INT < 33 || !Float.isFinite(scale) || scale <= 0f) return null;
        float density = context.getResources().getDisplayMetrics().density;
        float width = Float.intBitsToFloat((int) (size >>> 32));
        float height = Float.intBitsToFloat((int) size);
        float left = Float.intBitsToFloat((int) (offset >>> 32));
        float top = Float.intBitsToFloat((int) offset);
        if (!GlassTabletPolicy.isHazeControl(blurDp, width / density, height / density)
                || !Float.isFinite(left) || !Float.isFinite(top)) return null;
        boolean dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return effect(width * scale, height * scale, left * scale, top * scale, density * scale, dark);
    }

    static RenderEffect effect(float width, float height, float left, float top, float pixels, boolean dark) {
        List<?> key = List.of(width, height, left, top, pixels, dark);
        RenderEffect cached = effects.get(key);
        if (cached != null) return cached;
        try {
            RuntimeShader shader = new RuntimeShader(GlassShaders.HAZE);
            shader.setFloatUniform("extent", width, height);
            shader.setFloatUniform("captureSize", width + left, height + top);
            shader.setFloatUniform("center", left + width / 2f, top + height / 2f);
            shader.setFloatUniform("cornerRadius", Math.min(width, height) / 2f);
            shader.setFloatUniform("density", pixels);
            shader.setFloatUniform("dark", dark ? 1f : 0f);
            shader.setFloatUniform("light", -0.35f, -0.85f);
            float blur = 2f * pixels;
            RenderEffect effect = RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "scene"),
                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            effects.put(key, effect);
            return effect;
        } catch (IllegalArgumentException exception) {
            Log.w(LiquidGlass.TAG, "Using native control background", exception);
            return null;
        }
    }
}
