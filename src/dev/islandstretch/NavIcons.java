package dev.islandstretch;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** 底部导航图标：纯 Path 绘制的极简图标，颜色可随选中态切换。 */
public class NavIcons extends Drawable {

    public static final int HOME = 0;
    public static final int LOOK = 1;
    public static final int FONT = 2;
    public static final int COLOR = 3;
    public static final int ABOUT = 4;

    private final int type;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rectF = new RectF();

    public NavIcons(int type, int color) {
        this.type = type;
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.CENTER);
        setColor(color);
    }

    public void setColor(int color) {
        fill.setColor(color);
        stroke.setColor(color);
        textPaint.setColor(color);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float s = Math.min(b.width(), b.height());
        float u = s / 24f;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        stroke.setStrokeWidth(2.1f * u);

        switch (type) {
            case HOME: {
                path.reset();
                path.moveTo(cx - 9.2f * u, cy - 1.2f * u);
                path.lineTo(cx, cy - 9.4f * u);
                path.lineTo(cx + 9.2f * u, cy - 1.2f * u);
                path.close();
                canvas.drawPath(path, fill);
                rectF.set(cx - 7.4f * u, cy - 1.4f * u, cx + 7.4f * u, cy + 9f * u);
                canvas.drawRoundRect(rectF, 2.2f * u, 2.2f * u, fill);
                break;
            }
            case LOOK: {
                float[] ys = {cy - 6.4f * u, cy, cy + 6.4f * u};
                float[] knobs = {cx - 3.4f * u, cx + 3.8f * u, cx - 1.2f * u};
                for (int i = 0; i < 3; i++) {
                    path.reset();
                    path.moveTo(cx - 9f * u, ys[i]);
                    path.lineTo(cx + 9f * u, ys[i]);
                    canvas.drawPath(path, stroke);
                    canvas.drawCircle(knobs[i], ys[i], 2.5f * u, fill);
                }
                break;
            }
            case FONT: {
                textPaint.setTextSize(s * 0.78f);
                Paint.FontMetricsInt fm = textPaint.getFontMetricsInt();
                float baseline = cy - (fm.ascent + fm.descent) / 2f;
                canvas.drawText("A", cx, baseline, textPaint);
                break;
            }
            case COLOR: {
                canvas.drawCircle(cx, cy, 8.6f * u, stroke);
                canvas.drawCircle(cx, cy, 3.2f * u, fill);
                break;
            }
            default: {
                canvas.drawCircle(cx, cy, 8.8f * u, stroke);
                canvas.drawCircle(cx, cy - 4.2f * u, 1.7f * u, fill);
                rectF.set(cx - 1.1f * u, cy - 1.2f * u, cx + 1.1f * u, cy + 5.2f * u);
                canvas.drawRoundRect(rectF, 1.1f * u, 1.1f * u, fill);
                break;
            }
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        stroke.setAlpha(alpha);
        textPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
        stroke.setColorFilter(cf);
        textPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
