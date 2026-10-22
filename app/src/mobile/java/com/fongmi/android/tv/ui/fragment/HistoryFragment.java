package com.fongmi.android.tv.ui.fragment;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.databinding.FragmentHistoryBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.ui.adapter.HistoryAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.dialog.SyncDialog;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class HistoryFragment extends BaseFragment implements HistoryAdapter.OnClickListener {

    private FragmentHistoryBinding mBinding;
    private HistoryAdapter mAdapter;
    private int mPosterWidth;

    public static HistoryFragment newInstance() {
        return new HistoryFragment();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentHistoryBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        setRecyclerView();
        mBinding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.delete) onDelete();
            else if (item.getItemId() == R.id.sync) onSync();
            else return false;
            return true;
        });
        EventBus.getDefault().register(this);
        getHistory();
    }

    private void setRecyclerView() {
        mBinding.recycler.setHasFixedSize(true);
        mBinding.recycler.setLayoutManager(new GridLayoutManager(requireContext(), Product.getColumn(requireContext())));
        mBinding.recycler.setAdapter(mAdapter = new HistoryAdapter(this));
        int[] size = Product.getSpec(requireContext());
        mPosterWidth = size[0];
        mAdapter.setSize(size);
    }

    private void getHistory() {
        if (mBinding == null || mAdapter == null) return;
        FragmentHistoryBinding binding = mBinding;
        // Use the same queue as History.clear so a refresh cannot restore deleted records.
        Task.executeSerial(() -> {
            List<History> items = History.get();
            App.post(() -> {
                if (mBinding != binding) return;
                mAdapter.setItems(items, () -> {
                    if (mBinding == binding) updateContent();
                });
            });
        });
    }

    private void updateContent() {
        if (mBinding == null) return;
        if (mAdapter.getItemCount() == 0) mAdapter.setDelete(false);
        mBinding.progressLayout.showContent(true, mAdapter.getItemCount());
    }

    private void resize() {
        if (mBinding == null) return;
        int[] size = Product.getSpec(requireContext());
        if (size[0] == mPosterWidth) return;
        mPosterWidth = size[0];
        mAdapter.setSize(size);
        // Recreate holders because their poster size is assigned on creation.
        mBinding.recycler.setLayoutManager(new GridLayoutManager(requireContext(), Product.getColumn(requireContext())));
        mBinding.recycler.setAdapter(mAdapter);
    }

    private void onSync() {
        SyncDialog.create().history().show(requireActivity());
    }

    private void onDelete() {
        if (mAdapter.isDelete()) {
            new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.dialog_delete_record).setMessage(R.string.dialog_delete_history).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
                mAdapter.clear();
                getHistory();
            }).show();
        } else if (mAdapter.getItemCount() > 0) {
            mAdapter.setDelete(true);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (event.getType() == RefreshEvent.Type.SIZE || event.getType() == RefreshEvent.Type.HOME) resize();
        if (event.getType() == RefreshEvent.Type.HISTORY || event.getType() == RefreshEvent.Type.HOME) getHistory();
    }

    @Override
    public void onResume() {
        super.onResume();
        getHistory();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) getHistory();
        else if (mAdapter != null) mAdapter.setDelete(false);
    }

    @Override
    public void onItemClick(History item) {
        VideoActivity.resume(requireActivity(), item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    @Override
    public void onItemDelete(History item) {
        mAdapter.remove(item.delete(), this::updateContent);
    }

    @Override
    public boolean onLongClick() {
        mAdapter.setDelete(!mAdapter.isDelete());
        return true;
    }

    @Override
    public boolean canBack() {
        if (mAdapter == null || !mAdapter.isDelete()) return true;
        mAdapter.setDelete(false);
        return false;
    }

    @Override
    public void onDestroyView() {
        EventBus.getDefault().unregister(this);
        mBinding.recycler.setAdapter(null);
        mBinding = null;
        mAdapter = null;
        super.onDestroyView();
    }
}
