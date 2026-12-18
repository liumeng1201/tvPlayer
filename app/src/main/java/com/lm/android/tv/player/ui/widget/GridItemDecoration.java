package com.lm.android.tv.player.ui.widget;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * 宫格间距装饰
 */
public class GridItemDecoration extends RecyclerView.ItemDecoration {

    private final int spacing;

    public GridItemDecoration(int spacingDp) {
        this.spacing = spacingDp;
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                               @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        RecyclerView.ViewHolder holder = parent.getChildViewHolder(view);
        int viewType = holder != null ? holder.getItemViewType() : FileGridAdapter.VIEW_TYPE_FILE;
        if (viewType == FileGridAdapter.VIEW_TYPE_RECENT_HEADER) {
            outRect.set(spacing, spacing / 3, spacing, 0);
        } else if (viewType == FileGridAdapter.VIEW_TYPE_RECENT_DIVIDER) {
            outRect.set(spacing, 0, spacing, 0);
        } else {
            outRect.set(spacing, spacing, spacing, spacing);
        }
    }
}
