package dev.islandstretch;

import android.content.SharedPreferences;

/**
 * Shared settings model. The module app writes these values with a normal
 * SharedPreferences; SystemUI reads them through ConfigProvider.
 */
public final class Config {
    public static final String PACKAGE = "dev.islandstretch";
    public static final String PREFS_NAME = "settings";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_BIG_WIDTH = "big_width";
    public static final String KEY_SMALL_WIDTH = "small_width";
    public static final String KEY_HEIGHT = "height";
    public static final String KEY_RADIUS = "radius";
    public static final String KEY_ICON_RADIUS = "icon_radius";
    public static final String KEY_EXPANDED_RADIUS = "expanded_radius";
    public static final String KEY_SPACE_OFFSET = "space_offset";
    /** 2.0: 录屏岛开关（录屏时让超级岛显示录屏状态） */
    public static final String KEY_RECORD_ISLAND = "record_island";

    /** 3.1: 超级岛文本字体（绝对路径；空 = 跟随系统） */
    public static final String KEY_ISLAND_FONT_PATH = "island_font_path";
    /** 3.1: 超级岛文本字体的显示名（仅应用内展示用） */
    public static final String KEY_ISLAND_FONT_NAME = "island_font_name";
    /** 3.1: 岛颜色模式：0 跟随系统，1 自定义颜色，2 自动（跟随壁纸） */
    public static final String KEY_ISLAND_COLOR_MODE = "island_color_mode";
    /** 3.1: 自定义岛颜色（ARGB） */
    public static final String KEY_ISLAND_COLOR = "island_color";
    /** 3.1: 应用内文字缩放（百分比整数，85–140，默认 100） */
    public static final String KEY_UI_TEXT_SCALE = "ui_text_scale";
    /** 3.5: 界面语言："zh" 中文（默认）/ "en" English */
    public static final String KEY_APP_LANGUAGE = "app_language";

    /** 3.3: 液态玻璃效果总开关 */
    public static final String KEY_GLASS_ENABLED = "glass_enabled";
    /** 3.3: 液态玻璃：背景模糊（百分比 0–100，默认 55） */
    public static final String KEY_GLASS_BLUR = "glass_blur";
    public static final int GLASS_BLUR_MAX = 100;
    public static final int GLASS_BLUR_DEF = 55;

    /** 3.3: 液态玻璃：折射带厚度（dp，1–40，默认 14）。 */
    public static final String KEY_GLASS_REFRACTION_HEIGHT = "glass_refraction_height";
    /** 3.3: 液态玻璃：折射强度（dp，0–40，默认 18）。 */
    public static final String KEY_GLASS_REFRACTION = "glass_refraction";
    /** 3.3: 液态玻璃：色散（百分比 0–100，默认 80）。 */
    public static final String KEY_GLASS_DISPERSION = "glass_dispersion";
    /** 3.3: 液态玻璃：纵深效果开关。 */
    public static final String KEY_GLASS_DEPTH = "glass_depth";
    /** 3.3: 液态玻璃：是否应用到界面卡片与标签栏。 */
    public static final String KEY_GLASS_UI = "glass_ui";

    public static final int GLASS_HEIGHT_MIN = 2;
    public static final int GLASS_HEIGHT_MAX = 40;
    /** 参考实现 lens(12dp, 24dp) */
    public static final int GLASS_HEIGHT_DEF = 12;
    public static final int GLASS_REFRACTION_MAX = 48;
    public static final int GLASS_REFRACTION_DEF = 24;
    public static final int GLASS_DISPERSION_MAX = 100;
    /** 参考实现默认不开启色散 */
    public static final int GLASS_DISPERSION_DEF = 0;
    /** 3.4: 液态玻璃参数版本；升级时重置旧默认值。 */
    public static final int GLASS_PARAM_VERSION = 2;
    public static final String KEY_GLASS_PARAM_VERSION = "glass_param_version";

    /** Written by ConfigProvider when SystemUI reports the module is alive. */
    public static final String KEY_HOOK_LOADED_TS = "hook_loaded_ts";
    public static final String KEY_HOOK_PROCESS = "hook_process";
    /** 3.2: 最近一次上报加载成功的模块版本（versionCode） */
    public static final String KEY_HOOK_VERSION = "hook_version";

    /** 本模块的 versionCode，需与 AndroidManifest 保持一致。 */
    public static final int MODULE_VERSION = 15;

    /** Sentinel meaning "keep the stock SystemUI value". */
    public static final int SYSTEM = -1;

    public static final int BIG_WIDTH_MIN = 48;
    public static final int BIG_WIDTH_MAX = 260;
    public static final int SMALL_WIDTH_MIN = 16;
    public static final int SMALL_WIDTH_MAX = 100;
    public static final int HEIGHT_MIN = 20;
    public static final int HEIGHT_MAX = 64;
    public static final int RADIUS_MIN = 0;
    public static final int RADIUS_MAX = 64;
    public static final int ICON_RADIUS_MAX = 64;
    /** 展开卡片圆角上限：卡片高约 154dp，40dp 已是明显的圆角，再大就会变胶囊 */
    public static final int EXPANDED_RADIUS_MAX = 40;
    public static final int SPACE_OFFSET_MIN = -12;
    public static final int SPACE_OFFSET_MAX = 48;

    public static final int UI_TEXT_SCALE_MIN = 85;
    public static final int UI_TEXT_SCALE_MAX = 140;
    public static final int UI_TEXT_SCALE_DEF = 100;

    /** 岛颜色模式 */
    public static final int COLOR_MODE_SYSTEM = 0;
    public static final int COLOR_MODE_CUSTOM = 1;
    public static final int COLOR_MODE_AUTO = 2;

    // iPhone-style Dynamic Island preset (dp): 126 x 37, radius ~18.5.
    public static final int PRESET_BIG_WIDTH = 126;
    public static final int PRESET_SMALL_WIDTH = 37;
    public static final int PRESET_HEIGHT = 37;
    public static final int PRESET_RADIUS = 19;
    public static final int PRESET_SPACE_OFFSET = 0;

    private Config() {}

    public static final class Values {
        public static final Values DEFAULT = new Values(
                false, SYSTEM, SYSTEM, SYSTEM, SYSTEM, SYSTEM, SYSTEM, 0, false,
                "", COLOR_MODE_SYSTEM, 0xFF101319, UI_TEXT_SCALE_DEF);

        public final boolean enabled;
        public final int bigWidth;
        public final int smallWidth;
        public final int height;
        public final int radius;
        public final int iconRadius;
        public final int expandedRadius;
        public final int spaceOffset;
        public final boolean recordIsland;
        public final String islandFontPath;
        public final int islandColorMode;
        public final int islandColor;
        public final int uiTextScale;

        public Values(boolean enabled, int bigWidth, int smallWidth,
                      int height, int radius, int iconRadius, int expandedRadius,
                      int spaceOffset, boolean recordIsland,
                      String islandFontPath, int islandColorMode,
                      int islandColor, int uiTextScale) {
            this.enabled = enabled;
            this.bigWidth = bigWidth;
            this.smallWidth = smallWidth;
            this.height = height;
            this.radius = radius;
            this.iconRadius = iconRadius;
            this.expandedRadius = expandedRadius;
            this.spaceOffset = spaceOffset;
            this.recordIsland = recordIsland;
            this.islandFontPath = islandFontPath == null ? "" : islandFontPath;
            this.islandColorMode = islandColorMode;
            this.islandColor = islandColor;
            this.uiTextScale = uiTextScale;
        }

        public boolean hasOverrides() {
            return bigWidth >= 0 || smallWidth >= 0 || height >= 0
                    || radius >= 0 || iconRadius >= 0 || expandedRadius >= 0
                    || spaceOffset != 0;
        }
    }

    public static int normalizeBigWidth(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(BIG_WIDTH_MIN, Math.min(BIG_WIDTH_MAX, value));
    }

    public static int normalizeSmallWidth(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(SMALL_WIDTH_MIN, Math.min(SMALL_WIDTH_MAX, value));
    }

    public static int normalizeHeight(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(HEIGHT_MIN, Math.min(HEIGHT_MAX, value));
    }

    public static int normalizeRadius(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(RADIUS_MIN, Math.min(RADIUS_MAX, value));
    }

    public static int normalizeIconRadius(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(0, Math.min(ICON_RADIUS_MAX, value));
    }

    public static int normalizeExpandedRadius(int value) {
        if (value < 0) return SYSTEM;
        return Math.max(0, Math.min(EXPANDED_RADIUS_MAX, value));
    }

    public static int normalizeSpaceOffset(int value) {
        return Math.max(SPACE_OFFSET_MIN, Math.min(SPACE_OFFSET_MAX, value));
    }

    public static int normalizeUiTextScale(int value) {
        return Math.max(UI_TEXT_SCALE_MIN, Math.min(UI_TEXT_SCALE_MAX, value));
    }

    public static Values read(SharedPreferences p) {
        boolean enabled = p.getBoolean(KEY_ENABLED, false);
        int big = normalizeBigWidth(p.getInt(KEY_BIG_WIDTH, SYSTEM));
        int small = normalizeSmallWidth(p.getInt(KEY_SMALL_WIDTH, SYSTEM));
        int height = normalizeHeight(p.getInt(KEY_HEIGHT, SYSTEM));
        int radius = normalizeRadius(p.getInt(KEY_RADIUS, SYSTEM));
        int iconRadius = normalizeIconRadius(p.getInt(KEY_ICON_RADIUS, SYSTEM));
        int expandedRadius = normalizeExpandedRadius(p.getInt(KEY_EXPANDED_RADIUS, SYSTEM));
        int space = normalizeSpaceOffset(p.getInt(KEY_SPACE_OFFSET, 0));
        boolean recordIsland = p.getBoolean(KEY_RECORD_ISLAND, false);
        String fontPath = p.getString(KEY_ISLAND_FONT_PATH, "");
        int colorMode = p.getInt(KEY_ISLAND_COLOR_MODE, COLOR_MODE_SYSTEM);
        int islandColor = p.getInt(KEY_ISLAND_COLOR, 0xFF101319);
        int uiScale = normalizeUiTextScale(p.getInt(KEY_UI_TEXT_SCALE, UI_TEXT_SCALE_DEF));
        return new Values(enabled, big, small, height, radius, iconRadius, expandedRadius,
                space, recordIsland, fontPath, colorMode, islandColor, uiScale);
    }
}
