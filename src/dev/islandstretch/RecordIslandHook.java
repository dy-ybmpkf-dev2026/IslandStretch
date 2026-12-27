package dev.islandstretch;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.Bundle;

import org.json.JSONObject;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 2.0「录屏岛」：在屏幕录制应用进程里，把录屏通知装饰成小米焦点通知
 * （miui.focus.param），让 HyperOS 的超级岛显示录屏状态与计时。
 *
 * <p>录屏通知通常通过 {@code Service.startForeground()} 首次提交，之后用
 * {@code NotificationManager.notify()} 刷新，所以两条路径都要 Hook。
 */
public final class RecordIslandHook {
    private static final String TAG = "IslandStretch[Record]";
    private static final String TICKER_KEY = "miui.focus.pic_ticker";
    private static final long REFRESH_DEBOUNCE_MS = 1200L;

    private static volatile boolean sInstalled;
    private static volatile long sLastInject;

    private RecordIslandHook() {}

    public static void install(ClassLoader classLoader) {
        if (sInstalled) return;
        synchronized (RecordIslandHook.class) {
            if (sInstalled) return;
            // 1) 常驻通知更新的路径
            hookNotify("notify", int.class, Notification.class);
            hookNotify("notify", String.class, int.class, Notification.class);
            // 2) 首次前台服务通知的路径（startForeground 不经过 NotificationManager.notify）
            hookStartForeground(2);
            hookStartForeground(3);
            sInstalled = true;
            XposedBridge.log(TAG + ": installed record-island hook");
        }
    }

    private static void hookNotify(final String method, Class<?>... types) {
        try {
            Object[] args = new Object[types.length + 1];
            System.arraycopy(types, 0, args, 0, types.length);
            args[types.length] = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        String tag = null;
                        int id = -1;
                        Notification n = null;
                        for (Object a : param.args) {
                            if (a instanceof String && tag == null) tag = (String) a;
                            else if (a instanceof Integer) id = (Integer) a;
                            else if (a instanceof Notification) n = (Notification) a;
                        }
                        decorateIfNeeded(param.thisObject, tag, id, n);
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(NotificationManager.class, method, args);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook NotificationManager." + method + " failed: " + t);
        }
    }

    private static void hookStartForeground(int argCount) {
        try {
            Object[] args;
            if (argCount == 2) {
                args = new Object[]{int.class, Notification.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    int id = param.args[0] instanceof Integer
                                            ? (Integer) param.args[0] : -1;
                                    Notification n = param.args[1] instanceof Notification
                                            ? (Notification) param.args[1] : null;
                                    decorateIfNeeded(param.thisObject, null, id, n);
                                } catch (Throwable ignored) {
                                }
                            }
                        }};
            } else {
                args = new Object[]{int.class, Notification.class, int.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                try {
                                    int id = param.args[0] instanceof Integer
                                            ? (Integer) param.args[0] : -1;
                                    Notification n = param.args[1] instanceof Notification
                                            ? (Notification) param.args[1] : null;
                                    decorateIfNeeded(param.thisObject, null, id, n);
                                } catch (Throwable ignored) {
                                }
                            }
                        }};
            }
            XposedHelpers.findAndHookMethod(Service.class, "startForeground", args);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook startForeground/" + argCount + " failed: " + t);
        }
    }

    private static void decorateIfNeeded(Object self, String tag, int id, Notification notification) {
        if (notification == null) return;
        Context context = self instanceof Context ? (Context) self : currentAppContext();
        String pkg = context != null && context.getPackageName() != null
                ? context.getPackageName() : "com.miui.screenrecorder";

        boolean enabled = readSetting(context, Config.KEY_RECORD_ISLAND, false);
        if (!enabled) return;

        CharSequence titleCs = null;
        CharSequence textCs = null;
        boolean chronometer = false;
        try {
            Bundle extras = notification.extras;
            if (extras != null) {
                titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
                textCs = extras.getCharSequence(Notification.EXTRA_TEXT);
                chronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false);
            }
        } catch (Throwable ignored) {
        }
        String title = titleCs == null ? "" : titleCs.toString().trim();
        String text = textCs == null ? "" : textCs.toString().trim();
        String all = title + " " + text;
        String low = all.toLowerCase();

        // 跳过「已保存」类通知
        if (all.contains("已保存") || all.contains("已儲存") || all.contains("保存成功")
                || low.contains("saved")) {
            return;
        }
        boolean ongoing = (notification.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        boolean foreground = (notification.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        boolean recording = chronometer || all.contains("录屏") || all.contains("錄影")
                || all.contains("录制") || all.contains("錄製")
                || low.contains("screen record") || low.contains("recording")
                || (ongoing && foreground && id >= 0 && (title.isEmpty() || !title.contains("完成")));
        if (!recording) return;

        long now = System.currentTimeMillis();
        if (now - sLastInject < REFRESH_DEBOUNCE_MS
                && notification.extras != null
                && notification.extras.containsKey("miui.focus.param")) {
            return;
        }

        try {
            String content = title.isEmpty() ? "正在录屏" : title;
            String notifyId = (tag == null || tag.isEmpty() ? pkg : pkg + "|" + tag) + id;
            Bundle extras = notification.extras;
            if (extras == null) {
                extras = new Bundle();
                notification.extras = extras;
            }
            extras.putString("miui.focus.param", buildFocusParamJson(
                    notifyId, content, notification.when > 0 ? notification.when : now, now));
            Bundle pics = new Bundle();
            pics.putParcelable(TICKER_KEY, Icon.createWithBitmap(buildTickerBitmap()));
            extras.putBundle("miui.focus.pics", pics);
            sLastInject = now;
            XposedBridge.log(TAG + ": decorated recording notification id=" + id
                    + " content=" + content + " tag=" + tag);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": decorate failed: " + t);
        }
    }

    private static Context currentAppContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            return app instanceof Context ? (Context) app : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 录屏岛开关的短缓存：录屏通知刷新频繁，避免每次都跨进程读配置。 */
    private static volatile long sSettingTs;
    private static volatile boolean sSettingValue;

    /** 上次读取是否成功；用于在「失败 → 恢复」时各记一条日志。 */
    private static volatile boolean sReadOk = true;
    /** 上一次已写入日志的失败原因；相同原因连续失败不重复记录。 */
    private static volatile String sLoggedFailReason;
    /** 是否已记录过一次「Provider 调用很慢」，避免刷屏。 */
    private static volatile boolean sLoggedSlow;

    /**
     * 读取失败时写日志。失败会被当作「开关关闭」，录屏岛会静默失效，
     * 所以这里必须留下线索；同一原因连续失败只记第一条，
     * 读取恢复后再次失败会重新记录。
     */
    private static void logReadFailure(String key, String reason, boolean def) {
        if (!sReadOk && reason.equals(sLoggedFailReason)) return;
        sReadOk = false;
        sLoggedFailReason = reason;
        try {
            XposedBridge.log(TAG + ": readSetting " + key + " FAILED, treated as " + def
                    + " (" + reason + ")");
        } catch (Throwable ignored) {
        }
    }

    /** 读取成功：记录恢复、值变化，以及异常缓慢的调用（进程被冻结时会出现）。 */
    private static void logReadSuccess(String key, boolean value, long costMs) {
        try {
            if (!sReadOk) {
                XposedBridge.log(TAG + ": readSetting " + key + " recovered, value=" + value);
            } else if (value != sSettingValue) {
                XposedBridge.log(TAG + ": readSetting " + key + "=" + value);
            }
            if (costMs > 1000L && !sLoggedSlow) {
                sLoggedSlow = true;
                XposedBridge.log(TAG + ": readSetting " + key + " slow ConfigProvider call, "
                        + costMs + "ms");
            }
        } catch (Throwable ignored) {
        }
        sReadOk = true;
        sLoggedFailReason = null;
    }

    private static boolean readSetting(Context context, String key, boolean def) {
        long now = System.currentTimeMillis();
        if (now - sSettingTs < 2000L) return sSettingValue;
        boolean value;
        try {
            Context ctx = context == null ? currentAppContext() : context;
            if (ctx == null) {
                logReadFailure(key, "no Context (ActivityThread.currentApplication() is null)", def);
                return def;
            }
            long t0 = android.os.SystemClock.elapsedRealtime();
            Bundle b = ctx.getContentResolver().call(
                    android.net.Uri.parse("content://dev.islandstretch.config"),
                    "get", null, null);
            long costMs = android.os.SystemClock.elapsedRealtime() - t0;
            if (b == null) {
                logReadFailure(key, "ConfigProvider.call(get) returned null, caller="
                        + ctx.getPackageName(), def);
                return def;
            }
            if (!b.containsKey(key)) {
                logReadFailure(key, "ConfigProvider returned a Bundle without key " + key
                        + ", caller=" + ctx.getPackageName(), def);
                return def;
            }
            value = b.getBoolean(key, def);
            logReadSuccess(key, value, costMs);
        } catch (Throwable t) {
            logReadFailure(key, t.getClass().getName() + ": " + t.getMessage(), def);
            return def;
        }
        sSettingValue = value;
        sSettingTs = now;
        return value;
    }

    private static String buildFocusParamJson(String notifyId, String content,
                                              long timerWhen, long now) throws Exception {
        JSONObject timerInfo = new JSONObject();
        timerInfo.put("timerWhen", timerWhen);
        timerInfo.put("timerType", 1);
        timerInfo.put("timerSystemCurrent", now);

        JSONObject picInfo = new JSONObject();
        picInfo.put("type", 1);
        picInfo.put("pic", TICKER_KEY);

        JSONObject bigArea = new JSONObject();
        bigArea.put("imageTextInfoLeft",
                new JSONObject().put("type", 1).put("picInfo", picInfo));
        bigArea.put("sameWidthDigitInfo",
                new JSONObject().put("timerInfo", timerInfo));

        JSONObject smallArea = new JSONObject();
        smallArea.put("picInfo", picInfo);

        JSONObject island = new JSONObject();
        island.put("islandPriority", 1);
        island.put("islandTimeout", Integer.MAX_VALUE);
        island.put("islandProperty", 2);
        island.put("highlightColor", "#FB382F");
        island.put("bigIslandArea", bigArea);
        island.put("smallIslandArea", smallArea);

        // ModuleAnimationTextViewHolder.bind 会对 animIconInfo 做非空校验，
        // 缺少该字段时 SystemUI 在绑定焦点通知时直接 NPE 并陷入重启循环。
        JSONObject animIconInfo = new JSONObject();
        animIconInfo.put("type", 1);
        animIconInfo.put("src", "voiceWaveBig");
        animIconInfo.put("number", 0);
        animIconInfo.put("loop", true);
        animIconInfo.put("autoplay", true);

        JSONObject animText = new JSONObject();
        animText.put("timerInfo", timerInfo);
        animText.put("animIconInfo", animIconInfo);
        animText.put("picInfo", picInfo);

        JSONObject param = new JSONObject();
        param.put("protocol", 1);
        param.put("updatable", true);
        param.put("enableFloat", false);
        param.put("business", "screen_recording");
        param.put("scene", "recorder");
        param.put("content", content);
        param.put("notifyId", notifyId);
        param.put("islandFirstFloat", false);
        param.put("ticker", content);
        param.put("tickerPic", TICKER_KEY);
        param.put("tickerPicDark", TICKER_KEY);
        param.put("param_island", island);
        param.put("animTextInfo", animText);

        JSONObject root = new JSONObject();
        root.put("param_v2", param);
        return root.toString();
    }

    /** 小号红色录制圆点，用作超级岛图标。 */
    private static Bitmap buildTickerBitmap() {
        int size = 96;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, size * 0.46f, p);
        p.setColor(0xFFFB382F);
        c.drawCircle(size / 2f, size / 2f, size * 0.30f, p);
        return bmp;
    }
}
