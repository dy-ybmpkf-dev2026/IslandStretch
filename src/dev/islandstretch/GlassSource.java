package dev.islandstretch;

import android.graphics.Bitmap;

/**
 * 全局背景采样源：界面背景层把自己的渲染结果放进这里，
 * 液态玻璃从这两张位图里取「背后的内容」。
 *
 * - sharp：原始背景，用于边缘折射取色
 * - blurred：预先重度模糊过的版本，用于玻璃主体的磨砂底
 *   （预模糊比在着色器里做多点采样质量高得多，也不会出环状伪影）
 */
public final class GlassSource {
    private static volatile Bitmap sSharp;
    private static volatile Bitmap sBlurred;
    private static volatile long sVersion = 0L;

    private GlassSource() {}

    public static void set(Bitmap sharp, Bitmap blurred) {
        if (sharp == null) return;
        sSharp = sharp;
        if (blurred != null) sBlurred = blurred;
        sVersion++;
    }

    /** 原始背景。 */
    public static Bitmap get() {
        return sSharp;
    }

    /** 预模糊背景；没有时回退到原图。 */
    public static Bitmap getBlurred() {
        Bitmap b = sBlurred;
        if (b == null || b.isRecycled()) return sSharp;
        return b;
    }

    public static long version() {
        return sVersion;
    }

    public static void invalidate() {
        sVersion++;
    }
}
