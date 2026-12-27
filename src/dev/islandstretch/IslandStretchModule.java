package dev.islandstretch;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Classic Xposed entry point, loaded by LSPosed. */
public final class IslandStretchModule implements IXposedHookLoadPackage {
    private static final String TAG = "IslandStretch";
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String PLUGIN = "miui.systemui.plugin";
    private static final String RECORDER = "com.miui.screenrecorder";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            String pkg = lpparam.packageName;
            if (SYSTEMUI.equals(pkg) || PLUGIN.equals(pkg)) {
                DimenOverride.install(lpparam.classLoader);
                FontHook.install();
                XposedBridge.log(TAG + ": installed in " + pkg);
            } else if (RECORDER.equals(pkg)) {
                RecordIslandHook.install(lpparam.classLoader);
                XposedBridge.log(TAG + ": record hook installed in " + pkg);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": install failed: " + t);
        }
    }
}
