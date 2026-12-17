package org.greenleaf.reader;

import android.content.Context;
import android.security.NetworkSecurityPolicy;
import android.util.AtomicFile;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Feed {
    record Passage(
            String en,
            String zh,
            String word,
            String ipa,
            String meaning,
            String note,
            String example) {
        static Passage parse(JSONObject o) throws JSONException {
            Passage p =
                    new Passage(
                            field(o, "en"),
                            field(o, "zh"),
                            field(o, "word"),
                            field(o, "ipa"),
                            field(o, "meaning"),
                            field(o, "note"),
                            field(o, "example"));
            if (!p.en.contains(p.word)) throw new JSONException("Missing keyword");
            return p;
        }

        String encode() {
            try {
                return new JSONObject()
                        .put("en", en)
                        .put("zh", zh)
                        .put("word", word)
                        .put("ipa", ipa)
                        .put("meaning", meaning)
                        .put("note", note)
                        .put("example", example)
                        .toString();
            } catch (JSONException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }

    record Quiz(String question, List<String> options, int answer, String why) {}

    record Article(
            String id,
            String title,
            String subtitle,
            String level,
            String topic,
            String cover,
            String intro,
            List<Passage> paragraphs,
            List<Quiz> quiz) {
        int count() {
            int n = 0;
            for (Passage p : paragraphs) n += p.en.split("\\s+").length;
            return n;
        }

        String speech() {
            StringBuilder s = new StringBuilder(title).append(". ");
            for (Passage p : paragraphs) s.append(p.en).append(' ');
            return s.toString();
        }
    }

    private static String field(JSONObject obj, String key) throws JSONException {
        if (!(obj.get(key) instanceof String s) || s.trim().isEmpty() || s.length() > 3000)
            throw new JSONException("Invalid " + key);
        return s.trim();
    }

    static List<Article> parse(String data) throws JSONException {
        JSONArray items = new JSONArray(data);
        if (items.length() < 1 || items.length() > 100)
            throw new JSONException("Invalid feed size");
        List<Article> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i);
            String id = field(o, "id");
            if (!id.matches("[A-Za-z0-9_-]{1,64}") || !ids.add(id))
                throw new JSONException("Invalid id");
            List<Passage> paragraphs = new ArrayList<>();
            JSONArray ps = o.getJSONArray("paragraphs");
            for (int j = 0; j < ps.length(); j++)
                paragraphs.add(Passage.parse(ps.getJSONObject(j)));
            List<Quiz> quiz = new ArrayList<>();
            JSONArray qs = o.getJSONArray("quiz");
            for (int j = 0; j < qs.length(); j++) {
                JSONObject q = qs.getJSONObject(j);
                JSONArray choices = q.getJSONArray("options");
                List<String> options = new ArrayList<>();
                for (int k = 0; k < choices.length(); k++) {
                    if (!(choices.get(k) instanceof String s) || s.trim().isEmpty())
                        throw new JSONException("Invalid option");
                    options.add(s);
                }
                int answer = q.getInt("answer");
                if (options.size() < 2
                        || options.size() > 6
                        || answer < 0
                        || answer >= options.size()
                        || !Integer.valueOf(answer).equals(q.get("answer")))
                    throw new JSONException("Invalid quiz");
                quiz.add(new Quiz(field(q, "question"), options, answer, field(q, "why")));
            }
            if (paragraphs.isEmpty()
                    || paragraphs.size() > 50
                    || quiz.isEmpty()
                    || quiz.size() > 20) throw new JSONException("Invalid article size");
            result.add(
                    new Article(
                            id,
                            field(o, "title"),
                            field(o, "subtitle"),
                            field(o, "level"),
                            field(o, "topic"),
                            field(o, "cover"),
                            field(o, "intro"),
                            paragraphs,
                            quiz));
        }
        return result;
    }

    private final List<Article> samples;
    private final AtomicFile cache;

    Feed(Context context) {
        cache = new AtomicFile(new File(context.getFilesDir(), "articles"));
        try (InputStream in = context.getAssets().open("articles.json")) {
            samples = parse(read(in));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    List<Article> load(String url) {
        if (!url.isEmpty()) {
            try (InputStream in = cache.openRead()) {
                String saved = read(in);
                if (saved.startsWith(url + "\n")) return parse(saved.substring(url.length() + 1));
            } catch (IOException | JSONException ignored) {
                /* Offline first run. */
            }
        }
        return samples;
    }

    static URL endpoint(String address) throws MalformedURLException {
        URL url = new URL(address);
        if (url.getHost().isEmpty()
                || url.getUserInfo() != null
                || (!url.getProtocol().equals("https")
                        && !(url.getProtocol().equals("http")
                                && url.getHost().equals("127.0.0.1")
                                && NetworkSecurityPolicy.getInstance()
                                        .isCleartextTrafficPermitted("127.0.0.1"))))
            throw new MalformedURLException();
        return url;
    }

    List<Article> fetch(String address) throws IOException, JSONException {
        HttpURLConnection conn = (HttpURLConnection) endpoint(address).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("Accept", "application/json");
        try {
            if (conn.getResponseCode() != 200)
                throw new IOException("HTTP " + conn.getResponseCode());
            String json;
            try (InputStream in = conn.getInputStream()) {
                json = read(in);
            }
            List<Article> next = parse(json);
            FileOutputStream out = cache.startWrite();
            try {
                out.write((address + "\n" + json).getBytes(StandardCharsets.UTF_8));
                cache.finishWrite(out);
            } catch (IOException e) {
                cache.failWrite(out);
                throw e;
            }
            return next;
        } finally {
            conn.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) {
            if (buf.size() + n > 2097152) throw new IOException("Feed too large");
            buf.write(chunk, 0, n);
        }
        return buf.toString("UTF-8");
    }
}
