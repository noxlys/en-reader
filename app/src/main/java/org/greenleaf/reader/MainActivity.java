package org.greenleaf.reader;

import static android.view.Gravity.*;

import static org.greenleaf.reader.Feed.*;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import org.json.*;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Paper {
    private static final String[] TABS = {"今日", "发现", "生词本", "我的"};
    private static final int[] ICONS = {
        R.drawable.ic_book, R.drawable.ic_compass, R.drawable.ic_vocab, R.drawable.ic_person
    };
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private Feed feed;
    private List<Article> articles;
    private int tab, menuY;
    private String filter = "全部", query = "";
    private boolean syncing;
    private ScrollView menu;
    private Reader reader;
    SharedPreferences prefs;
    Speech speech;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("library", MODE_PRIVATE);
        feed = new Feed(this);
        speech = new Speech(this);
        articles = feed.load(source());
        if (state != null) {
            tab = state.getInt("tab");
            menuY = state.getInt("menuY");
            filter = state.getString("filter", "全部");
            query = state.getString("query", "");
            for (Article a : articles)
                if (a.id().equals(state.getString("article"))) {
                    reader = new Reader(this, a);
                    reader.restore(state);
                }
        }
        if (reader == null) showMenu();
        if (!source().isEmpty()) sync(source(), false);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putInt("menuY", reader == null ? menu.getScrollY() : menuY);
        out.putString("query", query);
        out.putString("filter", filter);
        if (reader != null) reader.save(out);
    }

    @Override
    protected void onPause() {
        if (reader != null) reader.remember();
        speech.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        speech.release();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (reader != null) reader.back();
        else if (tab != 0) select(0);
        else super.onBackPressed();
    }

    void closeArticle() {
        reader.remember();
        reader = null;
        showMenu();
    }

    private void open(Article a) {
        hideKeyboard();
        menuY = menu.getScrollY();
        reader = new Reader(this, a);
        reader.show();
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    private void select(int i) {
        tab = i;
        query = "";
        filter = "全部";
        menuY = 0;
        showMenu();
    }

    void settings() {
        startActivityForResult(new Intent(this, SettingsActivity.class), 17);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 17) {
            appearance.reload();
            if (reader != null) reader.reflow();
            else {
                menuY = menu.getScrollY();
                showMenu();
            }
        }
    }

    private void showMenu() {
        hideKeyboard();
        speech.stop();
        page(false);
        FrameLayout host = new FrameLayout(this);
        overlay(root, host, width, FULL, CENTER, 0, 0);
        LinearLayout body = stack();
        body.setPadding(dp(20), dp(12), dp(20), dp(120));
        menu = scroll(host, body);
        body.setClipToPadding(false);
        if (tab == 0) home(body);
        else {
            line(body, pad(label(TABS[tab], 28, INK, true), 0, 12), 0);
            if (tab == 1) discover(body);
            else if (tab == 2) vocabulary(body);
            else profile(body);
        }
        boolean glass = appearance.glass();
        LinearLayout bar;
        if (glass) {
            bar = pad(new GlassBar(this, menu), 6, 6);
        } else {
            View fade = new View(this);
            int base = appearance.paper();
            fade.setBackground(
                    new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[] {base & 0x00ffffff, base}));
            overlay(host, fade, FULL, 101, BOTTOM, 0, 0);
            bar = pad(row(), 7, 7);
            card(bar, 38, 12);
            bar.setBackground(
                    round(appearance.style == Appearance.PAPER ? 0xff524334 : 0xff143936, 38));
        }
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            boolean active = i == tab;
            int fg = glass ? (active ? WHITE : INK) : active ? 0xff123833 : 0xfff4fffb;
            LinearLayout item = stack();
            item.setGravity(CENTER);
            add(item, icon(ICONS[i], fg), 22, 22, 0);
            line(item, center(TABS[i], 11, fg), 3);
            if (active) {
                if (glass) {
                    GradientDrawable lens =
                            new GradientDrawable(
                                    GradientDrawable.Orientation.TOP_BOTTOM,
                                    appearance.style == Appearance.LIQUID
                                            ? new int[] {0xff39b4a1, 0xff008273, 0xff006e62}
                                            : new int[] {0xff486a82, 0xff375974});
                    lens.setCornerRadius(dp(28));
                    lens.setStroke(dp(1), 0x91ffffff);
                    item.setBackground(lens);
                    if (appearance.style == Appearance.LIQUID) {
                        item.setScaleX(.83f);
                        item.setScaleY(.92f);
                        item.animate()
                                .scaleX(1)
                                .scaleY(1)
                                .setDuration(340)
                                .setInterpolator(
                                        new android.view.animation.OvershootInterpolator(1.7f))
                                .start();
                    }
                } else
                    item.setBackground(
                            round(
                                    appearance.style == Appearance.PAPER ? 0xfff5d9ac : 0xff95eed0,
                                    28));
            }
            item.setSelected(active);
            add(bar, tap(item, () -> select(n)), 0, 54, 0);
        }
        overlay(host, bar, Math.min(372, width - 44), FIT, BOTTOM | CENTER_HORIZONTAL, 0, 14);
        int y = menuY;
        ScrollView sv = menu;
        sv.post(() -> sv.scrollTo(0, y));
    }

    ImageView bookmark(Article a) {
        String key = "saved." + a.id();
        ImageView v = pad(icon(R.drawable.ic_bookmark, INK), 10, 10);
        Runnable update =
                () -> {
                    boolean saved = prefs.getBoolean(key, false);
                    v.setContentDescription(saved ? "取消收藏" : "收藏文章");
                    v.setImageResource(saved ? R.drawable.ic_marked : R.drawable.ic_bookmark);
                    v.setColorFilter(saved ? GREEN : INK);
                };
        update.run();
        return tap(
                v,
                () -> {
                    prefs.edit().putBoolean(key, !prefs.getBoolean(key, false)).apply();
                    update.run();
                    toast(prefs.getBoolean(key, false) ? "已加入我的收藏" : "已取消收藏");
                });
    }

    ImageView listen(String text, boolean word) {
        int id = word ? R.drawable.ic_volume : R.drawable.ic_headphones;
        ImageView v = pad(icon(id, word ? GOLD : GREEN), 10, 10);
        v.setContentDescription(word ? "单词发音" : "朗读全文");
        return tap(v, () -> speech.play(text, v, id));
    }

    private void home(LinearLayout body) {
        LinearLayout header = line(body, row(), 0);
        java.time.LocalDate day = java.time.LocalDate.now();
        TextView date =
                add(
                        header,
                        label(
                                day.format(
                                        java.time.format.DateTimeFormatter.ofPattern(
                                                "MMM d", Locale.ENGLISH)),
                                27,
                                INK,
                                false),
                        FIT,
                        FIT,
                        0);
        date.setTypeface(appearance.title());
        gap(header, 10);
        add(
                header,
                label(
                        day.format(
                                java.time.format.DateTimeFormatter.ofPattern("EEEE", Locale.CHINA)),
                        14,
                        GRAY,
                        false),
                0,
                FIT,
                0);
        add(header, tool(R.drawable.ic_search, "搜索文章", this::search), 44, 44, 0);
        add(header, tool(R.drawable.ic_calendar, "阅读记录", this::history), 44, 44, 0);
        Article a = articles.get(0);
        LinearLayout hero = line(body, stack(), 16);
        card(hero, 23, 4);
        FrameLayout art = add(hero, new FrameLayout(this), FULL, (width - 40) / 2, 0);
        overlay(art, cover(a.cover(), 0), FULL, FULL, CENTER, 0, 0);
        LinearLayout tag = pad(row(), 11, 6);
        tag.setBackground(round(0xf5ffffff, 20));
        add(tag, icon(R.drawable.ic_sun, GREEN), 16, 16, 0);
        gap(tag, 5);
        add(tag, label("今日精读", 13, GREEN, true), FIT, FIT, 0);
        overlay(art, tag, FIT, FIT, TOP | START, 15, 15);
        ImageView saved = pad(bookmark(a), 8, 8);
        saved.setBackground(round(0xebffffff, 24));
        overlay(art, saved, 37, 37, TOP | END, 14, 13);
        LinearLayout detail = line(hero, pad(stack(), 19, 18), 0);
        TextView title = line(detail, label(a.title(), 26, INK, true), 0);
        title.setTypeface(appearance.title());
        title.setLetterSpacing(-0.02f);
        line(detail, label(a.subtitle(), 15, GRAY, false), 6);
        LinearLayout meta = line(detail, row(), 14);
        TextView level = pad(label(a.level(), 12, GREEN, true), 8, 3);
        level.setBackground(round(PALE, 6));
        add(meta, level, FIT, FIT, 0);
        add(
                meta,
                label("   " + a.topic() + "   ·   " + a.count() + " 词   ·   ", 13, GRAY, false),
                FIT,
                FIT,
                0);
        add(meta, icon(R.drawable.ic_clock, GRAY), 15, 15, 0);
        add(
                meta,
                label(" " + Math.max(1, (a.count() + 59) / 60) + " 分钟", 13, GRAY, false),
                FIT,
                FIT,
                0);
        LinearLayout actions = line(detail, row(), 18);
        LinearLayout start = add(actions, row(), 0, 48, 0);
        start.setBackground(round(GREEN, 26));
        start.setGravity(CENTER);
        String cta = prefs.getInt("scroll." + a.id(), 0) > 0 ? "继续阅读" : done(a) ? "再次阅读" : "开始阅读";
        add(start, center(cta, 16, WHITE), FIT, FIT, 0);
        gap(start, 9);
        add(start, icon(R.drawable.ic_arrow, WHITE), 19, 19, 0);
        gap(actions, 12);
        ImageView listen = pad(listen(a.speech(), false), 12, 12);
        listen.setBackground(round(PALE, 26));
        add(actions, listen, 48, 48, 0);
        tap(hero, () -> open(a));
        tap(start, () -> open(a));
        if (articles.size() > 1) {
            LinearLayout section = line(body, row(), 20);
            add(section, label("精选文章", 20, INK, true), 0, FIT, 0);
            LinearLayout all = add(section, tap(row(), () -> select(1)), FIT, 42, 0);
            add(all, label("查看全部", 13, GRAY, false), FIT, FIT, 0);
            add(all, icon(R.drawable.ic_next, GRAY), 16, 16, 0);
            for (int i = 1; i < Math.min(articles.size(), 5); i++) listing(body, articles.get(i));
        }
    }

    private boolean done(Article a) {
        return prefs.contains("done." + a.id());
    }

    private void listing(LinearLayout list, Article a) {
        LinearLayout item = pad(row(), 0, 13);
        add(item, cover(a.cover(), 13), 96, 82, 0);
        gap(item, 15);
        LinearLayout desc = add(item, stack(), 0, FIT, 0);
        line(desc, label(a.title(), 18, INK, false), 0).setTypeface(appearance.title());
        line(desc, label(a.subtitle(), 13, GRAY, false), 5);
        line(
                desc,
                label(
                        a.level()
                                + "  ·  "
                                + a.count()
                                + " 词  ·  "
                                + a.topic()
                                + (done(a) ? "  ·  已读" : ""),
                        12,
                        GREEN,
                        false),
                8);
        line(list, tap(item, () -> open(a)), 0);
        View divider = add(list, new View(this), FULL, 1, 0);
        divider.setBackgroundColor(RULE);
    }

    private EditText searchBox;

    private void search() {
        select(1);
        searchBox.requestFocus();
        searchBox.post(
                () -> getSystemService(InputMethodManager.class).showSoftInput(searchBox, 0));
    }

    private void discover(LinearLayout body) {
        searchBox = new EditText(this);
        searchBox.setText(query);
        searchBox.setSingleLine();
        searchBox.setHint("搜索英文标题、中文或主题");
        searchBox.setTextSize(15);
        searchBox.setBackground(round(WHITE, 16));
        add(body, pad(searchBox, 16, 8), FULL, 50, 8);
        HorizontalScrollView strip = line(body, new HorizontalScrollView(this), 14);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = row();
        strip.addView(filters);
        LinkedHashSet<String> levels = new LinkedHashSet<>(Arrays.asList("全部", "收藏"));
        for (Article a : articles) levels.add(a.level());
        if (!levels.contains(filter)) filter = "全部";
        for (String f : levels) {
            boolean active = f.equals(filter);
            TextView t = pad(center(f, 14, active ? WHITE : GRAY), 15, 9);
            t.setBackground(round(active ? GREEN : WHITE, 22));
            add(
                    filters,
                    tap(
                            t,
                            () -> {
                                filter = f;
                                menuY = 0;
                                showMenu();
                            }),
                    FIT,
                    FIT,
                    0);
            gap(filters, 8);
        }
        LinearLayout results = line(body, stack(), 12);
        Runnable update =
                () -> {
                    results.removeAllViews();
                    String q = query.trim().toLowerCase(Locale.ROOT);
                    for (Article a : articles) {
                        if (filter.equals("收藏")
                                ? !prefs.getBoolean("saved." + a.id(), false)
                                : !filter.equals("全部") && !filter.equals(a.level())) continue;
                        if ((a.title() + a.subtitle() + a.topic())
                                .toLowerCase(Locale.ROOT)
                                .contains(q)) listing(results, a);
                    }
                    if (results.getChildCount() == 0)
                        line(
                                results,
                                center(
                                        filter.equals("收藏") && q.isEmpty()
                                                ? "点文章右上角的书签，收藏后在这里阅读"
                                                : "没有找到匹配的文章",
                                        14,
                                        GRAY),
                                40);
                };
        update.run();
        searchBox.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    public void afterTextChanged(Editable s) {
                        query = s.toString();
                        update.run();
                    }
                });
    }

    private List<String> keys(String prefix) {
        List<String> result = new ArrayList<>();
        for (String k : prefs.getAll().keySet()) if (k.startsWith(prefix)) result.add(k);
        Collections.sort(result);
        return result;
    }

    private void vocabulary(LinearLayout body) {
        List<String> words = keys("word.");
        if (words.isEmpty()) {
            LinearLayout box = line(body, pad(stack(), 20, 30), 26);
            card(box, 22, 2);
            box.setGravity(CENTER_HORIZONTAL);
            add(box, icon(R.drawable.ic_vocab, GREEN), 44, 44, 0);
            line(box, center("还没有生词", 19, INK), 20);
            line(box, center("点正文中的重点词，就能查看释义并收藏", 14, GRAY), 12);
            line(box, button("去选一篇文章", () -> select(1)), 30);
        } else {
            line(body, label("已收藏 " + words.size() + " 个词和短语", 14, GRAY, false), 4);
            for (String k : words)
                try {
                    line(
                            body,
                            wordCard(
                                    Passage.parse(new JSONObject(prefs.getString(k, ""))),
                                    null,
                                    -1),
                            18);
                } catch (JSONException ignored) {
                    /* Ignore incompatible older entries. */
                }
        }
    }

    LinearLayout wordCard(Passage p, Set<Integer> examples, int index) {
        boolean library = examples == null;
        LinearLayout box = pad(stack(), 17, 14);
        box.setBackground(round(0xfffff6e6, 16));
        LinearLayout head = line(box, row(), 0);
        add(head, label(p.word(), 21, INK, true), 0, FIT, 0);
        add(head, listen(p.word(), true), 42, 42, 0);
        String key = "word." + p.word().toLowerCase(Locale.ROOT);
        TextView save = add(head, center("", 13, GOLD), FIT, 42, 0);
        Runnable state = () -> save.setText(prefs.contains(key) ? "已收藏" : "＋ 生词本");
        state.run();
        tap(
                save,
                () -> {
                    if (prefs.contains(key)) {
                        prefs.edit().remove(key).apply();
                        toast("已移出生词本");
                        if (library) {
                            menuY = menu.getScrollY();
                            showMenu();
                        }
                    } else {
                        prefs.edit().putString(key, p.encode()).apply();
                        toast("已加入生词本");
                    }
                    state.run();
                });
        line(box, label(p.ipa(), 14, GOLD, false), 0);
        line(box, label("文中释义    " + p.meaning(), 15, INK, true), 14);
        line(box, label(p.note(), 15, 0xff675844, false), 12).setLineSpacing(dp(5), 1);
        TextView example = line(box, label(p.example(), 16, GOLD, false), 12);
        example.setTypeface(appearance.font(appearance.face));
        if (library) return box;
        boolean open = examples.contains(index);
        example.setVisibility(open ? View.VISIBLE : View.GONE);
        TextView toggle = line(box, pad(center(open ? "收起例句" : "展开例句", 13, GOLD), 0, 9), 5);
        tap(
                toggle,
                () -> {
                    boolean show = example.getVisibility() != View.VISIBLE;
                    if (show) examples.add(index);
                    else examples.remove(index);
                    example.setVisibility(show ? View.VISIBLE : View.GONE);
                    toggle.setText(show ? "收起例句" : "展开例句");
                });
        return box;
    }

    private void history() {
        List<String> days = keys("day.");
        Collections.reverse(days);
        StringBuilder log = new StringBuilder();
        for (String k : days)
            log.append(k.substring(4))
                    .append("      完成 ")
                    .append(prefs.getStringSet(k, Collections.emptySet()).size())
                    .append(" 篇\n");
        new AlertDialog.Builder(this)
                .setTitle("阅读记录")
                .setMessage(days.isEmpty() ? "完成一篇文章的读后练习，就会记录当天的阅读。" : log.toString().trim())
                .setPositiveButton("知道了", null)
                .show();
    }

    private void setting(LinearLayout body, int iconId, String title, Runnable action) {
        LinearLayout r = pad(row(), 16, 18);
        card(r, 16, 1);
        add(r, icon(iconId, GREEN), 22, 22, 0);
        gap(r, 13);
        add(r, label(title, 16, INK, true), 0, FIT, 0);
        add(r, icon(R.drawable.ic_next, GRAY), 16, 16, 0);
        line(body, tap(r, action), 12);
    }

    private void profile(LinearLayout body) {
        LinearLayout stats = line(body, pad(row(), 12, 26), 14);
        card(stats, 20, 3);
        for (String[] entry :
                new String[][] {{"day.", "阅读天数"}, {"done.", "读完文章"}, {"word.", "收藏生词"}}) {
            LinearLayout s = add(stats, stack(), 0, FIT, 0);
            line(s, center("" + keys(entry[0]).size(), 27, GREEN), 0);
            line(s, center(entry[1], 13, GRAY), 8);
        }
        gap(body, 12);
        setting(body, R.drawable.ic_calendar, "阅读记录", this::history);
        setting(
                body,
                R.drawable.ic_bookmark,
                "我的收藏",
                () -> {
                    tab = 1;
                    filter = "收藏";
                    query = "";
                    menuY = 0;
                    showMenu();
                });
        setting(body, R.drawable.ic_settings, "设置", this::settings);
        setting(body, R.drawable.ic_compass, "文章来源", this::configure);
        if (!source().isEmpty())
            setting(
                    body,
                    R.drawable.ic_compass,
                    syncing ? "正在同步…" : "立即同步",
                    () -> sync(source(), true));
        line(
                body,
                label(source().isEmpty() ? "当前使用内置文章" : "已设置服务器，启动时自动拉取文章", 14, GRAY, false),
                16);
        line(body, center("青页阅读   0.2.0   ·   MIT License", 12, GRAY), 46);
    }

    private String source() {
        return prefs.getString("source", "");
    }

    private void configure() {
        if (syncing) {
            toast("正在同步，请稍后再试");
            return;
        }
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setText(source());
        input.setHint("https://example.org/articles.json");
        input.setTextSize(15);
        LinearLayout field = pad(stack(), 22, 6);
        line(field, input, 4);
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("文章来源")
                        .setMessage("填写文章列表的 HTTPS 地址。同步成功后会替换当前列表，请勿填写 AI 密钥。")
                        .setView(field)
                        .setPositiveButton("同步", null)
                        .setNegativeButton("取消", null)
                        .setNeutralButton(
                                "使用内置",
                                (d, w) -> {
                                    prefs.edit().remove("source").apply();
                                    articles = feed.load("");
                                    showMenu();
                                })
                        .create();
        dialog.show();
        dialog.getButton(-1)
                .setOnClickListener(
                        v -> {
                            String url = input.getText().toString().trim();
                            try {
                                Feed.endpoint(url);
                            } catch (Exception e) {
                                input.setError("请输入有效的 HTTPS 地址");
                                return;
                            }
                            dialog.dismiss();
                            sync(url, true);
                        });
    }

    private void sync(String address, boolean manual) {
        if (syncing) return;
        syncing = true;
        if (manual) showMenu();
        io.execute(
                () -> {
                    try {
                        List<Article> next = feed.fetch(address);
                        if (manual) prefs.edit().putString("source", address).apply();
                        runOnUiThread(
                                () -> {
                                    if (isDestroyed()) return;
                                    syncing = false;
                                    articles = next;
                                    if (reader == null) {
                                        menuY = menu.getScrollY();
                                        showMenu();
                                    }
                                    if (manual) toast("已同步 " + next.size() + " 篇文章");
                                });
                    } catch (Exception e) {
                        runOnUiThread(
                                () -> {
                                    if (isDestroyed()) return;
                                    syncing = false;
                                    if (tab == 3 && reader == null) showMenu();
                                    toast(
                                            e instanceof JSONException
                                                    ? "文章格式有误，保留原有内容"
                                                    : "同步失败，保留原有内容");
                                });
                    }
                });
    }
}
