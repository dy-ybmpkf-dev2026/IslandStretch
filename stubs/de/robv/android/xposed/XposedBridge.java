package de.robv.android.xposed;

import java.lang.reflect.Member;

/** Compile-only stub of the classic Xposed API. */
public final class XposedBridge {
    public static final int API = 82;

    private XposedBridge() {}

    public static void log(String text) {}

    public static void log(Throwable t) {}

    public static XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) {
        return null;
    }

    public static java.util.Set<XC_MethodHook.Unhook> hookAllConstructors(
            Class<?> clazz, XC_MethodHook callback) {
        return null;
    }
}
