package app.inktag.driver.testsim;

/**
 * Deterministic synthetic test images (opaque ARGB, integer arithmetic only, so the JVM and ART
 * produce identical pixels).
 */
public final class TestImages {
    private TestImages() {}

    public static final String[] KINDS = {"gradient", "bars", "noise", "photo", "checker", "portrait"};

    private static int rgb(int r, int g, int b) {
        r = Math.max(0, Math.min(255, r));
        g = Math.max(0, Math.min(255, g));
        b = Math.max(0, Math.min(255, b));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Hash-based noise in 0..255. */
    private static int noise(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 982451653;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return h & 255;
    }

    public static int[] make(String kind, int w, int h) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c;
                switch (kind) {
                    case "gradient":
                        c = rgb(x * 255 / Math.max(1, w - 1), y * 255 / Math.max(1, h - 1), (x + y) * 255 / Math.max(1, w + h - 2));
                        break;
                    case "bars": {
                        if (y < h / 2) {
                            int[] bars = {0xFFFFFF, 0xFFFF00, 0x00FFFF, 0x00FF00, 0xFF00FF, 0xFF0000, 0x0000FF, 0x000000};
                            c = 0xFF000000 | bars[Math.min(7, x * 8 / w)];
                        } else {
                            int g = Math.min(15, x * 16 / w) * 17;
                            c = rgb(g, g, g);
                        }
                        break;
                    }
                    case "noise": {
                        int s = 12345 + y * w + x;
                        s = s * 1103515245 + 12345;
                        s = s * 1103515245 + 12345;
                        c = 0xFF000000 | ((s >>> 8) & 0xFFFFFF);
                        break;
                    }
                    case "photo": {
                        int horizon = h * 55 / 100 + (Math.abs((x * 7 % (2 * Math.max(1, w / 3))) - Math.max(1, w / 3)) * h / (5 * Math.max(1, w)));
                        int sx = x - w * 7 / 10, sy = y - h / 4, sr = w * 12 / 100;
                        if (sx * sx + sy * sy <= sr * sr) {
                            c = rgb(255, 230 - (sx * sx + sy * sy) * 60 / Math.max(1, sr * sr), 60);
                        } else if (y < horizon) {
                            c = rgb(90 + y * 120 / Math.max(1, h), 150 + y * 90 / Math.max(1, h), 235 - y * 40 / Math.max(1, h));
                        } else {
                            int n = noise(x, y, 7) - 128;
                            c = rgb(60 + n / 6 + (y - horizon) / 3, 110 + n / 5 - (y - horizon) / 4, 40 + n / 8);
                        }
                        if (x > w / 6 && x < w * 2 / 5 && y > h * 45 / 100 && y < h * 75 / 100) {
                            boolean window = x > w / 4 && x < w * 3 / 10 && y > h / 2 && y < h * 58 / 100;
                            c = window ? rgb(250, 240, 120) : rgb(180, 40 + (y & 7) * 3, 35);
                        }
                        break;
                    }
                    case "checker": {
                        int q = x * 4 / w;
                        int size = 1 << q;
                        boolean on = ((x / size) + (y / size)) % 2 == 0;
                        if (y > h * 3 / 4) on = ((x + y) / 3) % 2 == 0;
                        c = on ? 0xFF000000 : 0xFFFFFFFF;
                        if (y > h / 2 && y <= h * 3 / 4) c = on ? 0xFFFF0000 : 0xFFFFFF00;
                        break;
                    }
                    case "portrait": {
                        int cx = w / 2, cy = h * 11 / 20, rx = w * 3 / 10, ry = h * 2 / 5;
                        int dx = x - cx, dy = y - cy;
                        long d = (long) dx * dx * ry * ry + (long) dy * dy * rx * rx;
                        long lim = (long) rx * rx * ry * ry;
                        if (d <= lim) {
                            int shade = (int) (d * 60 / Math.max(1, lim));
                            c = rgb(235 - shade, 190 - shade, 160 - shade);
                            int ex1 = x - (cx - rx / 2), ex2 = x - (cx + rx / 2), ey = y - (cy - ry / 4), er = Math.max(2, w / 30);
                            if (ex1 * ex1 + ey * ey <= er * er || ex2 * ex2 + ey * ey <= er * er) c = rgb(30, 30, 40);
                            int my = y - (cy + ry / 2);
                            if (Math.abs(my) <= Math.max(1, h / 80) && Math.abs(dx) < rx / 3) c = rgb(200, 40, 50);
                        } else if (y < cy - ry / 2) {
                            c = rgb(40 + noise(x, y, 3) / 8, 25, 20);
                        } else {
                            c = rgb(200 - y * 100 / Math.max(1, h), 210, 225);
                        }
                        break;
                    }
                    default:
                        throw new IllegalArgumentException(kind);
                }
                px[y * w + x] = c;
            }
        }
        return px;
    }

    /** Image already in palette colours, used as the session bitmap of the protocol scenarios. */
    public static int[] palettePattern(int[] palette, int w, int h) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int band = ((x / 7) + (y / 5) + noise(x / 3, y / 3, 11) / 64) % palette.length;
                px[y * w + x] = palette[band] | 0xFF000000;
            }
        }
        return px;
    }

    /** SHA-256 over the pixels as big-endian ints. */
    public static String sha256(int[] px) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[px.length * 4];
            for (int i = 0; i < px.length; i++) {
                b[4 * i] = (byte) (px[i] >>> 24);
                b[4 * i + 1] = (byte) (px[i] >>> 16);
                b[4 * i + 2] = (byte) (px[i] >>> 8);
                b[4 * i + 3] = (byte) px[i];
            }
            return Hex.of(md.digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
