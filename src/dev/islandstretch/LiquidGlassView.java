package dev.islandstretch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;
import android.widget.LinearLayout;

/**
 * 液态玻璃容器（纯 Java View 实现）。
 *
 * 参数严格对齐 Kyant0/AndroidLiquidGlass 的 LiquidButton 参考实现：
 *   lens(12dp, 24dp) + blur(2dp) + HighlightStyle.Default(白色 0.5, 45°, BlendMode.Plus)
 *
 * 关键点：玻璃本体完全透明，不加任何白色蒙版；
 * 质感来自「边缘折射 + 迎光面带加色高光 + 细描边 + 柔和投影」四层。
 */
public class LiquidGlassView extends LinearLayout {

    private static final String TAG = "IslandGlass";

    /** 折射 + 模糊 +（可选）色散，单次采样完成。 */
    private static final String SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float4 cornerRadii;\n"
            + "uniform float refractionHeight;\n"
            + "uniform float refractionAmount;\n"
            + "uniform float dispersion;\n"
            + "uniform float blurRadius;\n"
            + "uniform float depthEffect;\n"
            + "uniform float saturation;\n"
            + "\n"
            + "half4 sat(half4 c) {\n"
            + "    float l = dot(c.rgb, half3(0.299, 0.587, 0.114));\n"
            + "    c.rgb = mix(half3(l), c.rgb, saturation);\n"
            + "    return c;\n"
            + "}\n"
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
            + "half4 sampleBlur(float2 coord) {\n"
            + "    if (blurRadius <= 0.5) return content.eval(coord);\n"
            + "    half4 sum = content.eval(coord) * 2.0;\n"
            + "    for (int i = 0; i < 6; i++) {\n"
            + "        float a = float(i) * 1.0471976;\n"
            + "        float2 o = float2(cos(a), sin(a)) * blurRadius;\n"
            + "        sum += content.eval(coord + o);\n"
            + "        sum += content.eval(coord - o);\n"
            + "    }\n"
            + "    return sum / 14.0;\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = size * 0.5;\n"
            + "    float2 centered = coord - halfSize;\n"
            + "    float radius = radiusAt(centered, cornerRadii);\n"
            + "    float sd = sdRoundedRect(centered, halfSize, radius);\n"
            + "\n"
            + "    if (-sd >= refractionHeight) {\n"
            + "        return sat(sampleBlur(coord));\n"
            + "    }\n"
            + "    sd = min(sd, 0.0);\n"
            + "\n"
            + "    float t = 1.0 - (-sd) / max(refractionHeight, 0.001);\n"
            + "    float d = (1.0 - sqrt(max(1.0 - t * t, 0.0))) * refractionAmount;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 g = gradSdRoundedRect(centered, halfSize, gradRadius);\n"
            + "    if (depthEffect > 0.0) {\n"
            + "        g = normalize(g + depthEffect * normalize(centered));\n"
            + "    }\n"
            + "    float2 refracted = coord + d * g;\n"
            + "\n"
            + "    if (dispersion <= 0.001) {\n"
            + "        return sat(sampleBlur(refracted));\n"
            + "    }\n"
            + "    float2 spread = d * g * dispersion\n"
            + "            * ((centered.x * centered.y) / max(halfSize.x * halfSize.y, 0.001));\n"
            + "    half4 cR = sampleBlur(refracted + spread);\n"
            + "    half4 cG = sampleBlur(refracted);\n"
            + "    half4 cB = sampleBlur(refracted - spread);\n"
            + "    return sat(half4(cR.r, cG.g, cB.b, (cR.a + cG.a + cB.a) / 3.0));\n"
            + "}\n";

    /** 迎光面边缘高光：只在靠近轮廓的窄带内生效，移植自 DefaultHighlightShaderString。 */
    private static final String HIGHLIGHT_SHADER = ""
            + "uniform float2 size;\n"
            + "uniform float4 cornerRadii;\n"
            + "layout(color) uniform half4 color;\n"
            + "uniform float angle;\n"
            + "uniform float falloff;\n"
            + "uniform float rimWidth;\n"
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
            + "    float inside = -sd;\n"
            + "    if (inside > rimWidth) return half4(0.0);\n"
            + "    float band = 1.0 - clamp(inside / max(rimWidth, 0.001), 0.0, 1.0);\n"
            + "    band = band * band;\n"
            + "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n"
            + "    float2 grad = gradSdRoundedRect(centered, halfSize, gradRadius);\n"
            + "    float2 normal = float2(cos(angle), sin(angle));\n"
            + "    float d = dot(grad, normal);\n"
            + "    float intensity = pow(abs(d), falloff) * band;\n"
            + "    return color * intensity;\n"
            + "}\n";

    private final Paint refractionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bevelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenStroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final RectF ringRect = new RectF();
    private final Path clipPath = new Path();
    private final int[] loc = new int[2];
    private final float[] radii = new float[8];

    private final RenderNode node;
    private RuntimeShader shader;
    private RuntimeShader highlight;
    private RenderEffect effect;
    private boolean shaderReady;

    /** 预渲染的柔和投影位图，让玻璃与白底之间产生「离地」层次。 */
    private Bitmap shadowBitmap;
    private int shadowPad;

    private int cornerRadius = 24;
    /** 白色半透明填充：参考图那种通透磨砂靠它把基底压亮一层。 */
    private int tintColor = 0x59FFFFFF;
    private float refraction = 1f;
    private float dispersion = 0f;
    private float blur = 1f;
    private boolean enabled = true;
    private float pressLift = 0f;

    /** 折射带厚度 / 位移（px），默认按参考值 12dp / 24dp 推算。 */
    private float refractionHeightPx = 0f;
    private float refractionAmountPx = 0f;
    private float depthEffect = 1f;
    /** 高光角度（弧度），45°。 */
    private float highlightAngle = (float) (Math.PI / 4.0);
    /** 高光强度（0–1）。 */
    private float highlightAlpha = 1.0f;
    /** 背景饱和度提升倍数，1 为不处理。 */
    private float saturation = 1f;
    /** 是否画边缘描边（硬边框）。 */
    private boolean borderEnabled = true;
    /** 是否画内侧斜面（顶部受光 + 底部内阴影）。 */
    private boolean bevelEnabled = true;
    /** 投影强度倍率，0 为不投影。 */
    private float shadowStrength = 1f;

    public LiquidGlassView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setWillNotDraw(false);

        rimPaint.setStyle(Paint.Style.STROKE);
        sheenStroke.setStyle(Paint.Style.STROKE);
        highlightPaint.setBlendMode(BlendMode.PLUS);

        RenderNode n = null;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                shader = new RuntimeShader(SHADER);
                highlight = new RuntimeShader(HIGHLIGHT_SHADER);
                n = new RenderNode("liquid_glass");
                shaderReady = true;
            } catch (Throwable t) {
                shaderReady = false;
                shader = null;
                highlight = null;
                Log.w(TAG, "RuntimeShader unavailable: " + t);
            }
        }
        node = n;
    }

    // ---- 对外配置 ----

    public void setCornerRadius(int px) {
        this.cornerRadius = px;
        invalidate();
    }

    public void setRadius(int px) {
        setCornerRadius(px);
    }

    public void setTint(int color) {
        this.tintColor = color;
        invalidate();
    }

    public void setRefraction(float v) {
        this.refraction = v;
        invalidate();
    }

    public void setDispersion(float v) {
        this.dispersion = v;
        invalidate();
    }

    public void setBlurPower(float v) {
        this.blur = v;
        invalidate();
    }

    public void setRefractionHeight(float px) {
        this.refractionHeightPx = Math.max(0f, px);
        invalidate();
    }

    public void setRefractionAmount(float px) {
        this.refractionAmountPx = Math.max(0f, px);
        invalidate();
    }

    public void setDepthEffect(boolean on) {
        this.depthEffect = on ? 1f : 0f;
        invalidate();
    }

    public void setHighlightAlpha(float a) {
        this.highlightAlpha = Math.max(0f, Math.min(1f, a));
        invalidate();
    }

    /** 背景饱和度提升（1 = 不处理）。 */
    public void setSaturate(float v) {
        this.saturation = Math.max(0f, Math.min(3f, v));
        invalidate();
    }

    /** 关闭后不画硬描边。 */
    public void setBorderEnabled(boolean on) {
        this.borderEnabled = on;
        invalidate();
    }

    /** 关闭后不画内侧斜面。 */
    public void setBevelEnabled(boolean on) {
        this.bevelEnabled = on;
        invalidate();
    }

    /** 投影强度，0 为不投影。 */
    public void setShadowStrength(float v) {
        this.shadowStrength = Math.max(0f, Math.min(2f, v));
        invalidate();
    }

    public void setGlassEnabled(boolean on) {
        if (this.enabled == on) return;
        this.enabled = on;
        invalidate();
    }

    public boolean isGlassEnabled() {
        return enabled;
    }

    public void setPressLift(float v) {
        this.pressLift = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    // ---- 尺寸 ----

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rect.set(0, 0, w, h);
        if (node != null) node.setPosition(0, 0, w, h);
        rebuildPath();
    }

    private float cornerPx() {
        return Math.min(cornerRadius, Math.min(rect.width(), rect.height()) * 0.5f);
    }

    private void rebuildPath() {
        float r = cornerPx();
        for (int i = 0; i < 8; i++) radii[i] = r;
        clipPath.reset();
        clipPath.addRoundRect(rect, radii, Path.Direction.CW);
        buildShadow();

        // 边缘描边：只在迎光面上亮，其余透明，背光侧才带一点暗
        float w = rect.width();
        float h = rect.height();
        if (w > 0 && h > 0) {
            sheenStroke.setShader(new LinearGradient(
                    0, 0, w * 0.5f, h,
                    new int[]{0xE6FFFFFF, 0x00FFFFFF, 0x00000000, 0x1C000000},
                    new float[]{0f, 0.26f, 0.66f, 1f},
                    Shader.TileMode.CLAMP));
            sheenStroke.setStrokeWidth(Math.max(1f, dp(1f)));
        }
    }

    /** 预渲染柔和投影（软件画布 + BlurMaskFilter），避免每帧计算。 */
    private void buildShadow() {
        if (rect.width() <= 0 || rect.height() <= 0) return;
        try {
            if (shadowBitmap != null && !shadowBitmap.isRecycled()) {
                shadowBitmap.recycle();
            }
            shadowPad = (int) dp(14f);
            int w = (int) rect.width() + shadowPad * 2;
            int h = (int) rect.height() + shadowPad * 2;
            if (w <= 0 || h <= 0) return;

            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            // 参考图的投影非常轻，只用来"离地"，不能形成灰圈
            p.setColor(0x17000000);
            p.setMaskFilter(new BlurMaskFilter(dp(6f), BlurMaskFilter.Blur.NORMAL));
            RectF r = new RectF(shadowPad, shadowPad + dp(2f),
                    shadowPad + rect.width(), shadowPad + rect.height() + dp(2f));
            c.drawRoundRect(r, cornerPx(), cornerPx(), p);
            shadowBitmap = bmp;
        } catch (Throwable t) {
            shadowBitmap = null;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    // ---- 绘制 ----

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (!enabled || !shaderReady) {
            fallbackPaint.setColor(0xFFFDFDFE);
            canvas.drawRoundRect(rect, cornerPx(), cornerPx(), fallbackPaint);
            super.dispatchDraw(canvas);
            return;
        }

        // 0) 柔和投影：只画在玻璃外侧，避免透过半透明玻璃形成深灰内边
        if (shadowBitmap != null && !shadowBitmap.isRecycled() && shadowStrength > 0.01f) {
            shadowPaint.setAlpha((int) (255 * Math.min(1f, shadowStrength)));
            int sv = canvas.save();
            canvas.clipPath(clipPath, Region.Op.DIFFERENCE);
            canvas.drawBitmap(shadowBitmap, -shadowPad, -shadowPad, shadowPaint);
            canvas.restoreToCount(sv);
        }

        int save = canvas.save();
        canvas.clipPath(clipPath);

        // 1) 折射后的背景
        drawRefraction(canvas);

        // 2) 可选极淡着色（默认 0，保持全透明）
        if ((tintColor >>> 24) != 0) {
            fallbackPaint.setColor(tintColor);
            canvas.drawRect(rect, fallbackPaint);
        }

        // 3) 迎光面加色高光（BlendMode.Plus）
        drawHighlight(canvas);

        // 4) 内侧斜面：顶部受光、底部背光，制造玻璃的厚度感
        if (bevelEnabled) drawBevel(canvas);

        canvas.restoreToCount(save);

        // 4) 边缘细描边
        if (borderEnabled) {
            ringRect.set(rect);
            ringRect.inset(dp(0.5f), dp(0.5f));
            canvas.drawRoundRect(ringRect, cornerPx(), cornerPx(), sheenStroke);
        }

        // 5) 按压时的轻微提亮
        if (pressLift > 0.01f) {
            int save2 = canvas.save();
            canvas.clipPath(clipPath);
            fallbackPaint.setColor(((int) (0x14 * pressLift) << 24) | 0xFFFFFF);
            canvas.drawRect(rect, fallbackPaint);
            canvas.restoreToCount(save2);
        }

        super.dispatchDraw(canvas);
    }

    /** 用背景位图 + 折射着色器渲染玻璃主体。 */
    private void drawRefraction(Canvas canvas) {
        Bitmap src = GlassSource.getBlurred();
        int w = getWidth();
        int h = getHeight();
        if (src == null || src.isRecycled() || w <= 0 || h <= 0) {
            return;
        }

        getLocationInWindow(loc);
        try {
            android.graphics.RecordingCanvas rc = node.beginRecording(w, h);
            rc.translate(-loc[0], -loc[1]);
            Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
            rc.drawBitmap(src, 0, 0, bp);
            node.endRecording();

            float r = cornerPx();
            float rh = refractionHeightPx > 0f ? refractionHeightPx : dp(12f);
            float ra = refractionAmountPx > 0f ? refractionAmountPx : dp(24f);

            shader.setFloatUniform("size", (float) w, (float) h);
            shader.setFloatUniform("cornerRadii", r, r, r, r);
            shader.setFloatUniform("refractionHeight", rh);
            shader.setFloatUniform("refractionAmount", ra);
            shader.setFloatUniform("dispersion", dispersion);
            // 基底已在 LiquidBackground 里预模糊，这里只补极小半径消除采样硬边
            shader.setFloatUniform("blurRadius", dp(0.6f) * Math.max(0.2f, blur));
            shader.setFloatUniform("depthEffect", depthEffect);
            shader.setFloatUniform("saturation", saturation);

            if (effect == null) {
                effect = RenderEffect.createRuntimeShaderEffect(shader, "content");
                node.setRenderEffect(effect);
            }
            canvas.drawRenderNode(node);
        } catch (Throwable t) {
            Log.w(TAG, "refraction failed: " + t);
        }
    }

    /** 内侧斜面：顶部受光、底部背光，让玻璃有厚度而不是一张纸。 */
    private void drawBevel(Canvas canvas) {
        float w = rect.width();
        float h = rect.height();
        if (w <= 0 || h <= 0) return;

        float band = Math.min(h * 0.16f, dp(9f));

        // 顶部：沿边缘向内的白色渐变（受光面），窄而利落
        bevelPaint.setShader(new LinearGradient(0, 0, 0, band,
                new int[]{0x70FFFFFF, 0x1AFFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.4f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(rect, bevelPaint);

        // 底部：极淡暗边（背光面），形成厚度对比
        bevelPaint.setShader(new LinearGradient(0, h - band * 0.7f, 0, h,
                new int[]{0x00000000, 0x12000000},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawRect(rect, bevelPaint);

        bevelPaint.setShader(null);
    }

    /** 迎光面高光，加色混合。 */
    private void drawHighlight(Canvas canvas) {
        if (highlight == null || highlightAlpha <= 0.01f) return;
        try {
            float r = cornerPx();
            highlight.setFloatUniform("size", (float) getWidth(), (float) getHeight());
            highlight.setFloatUniform("cornerRadii", r, r, r, r);
            highlight.setColorUniform("color", 0xFFFFFFFF);
            highlight.setFloatUniform("angle", highlightAngle);
            highlight.setFloatUniform("falloff", 1f);
            // 高光只压在边缘窄带上，避免整面泛白
            highlight.setFloatUniform("rimWidth", Math.max(1f, dp(2.4f)));

            highlightPaint.setShader(highlight);
            highlightPaint.setAlpha((int) (255 * highlightAlpha));
            highlightPaint.setBlendMode(BlendMode.PLUS);
            canvas.drawRect(rect, highlightPaint);
            highlightPaint.setShader(null);
        } catch (Throwable t) {
            Log.w(TAG, "highlight failed: " + t);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (node != null) node.setRenderEffect(null);
    }
}
