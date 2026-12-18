package com.lm.android.tv.player.data.model;

import java.util.Objects;

/**
 * 最近观看视频记录
 */
public class RecentWatchItem {
    public String dirPath;
    public String url;
    public String name;
    public String cover;
    public long watchedAt;

    public RecentWatchItem() {}

    public RecentWatchItem(String dirPath, String url, String name, String cover, long watchedAt) {
        this.dirPath = dirPath;
        this.url = url;
        this.name = name;
        this.cover = cover;
        this.watchedAt = watchedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RecentWatchItem)) return false;
        RecentWatchItem that = (RecentWatchItem) o;
        return watchedAt == that.watchedAt
                && Objects.equals(dirPath, that.dirPath)
                && Objects.equals(url, that.url)
                && Objects.equals(name, that.name)
                && Objects.equals(cover, that.cover);
    }

    @Override
    public int hashCode() {
        return Objects.hash(dirPath, url, name, cover, watchedAt);
    }
}
