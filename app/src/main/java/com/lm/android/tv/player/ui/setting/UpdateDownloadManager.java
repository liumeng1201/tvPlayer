package com.lm.android.tv.player.ui.setting;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.lm.android.tv.player.R;
import com.lm.android.tv.player.ui.player.PlayerFragment;
import com.lm.android.tv.player.util.SharedPrefsHelper;

/**
 * 全局应用更新下载与安装提示管理器，生命周期绑定到 MainActivity。
 */
public class UpdateDownloadManager {

    private final FragmentActivity activity;
    private final Context appContext;
    private BroadcastReceiver downloadReceiver;
    private long activeDownloadId = -1;
    private long dismissedDownloadId = -1;
    private boolean installPermissionRequested;
    private AlertDialog installPromptDialog;

    public UpdateDownloadManager(@NonNull FragmentActivity activity) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
    }

    public void downloadApk(String url) {
        downloadApk(url, null);
    }

    public void downloadApk(String url, @Nullable String fallbackUrl) {
        if (activeDownloadId >= 0 || SharedPrefsHelper.getLong(appContext,
                SharedPrefsHelper.KEY_UPDATE_DOWNLOAD_ID, -1) >= 0) {
            showPendingUpdateDialog();
            return;
        }

        if (enqueueApk(url, fallbackUrl)) {
            Toast.makeText(appContext, "后台下载中，完成之后会弹出安装提示", Toast.LENGTH_SHORT).show();
        } else if (fallbackUrl != null) {
            downloadApk(fallbackUrl);
        } else {
            SharedPrefsHelper.saveUpdateDownload(appContext, -1, null);
            Toast.makeText(appContext, "无法开始更新下载", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean enqueueApk(String url, @Nullable String fallbackUrl) {
        Uri downloadUri = url == null ? null : Uri.parse(url);
        if (downloadUri == null || downloadUri.getHost() == null
                || !("http".equalsIgnoreCase(downloadUri.getScheme())
                || "https".equalsIgnoreCase(downloadUri.getScheme()))) {
            return false;
        }
        try {
            DownloadManager.Request request = new DownloadManager.Request(downloadUri);
            request.setTitle("应用更新下载");
            request.setDescription("正在下载新版本...");
            request.setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS,
                    "app-update-" + System.currentTimeMillis() + ".apk");
            request.setMimeType("application/vnd.android.package-archive");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            DownloadManager dm = (DownloadManager) appContext.getSystemService(Context.DOWNLOAD_SERVICE);
            unregisterDownloadReceiver();
            registerDownloadReceiver(dm);
            activeDownloadId = dm.enqueue(request);
            dismissedDownloadId = -1;
            SharedPrefsHelper.saveUpdateDownload(appContext, activeDownloadId, fallbackUrl);
            return true;
        } catch (RuntimeException e) {
            unregisterDownloadReceiver();
            return false;
        }
    }

    public AlertDialog showPendingUpdateDialog() {
        return new AlertDialog.Builder(activity)
                .setTitle("尚有未完成的更新")
                .setMessage("下载完成后可继续安装，也可以取消本次更新。")
                .setPositiveButton("继续更新", (dialog, which) -> {
                    installPermissionRequested = false;
                    dismissedDownloadId = -1;
                    unregisterDownloadReceiver();
                    restorePendingDownload();
                })
                .setNegativeButton("取消更新", (dialog, which) -> cancelPendingUpdate())
                .setNeutralButton("稍后", null)
                .show();
    }

    private void cancelPendingUpdate() {
        long id = SharedPrefsHelper.getLong(appContext, SharedPrefsHelper.KEY_UPDATE_DOWNLOAD_ID, -1);
        DownloadManager dm = (DownloadManager) appContext.getSystemService(Context.DOWNLOAD_SERVICE);
        if (id >= 0) dm.remove(id);
        unregisterDownloadReceiver();
        SharedPrefsHelper.saveUpdateDownload(appContext, -1, null);
        installPermissionRequested = false;
        dismissedDownloadId = -1;
        dismissInstallPromptDialog();
        Toast.makeText(appContext, "已取消更新", Toast.LENGTH_SHORT).show();
    }

    public void restorePendingDownload() {
        long id = SharedPrefsHelper.getLong(appContext, SharedPrefsHelper.KEY_UPDATE_DOWNLOAD_ID, -1);
        if (id < 0) return;
        DownloadManager dm = (DownloadManager) appContext.getSystemService(Context.DOWNLOAD_SERVICE);
        activeDownloadId = id;
        if (downloadReceiver == null) {
            registerDownloadReceiver(dm);
        }
        handleDownloadCompletion(dm, id);
    }

    public void onPageChanged() {
        if (!isPlayerPageActive()) {
            restorePendingDownload();
        }
    }

    private boolean isPlayerPageActive() {
        Fragment current = activity.getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        return current instanceof PlayerFragment;
    }

    private void registerDownloadReceiver(DownloadManager dm) {
        downloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id == activeDownloadId && id != -1) {
                    handleDownloadCompletion(dm, id);
                }
            }
        };
        ContextCompat.registerReceiver(appContext, downloadReceiver,
                new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED);
    }

    private void handleDownloadCompletion(DownloadManager dm, long id) {
        int status = DownloadManager.STATUS_FAILED;
        try (Cursor cursor = dm.query(new DownloadManager.Query().setFilterById(id))) {
            if (cursor != null && cursor.moveToFirst()) {
                status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            }
        }
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (status != DownloadManager.STATUS_SUCCESSFUL && status != DownloadManager.STATUS_FAILED) return;

        unregisterDownloadReceiver();
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            if (!isPlayerPageActive() && dismissedDownloadId != id) {
                showInstallPromptDialog(id);
            }
        } else {
            String fallbackUrl = SharedPrefsHelper.getUpdateFallbackUrl(appContext);
            dm.remove(id);
            SharedPrefsHelper.saveUpdateDownload(appContext, -1, null);
            if (fallbackUrl != null) {
                downloadApk(fallbackUrl);
            } else {
                Toast.makeText(appContext, "更新下载失败", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showInstallPromptDialog(long downloadId) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (installPromptDialog != null && installPromptDialog.isShowing()) return;

        installPromptDialog = new AlertDialog.Builder(activity)
                .setTitle("更新已就绪")
                .setMessage("新版本已下载完成，是否立即安装？")
                .setPositiveButton("立即安装", (dialog, which) -> installApk(downloadId))
                .setNegativeButton("稍后", (dialog, which) -> dismissedDownloadId = downloadId)
                .setOnCancelListener(dialog -> dismissedDownloadId = downloadId)
                .show();
    }

    private void dismissInstallPromptDialog() {
        if (installPromptDialog != null && installPromptDialog.isShowing()) {
            installPromptDialog.dismiss();
        }
        installPromptDialog = null;
    }

    public void unregisterDownloadReceiver() {
        if (downloadReceiver != null) {
            try {
                appContext.unregisterReceiver(downloadReceiver);
            } catch (IllegalArgumentException ignored) {
            }
        }
        downloadReceiver = null;
        activeDownloadId = -1;
    }

    public void destroy() {
        unregisterDownloadReceiver();
        dismissInstallPromptDialog();
    }

    private void installApk(long downloadId) {
        Uri uri = ((DownloadManager) appContext.getSystemService(Context.DOWNLOAD_SERVICE))
                .getUriForDownloadedFile(downloadId);
        if (uri != null) {
            if (!appContext.getPackageManager().canRequestPackageInstalls()) {
                if (installPermissionRequested) {
                    Toast.makeText(appContext, "请在系统设置中允许安装应用", Toast.LENGTH_LONG).show();
                    return;
                }
                installPermissionRequested = true;
                try {
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + appContext.getPackageName())));
                } catch (RuntimeException e) {
                    Toast.makeText(appContext, "请在系统设置中允许安装应用", Toast.LENGTH_LONG).show();
                }
                return;
            }
            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(uri, "application/vnd.android.package-archive");
            installIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                activity.startActivity(installIntent);
                SharedPrefsHelper.saveUpdateDownload(appContext, -1, null);
                dismissedDownloadId = -1;
            } catch (RuntimeException e) {
                Toast.makeText(appContext, "无法打开安装程序", Toast.LENGTH_LONG).show();
            }
        } else {
            SharedPrefsHelper.saveUpdateDownload(appContext, -1, null);
            Toast.makeText(appContext, "找不到下载的安装包", Toast.LENGTH_LONG).show();
        }
    }
}
