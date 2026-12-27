package dev.islandstretch;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;

/**
 * 酷安风格液态玻璃底部导航栏。
 *
 * 与普通高亮块的区别：
 *  1) 静态时：整条是干净的白色半透明玻璃胶囊，选中项直接浮在上面（绿色图标+文字），
 *     不画蓝底圆角方块。
 *  2) 拖动/切换动画时：浮出一颗比导航栏略高（上下凸出）、带透镜折射 + RGB 色散 +
 *     白色边缘高光的液态玻璃气泡（Lens），跟着手指连续移动并实时放大折射身后的
 *     图标与文字，松手后平滑回落并吸附到最近标签。
 *
 * 唯一状态源仍是连续浮点 {@link #position}（0 = 首项，count-1 = 末项）：
 *   - 拖动：position 随手指位移连续变化，玻璃透镜气泡实时跟随
 *   - 松手：动画吸附到最近整数，透镜气泡平滑收起
 *   - 点击：动画移动到落点对应项，期间气泡同样浮现并滑动
 */
public class SegmentedNavBar extends LinearLayout {

    /** 回调：实时选中项变化 / 吸附完成。 */
    public interface Listener {
        void onActiveChanged(int index);
        void onSettled(int index);
    }

    private static final int SNAP_MS = 320;
    private static final int LENS_SHOW_MS = 160;
    private static final int LENS_HIDE_MS = 220;

    /** 液态玻璃透镜着色器：圆角矩形 SDF 折射 + 色散。 */
    private static final String LENS_SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float4 cornerRadii;\n"
            + "uniform float refractionHeight;\n"
            + "uniform float refractionAmount;\n"
            + "uniform float chromaticAberration;\n"
            + "\n"
            + "float radiusAt(float2 c, float4 r) {\n"
            + "    if (c.x >= 0.0) {\n"
            + "        if (c.y <= 0.0) return r.y;\n"
            + "        else return r.z;\n"
            + "    } else {\n"
            + "        if (c.y <= 0.0) return r.x;\n"
            + "        else return r.w;\n"
            + "    }\n"
            + "}\n"
            + "\n"
            + "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 c = abs(coord) - (halfSize - float2(radius));\n"
            + "    float outside = length(max(c, 0.0)) - radius;\n"
            + "    float inside = min(max(c.x, c.y), 0.0);\n"
            + "    return outside + inside;\n"
            + "}\n"
            + "\n"
            + "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n"
            + "    float2 c = abs(coord) - (halfSize - float2(radius));\n"
            + "    if (c.x >= 0.0 || c.y >= 0.0) {\n"
            + "        return sign(coord) * normalize(max(c, 0.0));\n"
            + "    } else {\n"
            + "        float gx = step(c.y, c.x);\n"
            + "        return sign(coord) * float2(gx, 1.0 - gx);\n"
            + "    }\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 centered = coord - halfSize;\n"
            + "    float radius = radiusAt(centered, cornerRadii);\n"
            + "    float sd = sdRoundedRect(centered, halfSize, radius);\n"
            + "    if (-sd >= refractionHeight) {\n"
            + "        return content.eval(coord);\n"
            + "    }\n"
            + "    sd = min(sd, 0.0);\n"
            + "    float t = 1.0 - (-sd) / max(refractionHeight, 0.001);\n"
            + "    float d = (1.0 - sqrt(max(1.0 - t * t, 0.0))) * refractionAmount;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 g = gradSdRoundedRect(centered, halfSize, gradRadius);\n"
            + "    float2 refracted = coord + d * g;\n"
            + "    float disp = chromaticAberration * ((centered.x * centered.y) / max(halfSize.x * halfSize.y, 0.001));\n"
            + "    float2 spread = d * g * disp;\n"
            + "    half4 cR = content.eval(refracted + spread);\n"
            + "    half4 cG = content.eval(refracted);\n"
            + "    half4 cB = content.eval(refracted - spread);\n"
            + "    return half4(cR.r, cG.g, cB.b, (cR.a + cG.a + cB.a) / 3.0);\n"
            + "}\n";

    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensInner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF pill = new RectF();
    private final Path lensPath = new Path();
    private final int touchSlop;
    private final float density;

    /** 唯一状态：连续位置。 */
    private float position = 0f;
    /** 透镜气泡显隐进度：0 = 静态收起，1 = 拖动/切换中完全浮起。 */
    private float lensProgress = 0f;

    private float downX;
    private float downY;
    private float dragBasePos;
    private boolean dragging;

    private ValueAnimator animator;
    private ValueAnimator lensAnim;
    private Listener listener;
    private int liveActive = -1;

    private Bitmap snapBitmap;
    private Canvas snapCanvas;
    private RuntimeShader lensShader;
    private RenderNode lensNode;
    private RenderEffect lensEffect;
    private boolean shaderReady;
    private boolean renderingSnapshot;

    public SegmentedNavBar(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(true);
        setFocusable(true);

        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        lensStroke.setStyle(Paint.Style.STROKE);
        lensInner.setStyle(Paint.Style.STROKE);

        if (Build.VERSION.SDK_INT >= 33) {
            try {
                lensShader = new RuntimeShader(LENS_SHADER);
                lensNode = new RenderNode("nav_lens");
                shaderReady = true;
            } catch (Throwable t) {
                shaderReady = false;
            }
        }
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    // ───────────────────────── 状态 ─────────────────────────

    public void setPosition(float p) {
        int n = getChildCount();
        if (n == 0) return;
        float clamped = Math.max(0f, Math.min(n - 1f, p));
        position = clamped;
        invalidate();

        int active = Math.round(clamped);
        active = Math.max(0, Math.min(n - 1, active));
        if (active != liveActive) {
            liveActive = active;
            if (listener != null) listener.onActiveChanged(active);
        }
    }

    public float getPosition() {
        return position;
    }

    private void animateLens(final float to, int duration) {
        if (lensAnim != null) {
            lensAnim.cancel();
            lensAnim = null;
        }
        if (Math.abs(to - lensProgress) < 0.005f) {
            lensProgress = to;
            invalidate();
            return;
        }
        lensAnim = ValueAnimator.ofFloat(lensProgress, to);
        lensAnim.setDuration(duration);
        lensAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                lensProgress = (float) a.getAnimatedValue();
                invalidate();
            }
        });
        lensAnim.start();
    }

    public void animateTo(int index) {
        int n = getChildCount();
        if (n == 0) return;
        final int target = Math.max(0, Math.min(n - 1, index));

        cancelAnim();

        if (Math.abs(target - position) < 0.0005f) {
            setPosition(target);
            animateLens(0f, LENS_HIDE_MS);
            if (listener != null) listener.onSettled(target);
            return;
        }

        animateLens(1f, LENS_SHOW_MS);
        animator = ValueAnimator.ofFloat(position, target);
        animator.setDuration(SNAP_MS);
        animator.setInterpolator(new OvershootInterpolator(0.75f));
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                setPosition((float) a.getAnimatedValue());
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                setPosition(target);
                animateLens(0f, LENS_HIDE_MS);
                if (listener != null) listener.onSettled(target);
            }
        });
        animator.start();
    }

    private void snapToNearest() {
        int n = getChildCount();
        if (n == 0) return;
        int target = Math.round(position);
        target = Math.max(0, Math.min(n - 1, target));
        animateTo(target);
    }

    private void cancelAnim() {
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
    }

    // ───────────────────────── 绘制 ─────────────────────────

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (renderingSnapshot) {
            super.dispatchDraw(canvas);
            return;
        }

        // 先正常画出子项（图标与文字）
        super.dispatchDraw(canvas);

        // 静态时不再画任何方块；仅在拖动/切换动画期间叠加液态玻璃透镜气泡
        if (lensProgress <= 0.01f) return;

        updateLensRect();
        if (pill.width() <= 0f || pill.height() <= 0f) return;

        drawLensBubble(canvas);
    }

    /** 酷安样式的透镜气泡：宽度随选中项插值，高度在浮起时上下凸出。 */
    private void updateLensRect() {
        int n = getChildCount();
        if (n == 0) {
            pill.setEmpty();
            return;
        }
        float p = Math.max(0f, Math.min(n - 1f, position));
        int i = Math.min((int) Math.floor(p), n - 1);
        int j = Math.min(i + 1, n - 1);
        float t = p - i;

        View a = getChildAt(i);
        View b = getChildAt(j);
        if (a.getWidth() == 0 || b.getWidth() == 0) {
            pill.setEmpty();
            return;
        }

        float ca = (a.getLeft() + a.getRight()) * 0.5f;
        float cb = (b.getLeft() + b.getRight()) * 0.5f;
        float cx = ca + (cb - ca) * t;

        float baseW = ((a.getWidth() + b.getWidth()) * 0.5f) * 1.18f;
        float extraW = 14f * density * lensProgress;
        float hw = (baseW + extraW) * 0.5f;

        float baseH = getHeight() - 8f * density;
        float extraH = 18f * density * lensProgress;
        float hh = (baseH + extraH) * 0.5f;
        float cy = getHeight() * 0.5f;

        pill.set(cx - hw, cy - hh, cx + hw, cy + hh);
    }

    /** 把自身子项拍到离屏位图，再通过 SDF 折射+色散画进气泡形状。 */
    private void drawLensBubble(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float r = pill.height() * 0.5f;
        lensPath.reset();
        lensPath.addRoundRect(pill, r, r, Path.Direction.CW);

        int lw = Math.max(1, Math.round(pill.width()));
        int lh = Math.max(1, Math.round(pill.height()));

        int alpha = (int) (255 * Math.min(1f, lensProgress));

        if (shaderReady && lensShader != null && lensNode != null) {
            try {
                if (snapBitmap == null || snapBitmap.getWidth() != w || snapBitmap.getHeight() != h) {
                    if (snapBitmap != null && !snapBitmap.isRecycled()) snapBitmap.recycle();
                    snapBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    snapCanvas = new Canvas(snapBitmap);
                }
                // 把当前导航栏（白底 + 图标文字）拍成快照，让气泡实时折射身后的图标
                snapBitmap.eraseColor(0x00000000);
                snapCanvas.drawColor(0xF5FFFFFF);
                renderingSnapshot = true;
                super.dispatchDraw(snapCanvas);
                renderingSnapshot = false;

                lensNode.setPosition(0, 0, lw, lh);
                android.graphics.RecordingCanvas rc = lensNode.beginRecording(lw, lh);
                rc.translate(-pill.left, -pill.top);
                // 略微放大，做出凸透镜放大的观感
                float scale = 1.0f + 0.08f * lensProgress;
                rc.scale(scale, scale, pill.centerX(), pill.centerY());
                rc.drawBitmap(snapBitmap, 0f, 0f, bmpPaint);
                lensNode.endRecording();

                lensShader.setFloatUniform("size", (float) lw, (float) lh);
                lensShader.setFloatUniform("cornerRadii", r, r, r, r);
                lensShader.setFloatUniform("refractionHeight", 16f * density);
                lensShader.setFloatUniform("refractionAmount", 22f * density * lensProgress);
                lensShader.setFloatUniform("chromaticAberration", 0.85f * lensProgress);

                if (lensEffect == null) {
                    lensEffect = RenderEffect.createRuntimeShaderEffect(lensShader, "content");
                    lensNode.setRenderEffect(lensEffect);
                }

                int save = canvas.save();
                canvas.clipPath(lensPath);
                canvas.translate(pill.left, pill.top);
                canvas.drawRenderNode(lensNode);
                canvas.restoreToCount(save);
            } catch (Throwable t) {
                renderingSnapshot = false;
                lensPaint.setColor((Math.min(180, alpha) << 24) | 0xFFFFFF);
                canvas.drawPath(lensPath, lensPaint);
            }
        } else {
            lensPaint.setColor((Math.min(180, alpha) << 24) | 0xFFFFFF);
            canvas.drawPath(lensPath, lensPaint);
        }

        // 顶部/底部环境高光 + 极细白边，营造通透玻璃边缘
        lensPaint.setShader(new LinearGradient(
                pill.left, pill.top, pill.left, pill.bottom,
                new int[]{
                        ((int) (0x66 * lensProgress) << 24) | 0xFFFFFF,
                        0x00FFFFFF,
                        ((int) (0x26 * lensProgress) << 24) | 0xFFFFFF
                },
                new float[]{0f, 0.35f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(lensPath, lensPaint);
        lensPaint.setShader(null);

        lensStroke.setStrokeWidth(Math.max(1f, 1.2f * density));
        lensStroke.setShader(new LinearGradient(
                pill.left, pill.top, pill.left, pill.bottom,
                new int[]{
                        ((int) (0xF2 * lensProgress) << 24) | 0xFFFFFF,
                        ((int) (0x55 * lensProgress) << 24) | 0xFFFFFF,
                        ((int) (0x18 * lensProgress) << 24) | 0x000000
                },
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawPath(lensPath, lensStroke);
        lensStroke.setShader(null);

        // 内侧一圈柔和暗影，体现玻璃厚度
        RectF inner = new RectF(pill);
        inner.inset(1.5f * density, 1.5f * density);
        lensInner.setStrokeWidth(2f * density);
        lensInner.setColor(((int) (0x14 * lensProgress) << 24) | 0x000000);
        canvas.drawRoundRect(inner, Math.max(0f, r - 1.5f * density),
                Math.max(0f, r - 1.5f * density), lensInner);
    }

    private float segmentWidth() {
        int n = getChildCount();
        if (n < 2) return 0f;
        View a = getChildAt(0);
        View b = getChildAt(1);
        float ca = (a.getLeft() + a.getRight()) * 0.5f;
        float cb = (b.getLeft() + b.getRight()) * 0.5f;
        return cb - ca;
    }

    private int indexAt(float x) {
        int n = getChildCount();
        if (n == 0) return 0;
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            View c = getChildAt(i);
            float cx = (c.getLeft() + c.getRight()) * 0.5f;
            float d = Math.abs(x - cx);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    // ───────────────────────── 手势 ─────────────────────────

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = ev.getX();
                downY = ev.getY();
                dragBasePos = position;
                dragging = false;
                cancelAnim();
                animateLens(1f, LENS_SHOW_MS);
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;

                if (!dragging) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        dragging = true;
                        downX = ev.getX();
                        dragBasePos = position;
                    } else {
                        return true;
                    }
                }

                float seg = segmentWidth();
                if (seg > 1f) {
                    float dxNow = ev.getX() - downX;
                    setPosition(dragBasePos + dxNow / seg);
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                boolean wasDragging = dragging;
                dragging = false;

                if (wasDragging) {
                    snapToNearest();
                } else {
                    int target = indexAt(ev.getX());
                    animateTo(target);
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                snapToNearest();
                return true;
            }

            default:
                return super.onTouchEvent(ev);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return false;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelAnim();
        if (lensAnim != null) {
            lensAnim.cancel();
            lensAnim = null;
        }
        if (lensNode != null) lensNode.setRenderEffect(null);
        if (snapBitmap != null && !snapBitmap.isRecycled()) {
            snapBitmap.recycle();
            snapBitmap = null;
        }
    }
}
