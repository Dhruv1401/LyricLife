package com.dhruv.lyricmotion;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * API 33+ (Android 13) only: stretches a small background field over the screen in an AGSL pass.
 * Plain bilinear stretching of a 64-cell field shows its cells as faint diamonds, and dark
 * gradients show 8-bit steps; this pass samples the field through a cubic B-spline and adds half
 * a step of dither, so both are gone. Loaded only when the platform has RuntimeShader; any
 * failure falls back to the bilinear stretch that API 26-32 always uses.
 */
@android.annotation.TargetApi(33)
public final class LiquidShader33 {
    private static final String AGSL =
            "uniform shader img;\n" +
            "uniform float2 org;\n" +
            "uniform float2 cells;\n" +       // field cells per screen pixel
            "half4 main(float2 p) {\n" +
            "    float2 q = (p - org) * cells - 0.5;\n" +
            "    float2 f = fract(q);\n" +
            "    float2 i = q - f;\n" +
            "    float2 f2 = f * f, f3 = f2 * f, g = 1.0 - f;\n" +
            "    float2 w0 = g * g * g / 6.0;\n" +
            "    float2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;\n" +
            "    float2 w3 = f3 / 6.0;\n" +
            "    float2 s0 = w0 + w1, s1 = 1.0 - s0;\n" +
            "    float2 a = i - 0.5 + w1 / s0;\n" +
            "    float2 b = i + 1.5 + w3 / s1;\n" +
            "    half4 top = mix(img.eval(float2(b.x, a.y)), img.eval(a), half(s0.x));\n" +
            "    half4 low = mix(img.eval(b), img.eval(float2(a.x, b.y)), half(s0.x));\n" +
            "    half4 c = mix(low, top, half(s0.y));\n" +
            "    float n = fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));\n" +
            "    return half4(c.rgb + half3(half((n - 0.5) / 255.0)), 1.0);\n" +
            "}\n";

    private LiquidShader33() {
    }

    private static RuntimeShader shader;
    private static BitmapShader src;
    private static Bitmap srcBmp;
    private static boolean broken;
    private static final Paint paint = new Paint();
    private static final Matrix nudge = new Matrix();
    private static boolean odd;

    /** Draws the field into dst; false (never throws) = the caller stretches it the plain way. */
    public static boolean draw(Canvas c, Bitmap field, RectF dst) {
        if (broken || !c.isHardwareAccelerated()) return false;       // pictures and clips are drawn in software
        try {
            if (shader == null) shader = new RuntimeShader(AGSL);
            if (srcBmp != field) {
                srcBmp = field;
                src = new BitmapShader(field, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                src.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            // the field's pixels change every frame, but a BitmapShader keeps the image it was first
            // drawn with until its matrix changes: an invisible nudge makes it look again
            odd = !odd;
            nudge.setTranslate(odd ? 1e-4f : 2e-4f, 0f);
            src.setLocalMatrix(nudge);
            shader.setInputShader("img", src);
            shader.setFloatUniform("org", dst.left, dst.top);
            shader.setFloatUniform("cells", field.getWidth() / dst.width(), field.getHeight() / dst.height());
            paint.setShader(shader);
            c.drawRect(dst, paint);
            return true;
        } catch (Throwable e) {
            broken = true;          // do not retry a pass the device has refused once a frame
            shader = null;
            src = null;
            srcBmp = null;
            return false;
        }
    }
}
