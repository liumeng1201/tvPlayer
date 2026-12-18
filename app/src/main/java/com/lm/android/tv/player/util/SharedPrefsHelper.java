package com.lm.android.tv.player.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.lm.android.tv.player.data.model.RecentWatchItem;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SharedPreferences 封装
 */
public final class SharedPrefsHelper {

    private static final String PREFS_NAME = "player";

    public static final String KEY_PLAY_MODE = "play_mode";
    public static final String KEY_UPDATE_DOWNLOAD_ID = "update_download_id";
    private static final String KEY_UPDATE_FALLBACK_URL = "update_download_fallback_url";
    public static final String KEY_LAST_POSITION_PREFIX = "last_pos_";
    public static final String KEY_RESTART_HINT_COUNT = "restart_hint_count";
    public static final String KEY_RECENT_WATCHES = "recent_watches";
    public static final int RECENT_WATCH_MAX = 4;
    private static final Gson GSON = new Gson();
    private static final Type RECENT_LIST_TYPE = new TypeToken<List<RecentWatchItem>>() {}.getType();

    // ========== 时长限制相关 ==========
    public static final String KEY_ACCUMULATED_MS = "accumulated_ms";
    public static final String KEY_COOLDOWN_UNTIL = "cooldown_until";
    public static final String KEY_PLAYBACK_PAUSED_AT = "playback_paused_at";
    public static final String KEY_LAST_PLAYING_AT = "last_playing_at";

    /** 单次观看上限（20 分钟） */
    public static final long SESSION_MAX_MS = 20 * 60 * 1000L;
    /** 冷却时长（2 小时） */
    public static final long COOLDOWN_MS = 2 * 60 * 60 * 1000L;
    /** 累计时长更新间隔（5 秒） */
    public static final long TRACKING_INTERVAL_MS = 5000L;

    public static final int KEY_RESTART_HINT_MAX = 10;

    private SharedPrefsHelper() {}

    static SharedPreferences getPrefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getInt(Context context, String key, int defaultValue) {
        return getPrefs(context).getInt(key, defaultValue);
    }

    public static void putInt(Context context, String key, int value) {
        getPrefs(context).edit().putInt(key, value).apply();
    }

    public static long getLong(Context context, String key, long defaultValue) {
        return getPrefs(context).getLong(key, defaultValue);
    }

    public static void putLong(Context context, String key, long value) {
        getPrefs(context).edit().putLong(key, value).apply();
    }

    public static void saveUpdateDownload(Context context, long id, String fallbackUrl) {
        getPrefs(context).edit().putLong(KEY_UPDATE_DOWNLOAD_ID, id)
                .putString(KEY_UPDATE_FALLBACK_URL, fallbackUrl).apply();
    }

    public static String getUpdateFallbackUrl(Context context) {
        return getPrefs(context).getString(KEY_UPDATE_FALLBACK_URL, null);
    }

    public static boolean hasLastPosition(Context context, String path) {
        return getPrefs(context).contains(KEY_LAST_POSITION_PREFIX + path);
    }

    public static int getLastPosition(Context context, String path) {
        return getInt(context, KEY_LAST_POSITION_PREFIX + path, 0);
    }

    public static void putLastPosition(Context context, String path, int position) {
        putInt(context, KEY_LAST_POSITION_PREFIX + path, position);
    }

    /** 记录最近观看的视频，按直接所属目录去重，最多保留最近 4 个不同目录的记录 */
    public static synchronized void recordRecentWatch(Context context, RecentWatchItem item) {
        if (context == null || item == null || item.url == null || item.url.trim().isEmpty()) {
            return;
        }
        List<RecentWatchItem> updated = mergeRecentWatches(getRecentWatches(context), item);
        getPrefs(context).edit().putString(KEY_RECENT_WATCHES, GSON.toJson(updated)).apply();
    }

    /** 合并最近观看记录：按直接所属目录去重，最新观看置顶，最多保留 4 条 */
    public static List<RecentWatchItem> mergeRecentWatches(List<RecentWatchItem> existing, RecentWatchItem item) {
        if (item == null || item.url == null || item.url.trim().isEmpty()) {
            return existing == null ? Collections.emptyList() : new ArrayList<>(existing);
        }
        String normalizedDir = normalizeDirPath(item.dirPath);
        RecentWatchItem entry = new RecentWatchItem(
                normalizedDir,
                item.url,
                item.name,
                item.cover,
                item.watchedAt > 0 ? item.watchedAt : System.currentTimeMillis()
        );
        List<RecentWatchItem> list = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (normalizedDir.equals(normalizeDirPath(list.get(i).dirPath))) {
                list.remove(i);
            }
        }
        list.add(0, entry);
        if (list.size() > RECENT_WATCH_MAX) {
            return new ArrayList<>(list.subList(0, RECENT_WATCH_MAX));
        }
        return list;
    }

    /** 获取最近观看列表（按最后观看时间倒序，最多 4 条） */
    public static synchronized List<RecentWatchItem> getRecentWatches(Context context) {
        if (context == null) return Collections.emptyList();
        String json = getPrefs(context).getString(KEY_RECENT_WATCHES, null);
        if (json == null || json.trim().isEmpty()) return Collections.emptyList();
        try {
            List<RecentWatchItem> parsed = GSON.fromJson(json, RECENT_LIST_TYPE);
            if (parsed == null || parsed.isEmpty()) return Collections.emptyList();
            List<RecentWatchItem> result = new ArrayList<>();
            for (RecentWatchItem item : parsed) {
                if (item != null && item.url != null && !item.url.trim().isEmpty()) {
                    result.add(new RecentWatchItem(
                            normalizeDirPath(item.dirPath),
                            item.url,
                            item.name,
                            item.cover,
                            item.watchedAt));
                    if (result.size() >= RECENT_WATCH_MAX) break;
                }
            }
            return result;
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
    }

    public static String normalizeDirPath(String dirPath) {
        if (dirPath == null || dirPath.trim().isEmpty() || "/".equals(dirPath.trim())) {
            return "/";
        }
        String normalized = dirPath.trim();
        if (!normalized.startsWith("/")) normalized = "/" + normalized;
        if (!normalized.endsWith("/")) normalized = normalized + "/";
        return normalized;
    }
}
