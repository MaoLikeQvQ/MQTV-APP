package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterSearchGroupBinding;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.utils.ImgUtil;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class GroupedSearchAdapter extends RecyclerView.Adapter<GroupedSearchAdapter.Holder> {

    private final Consumer<TitleGroups.Group<Vod>> listener;
    private boolean landscape;
    private boolean loading;
    private List<TitleGroups.Group<Vod>> groups = Collections.emptyList();

    public GroupedSearchAdapter(Consumer<TitleGroups.Group<Vod>> listener) {
        this.listener = listener;
    }

    public void setGroups(List<TitleGroups.Group<Vod>> groups) {
        this.groups = groups;
        notifyDataSetChanged();
    }

    public void setLoading(boolean loading) {
        if (this.loading == loading) return;
        this.loading = loading;
        notifyDataSetChanged();
    }

    public boolean isLoadingRow(int position) {
        return loading && !groups.isEmpty() && position == groups.size();
    }

    public void setLandscape(boolean landscape) {
        if (this.landscape == landscape) return;
        this.landscape = landscape;
        notifyDataSetChanged();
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
        holder.binding.name.setText(group.title());
        holder.binding.site.setVisibility(View.GONE);
        holder.binding.remark.setText(first.getRemarks());
        holder.binding.remark.setVisibility(first.getRemarkVisible());
        holder.binding.getRoot().setOnClickListener(v -> listener.accept(group));
        ImgUtil.load(first.getName(), first.getPic(), holder.binding.image);
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        if (holder.binding != null) Glide.with(holder.binding.image).clear(holder.binding.image);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final AdapterSearchGroupBinding binding;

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
