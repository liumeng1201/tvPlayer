package com.lm.android.tv.player.ui.setting;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.PackageInfoCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.lm.android.tv.player.MainActivity;
import com.lm.android.tv.player.R;
import com.lm.android.tv.player.data.model.UpdateModel;
import com.lm.android.tv.player.data.repository.UpdateRepository;
import com.lm.android.tv.player.util.SharedPrefsHelper;

/**
 * 设置页面
 */
public class SettingFragment extends Fragment {

    private SettingViewModel viewModel;
    private SettingsAdapter adapter;
    private View progressContainer;
    private TextView tvProgressStatus;
    private TextView tvProgressSize;
    private ProgressBar pbProgress;
    private AlertDialog checkingDialog;
    private AlertDialog resultDialog;
    private boolean hasActiveDownload;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_setting, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        viewModel = new ViewModelProvider(this).get(SettingViewModel.class);

        RecyclerView recyclerView = view.findViewById(R.id.rv_settings);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerView.setItemAnimator(null);

        adapter = new SettingsAdapter();
        adapter.setOnItemClickListener(this::onSettingClicked);
        recyclerView.setAdapter(adapter);

        viewModel.getSettings().observe(getViewLifecycleOwner(), settings ->
                adapter.setItems(settings));

        viewModel.getUpdateInfo().observe(getViewLifecycleOwner(), update -> {
            if (update != null) {
                dismissCheckingDialog();
                showUpdateDialog(update);
                viewModel.getUpdateInfo().setValue(null);
            }
        });

        viewModel.getToast().observe(getViewLifecycleOwner(), msg -> {
            if (msg != null) {
                dismissCheckingDialog();
                showCheckResultDialog(msg);
                viewModel.getToast().setValue(null);
            }
        });

        viewModel.getChecking().observe(getViewLifecycleOwner(), checking -> {
            boolean isChecking = Boolean.TRUE.equals(checking);
            if (isChecking) {
                showCheckingDialog();
                if (!hasActiveDownload) {
                    viewModel.setUpdateStatusText(getString(R.string.update_checking_short));
                }
            } else {
                dismissCheckingDialog();
                if (!hasActiveDownload) {
                    viewModel.setUpdateStatusText(null);
                }
            }
        });
        progressContainer = view.findViewById(R.id.update_progress_container);
        tvProgressStatus = view.findViewById(R.id.tv_update_progress_status);
        tvProgressSize = view.findViewById(R.id.tv_update_progress_size);
        pbProgress = view.findViewById(R.id.pb_update_progress);

        UpdateDownloadManager manager = getUpdateManager();
        if (manager != null) {
            manager.restorePendingDownload();
            manager.setProgressListener(this::renderDownloadProgress);
        }
    }

    private void renderDownloadProgress(@Nullable UpdateDownloadManager.DownloadProgress progress) {
        if (!isAdded() || progressContainer == null || viewModel == null) return;
        if (progress == null || progress.status == DownloadManager.STATUS_FAILED) {
            hasActiveDownload = false;
            progressContainer.setVisibility(View.GONE);
            if (!Boolean.TRUE.equals(viewModel.getChecking().getValue())) {
                viewModel.setUpdateStatusText(null);
            }
            return;
        }
        hasActiveDownload = true;
        progressContainer.setVisibility(View.VISIBLE);
        if (progress.status == DownloadManager.STATUS_SUCCESSFUL) {
            tvProgressStatus.setText("下载完成，等待安装");
            tvProgressSize.setText(progress.totalBytes > 0
                    ? UpdateDownloadManager.formatBytes(progress.totalBytes) : "100%");
            pbProgress.setIndeterminate(false);
            pbProgress.setProgress(100);
            viewModel.setUpdateStatusText("下载完成，点击安装");
            return;
        }
        if (progress.status == DownloadManager.STATUS_PENDING) {
            tvProgressStatus.setText("等待下载...");
            tvProgressSize.setText("");
            pbProgress.setIndeterminate(true);
            viewModel.setUpdateStatusText("等待下载...");
            return;
        }
        if (progress.status == DownloadManager.STATUS_PAUSED) {
            tvProgressStatus.setText("下载已暂停，等待恢复...");
            tvProgressSize.setText(progress.percent >= 0 ? progress.percent + "%" : "");
            pbProgress.setIndeterminate(progress.percent < 0);
            if (progress.percent >= 0) pbProgress.setProgress(progress.percent);
            viewModel.setUpdateStatusText("下载已暂停");
            return;
        }
        if (progress.percent >= 0) {
            tvProgressStatus.setText("正在下载更新 " + progress.percent + "%");
            tvProgressSize.setText(UpdateDownloadManager.formatBytes(progress.bytesDownloaded)
                    + " / " + UpdateDownloadManager.formatBytes(progress.totalBytes));
            pbProgress.setIndeterminate(false);
            pbProgress.setProgress(progress.percent);
            viewModel.setUpdateStatusText("下载中 " + progress.percent + "%");
        } else {
            tvProgressStatus.setText("正在下载更新...");
            tvProgressSize.setText(UpdateDownloadManager.formatBytes(progress.bytesDownloaded));
            pbProgress.setIndeterminate(true);
            viewModel.setUpdateStatusText("下载中...");
        }
    }

    private void showCheckingDialog() {
        if (!isAdded() || getContext() == null) return;
        if (checkingDialog != null && checkingDialog.isShowing()) return;
        dismissResultDialog();
        View content = LayoutInflater.from(getContext()).inflate(R.layout.dialog_checking_update, null);
        checkingDialog = new AlertDialog.Builder(getContext())
                .setTitle("检查更新")
                .setView(content)
                .setCancelable(true)
                .show();
    }

    private void dismissCheckingDialog() {
        if (checkingDialog != null && checkingDialog.isShowing()) {
            checkingDialog.dismiss();
        }
        checkingDialog = null;
    }

    private void showCheckResultDialog(String message) {
        if (!isAdded() || getContext() == null) return;
        dismissResultDialog();
        resultDialog = new AlertDialog.Builder(getContext())
                .setTitle("检查更新")
                .setMessage(message)
                .setPositiveButton("确定", null)
                .show();
    }

    private void dismissResultDialog() {
        if (resultDialog != null && resultDialog.isShowing()) {
            resultDialog.dismiss();
        }
        resultDialog = null;
    }

    @Override
    public void onDestroyView() {
        dismissCheckingDialog();
        dismissResultDialog();
        UpdateDownloadManager manager = getUpdateManager();
        if (manager != null) {
            manager.setProgressListener(null);
        }
        progressContainer = null;
        tvProgressStatus = null;
        tvProgressSize = null;
        pbProgress = null;
        super.onDestroyView();
    }

    @Nullable
    private UpdateDownloadManager getUpdateManager() {
        if (getActivity() instanceof MainActivity) {
            return ((MainActivity) getActivity()).getUpdateDownloadManager();
        }
        return null;
    }

    private void onSettingClicked(int position) {
        switch (position) {
            case 0:
                showPlayModeDialog();
                break;
            case 1:
                if (SharedPrefsHelper.getLong(requireContext(),
                        SharedPrefsHelper.KEY_UPDATE_DOWNLOAD_ID, -1) >= 0) {
                    showPendingUpdateDialog();
                } else {
                    viewModel.checkUpdate();
                }
                break;
        }
    }

    private void showPlayModeDialog() {
        new AlertDialog.Builder(getContext())
                .setTitle("请选择")
                .setItems(new String[]{"列表循环", "单集循环"},
                        (dialog, which) -> viewModel.setPlayMode(which))
                .create()
                .show();
    }

    private void showUpdateDialog(UpdateModel update) {
        long installedVersion = getVersionCode();
        if (update.versionCode <= installedVersion) {
            showCheckResultDialog("当前已是最新版本（" + getVersionName() + " / " + installedVersion + "）");
            return;
        }

        dismissResultDialog();
        resultDialog = new AlertDialog.Builder(getContext())
                .setTitle("检查更新")
                .setMessage("当前版本：" + getVersionName() + "（" + installedVersion + "）"
                        + "\n检测到新版本：" + update.versionName + "（" + update.versionCode + "）\n是否升级？")
                .setPositiveButton("升级", (dialog, which) ->
                        downloadApk(UpdateRepository.proxyUrl(update.downloadUrl), update.downloadUrl))
                .setNegativeButton("暂不升级", null)
                .show();
    }

    private void downloadApk(String url) {
        downloadApk(url, null);
    }

    private void downloadApk(String url, @Nullable String fallbackUrl) {
        UpdateDownloadManager manager = getUpdateManager();
        if (manager != null) {
            manager.downloadApk(url, fallbackUrl);
        }
    }

    private AlertDialog showPendingUpdateDialog() {
        UpdateDownloadManager manager = getUpdateManager();
        return manager != null ? manager.showPendingUpdateDialog() : null;
    }

    private long getVersionCode() {
        try {
            return PackageInfoCompat.getLongVersionCode(requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0));
        } catch (Exception e) {
            return 0;
        }
    }

    private String getVersionName() {
        try {
            return requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

    // ----- 设置项适配器 -----

    private static class SettingsAdapter extends RecyclerView.Adapter<SettingsAdapter.ViewHolder> {

        private String[] items = new String[0];
        private OnItemClickListener listener;

        void setItems(String[] newItems) {
            String[] oldItems = this.items;
            this.items = newItems == null ? new String[0] : newItems;
            if (oldItems.length == this.items.length) {
                for (int i = 0; i < this.items.length; i++) {
                    if (!java.util.Objects.equals(oldItems[i], this.items[i])) {
                        notifyItemChanged(i);
                    }
                }
            } else {
                notifyDataSetChanged();
            }
        }

        void setOnItemClickListener(OnItemClickListener listener) {
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_setting, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            holder.textView.setText(items[position]);
            holder.textView.setOnClickListener(v -> {
                if (listener != null) listener.onItemClick(position);
            });
        }

        @Override
        public int getItemCount() {
            return items.length;
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView textView;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                textView = itemView.findViewById(R.id.tv_setting_item);
            }
        }

        interface OnItemClickListener {
            void onItemClick(int position);
        }
    }
}
