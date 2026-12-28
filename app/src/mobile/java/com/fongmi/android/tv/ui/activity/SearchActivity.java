package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivitySearchBinding;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.fragment.SearchFragment;
import com.fongmi.android.tv.webui.NativeAppActivity;

public class SearchActivity extends BaseActivity {

    private ActivitySearchBinding mBinding;

    public static void start(Activity activity) {
        start(activity, "");
    }

    public static void start(Activity activity, String keyword) {
        Intent intent = new Intent(activity, SearchActivity.class);
        intent.putExtra("keyword", keyword);
        activity.startActivity(intent);
    }

    private String getKeyword() {
        return getIntent().getStringExtra("keyword");
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivitySearchBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        mBinding.navigation.getMenu().findItem(R.id.vod).setVisible(true);
        mBinding.navigation.getMenu().findItem(R.id.my).setVisible(true);
        mBinding.navigation.setItemActiveIndicatorEnabled(false);
        mBinding.navigation.setOnItemSelectedListener(item -> {
            openHomeTab(item.getItemId());
            return true;
        });
        mBinding.navigation.setOnItemReselectedListener(item -> openHomeTab(item.getItemId()));
        updateNavigation();
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction().replace(R.id.container, SearchFragment.newInstance(getKeyword()), SearchFragment.class.getSimpleName()).commit();
        }
    }

    private void openHomeTab(int itemId) {
        startActivity(new Intent(this, NativeAppActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("home_tab", itemId));
        finish();
    }

    private void updateNavigation() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        mBinding.navigation.setVisibility(landscape ? View.VISIBLE : View.GONE);
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mBinding.container.getLayoutParams();
        params.setMarginStart(landscape ? Math.round(80 * getResources().getDisplayMetrics().density) : 0);
        mBinding.container.setLayoutParams(params);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateNavigation();
    }

    @Override
    protected void onBackInvoked() {
        if (getSupportFragmentManager().getBackStackEntryCount() > 0) {
            getSupportFragmentManager().popBackStack();
        } else {
            super.onBackInvoked();
        }
    }
}
