package dev.islandstretch;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Small read-only bridge that lets SystemUI fetch the module settings without
 * depending on the SharedPreferences file location (which moved on Android 17).
 */
public class ConfigProvider extends ContentProvider {
    public static final String AUTHORITY = "dev.islandstretch.config";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY);

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        if (getContext() == null) return out;
        if ("mark_hook_loaded".equals(method)) {
            try {
                SharedPreferences p = getContext().getSharedPreferences(Config.PREFS_NAME, 0);
                long now = System.currentTimeMillis();
                if (now - p.getLong(Config.KEY_HOOK_LOADED_TS, 0) > 20000) {
                    String pid = arg == null ? "" : arg;
                    int version = 0;
                    int sep = pid.indexOf(':');
                    if (sep >= 0) {
                        try {
                            version = Integer.parseInt(pid.substring(sep + 1));
                        } catch (Throwable ignored) {
                        }
                        pid = pid.substring(0, sep);
                    }
                    p.edit()
                            .putLong(Config.KEY_HOOK_LOADED_TS, now)
                            .putString(Config.KEY_HOOK_PROCESS, pid)
                            .putInt(Config.KEY_HOOK_VERSION, version)
                            .commit();
                }
            } catch (Throwable ignored) {
            }
            return out;
        }
        if (!"get".equals(method)) return out;
        try {
            SharedPreferences p = getContext().getSharedPreferences(Config.PREFS_NAME, 0);
            Config.Values v = Config.read(p);
            out.putBoolean(Config.KEY_ENABLED, v.enabled);
            out.putInt(Config.KEY_BIG_WIDTH, v.bigWidth);
            out.putInt(Config.KEY_SMALL_WIDTH, v.smallWidth);
            out.putInt(Config.KEY_HEIGHT, v.height);
            out.putInt(Config.KEY_RADIUS, v.radius);
            out.putInt(Config.KEY_ICON_RADIUS, v.iconRadius);
            out.putInt(Config.KEY_EXPANDED_RADIUS, v.expandedRadius);
            out.putInt(Config.KEY_SPACE_OFFSET, v.spaceOffset);
            out.putBoolean(Config.KEY_RECORD_ISLAND, v.recordIsland);
            out.putString(Config.KEY_ISLAND_FONT_PATH, v.islandFontPath);
            out.putInt(Config.KEY_ISLAND_COLOR_MODE, v.islandColorMode);
            out.putInt(Config.KEY_ISLAND_COLOR, v.islandColor);
        } catch (Throwable ignored) {
        }
        return out;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
