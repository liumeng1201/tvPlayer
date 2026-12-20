package com.lm.android.tv.player.ui.main;

import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.OneShotPreDrawListener;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.lm.android.tv.player.R;
import com.lm.android.tv.player.data.model.FileModel;
import com.lm.android.tv.player.data.model.RecentWatchItem;
import com.lm.android.tv.player.ui.image.ImageFragment;
import com.lm.android.tv.player.ui.player.PlayerFragment;
import com.lm.android.tv.player.ui.player.PlaybackQueueViewModel;
import com.lm.android.tv.player.ui.setting.SettingFragment;
import com.lm.android.tv.player.ui.widget.FileGridAdapter;
import com.lm.android.tv.player.ui.widget.GridItemDecoration;
import com.lm.android.tv.player.util.ParentalControlManager;
import com.lm.android.tv.player.util.SharedPrefsHelper;

import java.util.Collections;
import java.util.List;

public class MainFragment extends Fragment {
    private static final int GRID_COLUMNS = 4;
    private static final int GRID_SPACING_DP = 12;
    private static final String FOCUSED_ITEM = "focused_grid_item";

    private MainViewModel viewModel;
    private FileGridAdapter adapter;
    private RecyclerView recyclerView;
    private TextView tvTitle;
    private TextView tvError;
    private Button btnSetting;
    private Button retry;
    private OneShotPreDrawListener focusRestorer;
    private int focusGeneration;
    private int restoredFocus = RecyclerView.NO_POSITION;
    private int lastTopRowFocusAdapterPos = RecyclerView.NO_POSITION;
    private boolean openingPage;
    private final ViewTreeObserver.OnGlobalFocusChangeListener focusListener = (oldFocus, newFocus) -> {
        if (!isResumed() || focusRestorer != null || openingPage) return;
        saveFocusedItem();
        ensureRecentHeaderVisible();
    };

    private void ensureRecentHeaderVisible() {
        if (recyclerView == null || adapter == null || !adapter.hasRecentSection()) return;
        int adapterPos = getFocusedAdapterPosition();
        if (adapterPos == RecyclerView.NO_POSITION
                || adapter.getItemViewType(adapterPos) != FileGridAdapter.VIEW_TYPE_RECENT_ITEM) {
            return;
        }
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm instanceof GridLayoutManager
                && ((GridLayoutManager) lm).findFirstCompletelyVisibleItemPosition() > 0) {
            recyclerView.post(() -> {
                if (recyclerView != null && adapter != null && adapter.hasRecentSection()) {
                    recyclerView.scrollToPosition(0);
                }
            });
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_main, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        if (savedInstanceState != null) {
            restoredFocus = savedInstanceState.getInt(FOCUSED_ITEM, RecyclerView.NO_POSITION);
        }
        tvTitle = view.findViewById(R.id.tv_title);
        tvError = view.findViewById(R.id.tv_error);
        btnSetting = view.findViewById(R.id.btn_setting);
        retry = view.findViewById(R.id.btn_retry_directory);
        recyclerView = view.findViewById(R.id.rv_grid);

        adapter = new FileGridAdapter();
        adapter.setOnItemClickListener(this::onItemClicked);
        adapter.setOnRecentItemClickListener(this::onRecentItemClicked);
        adapter.setOnTopRowUpListener(GRID_COLUMNS, adapterPos -> {
            if (btnSetting != null && btnSetting.getVisibility() == View.VISIBLE) {
                lastTopRowFocusAdapterPos = adapterPos;
                btnSetting.requestFocus();
                return true;
            }
            return false;
        });
        GridLayoutManager layoutManager = new GridLayoutManager(getContext(), GRID_COLUMNS);
        layoutManager.setSpanSizeLookup(adapter.createSpanSizeLookup(GRID_COLUMNS));
        recyclerView.setLayoutManager(layoutManager);
        int spacing = (int) (GRID_SPACING_DP * getResources().getDisplayMetrics().density);
        recyclerView.addItemDecoration(new GridItemDecoration(spacing));
        recyclerView.setHasFixedSize(true);
        recyclerView.setAdapter(adapter);
        recyclerView.getViewTreeObserver().addOnGlobalFocusChangeListener(focusListener);

        btnSetting.setOnClickListener(v -> openPage(new SettingFragment()));
        btnSetting.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    && adapter != null) {
                int target = lastTopRowFocusAdapterPos;
                if (target == RecyclerView.NO_POSITION
                        || !adapter.isTopRowAdapterPosition(target, GRID_COLUMNS)) {
                    target = adapter.getFirstFocusableAdapterPosition();
                }
                if (target != RecyclerView.NO_POSITION) {
                    restoreFocus(target);
                    return true;
                }
            }
            return false;
        });
        retry.setOnClickListener(v -> viewModel.reloadCurrent());
        viewModel.getDirectory().observe(getViewLifecycleOwner(), this::render);
        viewModel.ensureLoaded();
    }

    @Override
    public void onResume() {
        super.onResume();
        openingPage = false;
        refreshRootRecentWatches();
    }

    private void refreshRootRecentWatches() {
        if (adapter == null || viewModel == null || !viewModel.isRoot()) return;
        MainViewModel.DirectoryState state = viewModel.getDirectory().getValue();
        if (state == null || state.files == null || state.error != null) return;
        List<RecentWatchItem> latest = SharedPrefsHelper.getRecentWatches(requireContext());
        if (!latest.equals(adapter.getRecentItems())) {
            adapter.setRecentItems(true, latest);
            if (recyclerView != null && recyclerView.findFocus() == null) {
                int target = adapter.getAdapterPositionForFile(viewModel.getFocusPosition());
                if (target == RecyclerView.NO_POSITION) {
                    target = adapter.getFirstFocusableAdapterPosition();
                }
                if (target != RecyclerView.NO_POSITION) {
                    restoreFocus(target);
                }
            }
        }
    }

    private void render(MainViewModel.DirectoryState state) {
        cancelFocusRestore();
        tvTitle.setText(state.title);
        boolean isRoot = "/".equals(state.path);
        btnSetting.setVisibility(isRoot ? View.VISIBLE : View.GONE);
        List<RecentWatchItem> recentWatches = isRoot
                ? SharedPrefsHelper.getRecentWatches(requireContext())
                : Collections.emptyList();
        adapter.setCurrentPath(state.path);
        adapter.setRecentItems(isRoot, recentWatches);
        adapter.setItems(state.files);
        retry.setVisibility(state.error == null ? View.GONE : View.VISIBLE);
        if (state.error != null) {
            viewModel.clearPendingPlay();
            showStatus(state.error);
            retry.requestFocus();
        } else if (state.files == null) {
            showStatus(getString(R.string.directory_loading));
        } else if (state.files.isEmpty()) {
            viewModel.clearPendingPlay();
            if (adapter.hasRecentSection()) {
                tvError.setVisibility(View.GONE);
                restoreFocus(adapter.getFirstFocusableAdapterPosition());
            } else {
                showStatus(getString(R.string.directory_empty));
            }
        } else {
            tvError.setVisibility(View.GONE);
            String pendingUrl = viewModel.consumePendingPlayUrl(state.path);
            if (pendingUrl != null) {
                int targetFileIndex = findVideoIndex(state.files, pendingUrl);
                if (targetFileIndex >= 0) {
                    viewModel.saveFocusPosition(targetFileIndex);
                    restoredFocus = RecyclerView.NO_POSITION;
                    restoreFocus(adapter.getAdapterPositionForFile(targetFileIndex));
                    openPlayer(targetFileIndex);
                    return;
                }
                Toast.makeText(getContext(), R.string.recent_video_not_found, Toast.LENGTH_SHORT).show();
            }
            int targetAdapterPos = resolveRestoreAdapterPosition(state.files.size());
            restoredFocus = RecyclerView.NO_POSITION;
            if (targetAdapterPos != RecyclerView.NO_POSITION) {
                restoreFocus(targetAdapterPos);
            }
        }
    }

    private int findVideoIndex(List<FileModel> files, String videoUrl) {
        for (int i = 0; i < files.size(); i++) {
            FileModel file = files.get(i);
            if (file.isVideo() && videoUrl.equals(file.url)) {
                return i;
            }
        }
        return -1;
    }

    private int resolveRestoreAdapterPosition(int fileCount) {
        if (restoredFocus != RecyclerView.NO_POSITION) {
            int type = adapter.getItemViewType(Math.min(restoredFocus, Math.max(0, adapter.getItemCount() - 1)));
            if (type == FileGridAdapter.VIEW_TYPE_RECENT_ITEM || type == FileGridAdapter.VIEW_TYPE_FILE) {
                return Math.min(restoredFocus, adapter.getItemCount() - 1);
            }
        }
        int filePos = Math.min(viewModel.getFocusPosition(), Math.max(0, fileCount - 1));
        if (!viewModel.hasSavedFocusPosition() && adapter.hasRecentSection()) {
            return adapter.getFirstFocusableAdapterPosition();
        }
        int adapterPos = adapter.getAdapterPositionForFile(filePos);
        return adapterPos != RecyclerView.NO_POSITION ? adapterPos : adapter.getFirstFocusableAdapterPosition();
    }

    private void showStatus(String status) {
        tvError.setText(status);
        tvError.setVisibility(View.VISIBLE);
    }

    private void restoreFocus(int position) {
        RecyclerView grid = recyclerView;
        int generation = focusGeneration;
        int target = Math.max(0, position);
        if (recyclerView != null && adapter != null && adapter.hasRecentSection()
                && adapter.getItemViewType(target) == FileGridAdapter.VIEW_TYPE_RECENT_ITEM) {
            grid.scrollToPosition(0);
        } else {
            grid.scrollToPosition(target);
        }
        focusRestorer = OneShotPreDrawListener.add(grid, () -> grid.post(() -> {
            if (generation != focusGeneration) return;
            focusRestorer = null;
            RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(target);
            if (holder != null) holder.itemView.requestFocus();
        }));
    }

    private void cancelFocusRestore() {
        focusGeneration++;
        if (focusRestorer != null) {
            focusRestorer.removeListener();
            focusRestorer = null;
        }
    }

    private void onRecentItemClicked(RecentWatchItem recent) {
        if (openingPage || recent == null) return;
        if (ParentalControlManager.isInCooldown(requireContext())) {
            String remaining = ParentalControlManager.getCooldownRemainingText(requireContext());
            Toast.makeText(getContext(), "休息时间还没结束，请" + remaining + "之后再回来~", Toast.LENGTH_LONG).show();
            return;
        }
        restoredFocus = RecyclerView.NO_POSITION;
        String targetDir = SharedPrefsHelper.normalizeDirPath(recent.dirPath);
        MainViewModel.DirectoryState current = viewModel.getDirectory().getValue();
        if (current != null && current.files != null
                && targetDir.equals(SharedPrefsHelper.normalizeDirPath(current.path))) {
            int targetFileIndex = findVideoIndex(current.files, recent.url);
            if (targetFileIndex >= 0) {
                viewModel.saveFocusPosition(targetFileIndex);
                openPlayer(targetFileIndex);
                return;
            }
        }
        viewModel.openRecentVideo(targetDir, recent.url);
    }

    private void onItemClicked(int position, FileModel item) {
        if (openingPage || adapter.getItem(position) != item) return;
        viewModel.saveFocusPosition(position);
        if (item.isDirectory()) {
            restoredFocus = RecyclerView.NO_POSITION;
            viewModel.navigateTo(item.name);
        } else if (item.isVideo()) {
            openPlayer(position);
        } else if (item.isImage()) {
            Bundle args = new Bundle();
            args.putString(ImageFragment.ARG_PATH, viewModel.getCurrentPath());
            args.putString(ImageFragment.ARG_URL, item.url);
            args.putString(ImageFragment.ARG_NAME, item.name);
            ImageFragment image = new ImageFragment();
            image.setArguments(args);
            openPage(image);
        }
    }

    private void openPlayer(int position) {
        if (ParentalControlManager.isInCooldown(requireContext())) {
            String remaining = ParentalControlManager.getCooldownRemainingText(requireContext());
            Toast.makeText(getContext(), "休息时间还没结束，请" + remaining + "之后再回来~", Toast.LENGTH_LONG).show();
            return;
        }
        PlaybackQueueViewModel queue = new ViewModelProvider(requireActivity())
                .get(PlaybackQueueViewModel.class);
        queue.setFiles(viewModel.getDirectory().getValue().files);
        int videoIndex = queue.getGridPositions().indexOf(position);
        if (videoIndex < 0) return;

        Bundle args = new Bundle();
        args.putString(PlayerFragment.ARG_PATH, viewModel.getCurrentPath());
        args.putInt(PlayerFragment.ARG_INDEX, videoIndex);
        PlayerFragment player = new PlayerFragment();
        player.setArguments(args);
        openPage(player);
    }

    private void openPage(Fragment page) {
        if (openingPage || getParentFragmentManager().isStateSaved()) return;
        openingPage = true;
        getParentFragmentManager().beginTransaction()
                .replace(R.id.fragment_container, page)
                .addToBackStack(null)
                .commit();
    }

    private int getFocusedAdapterPosition() {
        if (recyclerView == null) return RecyclerView.NO_POSITION;
        View focused = recyclerView.getFocusedChild();
        return focused == null ? RecyclerView.NO_POSITION : recyclerView.getChildAdapterPosition(focused);
    }

    private void saveFocusedItem() {
        int adapterPos = getFocusedAdapterPosition();
        if (adapterPos == RecyclerView.NO_POSITION || adapter == null) return;
        int fileIndex = adapter.getFileIndexForAdapterPosition(adapterPos);
        if (fileIndex >= 0) {
            viewModel.saveFocusPosition(fileIndex);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        int focusedPosition = getFocusedAdapterPosition();
        if (!openingPage && focusedPosition != RecyclerView.NO_POSITION) {
            outState.putInt(FOCUSED_ITEM, focusedPosition);
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onPause() {
        if (!openingPage) saveFocusedItem();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        cancelFocusRestore();
        recyclerView.getViewTreeObserver().removeOnGlobalFocusChangeListener(focusListener);
        recyclerView.setAdapter(null);
        recyclerView = null;
        adapter = null;
        tvTitle = null;
        tvError = null;
        btnSetting = null;
        retry = null;
        super.onDestroyView();
    }

    public boolean onBackPressed() {
        saveFocusedItem();
        restoredFocus = RecyclerView.NO_POSITION;
        return viewModel.navigateUp();
    }
}
