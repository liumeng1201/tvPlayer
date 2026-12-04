package com.lm.android.tv.player.ui.setting;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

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

        adapter = new SettingsAdapter();
        adapter.setOnItemClickListener(this::onSettingClicked);
        recyclerView.setAdapter(adapter);

        viewModel.getSettings().observe(getViewLifecycleOwner(), settings ->
                adapter.setItems(settings));

        viewModel.getUpdateInfo().observe(getViewLifecycleOwner(), update -> {
            if (update != null) {
                showUpdateDialog(update);
                viewModel.getUpdateInfo().setValue(null);
            }
        });

        viewModel.getToast().observe(getViewLifecycleOwner(), msg -> {
            if (msg != null) {
                Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
            }
        });
        if (getUpdateManager() != null) {
            getUpdateManager().restorePendingDownload();
        }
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
            Toast.makeText(getContext(), "已是最新版本", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(getContext())
                .setTitle("检查更新")
                .setMessage("当前版本：" + getVersionName() + "（" + installedVersion + "）"
                        + "\n检测到新版本：" + update.versionName + "（" + update.versionCode + "）\n是否升级？")
                .setPositiveButton("升级", (dialog, which) ->
                        downloadApk(UpdateRepository.proxyUrl(update.downloadUrl), update.downloadUrl))
                .create()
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

        void setItems(String[] items) {
            this.items = items;
            notifyDataSetChanged();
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
