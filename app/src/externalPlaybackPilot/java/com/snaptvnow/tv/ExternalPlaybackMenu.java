package com.snaptvnow.tv;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/** One legible, focusable menu for tracks and playback settings on phones and TVs. */
final class ExternalPlaybackMenu extends Dialog {
    static final int ACCENT = 0xFF4FE6D0;
    static final int INK = 0xFFF5FAFF;
    private static final int MUTED = 0xFFAEC4D2;
    private final LinearLayout panel;

    ExternalPlaybackMenu(Context context, String title, String message, String[] choices,
            int selected, ExternalPlaybackControls.MenuAction action) {
        super(context);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(8), dp(16), dp(12));
        panel.setBackground(surface(0xF4162532, 0xFF345460, dp(19), dp(1)));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = label(title, 19, INK, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) titleView.setAccessibilityHeading(true);
        header.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = new Button(context);
        close.setContentDescription("Cerrar");
        close.setPadding(dp(11), dp(11), dp(11), dp(11));
        close.setCompoundDrawablesWithIntrinsicBounds(new ExternalPlaybackGlyph("Cerrar", dp(21), INK), null, null, null);
        close.setBackground(focusSurface(0x192F5360, dp(12), dp(1)));
        close.setOnClickListener(v -> dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(46), dp(46)));
        panel.addView(header);

        if (message != null) {
            TextView info = label(message, 14, MUTED, false);
            info.setPadding(dp(2), dp(8), dp(2), dp(13));
            panel.addView(info);
        }
        if (choices.length > 0) {
            ListView list = new ListView(context);
            list.setDivider(new ColorDrawable(Color.TRANSPARENT));
            list.setDividerHeight(dp(5));
            list.setPadding(0, dp(4), 0, 0);
            list.setClipToPadding(false);
            list.setSelector(focusSurface(Color.TRANSPARENT, dp(9), dp(1)));
            list.setDrawSelectorOnTop(true);
            list.setAdapter(new BaseAdapter() {
                @Override public int getCount() { return choices.length; }
                @Override public Object getItem(int position) { return choices[position]; }
                @Override public long getItemId(int position) { return position; }
                @Override public View getView(int position, View convertView, ViewGroup parent) {
                    return row(choices[position], position == selected, selected == ExternalPlaybackControls.SELECT_ACTION);
                }
            });
            list.setOnItemClickListener((parent, view, index, id) -> {
                dismiss();
                if (action != null) action.select(index);
            });
            int maxRows = context.getResources().getConfiguration().screenHeightDp < 510 ? 3 : 5;
            panel.addView(list, new LinearLayout.LayoutParams(-1, dp(55 * Math.min(maxRows, choices.length)) + dp(3)));
            list.requestFocus();
            list.setSelection(Math.max(0, selected));
        } else {
            close.requestFocus();
        }
        setContentView(panel);
    }

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window == null) return;
        int available = getContext().getResources().getDisplayMetrics().widthPixels;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.47f);
        window.setLayout(Math.min(dp(464), available - dp(32)), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View row(String caption, boolean selected, boolean more) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setMinimumHeight(dp(50));
        row.setBackground(focusSurface(selected ? 0xFF22474F : 0xFF1C303D, dp(9), dp(1)));
        String[] pieces = caption.split(" · ", 2);
        LinearLayout words = new LinearLayout(getContext());
        words.setOrientation(LinearLayout.VERTICAL);
        TextView text = label(pieces[0], 15, INK, selected);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(text);
        if (pieces.length > 1) words.addView(label(pieces[1], 12, MUTED, false));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        TextView mark = label(selected ? "✓" : more ? "›" : "", 20, selected ? ACCENT : MUTED, true);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(mark);
        row.setContentDescription(caption);
        return row;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    static StateListDrawable focusSurface(int background, int radius, int stroke) {
        StateListDrawable choices = new StateListDrawable();
        choices.addState(new int[]{android.R.attr.state_focused}, surface(0x482BABBD, ACCENT, radius, stroke));
        choices.addState(new int[]{android.R.attr.state_pressed}, surface(0x662E8090, ACCENT, radius, stroke));
        choices.addState(new int[]{}, surface(background, Color.TRANSPARENT, radius, stroke));
        return choices;
    }

    private static GradientDrawable surface(int color, int border, int radius, int width) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        shape.setStroke(width, border);
        return shape;
    }

    private int dp(int value) {
        return Math.round(getContext().getResources().getDisplayMetrics().density * value);
    }
}
