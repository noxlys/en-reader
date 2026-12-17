package org.greenleaf.reader;

import android.graphics.*;

import java.util.HashMap;
import java.util.Random;

/** Small original landscape illustrations. All coordinates use a 720 by 360 artboard. */
final class Covers {
    private final HashMap<String, Bitmap> images = new HashMap<>();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random(72);
    private Canvas canvas;

    Bitmap get(String name) {
        String key =
                switch (name) {
                    case "coffee", "stars", "train" -> name;
                    default -> "lake";
                };
        if (images.containsKey(key)) return images.get(key);
        Bitmap b = Bitmap.createBitmap(1440, 720, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(b);
        canvas.scale(2, 2);
        random.setSeed(72);
        switch (key) {
            case "coffee" -> coffee();
            case "stars" -> stars();
            case "train" -> train();
            default -> lake();
        }
        // Fine print texture shared across the covers.
        int[] pixels = new int[b.getWidth()];
        for (int y = 0; y < b.getHeight(); y++) {
            b.getPixels(pixels, 0, pixels.length, 0, y, pixels.length, 1);
            for (int i = 0; i < pixels.length; i++) {
                int c = pixels[i], n = random.nextInt(17) - 8;
                pixels[i] =
                        Color.rgb(
                                clamp(Color.red(c) + n),
                                clamp(Color.green(c) + n),
                                clamp(Color.blue(c) + n));
            }
            b.setPixels(pixels, 0, pixels.length, 0, y, pixels.length, 1);
        }
        canvas = null;
        images.put(key, b);
        return b;
    }

    private int clamp(int n) {
        return Math.max(0, Math.min(255, n));
    }

    private Paint color(int c) {
        ink.setColor(c);
        return ink;
    }

    private void wash(int y1, int y2, int... colors) {
        ink.setShader(new LinearGradient(0, y1, 0, y2, colors, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, y1, 720, y2, color(Color.WHITE));
        ink.setShader(null);
    }

    private void oval(int c, float x, float y, float w, float h) {
        canvas.drawOval(x - w, y - h, x + w, y + h, color(c));
    }

    private void rect(int c, float x, float y, float w, float h) {
        canvas.drawRect(x, y, x + w, y + h, color(c));
    }

    private void shape(int c, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        canvas.drawPath(path, color(c));
    }

    private void pine(int c, float x, float y, float h) {
        rect(c, x - h * .012f, y - h, h * .024f, h);
        for (int i = 1; i <= 12; i++) {
            float w = h * (.016f + i * .011f), base = y - h + i * h * .074f;
            shape(c, x - w, base, x, base - h * .20f, x + w, base, x, base - h * .038f);
        }
    }

    private void ridge(int c, boolean forest, int... xy) {
        Path p = new Path();
        p.moveTo(0, 360);
        for (int i = 2; i < xy.length; i += 2) {
            for (int x = xy[i - 2]; x < xy[i]; x += 2) {
                float y =
                        xy[i - 1]
                                + (xy[i + 1] - xy[i - 1])
                                        * (x - xy[i - 2])
                                        / (float) (xy[i] - xy[i - 2]);
                p.lineTo(x, y - random.nextFloat() * (forest ? 2 : 4));
                if (forest && random.nextBoolean()) pine(c, x, y + 4, 7 + random.nextFloat() * 17);
            }
        }
        p.lineTo(722, 360);
        canvas.drawPath(p, color(c));
    }

    private void bird(float x, float y, float s) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(s, s);
        shape(0xff24474b, -13, -7, -4, -5, 0, -1, 6, -6, 14, -6, 6, -4, 0, 2, -5, -3);
        canvas.restore();
    }

    private void lake() {
        wash(0, 225, 0xff8acbc5, 0xffffefc7, 0xffffd498);
        oval(0x35fff8cc, 453, 99, 74, 74);
        oval(0xfffffaD7, 453, 99, 47, 47);
        for (int i = 0; i < 45; i++)
            oval(
                    0x55fff7da,
                    random.nextInt(730),
                    48 + random.nextInt(95),
                    10 + random.nextInt(85),
                    random.nextFloat() * 2);
        ridge(
                0xffb2c9b6,
                false,
                0,
                73,
                115,
                126,
                218,
                91,
                271,
                114,
                344,
                72,
                395,
                114,
                458,
                142,
                555,
                89,
                721,
                106);
        shape(0xfffef1ce, 304, 97, 344, 71, 383, 105, 349, 87, 357, 100, 333, 84);
        ridge(
                0xff82b6ad,
                false,
                0,
                92,
                90,
                52,
                153,
                97,
                181,
                106,
                273,
                162,
                334,
                137,
                423,
                170,
                514,
                135,
                603,
                79,
                721,
                130);
        ridge(
                0xff509693,
                false,
                0,
                74,
                57,
                110,
                120,
                125,
                155,
                151,
                251,
                173,
                336,
                200,
                461,
                185,
                564,
                151,
                659,
                76,
                721,
                52);
        ridge(
                0xff297876,
                true,
                0,
                120,
                113,
                166,
                183,
                193,
                289,
                207,
                470,
                210,
                578,
                181,
                648,
                153,
                721,
                129);
        ridge(0xff165355, true, 0, 143, 70, 168, 105, 194, 175, 210, 550, 221, 605, 199, 721, 180);
        wash(213, 360, 0xffa6d4bc, 0xff57b6af, 0xff13777d);
        for (int i = 0; i < 420; i++) {
            float y = random.nextInt(150) + 214;
            oval(
                    i % 2 == 0 ? 0x4496e5d4 : 0x2240605e,
                    random.nextInt(720),
                    y,
                    1 + random.nextFloat() * 36,
                    random.nextFloat() * 1.6f);
        }
        for (int i = 0; i < 138; i++) {
            float d = random.nextFloat();
            oval(
                    0x98ffecae,
                    452 + (random.nextFloat() - .5f) * (60 + d * 85),
                    214 + 135 * d,
                    2 + random.nextFloat() * 28,
                    random.nextFloat() * 1.8f);
        }
        bird(273, 88, .98f);
        bird(237, 68, .70f);
        bird(309, 70, .61f);
        bird(290, 53, .43f);
        // Sail and reflection.
        oval(0x70284e4a, 399, 287, 51, 2);
        for (int i = 0; i < 19; i++)
            oval(0x88ffedca, 399 + random.nextInt(19), 291 + 3 * i, random.nextInt(22), 1.2f);
        shape(0xff193e46, 358, 273, 445, 273, 431, 285, 373, 285);
        shape(0xffe26b37, 360, 275, 443, 275, 438, 279, 368, 279);
        rect(0xff44372c, 409, 161, 2, 114);
        shape(0xfffff6d9, 406, 167, 406, 268, 354, 268, 372, 242);
        shape(0xfff6dca8, 406, 167, 406, 268, 394, 268);
        shape(0xffee7239, 414, 194, 445, 267, 414, 267);
        shape(0xffdf4d29, 410, 161, 387, 165, 410, 169);
        shape(0xff11454a, 0, 209, 66, 215, 119, 226, 142, 233, 0, 237);
        shape(0xff11454a, 720, 202, 620, 218, 575, 230, 720, 231);
        for (int i = 0; i < 55; i++) {
            float x = random.nextInt(108);
            pine(0xff11454a, x, 227, 25 + random.nextFloat() * (116 - x));
            pine(0xff11454a, 720 - x, 226, 20 + random.nextFloat() * (130 - x));
        }
        shape(0xff073a42, 0, 249, 68, 306, 153, 338, 261, 360, 0, 360);
        shape(0xff073a42, 720, 266, 629, 328, 535, 360, 720, 360);
        for (int i = 0; i < 65; i++) {
            float x = random.nextInt(200);
            pine(0xff073a42, x, 370, random.nextFloat() * (220 - x) + 15);
            pine(0xff073a42, 720 - x, 380, random.nextFloat() * (211 - x) + 10);
        }
        pine(0xff073a42, 62, 340, 244);
        pine(0xff073a42, 683, 352, 256);
    }

    private void coffee() {
        wash(0, 360, 0xffe89251, 0xffffdda1);
        for (int x = 0; x < 720; x += 180) rect(0xffae5e36, x, 0, 13, 230);
        shape(0x66fff8e6, 0, 0, 410, 0, 210, 250, 0, 250);
        rect(0xffb45a31, 0, 195, 720, 165);
        shape(0xffec9859, 207, 195, 570, 195, 731, 360, 279, 360);
        oval(0xff914427, 315, 278, 169, 33);
        oval(0xffffd69f, 360, 256, 148, 33);
        oval(0xfffbf1ca, 360, 248, 147, 33);
        oval(0xffc45828, 451, 184, 59, 52);
        oval(0xffffe7be, 451, 180, 59, 51);
        oval(0xffc47441, 452, 182, 36, 30);
        shape(0xffeaa063, 249, 123, 455, 123, 434, 231, 408, 254, 298, 254, 270, 228);
        oval(0xffffeabe, 352, 158, 98, 96);
        rect(0xffffeabe, 252, 120, 201, 45);
        oval(0xfffff3d4, 352, 120, 103, 32);
        oval(0xff61321e, 352, 120, 94, 25);
        oval(0xffbc6530, 352, 125, 82, 18);
        for (int i = 0; i < 4; i++) {
            oval(0xffffe6bf, 341 + i * 3, 115 + i * 5, 26 - i * 6, 5);
            oval(0xffffe6bf, 368 - i * 3, 115 + i * 5, 26 - i * 6, 5);
        }
        for (int i = 0; i < 3; i++)
            for (int y = 0; y < 52; y++)
                oval(0x40fffde2, 310 + i * 38 + (float) Math.sin(y * .09f + i) * 6, 42 + y, 4, 2);
    }

    private void stars() {
        wash(0, 360, 0xff17214e, 0xff40549b, 0xfff69893);
        for (int i = 0; i < 330; i++) {
            int x = random.nextInt(720), y = random.nextInt(287);
            float s = random.nextFloat() * 2;
            oval(0xfffbf4d4, x, y, s, s);
            if (i % 18 == 0) {
                oval(0xaaffefcb, x, y, 1, 9);
                oval(0xaaffefcb, x, y, 7, 1);
            }
        }
        oval(0xffffe3a9, 392, 118, 63, 63);
        oval(0xff364989, 419, 97, 60, 60);
        ridge(0xff384776, false, 0, 212, 235, 257, 353, 210, 421, 265, 544, 209, 721, 239);
        ridge(0xff162949, true, 0, 270, 254, 238, 381, 304, 522, 257, 721, 225);
        for (int x = 0; x < 720; x += 22) pine(0xff111939, x, 380, 60 + random.nextInt(95));
    }

    private void train() {
        wash(0, 360, 0xfffcb66d, 0xffffefae);
        oval(0xffffefbc, 424, 86, 54, 54);
        ridge(0xffcb7848, false, 0, 92, 290, 149, 395, 121, 511, 151, 721, 73);
        ridge(0xff92583e, true, 0, 202, 253, 157, 390, 198, 532, 133, 721, 161);
        rect(0xff514337, 0, 271, 720, 89);
        for (int x = 0; x < 720; x += 66) rect(0xffc37738, x, 284, 36, 76);
        rect(0xfffbe4b1, 0, 160, 458, 108);
        oval(0xfffbe4b1, 451, 214, 50, 54);
        rect(0xffbc3e28, 0, 225, 500, 27);
        for (int x = 5; x < 450; x += 53) rect(0xff233e42, x, 174, 39, 39);
        bird(327, 76, 1.6f);
        bird(268, 52, .9f);
    }
}
