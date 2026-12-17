package org.greenleaf.reader;

import static android.view.Gravity.*;

import static org.greenleaf.reader.Feed.*;
import static org.greenleaf.reader.Paper.*;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.*;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.*;
import android.widget.*;

import java.time.LocalDate;
import java.util.*;

final class Reader {
    private final MainActivity ui;
    private final Article article;
    private final String position;
    private final Set<Integer> translations = new HashSet<>(), notes = new HashSet<>();
    private final Set<Integer> examples = new HashSet<>();

    private final List<Runnable> refresh = new ArrayList<>();
    private final int[] answers;
    private ScrollView scroll;
    private int question = -1;
    private boolean finished;

    Reader(MainActivity ui, Article article) {
        this.ui = ui;
        this.article = article;
        position = "scroll." + article.id();
        loadExpanded(translations, ".translations");
        loadExpanded(notes, ".notes");
        loadExpanded(examples, ".examples");

        answers = new int[article.quiz().size()];
        Arrays.fill(answers, -1);
    }

    // At most 50 paragraphs per article. Store each expanded group as a bit mask.
    private void loadExpanded(Set<Integer> group, String key) {
        long bits = ui.prefs.getLong(position + key, 0);
        for (int i = 0; i < article.paragraphs().size(); i++) {
            if ((bits & (1L << i)) != 0) group.add(i);
        }
    }

    private long expanded(Set<Integer> group) {
        long bits = 0;
        for (int i : group) bits |= 1L << i;
        return bits;
    }

    void save(Bundle out) {
        out.putString("article", article.id());
        out.putInt("question", question);
        out.putIntArray("answers", answers);
        out.putBoolean("finished", finished);
    }

    void restore(Bundle state) {
        int[] previous = state.getIntArray("answers");
        if (previous.length == answers.length) {
            System.arraycopy(previous, 0, answers, 0, answers.length);
            question = state.getInt("question");
            finished = state.getBoolean("finished");
        }
        if (question >= 0) quiz();
        else show();
    }

    void remember() {
        if (question < 0 && scroll != null && scroll.getHeight() > 0 && !finished)
            ui.prefs
                    .edit()
                    .putInt(position, scroll.getScrollY())
                    .putLong(position + ".translations", expanded(translations))
                    .putLong(position + ".notes", expanded(notes))
                    .putLong(position + ".examples", expanded(examples))
                    .apply();
    }

    void back() {
        if (question >= 0 && !finished) {
            question = -1;
            show();
        } else ui.closeArticle();
    }

    private LinearLayout shell() {
        ui.speech.stop();
        ui.page(true);
        FrameLayout frame = new FrameLayout(ui);
        ui.overlay(ui.root, frame, ui.width, FULL, CENTER, 0, 0);
        boolean glass = ui.appearance.glass();
        LinearLayout body = ui.stack();
        body.setPadding(ui.dp(23), ui.dp(glass ? 88 : 77), ui.dp(23), ui.dp(56));
        scroll = ui.scroll(frame, body);
        LinearLayout bar = glass ? new GlassBar(ui, scroll) : ui.row();
        if (!glass) bar.setBackgroundColor(ui.appearance.paper());
        else {
            int paper = ui.appearance.paper();
            View fade = new View(ui);
            fade.setBackground(
                    new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[] {paper, paper, paper, paper, paper & 0x00ffffff}));
            ui.overlay(frame, fade, FULL, 79, TOP, 0, 0);
        }
        bar.setGravity(CENTER_VERTICAL);
        ui.pad(bar, 6, 0);
        ui.overlay(frame, bar, FULL, 54, TOP, glass ? 12 : 0, glass ? 9 : 0);
        ui.add(bar, ui.tool(R.drawable.ic_back, "返回", this::back), 44, 44, 0);
        if (question >= 0) {
            ui.add(bar, ui.center("读后练习", 17, INK), 0, FIT, 0);
            ui.gap(bar, 44);
        } else {
            ui.add(bar, new Space(ui), 0, 1, 0);
            global(bar, "译", "全文翻译", translations);
            global(bar, "精", "全文精讲", notes);
            ui.add(bar, ui.listen(article.speech(), false), 44, 44, 0);
            TextView size = ui.add(bar, ui.center("Aa", 18, INK), 44, 44, 0);
            size.setContentDescription("字体与外观");
            ui.tap(size, ui::settings);
            ui.add(bar, ui.bookmark(article), 44, 44, 0);
        }
        View track = new View(ui);
        ui.overlay(frame, track, FULL, 2, TOP, glass ? 39 : 0, glass ? 61 : 54);
        if (glass) track.setElevation(ui.dp(10));
        track.setBackgroundColor(GREEN);
        track.setPivotX(0);
        track.setScaleX(question < 0 ? 0 : (question + 1f) / answers.length);
        if (question < 0) {
            scroll.setOnScrollChangeListener(
                    (v, x, y, oldX, oldY) -> {
                        track.setScaleX(
                                Math.min(
                                        1f,
                                        y / (float) Math.max(1, body.getHeight() - v.getHeight())));
                        if (glass) ((GlassBar) bar).refresh();
                    });
        }
        return body;
    }

    private void global(LinearLayout bar, String text, String description, Set<Integer> open) {
        TextView t = ui.add(bar, ui.center(text, 17, INK), 44, 44, 0);
        t.setContentDescription(description);
        int count = article.paragraphs().size();
        refresh.add(() -> t.setTextColor(open.size() == count ? GREEN : INK));
        ui.tap(
                t,
                () -> {
                    if (open.size() == count) open.clear();
                    else for (int i = 0; i < count; i++) open.add(i);
                    update();
                });
    }

    // Keep the same passage in view as new font metrics change all preceding heights.
    void reflow() {
        if (scroll.getScrollY() == 0) {
            show();
            return;
        }
        LinearLayout old = (LinearLayout) scroll.getChildAt(0);
        int y = scroll.getScrollY() + ui.dp(80);
        for (int i = 0; i < old.getChildCount(); i++) {
            View block = old.getChildAt(i);
            if (block.getVisibility() == View.GONE || block.getBottom() < y) continue;
            int index = i;
            float percent = (y - block.getTop()) / (float) Math.max(1, block.getHeight());
            show();
            ScrollView next = scroll;
            next.post(
                    () -> {
                        View target = ((LinearLayout) next.getChildAt(0)).getChildAt(index);
                        next.scrollTo(
                                0,
                                target.getTop()
                                        + Math.round(percent * target.getHeight())
                                        - ui.dp(80));
                    });
            return;
        }
        show();
    }

    void show() {
        refresh.clear();

        LinearLayout body = shell();
        TextView headline = ui.line(body, ui.label(article.title(), 32, INK, true), 0);
        headline.setTypeface(ui.appearance.title());
        headline.setLetterSpacing(-0.022f);
        ui.line(
                body,
                ui.label(
                        article.count() + " 词  ·  " + article.level() + "  ·  " + article.topic(),
                        14,
                        GRAY,
                        false),
                14);
        ui.line(
                body,
                ui.label("已标注 " + article.paragraphs().size() + " 个重点词汇与短语", 14, GREEN, false),
                6);
        LinearLayout intro = ui.line(body, ui.row(), 25);
        ui.add(intro, new View(ui), 3, FULL, 0).setBackgroundColor(0xffb6e6d9);
        ui.gap(intro, 13);
        ui.add(intro, ui.label(article.intro(), 16, GRAY, false), 0, FIT, 0)
                .setLineSpacing(ui.dp(6), 1);
        for (int i = 0; i < article.paragraphs().size(); i++) {
            paragraph(body, i, article.paragraphs().get(i));
            if (i == 0) ui.add(body, ui.cover(article.cover(), 12), FULL, (ui.width - 46) / 2, 14);
        }
        ui.line(
                body,
                ui.button(
                        "去做题，完成本篇阅读",
                        () -> {
                            remember();
                            question = 0;
                            quiz();
                        }),
                32);
        update();
        ScrollView sv = scroll;
        sv.post(() -> sv.scrollTo(0, ui.prefs.getInt(position, 0)));
    }

    private void update() {
        for (Runnable r : refresh) r.run();
    }

    private void toggle(Set<Integer> set, int i) {
        if (!set.add(i)) set.remove(i);
        update();
    }

    private void paragraph(LinearLayout body, int index, Passage p) {
        SpannableString sentence = new SpannableString(p.en());
        int start = p.en().indexOf(p.word());
        sentence.setSpan(
                new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                start,
                start + p.word().length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sentence.setSpan(
                new ClickableSpan() {
                    @Override
                    public void updateDrawState(TextPaint paint) {

                        paint.setUnderlineText(true);
                        paint.bgColor = 0xfffff1cd;
                    }

                    @Override
                    public void onClick(View v) {
                        toggle(notes, index);
                    }
                },
                start,
                start + p.word().length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView en = ui.line(body, ui.label(sentence, ui.appearance.size, INK, false), 28);
        en.setMovementMethod(LinkMovementMethod.getInstance());
        ui.appearance.styleText(en);
        LinearLayout tools = ui.line(body, ui.row(), 9);
        TextView tr = ui.add(tools, ui.pad(ui.center("译文", 13, GREEN), 12, 7), FIT, FIT, 0);
        ui.gap(tools, 9);
        TextView note = ui.add(tools, ui.pad(ui.center("精讲卡", 13, GOLD), 12, 7), FIT, FIT, 0);
        TextView zh = ui.line(body, ui.label(p.zh(), 17, GRAY, false), 14);
        zh.setLineSpacing(ui.dp(6), 1);
        LinearLayout card = ui.line(body, ui.wordCard(p, examples, index), 14);
        ui.tap(tr, () -> toggle(translations, index));
        ui.tap(note, () -> toggle(notes, index));
        refresh.add(
                () -> {
                    boolean t = translations.contains(index), n = notes.contains(index);
                    tr.setBackground(ui.round(t ? GREEN : PALE, 18));
                    tr.setTextColor(t ? WHITE : GREEN);
                    note.setBackground(ui.round(n ? GOLD : 0xfffff2d9, 18));
                    note.setTextColor(n ? WHITE : GOLD);
                    zh.setVisibility(t ? View.VISIBLE : View.GONE);
                    card.setVisibility(n ? View.VISIBLE : View.GONE);
                });
    }

    private int score() {
        int right = 0;
        for (int i = 0; i < answers.length; i++)
            if (answers[i] == article.quiz().get(i).answer()) right++;
        return right;
    }

    private void complete() {
        finished = true;
        String day = "day." + LocalDate.now();
        Set<String> read = new HashSet<>(ui.prefs.getStringSet(day, Collections.emptySet()));
        read.add(article.id());
        ui.prefs
                .edit()
                .putStringSet(day, read)
                .putInt("done." + article.id(), score())
                .remove(position)
                .remove(position + ".translations")
                .remove(position + ".notes")
                .remove(position + ".examples")
                .apply();
        quiz();
    }

    private void quiz() {
        LinearLayout body = shell();
        if (finished) {
            body.setGravity(CENTER_HORIZONTAL);
            ui.add(body, ui.icon(R.drawable.ic_check, GREEN), 64, 64, 52);
            ui.line(body, ui.center("本篇阅读已完成", 25, INK), 15);
            ui.line(body, ui.center(article.title(), 18, GRAY), 14);
            ui.line(
                    body,
                    ui.center("答对 " + score() + " / " + answers.length + " 题", 20, GREEN),
                    26);
            ui.line(body, ui.button("返回列表", ui::closeArticle), 42);
            ui.line(
                    body,
                    ui.tap(
                            ui.pad(ui.center("再练一次", 16, GREEN), 0, 13),
                            () -> {
                                question = 0;
                                finished = false;
                                Arrays.fill(answers, -1);
                                quiz();
                            }),
                    12);
            return;
        }
        Quiz q = article.quiz().get(question);
        int choice = answers[question];
        ui.line(
                body,
                ui.label("第 " + (question + 1) + " / " + answers.length + " 题", 15, GREEN, true),
                12);
        ui.line(body, ui.label(q.question(), 24, INK, false), 18)
                .setTypeface(ui.appearance.title());
        ui.gap(body, 16);
        for (int i = 0; i < q.options().size(); i++) {
            int idx = i;
            boolean correct = choice >= 0 && i == q.answer();
            TextView option =
                    ui.line(
                            body,
                            ui.pad(
                                    ui.label(
                                            (char) ('A' + i) + "    " + q.options().get(i),
                                            17,
                                            correct ? GREEN : INK,
                                            correct),
                                    17,
                                    19),
                            12);
            option.setTypeface(ui.appearance.font(ui.appearance.face));
            option.setBackground(
                    ui.round(correct ? PALE : i == choice ? 0xffffe8df : 0xfff2f6f5, 15));
            if (choice < 0)
                ui.tap(
                        option,
                        () -> {
                            answers[question] = idx;
                            quiz();
                        });
        }
        if (choice >= 0) {
            boolean right = choice == q.answer();
            ui.line(
                    body,
                    ui.label(
                            right ? "回答正确" : "正确答案为 " + (char) ('A' + q.answer()),
                            17,
                            right ? GREEN : GOLD,
                            true),
                    26);
            ui.line(body, ui.label(q.why(), 16, GRAY, false), 9).setLineSpacing(ui.dp(6), 1);
            boolean last = question == answers.length - 1;
            ui.line(
                    body,
                    ui.button(
                            last ? "完成阅读" : "下一题",
                            () -> {
                                if (last) complete();
                                else {
                                    question++;
                                    quiz();
                                }
                            }),
                    32);
        }
    }
}
