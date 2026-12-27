import com.dhruv.lyricmotion.core.Yuv;
import java.nio.ByteBuffer;

/** Colours must survive the trip into a video encoder, whatever way its memory is laid out. */
public class YuvTest {
    static int n;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError("FAIL: " + what);
    }

    static int back(int y, int u, int v) {
        double l = (y - 16) * 255.0 / 219, cb = (u - 128) * 255.0 / 224, cr = (v - 128) * 255.0 / 224;
        double r = l + 1.5748 * cr, g = l - 0.187324 * cb - 0.468124 * cr, b = l + 1.8556 * cb;
        return c(r) << 16 | c(g) << 8 | c(b);
    }

    static int c(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    public static void main(String[] a) {
        int w = 16, h = 8;
        int[] tones = {0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0xBB86FC, 0x808080, 0xFF8A3D, 0x101014};
        for (int stride : new int[]{16, 32, 48}) for (int pix : new int[]{1, 2}) for (int tone : tones) {
            int[] px = new int[w * h];
            java.util.Arrays.fill(px, 0xFF000000 | tone);
            ByteBuffer y = ByteBuffer.allocateDirect(stride * h), uv = ByteBuffer.allocateDirect(stride * h * 2);
            ByteBuffer u = uv.duplicate(), v = uv.duplicate();
            int cr = pix == 2 ? stride : stride / 2;
            v.position(pix == 2 ? 1 : cr * h / 2);
            v = v.slice();
            new Yuv(w).write(px, w, h, y, stride, 1, u, cr, pix, v, cr, pix);
            for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
                int q = back(y.get(j * stride + i) & 255, u.get(j / 2 * cr + i / 2 * pix) & 255, v.get(j / 2 * cr + i / 2 * pix) & 255);
                for (int s = 0; s <= 16; s += 8)
                    check(Math.abs((q >> s & 255) - (tone >> s & 255)) <= 3, Integer.toHexString(tone) + " -> " + Integer.toHexString(q) + " stride " + stride + " pix " + pix);
            }
            if (stride > w) check(y.get(w) == 0, "padding is left alone");
        }
        // full HD speed: a frame has to cost far less than painting it
        int W = 1080, H = 1920;
        int[] big = new int[W * H];
        for (int i = 0; i < big.length; i++) big[i] = i * 7919;
        ByteBuffer y = ByteBuffer.allocateDirect(W * H), uv = ByteBuffer.allocateDirect(W * H / 2 + 2);
        ByteBuffer v = uv.duplicate();
        v.position(1);
        v = v.slice();
        Yuv t = new Yuv(W);
        long s = 0;
        for (int i = 0; i < 12; i++) {
            if (i == 6) s = System.nanoTime();
            t.write(big, W, H, y, W, 1, uv, W, 2, v, W, 2);
        }
        System.out.println("YUV CHECKS PASSED (" + n + "), full HD frame " + (System.nanoTime() - s) / 6_000_000f + " ms");
    }
}
