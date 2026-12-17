package org.greenleaf.reader;

import static android.view.Gravity.*;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Shared typography, layout and controls, with dimensions expressed in dp. */
abstract class Paper extends Activity {
    static final int FULL = -1,
            FIT = -2,
            WHITE = Color.WHITE,
            INK = 0xff182c2a,
            GRAY = 0xff637673,
            GREEN = 0xff008574,
            PALE = 0xffdff5ed,
            RULE = 0xffe4ebe8,
            GOLD = 0xff99601c;
    private final Covers covers = new Covers();
    Appearance appearance;
    FrameLayout root;
    int width;

    int dp(int value) {
        return value <= 0 ? value : Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        appearance = new Appearance(this);
        width = Math.min(620, getResources().getConfiguration().screenWidthDp);
        root = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener(
                    (v, w) -> {
                        Insets in =
                                w.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout()
                                                | WindowInsets.Type.ime());
                        v.setPadding(in.left, in.top, in.right, in.bottom);
                        return w;
                    });
        }
        setContentView(root);
    }

    void page(boolean white) {
        root.removeAllViews();
        root.setBackground(white ? new ColorDrawable(appearance.paper()) : appearance.background());
    }

    LinearLayout stack() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(CENTER_VERTICAL);
        return l;
    }

    <T extends View> T pad(T v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
        return v;
    }

    <T extends View> T add(LinearLayout parent, T v, int w, int h, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(w), dp(h), w == 0 ? 1 : 0);
        lp.topMargin = dp(top);
        parent.addView(v, lp);
        return v;
    }

    <T extends View> T line(LinearLayout parent, T v, int top) {
        return add(parent, v, FULL, FIT, top);
    }

    void gap(LinearLayout l, int n) {
        add(l, new Space(this), n, n, 0);
    }

    void overlay(FrameLayout parent, View v, int w, int h, int gravity, int x, int y) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(w), dp(h), gravity);
        lp.setMargins(dp(x), dp(y), dp(x), dp(y));
        parent.addView(v, lp);
    }

    ScrollView scroll(FrameLayout host, LinearLayout body) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body, FULL, FIT);
        overlay(host, sv, FULL, FULL, CENTER, 0, 0);
        return sv;
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    void card(View v, int radius, int lift) {
        v.setBackground(appearance.panel(dp(radius)));
        v.setClipToOutline(true);
        v.setElevation(dp(lift));
        if (Build.VERSION.SDK_INT >= 28) v.setOutlineSpotShadowColor(0xff527a72);
    }

    TextView label(CharSequence s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2), 1);
        return t;
    }

    TextView center(String s, int size, int color) {
        TextView t = label(s, size, color, true);
        t.setGravity(CENTER);
        return t;
    }

    ImageView icon(int id, int color) {
        ImageView v = new ImageView(this);
        v.setImageResource(id);
        if (color != 0) v.setColorFilter(color);
        return v;
    }

    <T extends View> T tap(T v, Runnable action) {
        v.setForeground(
                new RippleDrawable(
                        android.content.res.ColorStateList.valueOf(0x28008073),
                        null,
                        round(WHITE, 16)));
        v.setOnClickListener(click -> action.run());
        return v;
    }

    ImageView tool(int id, String name, Runnable action) {
        ImageView v = pad(icon(id, INK), 10, 10);
        v.setContentDescription(name);
        return tap(v, action);
    }

    ImageView cover(String key, int radius) {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (radius > 0) card(v, radius, 0);
        v.setImageBitmap(covers.get(key));
        return v;
    }

    TextView button(String title, Runnable action) {
        TextView t = pad(center(title, 16, WHITE), 10, 13);
        t.setBackground(round(GREEN, 28));
        return tap(t, action);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
