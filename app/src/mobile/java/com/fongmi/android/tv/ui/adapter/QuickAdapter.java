package com.fongmi.android.tv.ui.adapter;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterQuickBinding;
import java.util.ArrayList;
import java.util.List;

/** One selection chooses both the resource and its original line. */
public class QuickAdapter extends RecyclerView.Adapter<QuickAdapter.ViewHolder> {
    public record Route(Vod source, Flag flag, String status, int line) {}
    public interface OnClickListener { void onRouteClick(Route route); }
    private final OnClickListener listener;
    private final List<Route> items = new ArrayList<>();
    private String selectedKey = "", selectedId = "", selectedFlag = "";

    public QuickAdapter(OnClickListener listener) { this.listener = listener; }

    public void setItems(List<Route> routes, String key, String id, String flag) {
        items.clear();
        items.addAll(routes);
        selectedKey = key;
        selectedId = id;
        selectedFlag = flag;
        notifyDataSetChanged();
    }

    @Override public int getItemCount() { return items.size(); }

    @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new ViewHolder(AdapterQuickBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Route route = items.get(position);
        Vod source = route.source();
        Flag flag = route.flag();
        boolean selected = flag != null && source.getSiteKey().equals(selectedKey)
                && source.getId().equals(selectedId) && flag.getFlag().equals(selectedFlag);
        String name = source.getSiteName().replaceAll("[\\s\\p{Z}]+", "");
        if (name.isEmpty()) name = "当前来源";
        name = name.substring(0, name.offsetByCodePoints(0, Math.min(4, name.codePointCount(0, name.length()))));
        String text = name + "· 线路" + route.line();
        if (!route.status().isEmpty()) text += " · " + route.status();
        long latency = -1;
        if (route.status().endsWith(" ms")) {
            try { latency = Long.parseLong(route.status().replace(" ms", "")); }
            catch (NumberFormatException ignored) { }
        }
        boolean loading = route.status().equals("加载中");
        int foreground = Color.parseColor(loading ? "#595959" : latency >= 0 && latency <= 1000 ? "#176B35" : latency >= 0 && latency <= 3000 ? "#795700" : "#B3261E");
        int background = Color.parseColor(loading ? "#F1F1F1" : latency >= 0 && latency <= 1000 ? "#E5F4E9" : latency >= 0 && latency <= 3000 ? "#FFF2C2" : "#FCE8E6");
        holder.binding.name.setTextColor(foreground);
        holder.binding.name.setBackgroundTintList(ColorStateList.valueOf(background));
        holder.binding.name.setStrokeColor(ColorStateList.valueOf(foreground));
        holder.binding.name.setStrokeWidth(selected ? Math.round(2 * holder.itemView.getResources().getDisplayMetrics().density) : 0);
        holder.binding.name.setText(text);
        holder.binding.name.setSelected(selected);
        holder.itemView.setSelected(selected);
        holder.itemView.setEnabled(flag != null || !route.status().equals("加载中"));
        holder.itemView.setContentDescription(text + (selected ? "，已选择" : ""));
        holder.itemView.setOnClickListener(v -> listener.onRouteClick(route));
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final AdapterQuickBinding binding;
        ViewHolder(AdapterQuickBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
