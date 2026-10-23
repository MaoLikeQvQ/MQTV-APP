package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentTypeBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;

import java.util.HashMap;

public class TypeFragment extends BaseFragment implements CustomScroller.Callback, VodAdapter.OnClickListener, SwipeRefreshLayout.OnRefreshListener {

    private HashMap<String, String> mExtends;
    private FragmentTypeBinding mBinding;
    private CustomScroller mScroller;
    private SiteViewModel mViewModel;
    private VodAdapter mAdapter;
    private boolean mRefreshPages;
    private boolean mReplaceOnResult;

    public static TypeFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder, int y) {
        Bundle args = new Bundle();
        args.putInt("y", y);
        args.putString("key", key);
        args.putString("typeId", typeId);
        args.putBoolean("folder", folder);
        args.putParcelable("style", style);
        args.putSerializable("extend", extend);
        TypeFragment fragment = new TypeFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    private String getTypeId() {
        return getArguments().getString("typeId");
    }

    private Style getStyle() {
        return isFolder() ? Style.list() : getSite().getStyle(getArguments().getParcelable("style"));
    }

    private HashMap<String, String> getExtend() {
        return (HashMap<String, String>) getArguments().getSerializable("extend");
    }

    private int getY() {
        return getArguments().getInt("y");
    }

    private boolean isFolder() {
        return getArguments().getBoolean("folder");
    }

    private boolean isHome() {
        return "home".equals(getTypeId());
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private FolderFragment getParent() {
        return (FolderFragment) getParentFragment();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentTypeBinding.inflate(inflater, container, false);
    }

    @Override
    protected boolean loadWhenHidden() {
        return com.fongmi.android.tv.api.config.MobileHomeFeed.isChannel(getTypeId());
    }

    @Override
    protected void initView() {
        mBinding.progressLayout.showProgress();
        mScroller = new CustomScroller(this);
        mExtends = getExtend();
        setRecyclerView();
        setViewModel();
        getVideo();
    }

    @Override
    protected void initEvent() {
        mBinding.swipeLayout.setOnRefreshListener(this);
        mBinding.recycler.addOnScrollListener(mScroller);
    }

    private void setRecyclerView() {
        mBinding.recycler.setTranslationY(-ResUtil.dp2px(getY()));
        mBinding.recycler.setHasFixedSize(true);
        setStyle(getStyle());
    }

    private void setStyle(Style style) {
        mBinding.recycler.setAdapter(mAdapter = new VodAdapter(this, style, Product.getSpec(requireActivity(), style)));
        mBinding.recycler.setLayoutManager(style.isList() ? new LinearLayoutManager(requireActivity()) : new GridLayoutManager(getContext(), Product.getColumn(requireActivity(), style)));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observe(getViewLifecycleOwner(), this::setAdapter);
        mViewModel.getAction().observe(getViewLifecycleOwner(), result -> Notify.show(result.getMsg()));
    }

    private void getHome() {
        mReplaceOnResult = true;
        mViewModel.homeContent(true);
    }

    private void getVideo() {
        getVideo(false);
    }

    private void getVideo(boolean forceRefresh) {
        mRefreshPages = forceRefresh;
        mReplaceOnResult = forceRefresh;
        Runnable request = () -> {
            if (!mBinding.swipeLayout.isRefreshing() && mAdapter.getItemCount() == 0) mBinding.progressLayout.showProgress();
            if (com.fongmi.android.tv.api.config.MobileHomeFeed.isChannel(getTypeId())) mViewModel.mobileHomeContent(getTypeId(), "1", forceRefresh);
            else if (isHome()) setAdapter(getParent().getResult());
            else mViewModel.categoryContent(getKey(), getTypeId(), "1", true, mExtends, forceRefresh);
        };
        if (forceRefresh) request.run();
        else {
            mScroller.reset();
            mAdapter.clear(request);
        }
    }

    private void getVideo(String typeId, String page) {
        if (com.fongmi.android.tv.api.config.MobileHomeFeed.isChannel(typeId)) mViewModel.mobileHomeContent(typeId, page, mRefreshPages);
        else mViewModel.categoryContent(getKey(), typeId, page, true, mExtends, mRefreshPages);
    }

    private void setAdapter(Result result) {
        boolean replace = mReplaceOnResult;
        mReplaceOnResult = false;
        if (replace && result.getList().isEmpty() && !result.getMsg().isEmpty() && mAdapter.getItemCount() > 0) {
            mBinding.swipeLayout.setRefreshing(false);
            Notify.show(result.getMsg());
            return;
        }
        if (replace) mScroller.reset();
        if (isHome()) getParent().updateHomeResult(result);
        if (!result.getMsg().isEmpty() && !result.getList().isEmpty()) Notify.show(result.getMsg());
        boolean first = mScroller.first();
        int size = result.getList().size();
        mBinding.progressLayout.showContent(first, size);
        if (first && size == 0 && !result.getMsg().isEmpty()) mBinding.progressLayout.showEmpty(result.getMsg());
        mBinding.swipeLayout.setRefreshing(false);
        mScroller.endLoading(result);
        if (com.fongmi.android.tv.api.config.MobileHomeFeed.isChannel(getTypeId()) && result.getList().isEmpty()) mScroller.endLoading(false);
        if (replace) {
            Style style = result.getVod().getStyle(getStyle());
            if (size > 0 && !style.equals(mAdapter.getStyle())) setStyle(style);
            mAdapter.setItems(result.getList(), this::checkMore);
        } else if (size > 0) addVideo(result);
    }

    private void addVideo(Result result) {
        Style style = result.getVod().getStyle(getStyle());
        if (!style.equals(mAdapter.getStyle())) setStyle(style);
        mAdapter.addAll(result.getList(), this::checkMore);
    }

    private void checkMore() {
        mBinding.recycler.post(() -> {
            if (isHome()) return;
            mScroller.checkMore(mBinding.recycler);
        });
    }

    public void scrollToTop() {
        mBinding.recycler.smoothScrollToPosition(0);
    }

    public void setFilter(String key, Value value) {
        if (value.isSelected()) mExtends.put(key, value.getV());
        else mExtends.remove(key);
        onRefresh();
    }

    @Override
    public void onRefresh() {
        if (isHome()) getHome();
        else getVideo(true);
    }

    @Override
    public boolean onLoadMore(String page) {
        if (isHome() || mReplaceOnResult) return false;
        getVideo(getTypeId(), page);
        return true;
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mViewModel.action(getKey(), item.getAction());
        } else if (item.isFolder()) {
            getParent().openFolder(item.getId(), mExtends);
        } else {
            if (com.fongmi.android.tv.api.config.MobileHomeFeed.isChannel(getTypeId())) VideoActivity.start(requireActivity(), item.getSiteKey(), item.getId(), item.getName(), item.getPic(), null);
            else if (getSite().isIndex()) SearchActivity.start(requireActivity(), item.getName());
            else VideoActivity.start(requireActivity(), getKey(), item.getId(), item.getName(), item.getPic(), isFolder() ? item.getName() : null);
        }
    }

    @Override
    public boolean onLongClick(Vod item) {
        if (item.isAction() || item.isFolder()) return false;
        SearchActivity.start(requireActivity(), item.getName());
        return true;
    }
}
