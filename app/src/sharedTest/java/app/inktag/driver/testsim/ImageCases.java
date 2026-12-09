package app.inktag.driver.testsim;

import java.util.ArrayList;
import java.util.List;

/** The image-pipeline cases rendered by the oracle and re-checked by the repo tests. */
public final class ImageCases {
    public static final class Case {
        public final String type;      // ScreenType constant
        public final int style;        // palette index
        public final String image;     // TestImages kind
        public final int width, height; // input image size
        public final int shake, contrast, brightness, dotDensity;
        public final boolean targetSize; // input already at the EPD size (JVM-testable without Android scaling)

        Case(String type, int style, String image, int w, int h, int[] p, boolean targetSize) {
            this.type = type;
            this.style = style;
            this.image = image;
            this.width = w;
            this.height = h;
            this.shake = p[0];
            this.contrast = p[1];
            this.brightness = p[2];
            this.dotDensity = p[3];
            this.targetSize = targetSize;
        }

        public String key() {
            return type + "|" + style + "|" + image + "|" + width + "x" + height + "|" + shake + "," + contrast + "," + brightness + "," + dotDensity;
        }
    }

    /** {type, palette count, EPD width, EPD height} of the four supported 1.54" panels. */
    public static final Object[][] TYPES = {
        {"E0154A66", 2, 200, 200},
        {"HE0154203Y", 2, 152, 152},
        {"HINKE0154A07A1", 2, 200, 200},
        {"E0154A206", 1, 200, 200},
    };

    /** shake, contrast, brightness, dotDensity (incl. the app defaults 70/50/50/3 and out-of-range values). */
    public static final int[][] PARAMS = {
        {70, 50, 50, 3},
        {0, 50, 50, 0},
        {100, 100, 100, 6},
        {50, 0, 0, 1},
        {30, 80, 20, 2},
        {70, 50, 50, 100},
        {100, 0, 100, 103},
        {70, 65, 40, 5},
        {-10, 150, -3, 250},
    };

    public static List<Case> all() {
        List<Case> l = new ArrayList<>();
        for (Object[] t : TYPES) {
            String type = (String) t[0];
            int pals = (Integer) t[1], w = (Integer) t[2], h = (Integer) t[3];
            for (int s = 0; s < pals; s++) {
                for (String img : TestImages.KINDS) {
                    for (int[] p : PARAMS) l.add(new Case(type, s, img, w, h, p, true));
                }
                // non-square, oversized input (exercises Android's nearest-neighbour scaling)
                l.add(new Case(type, s, "photo", 333, 517, PARAMS[0], false));
                l.add(new Case(type, s, "portrait", 517, 333, PARAMS[7], false));
            }
        }
        return l;
    }
}
