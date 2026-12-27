package dev.islandstretch;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Replaces a small, fixed set of dimension / color / drawable resources used
 * by HyperOS's Super Island. Only Resources.get*() is hooked, and every hook
 * swallows its own failures so a missing resource can never take SystemUI down.
 *
 * 3.1 变更：
 * - nameOf 缓存按 (Resources 实例, 资源 id) 双重键控，并校验资源所属包名，
 *   修复此前「SystemUI 主包与插件包数字 id 相同导致错误覆盖 / 漏覆盖」的问题。
 * - 新增岛颜色 hook：背景色（island_background_default_color 等）与周围光晕
 *   blend 色可自定义或跟随壁纸（自动），未启用时零影响。
 */
public final class DimenOverride {
    private static final String TAG = "IslandStretch";

    private static final String PKG_PLUGIN = "miui.systemui.plugin";
    private static final String PKG_SYSTEMUI = "com.android.systemui";

    private static final String R_SMALL = "small_island_width";
    private static final String R_BIG = "big_island_min_width";
    private static final String R_BIG_PAD = "big_island_min_width_pad";
    private static final String R_HEIGHT = "island_height";
    /** 折叠屏 / 平板使用的 height 变体（插件里为 28dp），3.2 起跟随岛高度。 */
    private static final String R_HEIGHT_PAD = "island_height_pad";
    private static final String R_RADIUS = "island_radius";
    private static final String R_ICON_RADIUS = "island_icon_radius";
    private static final String R_BG_ISLAND = "dynamic_island_background_island";
    private static final String R_BG_BIG_DARK = "dynamic_island_background_big_island_dark";
    /** 展开的音乐/媒体卡片背景（layer-list：外层阴影 + 内层圆角 shape） */
    private static final String R_BG_DRAG_CARD = "dynamic_island_share_card_shadow_with_round_bg";
    /** 展开卡片（可拖拽媒体卡片）的圆角维度，系统默认 22dp */
    private static final String R_DRAG_CARD_RADIUS = "isLand_drag_card_bg_radius";
    /**
     * 控制中心媒体播放器卡片背景。
     * 反编译确认：updateResources() 用它作背景，updateRadius() 再通过
     * getDrawableRadius() 读它的 corners 作为 Outline 圆角，
     * 因此改这个 drawable 的圆角就能真正改变卡片圆角。
     */
    private static final String R_MEDIA_PLAYER_BG = "media_player_background";
    private static final String R_SPACE = "island_space";

    /** 岛背景色资源（在插件包内，经 Resources.getColor* 读取） */
    private static final java.util.Set<String> COLOR_BG = setOf(
            "island_background_default_color",
            "big_island_background_color",
            "expended_island_background_color");
    /** 岛背景 hover 变体 */
    private static final java.util.Set<String> COLOR_BG_HOVER = setOf(
            "big_island_background_color_hover");
    /** 岛周围光晕 blend 色（1 强 → 3 弱） */
    private static final java.util.Set<String> COLOR_SHADE = setOf(
            "island_element_blend_shade_color_1",
            "island_element_blend_shade_color_2",
            "island_element_blend_shade_color_3",
            "liveupdate_island_element_blend_shade_color_1",
            "liveupdate_island_element_blend_shade_color_2",
            "liveupdate_island_element_blend_shade_color_3");
    /** 岛背景 GradientDrawable（同时承担圆角与颜色覆盖） */
    private static final java.util.Set<String> DRAWABLE_BG = setOf(
            R_BG_ISLAND, R_BG_BIG_DARK, R_BG_DRAG_CARD,
            "dynamic_island_background",
            "dynamic_island_liveupdate_background");

    private static final int MODE_FLOAT = 0;
    private static final int MODE_PIXEL_SIZE = 1;
    private static final int MODE_PIXEL_OFFSET = 2;

    private static final Uri CONFIG_URI = Uri.parse("content://dev.islandstretch.config");
    private static final ConcurrentHashMap<String, String> NAME_CACHE = new ConcurrentHashMap<>();
    private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static volatile Context sContext;
    private static volatile Config.Values sValues = Config.Values.DEFAULT;

    /**
     * 当前线程是否正在处理「展开的超级岛卡片」。
     *
     * 展开卡片由 miui.systemui.dynamicisland.view.DynamicIslandExpandedView 自绘，
     * 它的圆角取自 island_radius 这个 dimen，和收起态胶囊共用同一个资源。
     * 因此只有在展开卡片的构造/布局/绘制期间，才把 island_radius 换成
     * 「展开卡片圆角」，否则两个状态无法各自独立设置。
     */
    private static final ThreadLocal<int[]> EXPANDED_SCOPE = new ThreadLocal<int[]>() {
        @Override protected int[] initialValue() {
            return new int[1];
        }
    };

    private static void enterExpandedScope() {
        try {
            EXPANDED_SCOPE.get()[0]++;
        } catch (Throwable ignored) {
        }
    }

    private static void exitExpandedScope() {
        try {
            int[] depth = EXPANDED_SCOPE.get();
            if (depth[0] > 0) depth[0]--;
        } catch (Throwable ignored) {
        }
    }

    private static boolean inExpandedScope() {
        try {
            // 展开卡片的圆角在 DynamicIslandBaseContentView.updateBackgroundBg() 里设置：
            //   Resources.getDimension(R.dimen.island_radius) -> OutlineProvider -> setOutlineProvider
            // 所以用调用栈里是否出现 updateBackgroundBg 来精确判定「正在给展开卡片设圆角」，
            // 而收起态胶囊走的是别的路径（IslandPropertyUpdater / WindowView），不会被误改。
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            int limit = Math.min(stack.length, 24);
            for (int i = 0; i < limit; i++) {
                String mn = stack[i].getMethodName();
                if (mn != null && "updateBackgroundBg".equals(mn)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
    private static volatile long sWallpaperTs;
    private static volatile int sWallpaperColor = -1;
    /** 上次向应用上报「模块已加载」的时间，避免每 2 秒跨进程写一次配置。 */
    private static volatile long sLastMarkAt;
    private static boolean sInstalled;

    private DimenOverride() {}

    /** 供其它 Hook 读取同一份配置快照。 */
    public static Config.Values currentValues() {
        return sValues;
    }

    public static void install(ClassLoader classLoader) {
        if (sInstalled) return;
        synchronized (DimenOverride.class) {
            if (sInstalled) return;
            refreshNow();
            startWatcher();
            hookDimension("getDimension", MODE_FLOAT);
            hookDimension("getDimensionPixelSize", MODE_PIXEL_SIZE);
            hookDimension("getDimensionPixelOffset", MODE_PIXEL_OFFSET);
            hookColors();
            hookDrawables();
            hookTypedArrayDimensions();
            sInstalled = true;
            XposedBridge.log(TAG + ": installed, enabled=" + sValues.enabled);
        }
    }

    private static void startWatcher() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    try {
                        Thread.sleep(2000L);
                    } catch (InterruptedException e) {
                        return;
                    }
                    refreshNow();
                    try {
                        FontHook.refresh();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "IslandStretchConfig");
        t.setDaemon(true);
        t.start();
    }

    private static void refreshNow() {
        try {
            Context ctx = resolveContext();
            if (ctx == null) return;
            Bundle b = ctx.getContentResolver().call(CONFIG_URI, "get", null, null);
            if (b == null) return;
            long now = System.currentTimeMillis();
            if (now - sLastMarkAt > 15000L) {
                sLastMarkAt = now;
                try {
                    ctx.getContentResolver().call(CONFIG_URI, "mark_hook_loaded",
                            android.os.Process.myPid() + ":" + Config.MODULE_VERSION, null);
                } catch (Throwable ignored) {
                }
            }
            sValues = new Config.Values(
                    b.getBoolean(Config.KEY_ENABLED, false),
                    Config.normalizeBigWidth(b.getInt(Config.KEY_BIG_WIDTH, Config.SYSTEM)),
                    Config.normalizeSmallWidth(b.getInt(Config.KEY_SMALL_WIDTH, Config.SYSTEM)),
                    Config.normalizeHeight(b.getInt(Config.KEY_HEIGHT, Config.SYSTEM)),
                    Config.normalizeRadius(b.getInt(Config.KEY_RADIUS, Config.SYSTEM)),
                    Config.normalizeIconRadius(b.getInt(Config.KEY_ICON_RADIUS, Config.SYSTEM)),
                    Config.normalizeExpandedRadius(b.getInt(Config.KEY_EXPANDED_RADIUS, Config.SYSTEM)),
                    Config.normalizeSpaceOffset(b.getInt(Config.KEY_SPACE_OFFSET, 0)),
                    b.getBoolean(Config.KEY_RECORD_ISLAND, false),
                    b.getString(Config.KEY_ISLAND_FONT_PATH),
                    b.getInt(Config.KEY_ISLAND_COLOR_MODE, Config.COLOR_MODE_SYSTEM),
                    b.getInt(Config.KEY_ISLAND_COLOR, 0xFF101319),
                    b.getInt(Config.KEY_UI_TEXT_SCALE, Config.UI_TEXT_SCALE_DEF));
        } catch (Throwable ignored) {
        }
    }

    /** Obtains a Context inside the hooked process without touching the main thread. */
    private static Context resolveContext() {
        Context ctx = sContext;
        if (ctx != null) return ctx;
        try {
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Object at = atClass.getMethod("currentActivityThread").invoke(null);
            if (at == null) return null;
            try {
                Object app = atClass.getMethod("getApplication").invoke(at);
                if (app instanceof Context) {
                    sContext = (Context) app;
                    return sContext;
                }
            } catch (Throwable ignored) {
            }
            try {
                java.lang.reflect.Method m = atClass.getDeclaredMethod("getSystemContext");
                m.setAccessible(true);
                Object system = m.invoke(at);
                if (system instanceof Context) {
                    sContext = (Context) system;
                    return sContext;
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ─────────────────────────── 颜色 ───────────────────────────

    /**
     * 计算当前应生效的岛颜色。返回 -1 表示「跟随系统，不做覆盖」。
     * 自定义：直接使用用户颜色；自动：取壁纸主色并压暗（岛本体需要深色底才清晰）。
     */
    private static int islandBaseColor(Config.Values v) {
        if (!v.enabled || v.islandColorMode == Config.COLOR_MODE_SYSTEM) return -1;
        if (v.islandColorMode == Config.COLOR_MODE_CUSTOM) return v.islandColor;
        int wall = wallpaperColor();
        if (wall < 0) return 0xFF101319;
        float[] hsv = new float[3];
        Color.colorToHSV(wall & 0xFFFFFF, hsv);
        hsv[1] = Math.min(hsv[1], 0.65f);
        hsv[2] = Math.min(hsv[2], 0.30f);
        return Color.HSVToColor(0xFF, hsv);
    }

    private static int wallpaperColor() {
        long now = SystemClock.elapsedRealtime();
        if (now - sWallpaperTs > 30000) {
            try {
                Context ctx = resolveContext();
                WallpaperManager wm = ctx == null ? null
                        : (WallpaperManager) ctx.getSystemService(Context.WALLPAPER_SERVICE);
                android.app.WallpaperColors wc = wm == null ? null
                        : wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
                Color pc = wc == null ? null : wc.getPrimaryColor();
                int c = pc == null ? -1 : pc.toArgb();
                sWallpaperColor = c;
                sWallpaperTs = now;
            } catch (Throwable t) {
                sWallpaperColor = -1;
                sWallpaperTs = now;
            }
        }
        return sWallpaperColor;
    }

    /** 按 blend 层级（1 强 / 2 中 / 3 弱）给出半透明光晕色。 */
    private static int shadeColor(int base, int level) {
        float alphaF = level <= 1 ? 0.55f : (level == 2 ? 0.35f : 0.18f);
        int alpha = Math.round(255 * alphaF);
        return (base & 0xFFFFFF) | (alpha << 24);
    }

    private static int lighten(int color, float amount) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * 0.85f));
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] + amount));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    /** 命中岛颜色资源时返回覆盖值；未命中返回 -1。 */
    private static int colorOverrideFor(String name, Config.Values v) {
        int base = islandBaseColor(v);
        if (base < 0) return -1;
        if (COLOR_BG.contains(name)) return base;
        if (COLOR_BG_HOVER.contains(name)) return lighten(base, 0.10f);
        if (COLOR_SHADE.contains(name)) {
            int idx = name.endsWith("_1") ? 1 : (name.endsWith("_2") ? 2 : 3);
            return shadeColor(base, idx);
        }
        return -1;
    }

    private static void hookColors() {
        hookColor("getColor", int.class);
        hookColor("getColor", int.class, Resources.Theme.class);
        hookColorStateList("getColorStateList", int.class);
        hookColorStateList("getColorStateList", int.class, Resources.Theme.class);
    }

    private static void hookColor(final String methodName, final Class<?>... paramTypes) {
        try {
            Object[] args = new Object[paramTypes.length + 1];
            System.arraycopy(paramTypes, 0, args, 0, paramTypes.length);
            args[paramTypes.length] = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object r = param.getResult();
                        if (!(r instanceof Integer)) return;
                        int overridden = resolveColorOverride(param, false);
                        if (overridden >= 0) param.setResult(overridden);
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(Resources.class, methodName, args);
            XposedBridge.log(TAG + ": hooked Resources." + methodName + "/" + paramTypes.length);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + methodName + " failed: " + t);
        }
    }

    private static void hookColorStateList(final String methodName, final Class<?>... paramTypes) {
        try {
            Object[] args = new Object[paramTypes.length + 1];
            System.arraycopy(paramTypes, 0, args, 0, paramTypes.length);
            args[paramTypes.length] = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object r = param.getResult();
                        if (!(r instanceof ColorStateList)) return;
                        int overridden = resolveColorOverride(param, true);
                        if (overridden >= 0) param.setResult(ColorStateList.valueOf(overridden));
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(Resources.class, methodName, args);
            XposedBridge.log(TAG + ": hooked Resources." + methodName + "/" + paramTypes.length);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + methodName + " failed: " + t);
        }
    }

    private static int resolveColorOverride(XC_MethodHook.MethodHookParam param, boolean csl) {
        Object self = param.thisObject;
        if (!(self instanceof Resources)) return -1;
        Object[] a = param.args;
        if (a == null || a.length == 0 || !(a[0] instanceof Integer)) return -1;
        Config.Values v = sValues;
        if (!v.enabled || v.islandColorMode == Config.COLOR_MODE_SYSTEM) return -1;
        Resources res = (Resources) self;
        String name = nameOf(res, (Integer) a[0]);
        if (name == null) return -1;
        int c = colorOverrideFor(name, v);
        if (c >= 0 && LOGGED.add(csl + name)) {
            XposedBridge.log(TAG + ": overriding color " + name + " -> #" + Integer.toHexString(c));
        }
        return c;
    }

    // ─────────────────────────── 尺寸 ───────────────────────────

    private static void hookDimension(final String methodName, final int mode) {
        try {
            XC_MethodHook callback = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        beforeDimension(param, mode);
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        afterDimension(param, mode);
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(Resources.class, methodName, int.class, callback);
            XposedBridge.log(TAG + ": hooked Resources." + methodName);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + methodName + " failed: " + t);
        }
    }

    private static void beforeDimension(XC_MethodHook.MethodHookParam param, int mode) {
        Object self = param.thisObject;
        if (!(self instanceof Resources)) return;
        Object[] args = param.args;
        if (args == null || args.length == 0 || !(args[0] instanceof Integer)) return;

        Config.Values v = sValues;
        if (!v.enabled || !v.hasOverrides()) return;

        Resources res = (Resources) self;
        int id = (Integer) args[0];
        String name = nameOf(res, id);
        if (name == null) return;

        int dp = dpFor(name, v);
        if (dp < 0) return;

        float px = dp * res.getDisplayMetrics().density;
        setResult(param, mode, px);
        if (LOGGED.add(name)) {
            XposedBridge.log(TAG + ": overriding " + name + " -> " + dp + "dp");
        }
    }

    private static void afterDimension(XC_MethodHook.MethodHookParam param, int mode) {
        Object self = param.thisObject;
        if (!(self instanceof Resources)) return;
        Object[] args = param.args;
        if (args == null || args.length == 0 || !(args[0] instanceof Integer)) return;

        Config.Values v = sValues;
        if (!v.enabled || v.spaceOffset == 0) return;

        Resources res = (Resources) self;
        int id = (Integer) args[0];
        String name = nameOf(res, id);
        if (!R_SPACE.equals(name)) return;

        Object result = param.getResult();
        if (!(result instanceof Number)) return;
        float px = ((Number) result).floatValue()
                + v.spaceOffset * res.getDisplayMetrics().density;
        if (px < 0f) px = 0f;
        setResult(param, mode, px);
    }

    /**
     * 给展开卡片的自定义 View 挂「展开作用域」标记。
     *
     * 只在这个类的构造 / 布局 / 绘制期间让 island_radius 返回展开圆角，
     * 收起态胶囊由别的 View 绘制，仍然使用「岛圆角」，两者互不影响。
     */
    private static void hookExpandedView(ClassLoader classLoader) {
        Class<?> target = null;
        try {
            target = XposedHelpers.findClassIfExists(
                    "miui.systemui.dynamicisland.view.DynamicIslandExpandedView",
                    classLoader);
        } catch (Throwable ignored) {
        }
        if (target == null) return;

        XC_MethodHook scope = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                enterExpandedScope();
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                exitExpandedScope();
            }
        };

        try {
            XposedBridge.hookAllConstructors(target, scope);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook expanded ctor failed: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(target, "dispatchDraw",
                    android.graphics.Canvas.class, scope);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook expanded dispatchDraw failed: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(target, "onLayout",
                    boolean.class, int.class, int.class, int.class, int.class, scope);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook expanded onLayout failed: " + t);
        }
        XposedBridge.log(TAG + ": expanded scope hooked -> " + target.getName());
    }

    private static int dpFor(String name, Config.Values v) {
        if (R_SMALL.equals(name)) return v.smallWidth;
        if (R_BIG.equals(name) || R_BIG_PAD.equals(name)) return v.bigWidth;
        if (R_HEIGHT.equals(name) || R_HEIGHT_PAD.equals(name)) return v.height;
        // 展开卡片与收起胶囊共用 island_radius；优先使用「展开卡片圆角」，未设置时回退到「岛圆角」
        if (R_RADIUS.equals(name)) {
            return v.expandedRadius >= 0 ? v.expandedRadius : v.radius;
        }
        if (R_ICON_RADIUS.equals(name)) return v.iconRadius;
        if (R_DRAG_CARD_RADIUS.equals(name)) return v.expandedRadius;
        return -1;
    }

    // ─────────────────────────── Drawable ───────────────────────────

    private static void hookDrawables() {
        hookDrawable("getDrawable", int.class);
        hookDrawable("getDrawable", int.class, Resources.Theme.class);
        hookDrawable("getDrawableForDensity", int.class, int.class, Resources.Theme.class);
    }

    private static void hookDrawable(final String methodName, final Class<?>... paramTypes) {
        try {
            Object[] args = new Object[paramTypes.length + 1];
            System.arraycopy(paramTypes, 0, args, 0, paramTypes.length);
            args[paramTypes.length] = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        afterDrawable(param);
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(Resources.class, methodName, args);
            XposedBridge.log(TAG + ": hooked Resources." + methodName + "/" + paramTypes.length);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + methodName + " failed: " + t);
        }
    }

    /**
     * The expanded card background is a shape drawable whose corners reference
     * island_radius. Replacing the corner radius lets the expanded card be
     * tuned independently of the collapsed pill; 3.1 起同时覆盖岛背景色。
     */
    private static void afterDrawable(XC_MethodHook.MethodHookParam param) {
        Object self = param.thisObject;
        if (!(self instanceof Resources)) return;
        Object[] args = param.args;
        if (args == null || args.length == 0 || !(args[0] instanceof Integer)) return;

        Config.Values v = sValues;
        // 只做颜色覆写。展开卡片与岛圆角都由 dimension hook 处理，
        // 这里绝不改 drawable 圆角（否则会破坏大岛外观）。
        boolean colorActive = v.enabled && v.islandColorMode != Config.COLOR_MODE_SYSTEM;
        if (!colorActive) return;

        Object result = param.getResult();
        if (!(result instanceof Drawable)) return;

        Resources res = (Resources) self;
        int id = (Integer) args[0];
        String name = nameOf(res, id);
        if (!DRAWABLE_BG.contains(name)) return;

        int color = colorOverrideFor(COLOR_BG_HOVER.contains(name)
                ? "big_island_background_color_hover"
                : "island_background_default_color", v);
        if (color < 0) return;

        Drawable patched;
        if (result instanceof GradientDrawable) {
            Drawable.ConstantState state = ((GradientDrawable) result).getConstantState();
            if (state == null) return;
            Drawable copy = state.newDrawable(res);
            if (!(copy instanceof GradientDrawable)) return;
            copy.mutate();
            GradientDrawable g = (GradientDrawable) copy;
            g.setColor(color);
            patched = copy;
        } else if (result instanceof LayerDrawable) {
            Drawable.ConstantState state = ((LayerDrawable) result).getConstantState();
            if (state == null) return;
            Drawable copy = state.newDrawable(res);
            if (!(copy instanceof LayerDrawable)) return;
            copy.mutate();
            LayerDrawable layers = (LayerDrawable) copy;
            boolean changed = false;
            int count = layers.getNumberOfLayers();
            for (int i = 0; i < count; i++) {
                Drawable layer = layers.getDrawable(i);
                if (!(layer instanceof GradientDrawable)) continue;
                Drawable.ConstantState ls = layer.getConstantState();
                if (ls == null) continue;
                Drawable inner = ls.newDrawable(res);
                if (!(inner instanceof GradientDrawable)) continue;
                inner.mutate();
                GradientDrawable lg = (GradientDrawable) inner;
                lg.setColor(color);
                layers.setDrawable(i, inner);
                changed = true;
            }
            if (!changed) return;
            patched = layers;
        } else {
            return;
        }

        param.setResult(patched);
        if (LOGGED.add(name)) {
            XposedBridge.log(TAG + ": recolored drawable " + name);
        }
    }

    // ─────────────────────── TypedArray 尺寸（XML drawable） ───────────────────────

    /**
     * XML 里的 drawable（shape / layer-list）在解析 &lt;corners android:radius="..."&gt; 时，
     * 走的是 TypedArray.getDimensionPixelSize 而不是 Resources.getDimensionPixelSize，
     * 所以只 hook Resources 永远改不到这些圆角。这里补上 TypedArray 这条路径。
     */
    private static void hookTypedArrayDimensions() {
        hookTypedArray("getDimension", MODE_FLOAT, int.class);
        hookTypedArray("getDimensionPixelSize", MODE_PIXEL_SIZE, int.class);
        hookTypedArray("getDimensionPixelSize", MODE_PIXEL_SIZE, int.class, int.class);
        hookTypedArray("getDimensionPixelOffset", MODE_PIXEL_OFFSET, int.class, int.class);
    }

    private static void hookTypedArray(final String methodName, final int mode,
                                       final Class<?>... paramTypes) {
        try {
            Object[] args = new Object[paramTypes.length + 1];
            System.arraycopy(paramTypes, 0, args, 0, paramTypes.length);
            args[paramTypes.length] = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        beforeTypedArray(param, mode);
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(TypedArray.class, methodName, args);
            XposedBridge.log(TAG + ": hooked TypedArray." + methodName + "/" + paramTypes.length);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook TypedArray." + methodName + " failed: " + t);
        }
    }

    private static void beforeTypedArray(XC_MethodHook.MethodHookParam param, int mode) {
        Config.Values v = sValues;
        if (!v.enabled) return;
        // 探针：只关心可能用于展开卡片圆角的资源
        if (v.expandedRadius < 0) return;

        Object self = param.thisObject;
        if (!(self instanceof TypedArray)) return;
        Object[] args = param.args;
        if (args == null || args.length == 0 || !(args[0] instanceof Integer)) return;

        TypedArray ta = (TypedArray) self;
        int index = (Integer) args[0];
        int resId;
        try {
            resId = ta.getResourceId(index, 0);
        } catch (Throwable t) {
            return;
        }
        if (resId == 0) return;

        Resources res = resourcesOf(ta);
        if (res == null) return;

        String name = nameOf(res, resId);
        if (name == null) return;

        if (!R_DRAG_CARD_RADIUS.equals(name)) return;

        float px = v.expandedRadius * res.getDisplayMetrics().density;
        setResult(param, mode, px);
        if (LOGGED.add("ta:" + name)) {
            XposedBridge.log(TAG + ": TypedArray " + name + " -> "
                    + v.expandedRadius + "dp");
        }
    }

    /** TypedArray 内部持有 Resources，反射取出来用于解析资源名。 */
    private static Resources resourcesOf(TypedArray ta) {
        try {
            Object r = XposedHelpers.getObjectField(ta, "mResources");
            if (r instanceof Resources) return (Resources) r;
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ─────────────────────────── 资源名解析 ───────────────────────────

    /**
     * 解析资源条目名。缓存键 = (Resources 实例, id)，且只接受
     * 超级岛插件包 / SystemUI 包的资源，避免不同包同数字 id 互相污染。
     */
    private static String nameOf(Resources res, int id) {
        String key = System.identityHashCode(res) + "@" + id;
        String cached = NAME_CACHE.get(key);
        if (cached != null) return cached.isEmpty() ? null : cached;
        try {
            String type = res.getResourceTypeName(id);
            boolean interesting = "dimen".equals(type) || "drawable".equals(type)
                    || "color".equals(type);
            if (!interesting) {
                NAME_CACHE.put(key, "");
                return null;
            }
            String pkg = res.getResourcePackageName(id);
            if (!PKG_PLUGIN.equals(pkg) && !PKG_SYSTEMUI.equals(pkg)) {
                NAME_CACHE.put(key, "");
                return null;
            }
            String name = res.getResourceEntryName(id);
            if (name == null) name = "";
            if (NAME_CACHE.size() < 16384) NAME_CACHE.put(key, name);
            return name.isEmpty() ? null : name;
        } catch (Throwable t) {
            return null;
        }
    }

    private static java.util.Set<String> setOf(String... items) {
        return new java.util.HashSet<>(java.util.Arrays.asList(items));
    }

    private static void setResult(XC_MethodHook.MethodHookParam param, int mode, float px) {
        if (mode == MODE_FLOAT) {
            param.setResult(px);
        } else if (mode == MODE_PIXEL_SIZE) {
            param.setResult(Math.round(px));
        } else {
            param.setResult((int) px);
        }
    }
}
