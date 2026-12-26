package com.dhruv.lyricmotion;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * API 33+ (Android 13) only: a full-resolution AGSL pass over the 64 px liquid mesh — smooth
 * refraction plus a touch of red/blue edge dispersion, so the surface reads at native resolution
 * instead of a stretched bitmap. Loaded only when the platform has RuntimeShader; any failure
 * falls back to the plain CPU mesh (the path API 26-32 always uses).
 */
public final class LiquidShader33 {
    private static final String AGSL =
            "uniform shader img;\n" +
            "uniform float2 res;\n" +
            "uniform float time;\n" +
            "uniform float amp;\n" +
            "half4 main(float2 p) {\n" +
            "    float2 uv = p / res;\n" +
            "    float w = sin(uv.y * 16.0 + time * 1.6) * sin(uv.x * 11.0 - time * 1.25);\n" +
            "    float2 d = float2(w, w * 0.6) * amp;\n" +
            "    half4 r = img.eval(p + d * 1.5);\n" +
            "    half4 g = img.eval(p);\n" +
            "    half4 b = img.eval(p - d * 1.5);\n" +
            "    return half4(r.r, g.g, b.b, 1.0);\n" +
            "}\n";

    private LiquidShader33() {
    }

    private static RuntimeShader shader;
    private static BitmapShader src;
    private static Bitmap srcBmp;
    private static final Paint paint = new Paint();
    private static final Matrix matrix = new Matrix();

    /** Draws the liquid bitmap into dst with the AGSL pass; false (never throws) = use the CPU path. */
    public static boolean draw(Canvas c, Bitmap liquid, Rect dst, float time, float lift) {
        try {
            if (shader == null) shader = new RuntimeShader(AGSL);
            if (src == null || srcBmp != liquid) {
                srcBmp = liquid;
                src = new BitmapShader(liquid, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            // map the bitmap's pixels onto dst
            matrix.reset();
            matrix.setScale(dst.width() / (float) liquid.getWidth(), dst.height() / (float) liquid.getHeight());
            matrix.postTranslate(dst.left, dst.top);
            src.setLocalMatrix(matrix);
            shader.setInputShader("img", src);
            shader.setFloatUniform("res", (float) dst.width(), (float) dst.height());
            shader.setFloatUniform("time", time);
            shader.setFloatUniform("amp", 0.6f + 2.2f * Math.max(0f, Math.min(1f, lift)));
            paint.setShader(shader);
            c.save();
            c.translate(dst.left, dst.top);
            c.drawRect(0f, 0f, (float) dst.width(), (float) dst.height(), paint);
            c.restore();
            return true;
        } catch (Throwable e) {
            shader = null;
            return false;
        }
    }
}
