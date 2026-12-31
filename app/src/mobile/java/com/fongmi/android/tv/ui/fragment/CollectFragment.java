package com.fongmi.android.tv.ui.fragment;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Parcelable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Collect;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentCollectBinding;
import com.fongmi.android.tv.search.MobileSearchTask;
import com.fongmi.android.tv.search.AllSourcesSearch;
import com.fongmi.android.tv.search.SearchSession;
import com.fongmi.android.tv.search.SearchCoordinator;
import com.fongmi.android.tv.search.TitleGroups;
import com.fongmi.android.tv.ui.activity.FolderActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.GroupedSearchAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.utils.SearchKeyword;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.webui.NativeAppActivity;
import com.github.catvod.utils.Trans;

import java.util.ArrayList;
import java.util.List;

public class CollectFragment extends BaseFragment implements CustomScroller.Callback {

    private FragmentCollectBinding mBinding;
    private GroupedSearchAdapter mAdapter;
    private AllSourcesSearch mSearch;
    private SearchCoordinator<Site, Result> mPageSearch;
    private final List<Collect> mBuckets = new ArrayList<>();
    private CustomScroller mScroller;
    private int mSelected;
    private boolean mSearching;

    public static CollectFragment newInstance(String keyword) {
        Bundle args = new Bundle();
        args.putString("keyword", keyword);
        CollectFragment fragment = new CollectFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKeyword() {
        return getArguments().getString("keyword", "");
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentCollectBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initMenu() {
        ((AppCompatActivity) requireActivity()).setSupportActionBar(null);
    }

    @Override
    protected void initView() {
        mScroller = new CustomScroller(this);
        mBinding.keyword.setText(getKeyword());
        mBinding.recycler.setLayoutManager(new GridLayoutManager(requireContext(), searchColumns(getResources().getConfiguration())));
        mBinding.recycler.setItemAnimator(null);
        mBinding.recycler.addOnScrollListener(mScroller);
        mBinding.recycler.setAdapter(mAdapter = new GroupedSearchAdapter(this::onGroupClick));
        ((GridLayoutManager) mBinding.recycler.getLayoutManager()).setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                GridLayoutManager layout = (GridLayoutManager) mBinding.recycler.getLayoutManager();
                return mAdapter.isLoadingRow(position) ? layout.getSpanCount() : 1;
            }
        });
        mAdapter.setLandscape(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        search();
    }

    @Override
    protected void initEvent() {
        mBinding.submit.setOnClickListener(v -> submit());
        mBinding.home.setOnClickListener(v -> {
            stopSearch();
            Util.hideKeyboard(mBinding.keyword);
            startActivity(new Intent(requireContext(), NativeAppActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("home_tab", R.id.vod));
            requireActivity().finish();
        });
        mBinding.keyword.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            submit();
            return true;
        });
    }

    private void submit() {
        String keyword = SearchKeyword.normalize(mBinding.keyword.getText().toString());
        if (keyword.isEmpty()) {
            mBinding.keyword.setError(getString(R.string.phone_search_input_hint));
            return;
        }
        mBinding.keyword.setText(keyword);
        mBinding.keyword.setSelection(keyword.length());
        boolean refresh = keyword.equals(getKeyword());
        getArguments().putString("keyword", keyword);
        Bundle result = new Bundle();
        result.putString("keyword", keyword);
        getParentFragmentManager().setFragmentResult("searchKeyword", result);
        Util.hideKeyboard(mBinding.keyword);
        search(refresh);
    }

    private void stopSearch() {
        if (mSearch != null) mSearch.close();
        if (mPageSearch != null) mPageSearch.close();
        mSearch = null;
        mPageSearch = null;
        mSearching = false;
        if (mAdapter != null) mAdapter.setLoading(false);
        if (mBinding != null) {
            mBinding.searchStatus.setVisibility(View.INVISIBLE);
        }
    }

    private void search() {
        search(false);
    }

    private void search(boolean refresh) {
        stopSearch();
        mBuckets.clear();
        mSelected = 0;
        mSearching = true;
        mBuckets.add(Collect.all());
        mScroller.reset();
        showGroups();
        mBinding.searchStatus.setVisibility(View.VISIBLE);
        mBinding.searchProgress.setProgressCompat(0, false);
        mSearch = new AllSourcesSearch(getKeyword(), refresh, new SearchSession.Listener<>() {
            @Override
            public void onResult(Site site, Result result) {
                if (result.getList().isEmpty()) return;
                mBuckets.add(Collect.create(result.getList()));
                mBuckets.get(0).getList().addAll(result.getList());
                showGroups();
            }

            @Override
            public void onProgress(int finished, int total, int failed, boolean discovering) {
                mSearching = discovering || finished < total;
                updateSearchProgress(finished, total, failed, discovering);
                updateLoading();
                if (!discovering && total == 0) {
                    mBinding.searchEmpty.setText(R.string.phone_search_no_sources);
                    mBinding.searchEmpty.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void updateSearchProgress(int finished, int total, int failed, boolean discovering) {
        int percent = total == 0 ? 0 : (int) ((long) finished * 100 / total);
        if (discovering) percent = Math.min(99, percent);
        mBinding.searchProgress.setProgressCompat(percent, true);
        // Keep the small progress slot reserved so completing a search does not move every card.
        mBinding.searchStatus.setVisibility(!discovering && finished >= total ? View.INVISIBLE : View.VISIBLE);
    }

    private void showGroups() {
        TitleGroups<Vod> groups = new TitleGroups<>(vod -> Trans.t2s(vod.getName()), vod -> vod.getSiteKey() + "\u0000" + vod.getId());
        groups.addAll(mBuckets.get(mSelected).getList());
        List<TitleGroups.Group<Vod>> snapshot = groups.snapshot();
        mAdapter.setGroups(snapshot);
        updateLoading();
    }

    private void updateLoading() {
        boolean empty = mBuckets.get(0).getList().isEmpty();
        mAdapter.setLoading(false);
        mBinding.searchEmpty.setText(R.string.phone_search_no_results);
        mBinding.searchEmpty.setVisibility(!mSearching && empty ? View.VISIBLE : View.GONE);
    }

    private void onGroupClick(TitleGroups.Group<Vod> group) {
        stopSearch();
        Vod first = group.sources().get(0);
        if (first.isFolder()) open(first);
        else VideoActivity.collect(requireActivity(), group.sources());
    }

    private void open(Vod item) {
        stopSearch();
        if (item.isFolder()) FolderActivity.start(requireActivity(), item.getSiteKey(), Result.folder(item));
        else VideoActivity.collect(requireActivity(), item.getSiteKey(), item.getId(), item.getName(), item.getPic());
    }

    @Override
    public boolean onLoadMore(String page) {
        Collect activated = mBuckets.get(mSelected);
        if (mSelected == 0) return false;
        if (mPageSearch != null) mPageSearch.close();
        mPageSearch = new SearchCoordinator<>(1, App::post);
        mPageSearch.start(List.of(activated.getSite()), 15000, site -> new com.fongmi.android.tv.search.SearchResultCache.Request(site, getKeyword(), page, false), new SearchCoordinator.Listener<>() {
            public void onResult(Site site, Result result) {
                activated.getList().addAll(result.getList());
                mBuckets.get(0).getList().addAll(result.getList());
                mScroller.endLoading(result);
                showGroups();
            }
            public void onProgress(int finished, int total, int failed) {
                if (failed > 0) mScroller.endLoading(Result.empty());
            }
        });
        activated.setPage(Integer.parseInt(page));
        return true;
    }

    private int searchColumns(Configuration configuration) {
        if (configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return 3;
        return configuration.screenWidthDp >= 1000 ? 3 : 2;
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mBinding == null) return;
        GridLayoutManager layout = (GridLayoutManager) mBinding.recycler.getLayoutManager();
        Parcelable scrollState = layout == null ? null : layout.onSaveInstanceState();
        if (layout != null) layout.setSpanCount(searchColumns(newConfig));
        mAdapter.setLandscape(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE);
        if (layout != null && scrollState != null) layout.onRestoreInstanceState(scrollState);
    }

    @Override
    public void onPause() {
        // Details cover this fragment without destroying its view. Cancel before leaving,
        // and keep the existing results when the user comes back.
        stopSearch();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        stopSearch();
        mBinding = null;
        super.onDestroyView();
    }
}
