package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.VerticalGridView;

import com.fongmi.android.tv.utils.KeyUtil;

public class CustomLiveListView extends VerticalGridView {

    private View tab;

    public CustomLiveListView(@NonNull Context context) {
        super(context);
    }

    public CustomLiveListView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public CustomLiveListView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    public void setTab(View tab) {
        this.tab = tab;
    }

    private boolean onKeyDown() {
        if (getAdapter() == null || getSelectedPosition() < 0 || getSelectedPosition() != getAdapter().getItemCount() - 1) return false;
        setSelectedPosition(0);
        return true;
    }

    private boolean onKeyUp() {
        return getSelectedPosition() == 0 && tab != null && tab.requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        if (getVisibility() == View.GONE || event.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event);
        if (KeyUtil.isDownKey(event) && onKeyDown()) return true;
        if (KeyUtil.isUpKey(event) && onKeyUp()) return true;
        return super.dispatchKeyEvent(event);
    }
}
