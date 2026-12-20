package com.lm.android.tv.player;

import static org.junit.Assert.*;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.lm.android.tv.player.data.model.RecentWatchItem;
import com.lm.android.tv.player.player.ExoPlayerManager;
import com.lm.android.tv.player.ui.player.PlayerFragment;
import com.lm.android.tv.player.ui.widget.FileGridAdapter;
import com.lm.android.tv.player.util.SharedPrefsHelper;
import com.lm.android.tv.player.util.Urls;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

@RunWith(AndroidJUnit4.class)
public class HomeScreenTest {
    @Test
    public void malformedDirectoryCanBeRetriedWithTheRemote() throws Exception {
        String previousUrl = Urls.serverUrl;
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody("<html>invalid</html>"));
            server.enqueue(new MockResponse().setBody("[{\"name\":\"动画\",\"type\":0}]"));
            server.start();
            Urls.serverUrl = server.url("/").toString().replaceAll("/$", "");
            try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                AtomicInteger error = new AtomicInteger();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (System.nanoTime() < deadline && error.get() == 0) {
                    activity.onActivity(a -> {
                        android.widget.TextView view = a.findViewById(R.id.tv_error);
                        View retry = a.findViewById(R.id.btn_retry_directory);
                        if (view != null && view.getVisibility() == View.VISIBLE
                                && view.getText().toString().contains("目录数据格式错误")
                                && retry.hasFocus()) error.set(1);
                    });
                    Thread.sleep(100);
                }
                assertEquals("Malformed response should show a directory error", 1, error.get());
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
                AtomicInteger size = new AtomicInteger();
                deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (System.nanoTime() < deadline && size.get() == 0) {
                    activity.onActivity(a -> {
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        size.set(grid.getAdapter().getItemCount());
                    });
                    Thread.sleep(100);
                }
                assertEquals("Remote retry should load the replacement response", 1, size.get());
            }
        } finally {
            Urls.serverUrl = previousUrl;
        }
    }

    @Test
    public void loadsFilesAndNavigatesToSettingsAndBack() throws Exception {
        String previousUrl = Urls.serverUrl;
        try (MockWebServer server = new MockWebServer()) {
            server.setDispatcher(new Dispatcher() {
                @Override public MockResponse dispatch(RecordedRequest request) {
                    if (request.getPath().equals("/files.json")) {
                        return new MockResponse().setBody("[{\"name\":\"动画\",\"type\":0}]");
                    }
                    return new MockResponse().setResponseCode(404);
                }
            });
            server.start();
            Urls.serverUrl = server.url("/").toString().replaceAll("/$", "");
            try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                AtomicInteger count = new AtomicInteger();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (System.nanoTime() < deadline) {
                    activity.onActivity(a -> {
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        if (grid != null && grid.getAdapter() != null) count.set(grid.getAdapter().getItemCount());
                    });
                    if (count.get() == 1) break;
                    Thread.sleep(100);
                }
                assertEquals("Directory response should populate the grid", 1, count.get());
                activity.onActivity(a -> {
                    View settingsButton = a.findViewById(R.id.btn_setting);
                    assertTrue(settingsButton.getBackground().isStateful());
                    settingsButton.performClick();
                });
                activity.onActivity(a -> assertNotNull(a.findViewById(R.id.rv_settings)));
                AtomicInteger focusableSettings = new AtomicInteger();
                long settingsDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < settingsDeadline) {
                    activity.onActivity(a -> {
                        RecyclerView list = a.findViewById(R.id.rv_settings);
                        if (list != null && list.getChildCount() > 0) {
                            View item = list.getChildAt(0);
                            if (item.isFocusable() && item.getBackground().isStateful()) {
                                focusableSettings.set(1);
                            }
                        }
                    });
                    if (focusableSettings.get() == 1) break;
                    Thread.sleep(100);
                }
                assertEquals("Settings should have a focus background", 1, focusableSettings.get());
                activity.onActivity(MainActivity::onBackPressed);
                activity.onActivity(a -> {
                    View grid = a.findViewById(R.id.rv_grid);
                    assertNotNull(grid);
                });
            }
        } finally {
            Urls.serverUrl = previousUrl;
        }
    }

    @Test
    public void recentWatchesShowAtRootHideInSubdirAndPlayThroughFolderPath() throws Exception {
        String previousUrl = Urls.serverUrl;
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().clear().commit();
        try (MockMediaServer server = new MockMediaServer()) {
            Urls.serverUrl = server.baseUrl();
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/dir1/", "a.mp4", "旧记录", null, 100));
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/dir2/", "b.mp4", "目录2视频", null, 200));
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/dir3/", "c.mp4", "目录3视频", null, 300));
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/dir4/", "d.mp4", "目录4视频", null, 400));
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/动画/第一季/", "第02集.mp4", "第02集", null, 500));
            SharedPrefsHelper.recordRecentWatch(context,
                    new RecentWatchItem("/动画/第一季/", "第01集.mp4", "第01集", null, 600));

            try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                waitFor(() -> {
                    AtomicBoolean ready = new AtomicBoolean();
                    activity.onActivity(a -> {
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        if (grid == null || !(grid.getAdapter() instanceof FileGridAdapter)) return;
                        FileGridAdapter adapter = (FileGridAdapter) grid.getAdapter();
                        RecyclerView.ViewHolder header = grid.findViewHolderForAdapterPosition(0);
                        RecyclerView.ViewHolder firstRecent = grid.findViewHolderForAdapterPosition(1);
                        RecyclerView.ViewHolder divider = grid.findViewHolderForAdapterPosition(5);
                        ready.set(adapter.hasRecentSection()
                                && adapter.getRecentCount() == 4
                                && adapter.getItemViewType(0) == FileGridAdapter.VIEW_TYPE_RECENT_HEADER
                                && adapter.getItemViewType(5) == FileGridAdapter.VIEW_TYPE_RECENT_DIVIDER
                                && header != null && "最近观看".equals(((TextView) header.itemView).getText().toString())
                                && divider != null
                                && firstRecent != null && "第01集".equals(adapter.getRecentItems().get(0).name)
                                && firstRecent.itemView.hasFocus());
                    });
                    return ready.get();
                });

                // 焦点在“最近观看”第1张卡片按上键 -> 直达“设置”按钮
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP);
                waitFor(() -> {
                    AtomicBoolean settingsFocused = new AtomicBoolean();
                    activity.onActivity(a -> {
                        View settingsBtn = a.findViewById(R.id.btn_setting);
                        settingsFocused.set(settingsBtn != null && settingsBtn.hasFocus());
                    });
                    return settingsFocused.get();
                });

                // 在“设置”按钮按下键 -> 准确返回“最近观看”第1张卡片
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);
                waitFor(() -> {
                    AtomicBoolean backToFirstRecent = new AtomicBoolean();
                    activity.onActivity(a -> {
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        RecyclerView.ViewHolder firstRecent = grid != null ? grid.findViewHolderForAdapterPosition(1) : null;
                        backToFirstRecent.set(firstRecent != null && firstRecent.itemView.hasFocus());
                    });
                    return backToFirstRecent.get();
                });

                // 点击第一条最近观看（/动画/第一季/第01集.mp4）
                activity.onActivity(a -> {
                    RecyclerView grid = a.findViewById(R.id.rv_grid);
                    grid.findViewHolderForAdapterPosition(1).itemView.performClick();
                });

                // 验证自动按路径加载目录并进入视频播放页面
                waitFor(() -> {
                    AtomicBoolean playing = new AtomicBoolean();
                    activity.onActivity(a -> {
                        boolean isPlayer = a.getSupportFragmentManager()
                                .findFragmentById(R.id.fragment_container) instanceof PlayerFragment;
                        playing.set(isPlayer && ExoPlayerManager.getInstance(a).isPlaying());
                    });
                    return playing.get();
                });
                assertTrue(server.requested("/动画/第一季/files.json"));
                assertTrue(server.requested("/动画/第一季/第01集.mp4"));

                // 退出播放 -> 应先回到 /动画/第一季/ 文件夹且隐藏最近观看
                activity.onActivity(MainActivity::onBackPressed);
                waitFor(() -> {
                    AtomicBoolean inSeason = new AtomicBoolean();
                    activity.onActivity(a -> {
                        TextView title = a.findViewById(R.id.tv_title);
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        if (title == null || grid == null || !(grid.getAdapter() instanceof FileGridAdapter)) return;
                        FileGridAdapter adapter = (FileGridAdapter) grid.getAdapter();
                        inSeason.set("第一季".equals(title.getText().toString())
                                && !adapter.hasRecentSection()
                                && adapter.getFileCount() == 2);
                    });
                    return inSeason.get();
                });

                // 继续返回 -> 回到 /动画/
                activity.onActivity(MainActivity::onBackPressed);
                waitFor(() -> {
                    AtomicBoolean inAnim = new AtomicBoolean();
                    activity.onActivity(a -> {
                        TextView title = a.findViewById(R.id.tv_title);
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        if (title == null || grid == null || !(grid.getAdapter() instanceof FileGridAdapter)) return;
                        inAnim.set("动画".equals(title.getText().toString())
                                && !((FileGridAdapter) grid.getAdapter()).hasRecentSection());
                    });
                    return inAnim.get();
                });

                // 继续返回 -> 回到根目录并展示最近观看
                activity.onActivity(MainActivity::onBackPressed);
                waitFor(() -> {
                    AtomicBoolean atRoot = new AtomicBoolean();
                    activity.onActivity(a -> {
                        TextView title = a.findViewById(R.id.tv_title);
                        RecyclerView grid = a.findViewById(R.id.rv_grid);
                        if (title == null || grid == null || !(grid.getAdapter() instanceof FileGridAdapter)) return;
                        FileGridAdapter adapter = (FileGridAdapter) grid.getAdapter();
                        atRoot.set("儿童视频".equals(title.getText().toString())
                                && adapter.hasRecentSection()
                                && adapter.getRecentCount() == 4);
                    });
                    return atRoot.get();
                });
            }
        } finally {
            Urls.serverUrl = previousUrl;
            context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(100);
        }
        fail("Timed out waiting for home screen recent watch state");
    }
}
