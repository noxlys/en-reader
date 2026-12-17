package org.greenleaf.reader;

import android.speech.tts.*;
import android.widget.ImageView;

import java.util.Locale;

final class Speech {
    private final Paper host;
    private TextToSpeech tts;
    private ImageView current;
    private int original, session;
    private boolean ready;

    Speech(Paper host) {
        this.host = host;
    }

    void play(String text, ImageView button, int icon) {
        boolean same = current == button;
        stop();
        if (same) return;
        current = button;
        original = icon;
        button.setImageResource(R.drawable.ic_stop);
        int run = session;
        if (ready) {
            speak(text, run);
            return;
        }
        if (tts != null) tts.shutdown();
        tts =
                new TextToSpeech(
                        host,
                        status ->
                                host.runOnUiThread(
                                        () -> {
                                            if (run != session) return;
                                            if (status != TextToSpeech.SUCCESS
                                                    || tts.setLanguage(Locale.US) < 0) {
                                                fail();
                                                return;
                                            }
                                            ready = true;
                                            tts.setOnUtteranceProgressListener(
                                                    new UtteranceProgressListener() {
                                                        public void onStart(String id) {}

                                                        public void onDone(String id) {
                                                            finish(id, false);
                                                        }

                                                        public void onError(String id) {
                                                            finish(id, true);
                                                        }
                                                    });
                                            speak(text, run);
                                        }));
    }

    private void speak(String text, int run) {
        int limit = TextToSpeech.getMaxSpeechInputLength() - 1;
        while (text.length() > limit) {
            int end = text.lastIndexOf(' ', limit);
            if (end <= 0) end = limit;
            if (tts.speak(text.substring(0, end), TextToSpeech.QUEUE_ADD, null, "part" + run) < 0) {
                fail();
                return;
            }
            text = text.substring(end);
        }
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, "last" + run) < 0) fail();
    }

    private void finish(String id, boolean error) {
        host.runOnUiThread(
                () -> {
                    if (error && (("part" + session).equals(id) || ("last" + session).equals(id)))
                        fail();
                    else if (("last" + session).equals(id)) stop();
                });
    }

    private void fail() {
        stop();
        host.toast("无法朗读，请在系统设置中安装英文语音引擎和语音包");
    }

    void stop() {
        session++;
        if (ready) tts.stop();
        if (current != null) current.setImageResource(original);
        current = null;
    }

    void release() {
        stop();
        if (tts != null) tts.shutdown();
    }
}
