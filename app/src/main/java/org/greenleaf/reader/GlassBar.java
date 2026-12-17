package org.greenleaf.reader;

import android.graphics.*;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Samples only the strip directly behind the controls. Text and icons stay at full resolution. */
@android.annotation.SuppressLint(
        "ViewConstructor") // Requires a live scroll source, never XML-inflated.
final class GlassBar extends LinearLayout {
    private final ScrollView source;
    private final boolean liquid;
    private final int scale, base;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final float rim;
    private Bitmap sample;
    private Canvas offscreen;
    private int w, h;
    private int[] pixels, tmp, warp;
    private Shader sheen, edge;
    private boolean dirty = true;

    GlassBar(Paper host, ScrollView source) {
        super(host);
        this.source = source;
        liquid = host.appearance.style == Appearance.LIQUID;
        scale = host.dp(liquid ? 2 : 3);
        rim = host.getResources().getDisplayMetrics().density;
        base = host.appearance.paper();
        setWillNotDraw(false);
        setOutlineProvider(
                new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(android.view.View view, Outline outline) {
                        outline.setRoundRect(
                                0, 0, view.getWidth(), view.getHeight(), view.getHeight() * .5f);
                        outline.setAlpha(.8f);
                    }
                });
        setClipToOutline(true);
        setElevation(host.dp(9));
        if (android.os.Build.VERSION.SDK_INT >= 28) setOutlineSpotShadowColor(0xff375960);
        source.setOnScrollChangeListener((v, x, y, ox, oy) -> refresh());
        source.getChildAt(0)
                .addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> refresh());
    }

    void refresh() {
        dirty = true;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldW, int oldH) {
        if (width == 0 || height == 0) return;
        w = Math.max(2, width / scale);
        h = Math.max(2, height / scale);
        sample = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        offscreen = new Canvas(sample);
        pixels = new int[w * h];
        tmp = new int[w * h];
        warp = new int[w * h];
        // Bend the sampled background inwards at the curved edge of the lens.
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float radius = h * .5f;
                float dx = x - Math.max(radius, Math.min(w - radius, x)), dy = y - radius;
                float d = (float) Math.hypot(dx, dy) / radius;
                float factor = liquid ? .53f * (float) Math.pow(Math.min(1, d), 4) : 0;
                warp[y * w + x] = Math.round(y - dy * factor) * w + Math.round(x - dx * factor);
            }
        bounds.set(rim / 2, rim / 2, width - rim / 2, height - rim / 2);
        sheen =
                new LinearGradient(
                        0,
                        0,
                        0,
                        height,
                        liquid
                                ? new int[] {
                                    0xffffffff,
                                    0xabe0fbfa,
                                    0x83ffffff,
                                    0x80ffffff,
                                    0x959ad6cc,
                                    0xfcffffff
                                }
                                : new int[] {0xccffffff, 0xa3d7e4f9},
                        null,
                        Shader.TileMode.CLAMP);
        edge =
                new LinearGradient(
                        0,
                        0,
                        width,
                        height,
                        new int[] {0xffffffff, 0x66ffffff, 0xffffffff, 0x88ffffff, 0xffffffff},
                        null,
                        Shader.TileMode.CLAMP);
        dirty = true;
    }

    private void blur(
            int[] in, int[] out, int lines, int length, int step, int stride, int radius) {
        int count = 2 * radius + 1;
        for (int line = 0; line < lines; line++) {
            int first = line * stride, r = 0, g = 0, b = 0;
            for (int i = -radius; i < length; i++) {
                int add = in[first + Math.min(length - 1, i + radius) * step];
                r += (add >> 16) & 255;
                g += (add >> 8) & 255;
                b += add & 255;
                if (i < 0) continue;
                // The first window is padded at the left boundary.
                if (i == 0) {
                    int c = in[first];
                    r += radius * ((c >> 16) & 255);
                    g += radius * ((c >> 8) & 255);
                    b += radius * (c & 255);
                }
                out[first + i * step] = Color.rgb(r / count, g / count, b / count);
                int remove = in[first + Math.max(0, i - radius) * step];
                r -= (remove >> 16) & 255;
                g -= (remove >> 8) & 255;
                b -= remove & 255;
            }
        }
    }

    private void sampleBackground() {
        sample.eraseColor(base);
        offscreen.save();
        offscreen.scale(w / (float) getWidth(), h / (float) getHeight());
        offscreen.translate(
                source.getLeft() - getLeft(), source.getTop() - getTop() - source.getScrollY());
        source.getChildAt(0).draw(offscreen);
        offscreen.restore();
        sample.getPixels(pixels, 0, w, 0, 0, w, h);
        int radius = liquid ? 2 : 4;
        for (int pass = 0; pass < 2; pass++) {
            blur(pixels, tmp, h, w, 1, w, radius);
            blur(tmp, pixels, w, h, w, 1, radius);
        }
        for (int i = 0; i < tmp.length; i++) tmp[i] = pixels[warp[i]];
        sample.setPixels(tmp, 0, w, 0, 0, w, h);
        dirty = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (sample == null) return;
        if (dirty) sampleBackground();
        float r = getHeight() * .5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        canvas.drawBitmap(sample, null, bounds, paint);
        paint.setShader(sheen);
        canvas.drawRoundRect(bounds, r, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(liquid ? rim * 1.6f : rim);
        paint.setShader(edge);
        canvas.drawRoundRect(bounds, r, r, paint);
    }
}
