package org.greenleaf.reader;

import static android.view.Gravity.*;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.util.*;

public final class SettingsActivity extends Paper {
    private ScrollView scroller;
    private TextView sample, faceName, sizeValue;
    private final List<Runnable> changes = new ArrayList<>();
    private static final int PICK = 9;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        render(state == null ? 0 : state.getInt("y"));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("y", scroller.getScrollY());
    }

    private void render(int y) {
        page(false);
        changes.clear();
        LinearLayout screen = stack();
        overlay(root, screen, width, FULL, CENTER, 0, 0);
        LinearLayout header = add(screen, pad(row(), 8, 0), FULL, 56, 0);
        add(header, tool(R.drawable.ic_back, "返回", this::finish), 44, 44, 0);
        add(header, pad(label("设置", 21, INK, true), 6, 0), 0, FIT, 0);
        add(
                header,
                tap(
                        pad(center("恢复默认", 14, GREEN), 12, 10),
                        () -> {
                            appearance.face = "Lora";
                            appearance.style = Appearance.LIQUID;
                            appearance.size = 20;
                            appearance.spacing = 1;
                            appearance.save();
                            render(0);
                        }),
                FIT,
                FIT,
                0);

        scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        LinearLayout body = stack();
        body.setClipToPadding(false);
        body.setPadding(dp(20), 0, dp(20), dp(36));
        scroller.addView(body, FULL, FIT);
        LinearLayout preview = pad(stack(), 18, 15);
        preview.setBackground(round(appearance.paper(), 20));
        LinearLayout title = line(preview, row(), 0);
        add(title, label("阅读预览", 13, GREEN, true), FIT, FIT, 0);
        faceName = add(title, label("", 13, GRAY, false), 0, FIT, 0);
        faceName.setGravity(END);
        faceName.setSingleLine();
        faceName.setEllipsize(TextUtils.TruncateAt.END);
        sample =
                line(
                        preview,
                        label("A thin layer of mist floated above the quiet lake.", 20, INK, false),
                        10);
        sample.setMaxLines(3);
        sample.setEllipsize(TextUtils.TruncateAt.END);
        boolean pin =
                getResources().getConfiguration().screenHeightDp >= 665
                        && getResources().getConfiguration().fontScale < 1.35f;
        if (pin) {
            LinearLayout holder = line(screen, pad(stack(), 20, 10), 0);
            line(holder, preview, 0);
        } else line(body, preview, 10);
        screen.addView(scroller, new LinearLayout.LayoutParams(FULL, 0, 1));

        line(body, label("界面样式", 18, INK, true), 16);
        LinearLayout looks = line(body, row(), 12);
        for (int i = 0; i < Appearance.STYLES.length; i++) {
            int n = i;
            if (i > 0) gap(looks, 7);
            LinearLayout cell = add(looks, stack(), 0, FIT, 0);
            cell.setGravity(CENTER);
            boolean active = appearance.style == i;
            FrameLayout tile = add(cell, new FrameLayout(this), FULL, 57, 0);
            int[] palette =
                    switch (i) {
                        case Appearance.LIQUID -> new int[] {0xff60d5b4, 0xffd8faff, 0xff79baf8};
                        case Appearance.FROST -> new int[] {0xff96abc9, 0xffc8dbee, 0xff94b5cf};
                        case Appearance.PAPER -> new int[] {0xfff2d7a5, 0xfffff5dd};
                        default -> new int[] {0xffeefff6, 0xffb4e3cb};
                    };
            GradientDrawable swatch =
                    new GradientDrawable(GradientDrawable.Orientation.TL_BR, palette);
            swatch.setCornerRadius(dp(14));
            swatch.setStroke(dp(active ? 2 : 1), active ? GREEN : 0xc0ffffff);
            tile.setBackground(swatch);
            View pill = new View(this);
            GradientDrawable shape =
                    round(new int[] {0x64ffffff, 0xccffffff, 0xff907454, 0xff183a34}[i], 15);
            shape.setStroke(dp(1), 0xfaffffff);
            pill.setBackground(shape);
            overlay(tile, pill, FULL, 21, CENTER, 9, 0);
            if (active) {
                ImageView check = pad(icon(R.drawable.ic_check, WHITE), 4, 4);
                check.setBackground(round(GREEN, 14));
                overlay(tile, check, 21, 21, TOP | END, 2, 2);
            }
            line(cell, center(Appearance.STYLES[i], 13, active ? GREEN : INK), 8);
            tap(
                    cell,
                    () -> {
                        appearance.style = n;
                        appearance.save();
                        render(scroller.getScrollY());
                    });
        }
        LinearLayout format = line(body, pad(stack(), 14, 8), 22);
        card(format, 18, 1);
        LinearLayout size = line(format, row(), 0);
        add(size, label("字号", 16, INK, true), 0, FIT, 0);
        step(size, "A−", -1);
        sizeValue = add(size, center("", 17, GREEN), 55, 46, 0);
        step(size, "A+", 1);
        LinearLayout leading = add(format, row(), FULL, 54, 0);
        add(leading, label("行距", 16, INK, true), 0, FIT, 0);
        for (int i = 0; i < Appearance.SPACING.length; i++) {
            int n = i;
            TextView item =
                    add(
                            leading,
                            center(Appearance.SPACING[i], 14, INK),
                            Math.min(63, (width - 135) / 3),
                            38,
                            0);
            changes.add(
                    () -> {
                        boolean active = appearance.spacing == n;
                        item.setTextColor(active ? WHITE : GRAY);
                        item.setBackground(round(active ? GREEN : 0, 21));
                        item.setSelected(active);
                    });
            tap(
                    item,
                    () -> {
                        appearance.spacing = n;
                        update();
                    });
        }
        LinearLayout fontHeader = line(body, row(), 17);
        add(fontHeader, label("英文字体", 18, INK, true), 0, FIT, 0);
        add(fontHeader, tap(center("＋ 导入字体", 14, GREEN), this::pickFont), FIT, 44, 0);
        List<String> local = new ArrayList<>();
        for (String k : appearance.prefs.getAll().keySet())
            if (k.startsWith("filename.local-")) local.add(k.substring("filename.".length()));
        local.sort(Comparator.comparing(appearance::name));
        if (!local.isEmpty()) group(body, "本地字体 · 长按移除", local.toArray(new String[0]));
        group(body, "衬线", Appearance.SERIFS);
        group(body, "无衬线", Appearance.SANS);
        group(body, "等宽与系统", Appearance.MORE);
        update();
        scroller.post(() -> scroller.scrollTo(0, y));
    }

    private void step(LinearLayout row, String text, int delta) {
        TextView t = add(row, center(text, 18, INK), 52, 44, 0);
        changes.add(
                () -> {
                    boolean enabled = delta < 0 ? appearance.size > 15 : appearance.size < 30;
                    t.setEnabled(enabled);
                    t.setAlpha(enabled ? 1 : .35f);
                });
        tap(
                t,
                () -> {
                    appearance.size += delta;
                    update();
                });
    }

    private void update() {
        appearance.save();
        faceName.setText(appearance.name(appearance.face));
        appearance.styleText(sample);
        sizeValue.setText(String.valueOf(appearance.size));
        for (Runnable action : changes) action.run();
    }

    private void group(LinearLayout body, String category, String[] names) {
        line(body, label(category, 13, GRAY, false), 11);
        LinearLayout pair = null;
        for (int i = 0; i < names.length; i++) {
            if (i % 2 == 0) pair = line(body, row(), 9);
            else gap(pair, 10);
            String id = names[i];
            LinearLayout option = add(pair, pad(stack(), 13, 10), 0, FIT, 0);
            LinearLayout head = line(option, row(), 0);
            TextView glyph = add(head, label("Aa", 25, INK, false), 0, FIT, 0);
            glyph.setTypeface(appearance.font(id));
            ImageView mark = add(head, icon(R.drawable.ic_check, GREEN), 20, 20, 0);
            TextView name = line(option, label(appearance.name(id), 13, INK, false), 4);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            changes.add(
                    () -> {
                        boolean active = id.equals(appearance.face);
                        GradientDrawable bg = appearance.panel(dp(16));
                        if (active) bg.setStroke(dp(2), GREEN);
                        option.setBackground(bg);
                        option.setSelected(active);
                        mark.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
                        name.setTextColor(active ? GREEN : INK);
                    });
            tap(
                    option,
                    () -> {
                        appearance.face = id;
                        update();
                    });
            if (id.startsWith("local-"))
                option.setOnLongClickListener(
                        v -> {
                            new AlertDialog.Builder(this)
                                    .setTitle("移除 " + appearance.name(id) + "？")
                                    .setMessage("仅删除应用内的副本，原文件会保留。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton(
                                            "移除",
                                            (d, b) -> {
                                                if (!deleteFile(id)) {
                                                    toast("无法移除字体");
                                                    return;
                                                }
                                                if (appearance.face.equals(id))
                                                    appearance.face = "Lora";
                                                appearance
                                                        .prefs
                                                        .edit()
                                                        .remove("filename." + id)
                                                        .apply();
                                                render(scroller.getScrollY());
                                            })
                                    .show();
                            return true;
                        });
        }
        if (names.length % 2 != 0) {
            gap(pair, 10);
            add(pair, new Space(this), 0, 1, 0);
        }
    }

    private void pickFont() {
        Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*");
        try {
            startActivityForResult(intent, PICK);
        } catch (ActivityNotFoundException e) {
            toast("当前设备没有文件选择器");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null)
            return;
        Uri uri = data.getData();
        toast("正在导入字体…");
        new Thread(
                        () -> {
                            String key = "local-" + UUID.randomUUID();
                            File file = new File(getFilesDir(), key);
                            try {
                                String label = "本地字体";
                                try (Cursor c =
                                        getContentResolver()
                                                .query(
                                                        uri,
                                                        new String[] {OpenableColumns.DISPLAY_NAME},
                                                        null,
                                                        null,
                                                        null)) {
                                    if (c != null && c.moveToFirst() && !c.isNull(0))
                                        label =
                                                c.getString(0)
                                                        .replaceFirst("(?i)\\.(ttf|otf)$", "");
                                }
                                try (InputStream in = getContentResolver().openInputStream(uri);
                                        OutputStream out = new FileOutputStream(file)) {
                                    if (in == null) throw new IOException();
                                    byte[] buf = new byte[8192];
                                    int read, total = 0;
                                    while ((read = in.read(buf)) != -1) {
                                        total += read;
                                        if (total > 32 * 1024 * 1024) throw new IOException();
                                        out.write(buf, 0, read);
                                    }
                                }
                                Typeface type = new Typeface.Builder(file).build();
                                if (type == null) throw new IOException();
                                Paint paint = new Paint();
                                paint.setTypeface(type);
                                if (!paint.hasGlyph("A") || !paint.hasGlyph("a"))
                                    throw new IOException();
                                appearance.prefs.edit().putString("filename." + key, label).apply();
                                runOnUiThread(
                                        () -> {
                                            if (isDestroyed()) return;
                                            appearance.face = key;
                                            render(0);
                                            toast("已应用本地字体");
                                        });
                            } catch (IOException | RuntimeException ex) {
                                deleteFile(key);
                                runOnUiThread(() -> toast("请选择有效的 TTF 或 OTF 字体文件，最大 32 MB"));
                            }
                        },
                        "font-import")
                .start();
    }
}
