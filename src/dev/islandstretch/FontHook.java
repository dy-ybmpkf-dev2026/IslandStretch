package dev.islandstretch;

import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 3.1「岛字体」：让超级岛内文本（标题、内容、计时数字等）使用用户选择的字体。
 *
 * <p>实现要点：只 hook {@code onAttachedToWindow} 不够——SystemUI 在 bind 数据后
 * 还会再调用 {@code setTypeface} 覆盖回去，导致「看起来没生效」。因此同时拦截
 * {@link TextView#setTypeface} 的两个重载，对命中超级岛的 TextView 直接把参数
 * 替换成目标字体，后续赋值无法覆盖。
 *
 * <p>命中判据：自身类名 / 资源 id 名 / 祖先类名含 island（如 island_content、
 * island_digit、DynamicIslandBigIslandView、PlayerIslandConstraintLayout），
 * 其它 SystemUI 界面不受影响。
 *
 * <p>所有回调独立 try/catch，任何失败只回退系统字体，不影响 SystemUI 运行。
 */
public final class FontHook {
    private static final String TAG = "IslandStretch[Font]";
    private static final String MIRROR_DIR = "/data/local/tmp/islandstretch_fonts";
    private static final int MAX_TRACKED = 128;

    private static volatile boolean sInstalled;
    private static final ConcurrentHashMap<String, Typeface> TF_CACHE = new ConcurrentHashMap<>();
    private static final java.util.Set<String> LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Object TF_LOCK = new Object();

    /** 已命中的岛内文本控件（弱引用，避免拖住 SystemUI 的 View 树）。 */
    private static final List<WeakReference<TextView>> TRACKED = new ArrayList<>();
    /** 每个控件被改动前的原始字体，用于「跟随系统」时还原。 */
    private static final java.util.Map<TextView, Typeface> ORIGINALS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<TextView, Typeface>());
    /** 防止 setTypeface hook 自身调用导致的重入。 */
    private static final ThreadLocal<Boolean> APPLYING = new ThreadLocal<>();

    private static volatile String sAppliedPath = "";

    private FontHook() {}

    public static void install() {
        if (sInstalled) return;
        synchronized (FontHook.class) {
            if (sInstalled) return;
            int ok = 0;
            ok += hook("onAttachedToWindow", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        applyFont(param.thisObject, true);
                    } catch (Throwable ignored) {
                    }
                }
            });
            ok += hook("setTypeface", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        forceFont(param);
                    } catch (Throwable ignored) {
                    }
                }
            }, Typeface.class);
            ok += hook("setTypeface", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        forceFont(param);
                    } catch (Throwable ignored) {
                    }
                }
            }, Typeface.class, int.class);
            sInstalled = true;
            try {
                sMain = new android.os.Handler(android.os.Looper.getMainLooper());
            } catch (Throwable t) {
                sMain = null;
                XposedBridge.log(TAG + ": main Handler unavailable: " + t);
            }
            XposedBridge.log(TAG + ": installed, hooks=" + ok);
        }
    }

    /** 安装单个 hook；参数类型逐个传入（不能把 Class[] 当成单个参数）。 */
    private static int hook(String method, XC_MethodHook callback, Class<?>... types) {
        try {
            Object[] params = new Object[types.length + 1];
            for (int i = 0; i < types.length; i++) params[i] = types[i];
            params[types.length] = callback;
            XposedHelpers.findAndHookMethod(TextView.class, method, params);
            return 1;
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + method + " failed: " + t);
            return 0;
        }
    }

    /** setTypeface 拦截：把参数里的 Typeface 换成目标字体。 */
    private static void forceFont(XC_MethodHook.MethodHookParam param) {
        if (Boolean.TRUE.equals(APPLYING.get())) return;
        if (!(param.thisObject instanceof TextView)) return;
        String path = currentFontPath();
        if (path.isEmpty()) return;

        TextView tv = (TextView) param.thisObject;
        String matched = islandContainerOf(tv);
        if (matched == null) return;

        Typeface tf = typefaceFor(path);
        if (tf == null) return;

        if (!ORIGINALS.containsKey(tv)) rememberOriginal(tv, tv.getTypeface());
        markApplied(tf);
        track(tv);
        param.args[0] = tf;
        if (LOGGED.add("force|" + path + "|" + matched)) {
            XposedBridge.log(TAG + ": forced " + path + " on " + matched);
        }
    }

    /** 附加到窗口时套用（首次布局前）。 */
    private static void applyFont(Object self, boolean track) {
        if (!(self instanceof TextView)) return;
        String path = currentFontPath();
        if (path.isEmpty()) return;

        TextView tv = (TextView) self;
        String matched = islandContainerOf(tv);
        if (matched == null) return;

        Typeface tf = typefaceFor(path);
        if (tf == null) return;
        Typeface old = tv.getTypeface();
        if (old == tf) return;
        if (!ORIGINALS.containsKey(tv)) rememberOriginal(tv, old);
        markApplied(tf);
        APPLYING.set(Boolean.TRUE);
        try {
            tv.setTypeface(tf, old != null ? old.getStyle() : Typeface.NORMAL);
        } finally {
            APPLYING.remove();
        }
        if (track) track(tv);
        if (LOGGED.add(path + "|" + matched)) {
            XposedBridge.log(TAG + ": applied " + path + " under " + matched);
        }
    }

    private static void track(TextView tv) {
        synchronized (TRACKED) {
            for (WeakReference<TextView> ref : TRACKED) {
                if (ref.get() == tv) return;
            }
            if (TRACKED.size() >= MAX_TRACKED) TRACKED.remove(0);
            TRACKED.add(new WeakReference<>(tv));
        }
    }

    private static String currentFontPath() {
        Config.Values v = DimenOverride.currentValues();
        if (v == null || !v.enabled) return "";
        return v.islandFontPath == null ? "" : v.islandFontPath;
    }

    /** 备用镜像目录（应用有 Root 时会把导入字体同步一份到这里）。 */
    public static String mirrorDir() {
        return MIRROR_DIR;
    }

    /**
     * 配置变化时由 DimenOverride 的 watcher 周期调用：字体路径改变后立即
     * 对已记录的岛内文本重新套用，实现免重启热切换；清空时还原系统字体。
     */
    public static void refresh() {
        String want = currentFontPath();
        if (want.equals(sAppliedPath)) return;
        sAppliedPath = want;
        if (!want.isEmpty()) {
            // 切换字体时清掉该路径的旧缓存：用户可能用同名文件替换过
            TF_CACHE.remove(want);
        }

        if (want.isEmpty()) {
            restoreOriginals();
            XposedBridge.log(TAG + ": restored system typeface");
            return;
        }
        List<WeakReference<TextView>> snapshot;
        synchronized (TRACKED) {
            snapshot = new ArrayList<>(TRACKED);
        }
        postToMain(new Runnable() {
            @Override public void run() {
                for (WeakReference<TextView> ref : snapshot) {
                    TextView tv = ref.get();
                    if (tv == null) continue;
                    try {
                        applyFont(tv, false);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
        XposedBridge.log(TAG + ": hot-switched to " + want);
    }

    /**
     * 记录控件「被本模块改动之前」的字体。
     *
     * 不能直接把当前字体当作原始字体：还原之后控件可能仍停留在本模块的字体上
     * （例如还原只处理了部分控件），此时再把当前字体记为「原始字体」，
     * 下一次还原就会改回模块字体，表现为「恢复跟随系统」不生效。
     * 因此只要当前字体是本模块加载过的字体，就回退为系统默认字体。
     */
    private static void rememberOriginal(TextView tv, Typeface current) {
        if (current != null && isModuleTypeface(current)) {
            current = Typeface.DEFAULT;
        }
        ORIGINALS.put(tv, current);
    }

    private static boolean isModuleTypeface(Typeface tf) {
        synchronized (sAppliedTypefaces) {
            return sAppliedTypefaces.contains(tf);
        }
    }

    private static void markApplied(Typeface tf) {
        synchronized (sAppliedTypefaces) {
            sAppliedTypefaces.add(tf);
        }
    }

    /** 本模块曾经套用到岛内文本的所有字体（弱引用，不影响回收）。 */
    private static final java.util.Set<Typeface> sAppliedTypefaces =
            java.util.Collections.newSetFromMap(
                    new java.util.WeakHashMap<Typeface, Boolean>());

    /** 主线程 Handler；在 install() 里初始化，用于把 View 操作切回主线程。 */
    private static volatile android.os.Handler sMain;

    /** 把 Runnable 投递到主线程；已在主线程时直接执行。 */
    private static void postToMain(Runnable r) {
        android.os.Handler h = sMain;
        if (h != null) {
            h.post(r);
        } else if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            r.run();
        } else {
            XposedBridge.log(TAG + ": cannot reach main thread, drop " + r);
        }
    }

    private static void restoreOriginals() {
        // 先把「控件 → 原始字体」的映射整体取出并清空，再交给主线程执行；
        // 不能清空后再取，否则还原时读到的会是 null。
        final java.util.Map<TextView, Typeface> pending =
                new java.util.HashMap<>();
        synchronized (ORIGINALS) {
            pending.putAll(ORIGINALS);
            ORIGINALS.clear();
        }
        postToMain(new Runnable() {
            @Override public void run() {
                for (java.util.Map.Entry<TextView, Typeface> e : pending.entrySet()) {
                    TextView tv = e.getKey();
                    Typeface original = e.getValue();
                    if (tv == null) continue;
                    try {
                        APPLYING.set(Boolean.TRUE);
                        tv.setTypeface(original);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": restore failed: " + t);
                    } finally {
                        APPLYING.remove();
                    }
                }
            }
        });
    }

    /**
     * 判断 TextView 是否属于超级岛：自身类名 / id 名 / 祖先类名含 island。
     * 命中时返回用于日志的标识（资源名或类名）。
     */
    private static String islandContainerOf(View v) {
        try {
            String own = v.getClass().getName().toLowerCase();
            if (own.contains("island")) return v.getClass().getName();

            int id = v.getId();
            if (id != View.NO_ID) {
                try {
                    String n = v.getResources().getResourceEntryName(id);
                    if (n != null && n.toLowerCase().contains("island")) return "id:" + n;
                } catch (Throwable ignored) {
                }
            }

            ViewGroup parent = v.getParent() instanceof ViewGroup ? (ViewGroup) v.getParent() : null;
            int depth = 0;
            while (parent != null && depth++ < 16) {
                String name = parent.getClass().getName();
                if (name.toLowerCase().contains("island")) return name;
                Object next = parent.getParent();
                parent = next instanceof ViewGroup ? (ViewGroup) next : null;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 按路径加载字体（带缓存）。主路径失败时尝试镜像目录中的同名文件。 */
    public static Typeface typefaceFor(String path) {
        if (path == null || path.isEmpty()) return null;
        Typeface cached = TF_CACHE.get(path);
        if (cached != null) return cached;
        synchronized (TF_LOCK) {
            cached = TF_CACHE.get(path);
            if (cached != null) return cached;

            Typeface tf = loadQuietly(path);
            if (tf == null) {
                try {
                    String base = new File(path).getName();
                    File mirror = new File(MIRROR_DIR, base);
                    if (mirror.exists()) tf = loadQuietly(mirror.getAbsolutePath());
                } catch (Throwable ignored) {
                }
            }
            // 只缓存加载成功的字体。TF_CACHE 是 ConcurrentHashMap，不能存 null；
            // 失败时不缓存，这样镜像文件稍后才复制到位的导入字体能在下一次
            // 读取时自动重试，而不是被永久当作失败。
            if (tf != null) {
                TF_CACHE.put(path, tf);
            } else if (LOGGED.add("fail:" + path)) {
                XposedBridge.log(TAG + ": cannot load font " + path);
            }
            return tf;
        }
    }

    private static Typeface loadQuietly(String path) {
        try {
            File f = new File(path);
            if (!f.exists() || !f.canRead() || f.length() == 0) return null;
            return Typeface.createFromFile(f);
        } catch (Throwable t) {
            return null;
        }
    }
}
