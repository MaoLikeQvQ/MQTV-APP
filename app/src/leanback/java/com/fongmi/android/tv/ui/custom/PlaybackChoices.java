package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.AppPalette;

/** A focus cursor is independent of the episode that has actually started playing. */
public final class PlaybackChoices extends Dialog {
    private final String[] labels;
    private final GridView grid;
    private final Choices adapter = new Choices();
    private final int initial;
    private boolean positioned;
    private int playing;

    public PlaybackChoices(Activity activity, int title, String[] names, int checked, int focus,
                           DialogInterface.OnClickListener listener) {
        super(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        labels = names;
        playing = checked;
        initial = Math.max(0, Math.min(checked >= 0 ? checked : focus, names.length - 1));
        boolean episodes = title == R.string.detail_episode;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(22);
        panel.setPadding(inset, inset, inset, inset);
        panel.setBackgroundColor(AppPalette.color(activity, R.attr.mqSurface));
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(21);
        heading.setTextColor(AppPalette.color(activity, R.attr.mqInk));
        heading.setPadding(0, 0, 0, inset);
        panel.addView(heading);
        grid = new GridView(activity);
        grid.setNumColumns(episodes ? 4 : 1);
        grid.setHorizontalSpacing(dp(7));
        grid.setVerticalSpacing(dp(9));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        GradientDrawable outline = new GradientDrawable();
        outline.setStroke(dp(3), AppPalette.color(activity, R.attr.mqFocus));
        grid.setSelector(outline);
        grid.setDrawSelectorOnTop(true);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, index, id) -> listener.onClick(this, index));
        panel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(panel);
        Window window = getWindow();
        if (window != null) {
            window.setGravity(Gravity.END);
            window.setBackgroundDrawable(new ColorDrawable(AppPalette.color(activity, R.attr.mqSurface)));
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.45f);
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width, Math.max(dp(300), width / 3)), ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || positioned) return;
        // GridView restores its own cursor on first window focus, after Dialog.onStart.
        positioned = true;
        grid.requestFocus();
        grid.setSelection(initial);
    }

    public void setPlaying(int index) {
        if (playing == index) return;
        playing = index;
        adapter.notifyDataSetChanged();
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private final class Choices extends BaseAdapter {
        @Override public int getCount() { return labels.length; }
        @Override public String getItem(int index) { return labels[index]; }
        @Override public long getItemId(int index) { return index; }

        @Override public View getView(int index, View recycled, ViewGroup parent) {
            TextView cell = recycled instanceof TextView text ? text : new TextView(parent.getContext());
            String label = labels[index];
            cell.setContentDescription(label);
            cell.setGravity(Gravity.CENTER);
            cell.setText(label.replaceFirst("^第\\s*([0-9]+)\\s*集$", "$1"));
            cell.setTextSize(17);
            cell.setMaxLines(2);
            cell.setEllipsize(TextUtils.TruncateAt.END);
            cell.setMinHeight(dp(58));
            cell.setPadding(dp(5), dp(8), dp(5), dp(8));
            boolean current = index == playing;
            int ink = AppPalette.color(parent.getContext(), current ? R.attr.mqAccent : R.attr.mqInk);
            cell.setTextColor(ink);
            ColorDrawable rule = new ColorDrawable(current ? ink : AppPalette.color(parent.getContext(), R.attr.mqLine));
            rule.setBounds(0, 0, dp(32), dp(current ? 2 : 1));
            cell.setCompoundDrawablePadding(dp(5));
            cell.setCompoundDrawables(null, null, null, rule);
            return cell;
        }
    }
}
