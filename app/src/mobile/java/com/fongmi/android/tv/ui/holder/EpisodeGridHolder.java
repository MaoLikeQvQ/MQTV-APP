package com.fongmi.android.tv.ui.holder;

import androidx.annotation.NonNull;

import java.util.regex.Pattern;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.databinding.AdapterEpisodeGridBinding;
import com.fongmi.android.tv.ui.adapter.EpisodeAdapter;
import com.fongmi.android.tv.ui.base.BaseEpisodeHolder;

public class EpisodeGridHolder extends BaseEpisodeHolder {

    private static final Pattern NUMBERED = Pattern.compile("^第\\s*([0-9]+)\\s*集$");
    private final EpisodeAdapter.OnClickListener listener;
    private final AdapterEpisodeGridBinding binding;

    public EpisodeGridHolder(@NonNull AdapterEpisodeGridBinding binding, EpisodeAdapter.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    @Override
    public void initView(Episode item) {
        binding.text.setSelected(item.isSelected());
        String label = item.getDesc().concat(item.getName());
        binding.text.setContentDescription(label);
        binding.text.setText(NUMBERED.matcher(label).replaceFirst("$1"));
        binding.text.setOnClickListener(v -> listener.onItemClick(item));
    }
}
