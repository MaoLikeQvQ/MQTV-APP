package com.fongmi.android.tv.ui.adapter;

import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import com.fongmi.android.tv.ui.AppPalette;
import com.fongmi.android.tv.R;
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
    private final boolean twoVisible;
    private final List<Route> items = new ArrayList<>();
    private String selectedKey = "", selectedId = "", selectedFlag = "";

    public QuickAdapter(OnClickListener listener) { this(listener, false); }

    public QuickAdapter(OnClickListener listener, boolean twoVisible) {
        this.listener = listener;
        this.twoVisible = twoVisible;
    }

    public void setItems(List<Route> routes, String key, String id, String flag) {
        List<Route> previous = new ArrayList<>(items);
        String oldKey = selectedKey, oldId = selectedId, oldFlag = selectedFlag;
        List<Route> updated = new ArrayList<>(routes);
        androidx.recyclerview.widget.DiffUtil.DiffResult changes = androidx.recyclerview.widget.DiffUtil.calculateDiff(new androidx.recyclerview.widget.DiffUtil.Callback() {
            @Override public int getOldListSize() { return previous.size(); }
            @Override public int getNewListSize() { return updated.size(); }
            @Override public boolean areItemsTheSame(int oldPosition, int newPosition) {
                Route old = previous.get(oldPosition), next = updated.get(newPosition);
                return old.source().getSiteKey().equals(next.source().getSiteKey())
                        && old.source().getId().equals(next.source().getId())
                        && routeFlag(old).equals(routeFlag(next));
            }
            @Override public boolean areContentsTheSame(int oldPosition, int newPosition) {
                Route old = previous.get(oldPosition), next = updated.get(newPosition);
                return old.status().equals(next.status()) && old.line() == next.line()
                        && selected(old, oldKey, oldId, oldFlag) == selected(next, key, id, flag);
            }
        });
        items.clear();
        items.addAll(updated);
        selectedKey = key;
        selectedId = id;
        selectedFlag = flag;
        changes.dispatchUpdatesTo(this);
    }

    public static boolean isNetdisk(Route route) {
        var site = route.source().getSite();
        return (route.flag() != null && route.flag().isNetdisk())
                || (site != null && com.fongmi.android.tv.api.policy.SourcePolicy.netdiskSource(site.getName(), site.getKey(), site.getApi()));
    }

    private static String routeFlag(Route route) { return route.flag() == null ? "" : route.flag().getFlag(); }

    private static boolean selected(Route route, String key, String id, String flag) {
        return route.flag() != null && route.source().getSiteKey().equals(key)
                && route.source().getId().equals(id) && routeFlag(route).equals(flag);
    }

    @Override public int getItemCount() { return items.size(); }

    @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        AdapterQuickBinding binding = AdapterQuickBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        if (twoVisible) {
            int gap = Math.round(8 * parent.getResources().getDisplayMetrics().density);
            int available = parent.getWidth() > 0 ? parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight()
                    : Math.round((parent.getResources().getConfiguration().screenWidthDp - 32) * parent.getResources().getDisplayMetrics().density);
            binding.getRoot().getLayoutParams().width = Math.max(1, (available - gap) / 2);
        }
        return new ViewHolder(binding);
    }

    @Override public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (twoVisible && holder.itemView.getParent() instanceof RecyclerView parent && parent.getWidth() > 0) {
            int gap = Math.round(8 * parent.getResources().getDisplayMetrics().density);
            int width = Math.max(1, (parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight() - gap) / 2);
            ViewGroup.LayoutParams params = holder.itemView.getLayoutParams();
            if (params.width != width) {
                params.width = width;
                holder.itemView.setLayoutParams(params);
            }
        }
        Route route = items.get(position);
        Vod source = route.source();
        Flag flag = route.flag();
        boolean selected = flag != null && source.getSiteKey().equals(selectedKey)
                && source.getId().equals(selectedId) && flag.getFlag().equals(selectedFlag);
        String name = source.getSiteName().replaceAll("[\\s\\p{Z}]+", "");
        if (name.isEmpty()) name = "当前来源";
        name = name.substring(0, name.offsetByCodePoints(0, Math.min(4, name.codePointCount(0, name.length()))));
        String text = name + "· 线路" + route.line();
        if (!route.status().isEmpty() && !route.status().equals("已就绪")) text += " · " + route.status();
        long latency = -1;
        if (route.status().endsWith(" ms")) {
            try { latency = Long.parseLong(route.status().replace(" ms", "")); }
            catch (NumberFormatException ignored) { }
        }
        var context = holder.itemView.getContext();
        holder.binding.name.setTextColor(AppPalette.color(context, selected ? R.attr.mqAccent : R.attr.mqInk));
        holder.binding.name.setBackgroundTintList(ColorStateList.valueOf(AppPalette.color(context, selected ? R.attr.mqSoft : R.attr.mqSurface)));
        holder.binding.name.setStrokeColor(ColorStateList.valueOf(AppPalette.color(context, selected ? R.attr.mqAccent : R.attr.mqLine)));
        holder.binding.name.setStrokeWidth(selected ? Math.round(2 * holder.itemView.getResources().getDisplayMetrics().density) : 0);
        SpannableString label = new SpannableString(text);
        if (latency >= 0) {
            int color = AppPalette.color(context, latency <= 500 ? R.attr.mqAccent : latency <= 1500 ? R.attr.mqFaint : R.attr.mqDanger);
            int numberStart = text.length() - route.status().length();
            label.setSpan(new ForegroundColorSpan(color), numberStart, text.length() - 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        holder.binding.name.setIconResource(isNetdisk(route) ? R.drawable.ic_netdisk : 0);
        holder.binding.name.setIconTint(holder.binding.name.getTextColors());
        holder.binding.name.setText(label);
        holder.binding.name.setSelected(selected);
        holder.itemView.setSelected(selected);
        holder.itemView.setEnabled(flag != null || !route.status().equals("加载中"));
        holder.itemView.setContentDescription((isNetdisk(route) ? "网盘，" : "") + text + (selected ? "，已选择" : ""));
        holder.itemView.setOnClickListener(v -> listener.onRouteClick(route));
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final AdapterQuickBinding binding;
        ViewHolder(AdapterQuickBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
