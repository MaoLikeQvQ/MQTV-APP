package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fongmi.android.tv.R;

/** A focus cursor is independent of the episode that has actually started playing. */
public final class PlaybackChoices extends Dialog {
    private final String[] labels;
    private final GridView grid;
    private final Choices adapter = new Choices();
    private final int initial;
    private boolean positioned;
    private boolean leavingGrid;
    private int playing;

    public PlaybackChoices(Activity activity, int title, String[] names, int checked, int focus,
                           DialogInterface.OnClickListener listener) {
        super(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);
        labels = names;
        playing = checked;
        initial = Math.max(0, Math.min(checked >= 0 ? checked : focus, names.length - 1));
        boolean episodes = title == R.string.detail_episode;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(22);
        panel.setPadding(inset, inset, inset, inset);
        panel.setBackgroundResource(R.drawable.mq_playback_panel);
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(10));
        ImageButton back = new ImageButton(activity);
        back.setImageResource(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        back.setColorFilter(Color.WHITE);
        back.setContentDescription(activity.getString(R.string.receiver_back));
        back.setBackgroundResource(R.drawable.mq_playback_focus);
        back.setOnClickListener(v -> cancel());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(21);
        heading.setTextColor(Color.WHITE);
        header.addView(heading);
        panel.addView(header);
        grid = new GridView(activity);
        grid.setNumColumns(episodes ? 4 : 1);
        grid.setHorizontalSpacing(dp(7));
        grid.setVerticalSpacing(dp(9));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(dp(8));
        outline.setStroke(dp(1), activity.getColor(R.color.mq_playback_accent));
        grid.setSelector(outline);
        grid.setDrawSelectorOnTop(true);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, index, id) -> {
            if (episodes && index == playing) cancel();
            else listener.onClick(this, index);
        });
        panel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(panel);
        Window window = getWindow();
        if (window != null) {
            window.setGravity(Gravity.END);
            window.setWindowAnimations(R.style.MqVodDrawerMotion);
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.22f);
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width, Math.max(dp(300), width / 3)), ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_DPAD_LEFT && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            int selected = grid.getSelectedItemPosition();
            leavingGrid = grid.hasFocus() && selected >= 0 && selected % grid.getNumColumns() == 0;
        }
        if (key == KeyEvent.KEYCODE_ESCAPE || key == KeyEvent.KEYCODE_BACK || (key == KeyEvent.KEYCODE_DPAD_LEFT && leavingGrid)) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) cancel();
            return true;
        }
        return super.dispatchKeyEvent(event);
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
            int accent = parent.getContext().getColor(R.color.mq_playback_accent);
            cell.setTextColor(current ? accent : Color.WHITE);
            GradientDrawable surface = new GradientDrawable();
            surface.setCornerRadius(dp(8));
            surface.setColor(current ? 0x2490F3D4 : 0x10FFFFFF);
            cell.setBackground(surface);
            return cell;
        }
    }
}
