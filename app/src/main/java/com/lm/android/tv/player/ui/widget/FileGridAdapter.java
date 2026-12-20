package com.lm.android.tv.player.ui.widget;

import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.lm.android.tv.player.R;
import com.lm.android.tv.player.data.model.FileModel;
import com.lm.android.tv.player.data.model.RecentWatchItem;
import com.lm.android.tv.player.util.Urls;

import java.util.ArrayList;
import java.util.List;

/**
 * 文件与最近观看宫格适配器（4列）
 */
public class FileGridAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int VIEW_TYPE_FILE = 0;
    public static final int VIEW_TYPE_RECENT_HEADER = 1;
    public static final int VIEW_TYPE_RECENT_ITEM = 2;
    public static final int VIEW_TYPE_RECENT_DIVIDER = 3;

    private final List<FileModel> items = new ArrayList<>();
    private final List<RecentWatchItem> recentItems = new ArrayList<>();
    private boolean showRecent;
    private OnItemClickListener onItemClickListener;
    private OnRecentItemClickListener onRecentItemClickListener;
    private OnTopRowUpListener onTopRowUpListener;
    private int topRowColumns = 4;
    private String currentPath = "/";

    public GridLayoutManager.SpanSizeLookup createSpanSizeLookup(int columns) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                int type = getItemViewType(position);
                return (type == VIEW_TYPE_RECENT_HEADER || type == VIEW_TYPE_RECENT_DIVIDER)
                        ? columns : 1;
            }
        };
    }

    public boolean hasRecentSection() {
        return showRecent && !recentItems.isEmpty();
    }

    private boolean hasDivider() {
        return hasRecentSection() && !items.isEmpty();
    }

    public int getFileStartOffset() {
        if (!hasRecentSection()) return 0;
        return 1 + recentItems.size() + (hasDivider() ? 1 : 0);
    }

    public int getFileIndexForAdapterPosition(int adapterPosition) {
        int offset = getFileStartOffset();
        int fileIndex = adapterPosition - offset;
        if (fileIndex >= 0 && fileIndex < items.size()) {
            return fileIndex;
        }
        return -1;
    }

    public int getAdapterPositionForFile(int fileIndex) {
        if (items.isEmpty()) return RecyclerView.NO_POSITION;
        int clamped = Math.max(0, Math.min(fileIndex, items.size() - 1));
        return getFileStartOffset() + clamped;
    }

    public int getFirstFocusableAdapterPosition() {
        if (hasRecentSection()) return 1;
        return items.isEmpty() ? RecyclerView.NO_POSITION : 0;
    }

    public boolean isTopRowAdapterPosition(int adapterPosition, int columns) {
        if (adapterPosition == RecyclerView.NO_POSITION || adapterPosition < 0 || adapterPosition >= getItemCount()) {
            return false;
        }
        if (hasRecentSection()) {
            return getItemViewType(adapterPosition) == VIEW_TYPE_RECENT_ITEM;
        }
        return getItemViewType(adapterPosition) == VIEW_TYPE_FILE && adapterPosition < columns;
    }

    @Override
    public int getItemViewType(int position) {
        if (hasRecentSection()) {
            if (position == 0) return VIEW_TYPE_RECENT_HEADER;
            int recentEnd = 1 + recentItems.size();
            if (position < recentEnd) return VIEW_TYPE_RECENT_ITEM;
            if (hasDivider() && position == recentEnd) return VIEW_TYPE_RECENT_DIVIDER;
        }
        return VIEW_TYPE_FILE;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_RECENT_HEADER) {
            return new SimpleViewHolder(inflater.inflate(R.layout.item_recent_header, parent, false));
        }
        if (viewType == VIEW_TYPE_RECENT_DIVIDER) {
            return new SimpleViewHolder(inflater.inflate(R.layout.item_recent_divider, parent, false));
        }
        return new CardViewHolder(inflater.inflate(R.layout.item_grid_file, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        int viewType = getItemViewType(position);
        if (viewType == VIEW_TYPE_RECENT_ITEM) {
            CardViewHolder card = (CardViewHolder) holder;
            RecentWatchItem recent = recentItems.get(position - 1);
            bindCardCover(card.cover, recent.dirPath, recent.cover, R.drawable.ic_video);
            card.title.setText(recent.name);
            bindTopRowNavigation(card.itemView, holder, position);
            card.itemView.setOnClickListener(v -> {
                int pos = holder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                int idx = pos - 1;
                if (idx >= 0 && idx < recentItems.size() && onRecentItemClickListener != null) {
                    onRecentItemClickListener.onRecentItemClick(recentItems.get(idx));
                }
            });
            return;
        }
        if (viewType != VIEW_TYPE_FILE) return;

        CardViewHolder card = (CardViewHolder) holder;
        int fileIndex = position - getFileStartOffset();
        FileModel item = items.get(fileIndex);
        int fallback = item.isDirectory() ? R.drawable.ic_folder
                : item.isVideo() ? R.drawable.ic_video : R.drawable.item_bg;
        bindCardCover(card.cover, currentPath, item.cover, fallback);
        card.title.setText(item.name);
        bindTopRowNavigation(card.itemView, holder, position);

        card.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            int idx = getFileIndexForAdapterPosition(pos);
            if (idx >= 0 && onItemClickListener != null) {
                onItemClickListener.onItemClick(idx, items.get(idx));
            }
        });
    }

    private void bindTopRowNavigation(View itemView, RecyclerView.ViewHolder holder, int position) {
        boolean isTopRowRoot = showRecent && isTopRowAdapterPosition(position, topRowColumns);
        if (isTopRowRoot && onTopRowUpListener != null) {
            itemView.setNextFocusUpId(R.id.btn_setting);
            itemView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION && isTopRowAdapterPosition(pos, topRowColumns)) {
                        return onTopRowUpListener.onTopRowUp(pos);
                    }
                }
                return false;
            });
        } else {
            itemView.setNextFocusUpId(View.NO_ID);
            itemView.setOnKeyListener(null);
        }
    }

    private static void bindCardCover(ImageView coverView, String basePath, String coverPath, int fallback) {
        if (coverPath == null || coverPath.trim().isEmpty()) {
            Glide.with(coverView.getContext()).clear(coverView);
            coverView.setImageResource(fallback);
        } else {
            Glide.with(coverView.getContext())
                    .load(Urls.buildEncodedFileUrl(basePath, coverPath))
                    .placeholder(fallback)
                    .error(fallback)
                    .centerCrop()
                    .into(coverView);
        }
    }

    @Override
    public int getItemCount() {
        return getFileStartOffset() + items.size();
    }

    public int getFileCount() {
        return items.size();
    }

    public int getRecentCount() {
        return hasRecentSection() ? recentItems.size() : 0;
    }

    public List<RecentWatchItem> getRecentItems() {
        return new ArrayList<>(recentItems);
    }

    public void setRecentItems(boolean showRecent, List<RecentWatchItem> newRecentItems) {
        this.showRecent = showRecent;
        recentItems.clear();
        if (showRecent && newRecentItems != null) {
            recentItems.addAll(newRecentItems);
        }
        notifyDataSetChanged();
    }

    public void setItems(List<FileModel> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void setCurrentPath(String path) {
        this.currentPath = path;
    }

    public FileModel getItem(int fileIndex) {
        if (fileIndex >= 0 && fileIndex < items.size()) {
            return items.get(fileIndex);
        }
        return null;
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.onItemClickListener = listener;
    }

    public void setOnRecentItemClickListener(OnRecentItemClickListener listener) {
        this.onRecentItemClickListener = listener;
    }

    public void setOnTopRowUpListener(int columns, OnTopRowUpListener listener) {
        this.topRowColumns = columns;
        this.onTopRowUpListener = listener;
    }

    public interface OnItemClickListener {
        void onItemClick(int position, FileModel item);
    }

    public interface OnRecentItemClickListener {
        void onRecentItemClick(RecentWatchItem item);
    }

    public interface OnTopRowUpListener {
        boolean onTopRowUp(int adapterPosition);
    }

    static class CardViewHolder extends RecyclerView.ViewHolder {
        ImageView cover;
        TextView title;

        CardViewHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.iv_cover);
            title = itemView.findViewById(R.id.tv_title);
        }
    }

    static class SimpleViewHolder extends RecyclerView.ViewHolder {
        SimpleViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }
}
