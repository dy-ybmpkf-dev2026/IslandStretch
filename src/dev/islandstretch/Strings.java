package dev.islandstretch;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 界面语言：中文 / English。
 *
 * 所有界面文案都从这里取值，代码里不再直接写中文字符串。
 * 选择保存在配置里（{@link Config#KEY_APP_LANGUAGE}），切换后由 Activity 重建界面生效。
 */
final class Strings {
    private Strings() {}

    static final String LANG_ZH = "zh";
    static final String LANG_EN = "en";

    /** 读取语言；未设置时默认中文。 */
    static String lang(SharedPreferences prefs) {
        try {
            String v = prefs.getString(Config.KEY_APP_LANGUAGE, LANG_ZH);
            return LANG_EN.equals(v) ? LANG_EN : LANG_ZH;
        } catch (Throwable t) {
            return LANG_ZH;
        }
    }

    static boolean isEn(SharedPreferences prefs) {
        return LANG_EN.equals(lang(prefs));
    }

    /** 按语言取值：中文在先，英文在后。 */
    static String l(boolean en, String zh, String enText) {
        return en ? enText : zh;
    }

    /** 语言选项在界面上的显示名（各自用自己的语言书写）。 */
    static String langName(String lang) {
        return LANG_EN.equals(lang) ? "English" : "中文";
    }

    static void save(SharedPreferences prefs, String lang) {
        prefs.edit().putString(Config.KEY_APP_LANGUAGE, lang).apply();
    }

    /** 系统对话框默认按钮的文案跟随系统语言，这里只用于判断是否需要手动改写。 */
    static boolean systemIsEnglish(Context context) {
        try {
            return java.util.Locale.getDefault().getLanguage().startsWith("en");
        } catch (Throwable t) {
            return false;
        }
    }
}
