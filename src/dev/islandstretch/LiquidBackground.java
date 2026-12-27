package dev.islandstretch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * 界面背景层：白色系底 + 中性灰柔光，并同步发布
 * 一份<b>重度模糊</b>的副本给液态玻璃使用。
 *
 * 玻璃的质感主要来自这张模糊底：基底被糊成柔和的色块，
 * 玻璃再叠一层半透明白，就得到参考图那种通透的磨砂观感。
 */
public class LiquidBackground extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap published;
    private Bitmap publishedBlurred;
    private int viewWidth;
    private int viewHeight;

    public LiquidBackground(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        viewWidth = w;
        viewHeight = h;
        publish();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawScene(canvas, viewWidth, viewHeight);
    }

    private void drawScene(Canvas canvas, int w, int h) {
        if (w <= 0 || h <= 0) return;

        // 白色底
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(0, 0, w, h, paint);

        paint.setShader(new LinearGradient(
                0, 0, 0, h,
                new int[]{0xFFFFFFFF, 0xFFFDFDFE, 0xFFF7F9FC},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        // 中性灰柔光：给玻璃提供明度落差，不引入色相
        softHalo(canvas, w * 0.08f, h * 0.06f, Math.max(w, h) * 0.62f, 0x225C6B82);
        softHalo(canvas, w * 0.96f, h * 0.34f, Math.max(w, h) * 0.52f, 0x1A5C6B82);
        softHalo(canvas, w * 0.24f, h * 0.94f, Math.max(w, h) * 0.55f, 0x1C5C6B82);
        // 局部提亮，制造亮-暗-亮层次，玻璃边缘才有折光可看
        brightHalo(canvas, w * 0.58f, h * 0.42f, Math.max(w, h) * 0.42f, 0xB3FFFFFF);
    }

    /** 柔和压暗。 */
    private void softHalo(Canvas canvas, float cx, float cy, float radius, int color) {
        if (radius <= 1f) return;
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setShader(new RadialGradient(cx, cy, radius,
                new int[]{color, 0x00000000},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
    }

    /** 柔和提亮。 */
    private void brightHalo(Canvas canvas, float cx, float cy, float radius, int color) {
        if (radius <= 1f) return;
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setShader(new RadialGradient(cx, cy, radius,
                new int[]{color, 0x00FFFFFF},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
    }

    private void publish() {
        if (viewWidth <= 0 || viewHeight <= 0) return;
        try {
            if (published != null && !published.isRecycled()) published.recycle();
            if (publishedBlurred != null && !publishedBlurred.isRecycled()) {
                publishedBlurred.recycle();
            }

            Bitmap sharp = Bitmap.createBitmap(viewWidth, viewHeight, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(sharp);
            drawScene(c, viewWidth, viewHeight);
            published = sharp;

            publishedBlurred = makeBlurred(sharp, 14);
            GlassSource.set(sharp, publishedBlurred);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 用「大幅降采样再平滑放大」做廉价高斯近似。
     * downscale 越大越糊；参考图的背景基本糊成色块，所以取较大值。
     */
    private Bitmap makeBlurred(Bitmap src, int downscale) {
        try {
            int w = Math.max(1, src.getWidth() / downscale);
            int h = Math.max(1, src.getHeight() / downscale);
            Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
            Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(),
                    Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint();
            p.setFilterBitmap(true);
            p.setAntiAlias(true);
            c.drawBitmap(small, null,
                    new android.graphics.Rect(0, 0, src.getWidth(), src.getHeight()), p);
            if (small != src) small.recycle();
            return out;
        } catch (Throwable t) {
            return null;
        }
    }
}
