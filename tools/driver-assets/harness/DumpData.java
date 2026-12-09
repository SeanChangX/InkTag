package com.tnepd.entities;

import com.tnepd.ImageProcess.DitherPalette;
import com.tnepd.driver.bean.EPDInfo;
import com.tnepd.driver.bean.PowerProfileData;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

/**
 * Harness: executes the decompiled (constant-literal) vendor tables on a plain JVM and dumps the
 * resulting object graph (with object identity preserved) as JSON for the Kotlin asset generator.
 */
public class DumpData {
    static final IdentityHashMap<Object, Integer> palIds = new IdentityHashMap<>();
    static final List<DitherPalette> pals = new ArrayList<>();
    static final IdentityHashMap<Object, Integer> profIds = new IdentityHashMap<>();
    static final List<Object[]> profs = new ArrayList<>();
    static final IdentityHashMap<Object, Integer> scrIds = new IdentityHashMap<>();
    static final List<Object[]> scrs = new ArrayList<>();

    static Object get(Object o, String f) throws Exception {
        Field fl = o.getClass().getDeclaredField(f);
        fl.setAccessible(true);
        return fl.get(o);
    }

    static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20 || c > 0x7e) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static String ints(List<?> l) {
        if (l == null) return "null";
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); b.append(((Number) l.get(i)).intValue()); }
        return b.append(']').toString();
    }

    static String floats(List<?> l) {
        if (l == null) return "null";
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); b.append(Float.floatToRawIntBits(((Float) l.get(i)))); }
        return b.append(']').toString();
    }

    static int pal(DitherPalette p) {
        Integer i = palIds.get(p);
        if (i == null) { i = pals.size(); palIds.put(p, i); pals.add(p); }
        return i;
    }

    static Integer prof(PowerProfileData p, String field) {
        if (p == null) return null;
        Integer i = profIds.get(p);
        if (i == null) { i = profs.size(); profIds.put(p, i); profs.add(new Object[]{p, new ArrayList<String>()}); }
        if (field != null) ((List<String>) profs.get(i)[1]).add(field);
        return i;
    }

    static Integer scr(c.c s, String field) {
        if (s == null) return null;
        Integer i = scrIds.get(s);
        if (i == null) { i = scrs.size(); scrIds.put(s, i); scrs.add(new Object[]{s, new ArrayList<String>()}); }
        if (field != null) ((List<String>) scrs.get(i)[1]).add(field);
        return i;
    }

    static String hex(byte[] b) {
        if (b == null) return "null";
        StringBuilder s = new StringBuilder("\"");
        for (byte x : b) s.append(String.format("%02x", x & 255));
        return s.append('"').toString();
    }

    public static void main(String[] a) throws Exception {
        // Touch all tables (static init order as in the app: EPDs pulls the others).
        Class.forName("com.tnepd.entities.EPDs");
        for (Field f : PowerProfiles.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object v = f.get(null);
            if (v instanceof PowerProfileData) prof((PowerProfileData) v, f.getName());
            else if (v == null && f.getType() == PowerProfileData.class) System.err.println("null profile field " + f.getName());
        }
        for (Field f : EPDDriverScripts.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object v = f.get(null);
            if (v instanceof c.c) scr((c.c) v, f.getName());
            else if (f.getType() == c.c.class) System.err.println("null script field " + f.getName());
        }
        StringBuilder epds = new StringBuilder("[");
        List<String> palFields = new ArrayList<>();
        boolean first = true;
        for (Field f : EPDs.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object v = f.get(null);
            if (v instanceof DitherPalette) palFields.add(f.getName() + "=" + pal((DitherPalette) v));
        }
        IdentityHashMap<EPDInfo, Integer> epdIds = new IdentityHashMap<>();
        List<EPDInfo> epdList = new ArrayList<>();
        List<String> epdField = new ArrayList<>();
        for (Field f : EPDs.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object v = f.get(null);
            if (v instanceof EPDInfo && !epdIds.containsKey(v)) { epdIds.put((EPDInfo) v, epdList.size()); epdList.add((EPDInfo) v); epdField.add(f.getName()); }
            else if (v == null && f.getType() == EPDInfo.class) System.err.println("null epd field " + f.getName());
        }
        Map<String, EPDInfo> map = (Map<String, EPDInfo>) get0(EPDs.class, "epdMap");
        for (EPDInfo e : map.values()) if (!epdIds.containsKey(e)) { epdIds.put(e, epdList.size()); epdList.add(e); epdField.add(null); }
        for (int k = 0; k < epdList.size(); k++) {
            EPDInfo e = epdList.get(k);
            if (!first) epds.append(",\n"); first = false;
            StringBuilder pl = new StringBuilder("[");
            for (int i = 0; i < e.palette.size(); i++) { if (i > 0) pl.append(','); pl.append(pal(e.palette.get(i))); }
            pl.append(']');
            epds.append("{\"field\":").append(q(epdField.get(k))).append(",\"model\":").append(q(e.model))
                .append(",\"type\":").append(e.type).append(",\"palettes\":").append(pl)
                .append(",\"dataTxType\":").append(e.dataTxType).append(",\"width\":").append(e.width).append(",\"height\":").append(e.height)
                .append(",\"checkElectric\":").append(e.isCheckElectricForRefresh).append(",\"busy\":").append(e.busy)
                .append(",\"busyNormal\":").append(e.busyDurationNormal).append(",\"busyRefresh\":").append(e.busyDurationRefresh)
                .append(",\"profile\":").append(prof(e.powerProfileData, null)).append(",\"script\":").append(scr(e.epdDriverScript, null)).append('}');
        }
        epds.append(']');
        StringBuilder mp = new StringBuilder("{");
        first = true;
        for (Map.Entry<String, EPDInfo> en : new TreeMap<>(map).entrySet()) {
            if (!first) mp.append(','); first = false;
            mp.append(q(en.getKey())).append(':').append(epdIds.get(en.getValue()));
        }
        mp.append('}');

        StringBuilder out = new StringBuilder("{\n\"palettes\":[");
        for (int i = 0; i < pals.size(); i++) {
            DitherPalette p = pals.get(i);
            if (i > 0) out.append(",\n");
            out.append("{\"name\":").append(q((String) get(p, "palette_name")))
               .append(",\"colors\":").append(ints((List<?>) get(p, "palette_color")))
               .append(",\"weights\":").append(floats((List<?>) get(p, "color_weight")))
               .append(",\"rawIndex\":").append(ints((List<?>) get(p, "raw_palette_index")))
               .append(",\"rawBitw\":").append(get(p, "raw_bitw"))
               .append(",\"txIndex\":").append(ints((List<?>) get(p, "tx_palette_index")))
               .append(",\"txBitw\":").append(get(p, "tx_bitw"))
               .append(",\"gammaBits\":").append(Float.floatToRawIntBits((Float) get(p, "gamma_correction")))
               .append('}');
        }
        out.append("],\n\"paletteFields\":").append(q(String.join(" ", palFields)));
        out.append(",\n\"profiles\":[");
        for (int i = 0; i < profs.size(); i++) {
            PowerProfileData p = (PowerProfileData) profs.get(i)[0];
            if (i > 0) out.append(",\n");
            StringBuilder d = new StringBuilder("[");
            for (int j = 0; j < p.datas.size(); j++) { if (j > 0) d.append(','); d.append(q(Long.toHexString(Double.doubleToRawLongBits(p.datas.get(j))))); }
            d.append(']');
            out.append("{\"fields\":").append(q(String.join(" ", (List<String>) profs.get(i)[1])))
               .append(",\"name\":").append(q(p.name))
               .append(",\"sampleIntervalBits\":").append(q(Long.toHexString(Double.doubleToRawLongBits(p.sample_interval))))
               .append(",\"datas\":").append(d).append('}');
        }
        out.append("],\n\"scripts\":[");
        for (int i = 0; i < scrs.size(); i++) {
            c.c s = (c.c) scrs.get(i)[0];
            if (i > 0) out.append(",\n");
            out.append("{\"fields\":").append(q(String.join(" ", (List<String>) scrs.get(i)[1]))).append(",\"converters\":[");
            boolean f1 = true;
            // HashMap iteration order is what the vendor code observes; record it explicitly.
            for (Object k : s.f10a.keySet()) {
                if (!f1) out.append(','); f1 = false;
                out.append('[').append(k).append(',').append(q((String) s.f10a.get(k))).append(']');
            }
            out.append("],\"blocks\":[");
            for (int bI = 0; bI < s.f11b.size(); bI++) {
                c.c.C0011c blk = (c.c.C0011c) s.f11b.get(bI);
                if (bI > 0) out.append(',');
                out.append("{\"id\":").append(blk.f15a).append(",\"type\":").append(blk.f16b).append(",\"cmds\":[");
                for (int cI = 0; cI < blk.f17c.size(); cI++) {
                    c.c.d cmd = (c.c.d) blk.f17c.get(cI);
                    if (cI > 0) out.append(',');
                    out.append('[').append(cmd.f21a).append(',').append(cmd.f22b).append(',').append(hex(cmd.f23c)).append(']');
                }
                out.append("]}");
            }
            out.append("]}");
        }
        out.append("],\n\"epds\":").append(epds).append(",\n\"map\":").append(mp).append("\n}\n");
        System.out.print(out);
    }

    static Object get0(Class<?> c, String f) throws Exception {
        Field fl = c.getDeclaredField(f);
        fl.setAccessible(true);
        return fl.get(null);
    }
}
