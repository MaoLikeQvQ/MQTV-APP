package com.fongmi.android.tv.ui.adapter;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.Target;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterSearchGroupBinding;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.utils.ImgUtil;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

public class GroupedSearchAdapter extends RecyclerView.Adapter<GroupedSearchAdapter.Holder> {

    private final Consumer<TitleGroups.Group<Vod>> listener;
    private boolean landscape;
    private boolean loading;
    private List<TitleGroups.Group<Vod>> groups = Collections.emptyList();
    private RecyclerView recyclerView;
    private final Set<String> loadedImageUrls = new HashSet<>();
    private final Set<String> prefetchedImageUrls = new HashSet<>();
    private int nextPrefetchPosition;
    private long prefetchToken;
    private Target<Drawable> prefetchTarget;
    private String prefetchUrl = "";
    private boolean prefetching;
    private final RecyclerView.OnScrollListener imageScrollListener = new RecyclerView.OnScrollListener() {
        @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
            loadVisibleImages();
        }
    };

    public GroupedSearchAdapter(Consumer<TitleGroups.Group<Vod>> listener) {
        this.listener = listener;
    }

    public void setGroups(List<TitleGroups.Group<Vod>> groups) {
        List<TitleGroups.Group<Vod>> previous = this.groups;
        DiffUtil.DiffResult changes = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return previous.size(); }
            @Override public int getNewListSize() { return groups.size(); }
            @Override public boolean areItemsTheSame(int oldPosition, int newPosition) {
                return previous.get(oldPosition).key().equals(groups.get(newPosition).key());
            }
            @Override public boolean areContentsTheSame(int oldPosition, int newPosition) {
                TitleGroups.Group<Vod> oldGroup = previous.get(oldPosition);
                TitleGroups.Group<Vod> newGroup = groups.get(newPosition);
                Vod oldCover = oldGroup.sources().get(0);
                Vod newCover = newGroup.sources().get(0);
                // Additional sources only change the click destination, not the displayed card.
                return Objects.equals(oldGroup.title(), newGroup.title())
                        && Objects.equals(oldCover.getName(), newCover.getName())
                        && Objects.equals(oldCover.getPic(), newCover.getPic())
                        && Objects.equals(oldCover.getRemarks(), newCover.getRemarks());
            }
        });
        if (groups.isEmpty()) {
            cancelPrefetch();
            loadedImageUrls.clear();
            prefetchedImageUrls.clear();
            nextPrefetchPosition = 0;
        }
        this.groups = groups;
        changes.dispatchUpdatesTo(this);
        scheduleVisibleImages();
    }

    public void setLoading(boolean loading) {
        if (this.loading == loading) return;
        this.loading = loading;
        if (!groups.isEmpty()) {
            if (loading) notifyItemInserted(groups.size());
            else notifyItemRemoved(groups.size());
        }
    }

    public boolean isLoadingRow(int position) {
        return loading && !groups.isEmpty() && position == groups.size();
    }

    public void setLandscape(boolean landscape) {
        if (this.landscape == landscape) return;
        this.landscape = landscape;
        notifyDataSetChanged();
        scheduleVisibleImages();
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.recyclerView = recyclerView;
        recyclerView.addOnScrollListener(imageScrollListener);
        scheduleVisibleImages();
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        recyclerView.removeOnScrollListener(imageScrollListener);
        cancelPrefetch();
        this.recyclerView = null;
        super.onDetachedFromRecyclerView(recyclerView);
    }

    private void scheduleVisibleImages() {
        if (recyclerView != null) recyclerView.post(this::loadVisibleImages);
    }

    private void loadVisibleImages() {
        RecyclerView view = recyclerView;
        if (view == null || view.getWidth() == 0 || view.getHeight() == 0
                || view.isLayoutRequested() || view.getChildCount() == 0) return;
        Rect visible = new Rect();
        boolean visibleWork = false;
        for (int i = 0; i < view.getChildCount(); i++) {
            View child = view.getChildAt(i);
            if (!child.getLocalVisibleRect(visible) || visible.isEmpty()) continue;
            RecyclerView.ViewHolder childHolder = view.getChildViewHolder(child);
            if (!(childHolder instanceof Holder holder) || holder.binding == null || holder.imageUrl.isEmpty()) continue;
            if (holder.imageRequested || (!holder.imageLoaded && SystemClock.elapsedRealtime() >= holder.retryAfter)
                    || Objects.equals(prefetchUrl, holder.imageUrl)) {
                visibleWork = true;
                break;
            }
        }
        if (visibleWork) cancelPrefetch();
        for (int i = 0; i < view.getChildCount(); i++) {
            View child = view.getChildAt(i);
            if (!child.getLocalVisibleRect(visible) || visible.isEmpty()) continue;
            RecyclerView.ViewHolder childHolder = view.getChildViewHolder(child);
            if (childHolder instanceof Holder holder) loadImage(holder);
        }
        if (!hasVisibleImageRequests(view)) prefetchNextImage(view);
    }

    private void loadImage(Holder holder) {
        if (holder.binding == null || holder.imageLoaded || holder.imageRequested
                || holder.imageUrl.isEmpty() || SystemClock.elapsedRealtime() < holder.retryAfter) return;
        String url = holder.imageUrl;
        holder.imageRequested = true;
        ImgUtil.loadSearchPoster(url, holder.binding.image,
                () -> {
                    if (!Objects.equals(holder.imageUrl, url)) return;
                    holder.imageRequested = false;
                    holder.imageLoaded = true;
                    holder.retryAfter = 0;
                    loadedImageUrls.add(url);
                    scheduleVisibleImages();
                },
                () -> {
                    if (!Objects.equals(holder.imageUrl, url)) return;
                    holder.imageRequested = false;
                    holder.retryAfter = SystemClock.elapsedRealtime() + 3000;
                    scheduleVisibleImages();
                });
    }

    private boolean hasVisibleImageRequests(RecyclerView view) {
        Rect visible = new Rect();
        for (int i = 0; i < view.getChildCount(); i++) {
            View child = view.getChildAt(i);
            if (!child.getLocalVisibleRect(visible) || visible.isEmpty()) continue;
            RecyclerView.ViewHolder childHolder = view.getChildViewHolder(child);
            if (childHolder instanceof Holder holder && holder.binding != null && holder.imageRequested) return true;
        }
        return false;
    }

    private void prefetchNextImage(RecyclerView view) {
        if (prefetching || hasVisibleImageRequests(view)) return;
        while (nextPrefetchPosition < groups.size()) {
            int position = nextPrefetchPosition;
            TitleGroups.Group<Vod> group = groups.get(position);
            Vod first = group.sources().get(0);
            String url = first.getPic();
            if (url == null) url = "";
            if (url.isEmpty() || loadedImageUrls.contains(url) || prefetchedImageUrls.contains(url)
                    || isPositionVisible(view, position)) {
                nextPrefetchPosition++;
                continue;
            }
            startPrefetch(view, position, url);
            return;
        }
    }

    private boolean isPositionVisible(RecyclerView view, int position) {
        Rect visible = new Rect();
        for (int i = 0; i < view.getChildCount(); i++) {
            View child = view.getChildAt(i);
            if (view.getChildAdapterPosition(child) != position) continue;
            return child.getLocalVisibleRect(visible) && !visible.isEmpty();
        }
        return false;
    }

    private void startPrefetch(RecyclerView view, int position, String url) {
        long token = ++prefetchToken;
        prefetching = true;
        prefetchUrl = url;
        prefetchTarget = null;
        Target<Drawable> target = ImgUtil.prefetchSearchPoster(url, view,
                () -> view.post(() -> finishPrefetch(token, position, url, true)),
                () -> view.post(() -> finishPrefetch(token, position, url, false)));
        if (prefetching && token == prefetchToken) prefetchTarget = target;
    }

    private void finishPrefetch(long token, int position, String url, boolean loaded) {
        if (!prefetching || token != prefetchToken) return;
        Target<Drawable> target = prefetchTarget;
        prefetchTarget = null;
        prefetching = false;
        prefetchUrl = "";
        prefetchedImageUrls.add(url);
        if (loaded) loadedImageUrls.add(url);
        nextPrefetchPosition = Math.max(nextPrefetchPosition, position + 1);
        if (target != null && recyclerView != null) Glide.with(recyclerView).clear(target);
        scheduleVisibleImages();
    }

    private void cancelPrefetch() {
        if (!prefetching) return;
        Target<Drawable> target = prefetchTarget;
        prefetchToken++;
        prefetchTarget = null;
        prefetching = false;
        prefetchUrl = "";
        if (target != null && recyclerView != null) Glide.with(recyclerView).clear(target);
    }

    @Override
    public int getItemViewType(int position) {
        return isLoadingRow(position) ? 2 : landscape ? 1 : 0;
    }

    @Override
    public int getItemCount() {
        return groups.size() + (loading && !groups.isEmpty() ? 1 : 0);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == 2) return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.adapter_search_loading, parent, false));
        return new Holder(AdapterSearchGroupBinding.bind(LayoutInflater.from(parent.getContext()).inflate(
                viewType == 1 ? R.layout.adapter_search_group_land : R.layout.adapter_search_group, parent, false)));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        if (isLoadingRow(position)) return;
        TitleGroups.Group<Vod> group = groups.get(position);
        Vod first = group.sources().get(0);
        String imageUrl = first.getPic();
        if (imageUrl == null) imageUrl = "";
        if (!Objects.equals(holder.imageUrl, imageUrl)) {
            Glide.with(holder.binding.image).clear(holder.binding.image);
            holder.imageUrl = imageUrl;
            holder.imageLoaded = false;
            holder.imageRequested = false;
            holder.retryAfter = 0;
        }
        if (!holder.imageLoaded && !holder.imageRequested) holder.binding.image.setImageDrawable(null);
        holder.binding.name.setText(group.title());
        holder.binding.site.setVisibility(View.GONE);
        holder.binding.remark.setText(first.getRemarks());
        holder.binding.remark.setVisibility(first.getRemarkVisible());
        holder.binding.getRoot().setOnClickListener(v -> {
            int current = holder.getBindingAdapterPosition();
            if (current != RecyclerView.NO_POSITION && current < groups.size()) listener.accept(groups.get(current));
        });
        scheduleVisibleImages();
    }

    @Override
    public void onViewAttachedToWindow(@NonNull Holder holder) {
        super.onViewAttachedToWindow(holder);
        scheduleVisibleImages();
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull Holder holder) {
        super.onViewDetachedFromWindow(holder);
        if (holder.binding != null && !holder.imageLoaded && holder.imageRequested) {
            Glide.with(holder.binding.image).clear(holder.binding.image);
            holder.imageRequested = false;
            scheduleVisibleImages();
        }
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        if (holder.binding != null) {
            Glide.with(holder.binding.image).clear(holder.binding.image);
            holder.imageUrl = "";
            holder.imageRequested = false;
            holder.imageLoaded = false;
            holder.retryAfter = 0;
        }
    }

    static class Holder extends RecyclerView.ViewHolder {
        final AdapterSearchGroupBinding binding;
        String imageUrl = "";
        boolean imageRequested;
        boolean imageLoaded;
        long retryAfter;

        Holder(View view) {
            super(view);
            this.binding = null;
        }

        Holder(AdapterSearchGroupBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
