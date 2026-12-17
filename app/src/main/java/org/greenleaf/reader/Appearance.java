package org.greenleaf.reader;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.widget.TextView;

import java.io.File;
import java.util.*;

final class Appearance {
    static final int LIQUID = 0, FROST = 1, PAPER = 2, CLASSIC = 3;
    static final String[] STYLES = {"液态玻璃", "毛玻璃", "暖纸", "经典"};
    static final String[] SERIFS = {
        "Lora",
        "Literata",
        "Source Serif 4",
        "EB Garamond",
        "Newsreader",
        "Crimson Pro",
        "Playfair Display",
        "Libre Baskerville",
        "Bitter",
        "Vollkorn"
    };
    static final String[] SANS = {
        "Inter",
        "Nunito",
        "Atkinson Hyperlegible",
        "Lato",
        "Open Sans",
        "Work Sans",
        "Karla",
        "IBM Plex Sans"
    };
    static final String[] MORE = {"JetBrains Mono", "系统默认", "系统衬线", "系统细体", "系统等宽"};
    static final String[] SPACING = {"紧凑", "标准", "宽松"};
    final SharedPreferences prefs;
    private final Context context;
    private final Map<String, Typeface> cache = new HashMap<>();
    int style, size, spacing;
    String face;

    Appearance(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE);
        reload();
    }

    void reload() {
        style = prefs.getInt("theme", LIQUID);
        size = prefs.getInt("font", 20);
        spacing = prefs.getInt("spacing", 1);
        face = prefs.getString("face", "Lora");
    }

    void save() {
        prefs.edit()
                .putInt("theme", style)
                .putInt("font", size)
                .putInt("spacing", spacing)
                .putString("face", face)
                .apply();
    }

    boolean glass() {
        return style == LIQUID || style == FROST;
    }

    int paper() {
        return switch (style) {
            case PAPER -> 0xfffaf2e1;
            case FROST -> 0xfff2f6fa;
            case LIQUID -> 0xfff9fcfb;
            default -> Paper.WHITE;
        };
    }

    Drawable background() {
        int[] colors =
                switch (style) {
                    case LIQUID -> new int[] {0xffc1f4e3, 0xffeef9f4, 0xffd8ebff};
                    case FROST -> new int[] {0xffd3def8, 0xffedf3fc, 0xffd0e6f1};
                    case PAPER -> new int[] {0xfff6e7cd, 0xfffbf6ea};
                    default -> new int[] {0xffdef6ee, 0xfff7faf8, 0xfff7faf8};
                };
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
    }

    GradientDrawable panel(int radius) {
        GradientDrawable d =
                new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        switch (style) {
                            case LIQUID -> new int[] {0xeaffffff, 0x89ffffff, 0xc8f5ffff};
                            case FROST -> new int[] {0xddffffff, 0xddeef5ff};
                            case PAPER -> new int[] {0xfffffcf3, 0xfffffbf0};
                            default -> new int[] {Paper.WHITE, Paper.WHITE};
                        });
        if (glass())
            d.setStroke(
                    Math.max(1, (int) context.getResources().getDisplayMetrics().density),
                    0xeaffffff);
        d.setCornerRadius(radius);
        return d;
    }

    static String asset(String name) {
        return name.toLowerCase(Locale.ROOT).replace(" ", "");
    }

    Typeface font(String name) {
        return cache.computeIfAbsent(
                name,
                key -> {
                    try {
                        if (key.startsWith("local-")) {
                            Typeface t =
                                    new Typeface.Builder(new File(context.getFilesDir(), key))
                                            .build();
                            return t != null ? t : Typeface.SERIF;
                        }
                        return switch (key) {
                            case "系统默认" -> Typeface.DEFAULT;
                            case "系统衬线" -> Typeface.SERIF;
                            case "系统细体" -> Typeface.create("sans-serif-light", Typeface.NORMAL);
                            case "系统等宽" -> Typeface.MONOSPACE;
                            default ->
                                    Typeface.createFromAsset(
                                            context.getAssets(), "fonts/" + asset(key) + ".ttf");
                        };
                    } catch (RuntimeException e) {
                        return Typeface.SERIF;
                    }
                });
    }

    String name(String key) {
        return prefs.getString("filename." + key, key);
    }

    Typeface title() {
        return font("Source Serif 4 Bold");
    }

    void styleText(TextView v) {
        v.setTypeface(font(face));
        v.setTextSize(size);
        v.setTextLocale(Locale.US);
        v.setLineSpacing(
                size
                        * context.getResources().getDisplayMetrics().density
                        * new float[] {.15f, .36f, .60f}[spacing],
                1);
    }
}
