package app.inktag.oracle;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.nfc.Tag;
import android.nfc.tech.NfcA;
import android.os.Bundle;
import android.util.Log;

import app.inktag.driver.testsim.ImageCases;
import app.inktag.driver.testsim.Scenario;
import app.inktag.driver.testsim.SimTag;
import app.inktag.driver.testsim.TestImages;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

import dalvik.system.DexClassLoader;

/**
 * Runs the ORIGINAL vendor SDK (dex files + arm64 native libraries of LaituShow 2.1.4, executed
 * under the emulator's ARM translation) and writes goldens:
 *   files/image/hashes.tsv, files/image/full/*.argb.gz  (BitmapCreator.createBitmap)
 *   files/protocol/NAME.log                            (EPDTask.start(NfcA) against SimTag)
 *
 * Build/run: tools/oracle/regen-goldens.sh ORIGINAL.apk; manual run:
 * adb shell am instrument -w --no-hidden-api-checks -e mode all app.inktag.oracle/.OracleInstrumentation
 */
public class OracleInstrumentation extends Instrumentation {
    private static final String TAG = "InkTagOracle";
    private ClassLoader vendor;
    private Context ctx;
    private File out;
    private final Map<Integer, String> stringNames = new HashMap<>();

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        this.args = arguments;
        start();
    }

    private Bundle args;

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            ctx = getTargetContext();
            out = ctx.getExternalFilesDir(null);
            setupVendor();
            String mode = args != null && args.getString("mode") != null ? args.getString("mode") : "all";
            String only = args != null ? args.getString("only") : null;
            if (mode.equals("all") || mode.equals("image")) runImages(only);
            if (mode.equals("all") || mode.equals("protocol")) runProtocol(only);
            result.putString("out", out.getAbsolutePath());
            finish(0, result);
        } catch (Throwable t) {
            Log.e(TAG, "oracle failed", t);
            result.putString("error", Log.getStackTraceString(t));
            finish(1, result);
        }
    }

    // ------------------------------------------------------------------ vendor loading

    private void setupVendor() throws Exception {
        File dir = new File(ctx.getCodeCacheDir(), "vendor");
        dir.mkdirs();
        StringBuilder path = new StringBuilder();
        for (String name : new String[]{"vendor_classes.dex", "vendor_classes2.dex"}) {
            File f = new File(dir, name);
            if (f.exists()) { f.setWritable(true); f.delete(); }
            try (InputStream in = ctx.getAssets().open(name); OutputStream o = new FileOutputStream(f)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            f.setReadOnly();
            if (path.length() > 0) path.append(File.pathSeparator);
            path.append(f.getAbsolutePath());
        }
        vendor = new DexClassLoader(path.toString(), null, ctx.getApplicationInfo().nativeLibraryDir, getClass().getClassLoader());
        // MyApplication's static initializer loads the native libraries exactly as the original app did.
        Class.forName("com.chivotech.laitushow.MyApplication", true, vendor);
        Class<?> rs = Class.forName("com.tnepd.R$string", true, vendor);
        for (Field f : rs.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) stringNames.put(f.getInt(null), f.getName());
        }
        Log.i(TAG, "vendor loaded, " + stringNames.size() + " strings, libs=" + ctx.getApplicationInfo().nativeLibraryDir);
    }

    private Class<?> vc(String name) throws ClassNotFoundException {
        return Class.forName(name, true, vendor);
    }

    /** Context whose Resources resolve the vendor R.string ids to "{name}" tokens. */
    private Context tokenContext() {
        final Resources base = ctx.getResources();
        @SuppressWarnings("deprecation")
        final Resources res = new Resources(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration()) {
            @Override
            public CharSequence getText(int id) {
                String n = stringNames.get(id);
                return n != null ? "{" + n + "}" : super.getText(id);
            }

            @Override
            public String getString(int id) {
                String n = stringNames.get(id);
                return n != null ? "{" + n + "}" : super.getString(id);
            }
        };
        return new ContextWrapper(ctx) {
            @Override
            public Resources getResources() {
                return res;
            }
        };
    }

    private Object screenType(String name) throws Exception {
        return vc("com.tnepd.driver.screen.ScreenType").getMethod("valueOf", String.class).invoke(null, name);
    }

    private Object epdInfo(String type) throws Exception {
        return vc("com.tnepd.entities.EPDs").getMethod("getEPDInfo", vc("com.tnepd.driver.screen.ScreenType")).invoke(null, screenType(type));
    }

    // ------------------------------------------------------------------ image goldens

    private void runImages(String only) throws Exception {
        File dir = new File(out, "image");
        File full = new File(dir, "full");
        full.mkdirs();
        Class<?> creator = vc("com.tnepd.ImageProcess.BitmapCreator");
        Class<?> infoCls = vc("com.tnepd.driver.bean.EPDInfo");
        Method create = creator.getMethod("createBitmap", Bitmap.class, infoCls, int.class, int.class, int.class, int.class, int.class);
        StringBuilder tsv = new StringBuilder("# key\twidth\theight\tsha256(ARGB big-endian)\n");
        int n = 0;
        java.util.Set<String> dumped = new java.util.HashSet<>();
        for (ImageCases.Case c : ImageCases.all()) {
            if (only != null && !c.key().contains(only)) continue;
            int[] px = TestImages.make(c.image, c.width, c.height);
            Bitmap src = Bitmap.createBitmap(px, c.width, c.height, Bitmap.Config.ARGB_8888);
            Bitmap r = (Bitmap) create.invoke(null, src, epdInfo(c.type), c.shake, c.contrast, c.brightness, c.dotDensity, c.style);
            int w = r.getWidth(), h = r.getHeight();
            int[] o = new int[w * h];
            r.getPixels(o, 0, w, 0, 0, w, h);
            tsv.append(c.key()).append('\t').append(w).append('\t').append(h).append('\t').append(TestImages.sha256(o)).append('\n');
            // full dump of the default-parameter "photo" render per panel/palette
            String fk = c.type + "_" + c.style;
            if (c.image.equals("photo") && c.targetSize && c.shake == 70 && c.dotDensity == 3 && dumped.add(fk)) {
                try (OutputStream g = new GZIPOutputStream(new FileOutputStream(new File(full, fk + "_photo.argb.gz")))) {
                    byte[] b = new byte[o.length * 4];
                    for (int i = 0; i < o.length; i++) {
                        b[4 * i] = (byte) (o[i] >>> 24); b[4 * i + 1] = (byte) (o[i] >>> 16);
                        b[4 * i + 2] = (byte) (o[i] >>> 8); b[4 * i + 3] = (byte) o[i];
                    }
                    g.write(b);
                }
            }
            n++;
        }
        write(new File(dir, "hashes.tsv"), tsv.toString());
        Log.i(TAG, "images: " + n);
    }

    // ------------------------------------------------------------------ protocol goldens

    private boolean authLoaded = false;

    /** f.a(Context, onSuccess, onFail, reason): the vendor's offline path, i.e. the bundled CodeAll.txt. */
    private void loadAuthTable() throws Exception {
        if (authLoaded) return;
        new File(ctx.getFilesDir(), "Code.txt").delete();
        final List<String> res = new ArrayList<>();
        Class<?> fn = vc("kotlin.jvm.functions.Function1");
        Object ok = Proxy.newProxyInstance(vendor, new Class<?>[]{fn}, (p, m, a) -> {
            if (m.getName().equals("invoke")) res.add("ok:" + a[0]);
            return m.getName().equals("hashCode") ? 1 : m.getName().equals("equals") ? Boolean.FALSE : null;
        });
        Object fail = Proxy.newProxyInstance(vendor, new Class<?>[]{fn}, (p, m, a) -> {
            if (m.getName().equals("invoke")) res.add("fail:" + a[0]);
            return m.getName().equals("hashCode") ? 2 : m.getName().equals("equals") ? Boolean.FALSE : null;
        });
        Class<?> f = vc("com.tnepd.utils.f");
        Object inst = f.getField("a").get(null);
        f.getMethod("a", Context.class, fn, fn, String.class).invoke(inst, ctx, ok, fail, "offline");
        Log.i(TAG, "auth table: " + res);
        if (res.isEmpty() || !res.get(0).startsWith("ok:")) throw new IllegalStateException("auth table not loaded: " + res);
        authLoaded = true;
    }

    private NfcA fakeNfcA(final SimTag sim) throws Exception {
        Class<?> itf = Class.forName("android.nfc.INfcTag");
        final Constructor<?> trc = Class.forName("android.nfc.TransceiveResult").getConstructor(int.class, byte[].class);
        Object svc = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{itf}, (p, m, a) -> {
            switch (m.getName()) {
                case "connect": return sim.connect((Integer) a[0], (Integer) a[1]);
                case "reconnect": return sim.reconnect((Integer) a[0]);
                case "setTimeout": return sim.setTimeout((Integer) a[0], (Integer) a[1]);
                case "resetTimeouts": sim.resetTimeouts(); return null;
                case "isPresent": return sim.isPresent((Integer) a[0]);
                case "isTagUpToDate": return true;
                case "getMaxTransceiveLength": return 253;
                case "transceive": {
                    SimTag.Result r = sim.transceive((byte[]) a[1]);
                    return trc.newInstance(r.status, r.data);
                }
                case "hashCode": return System.identityHashCode(p);
                case "equals": return p == a[0];
                case "toString": return "SimINfcTag";
                default: {
                    sim.log().add("T unexpected " + m.getName());
                    Class<?> rt = m.getReturnType();
                    if (rt == boolean.class) return false;
                    if (rt == int.class) return 0;
                    return null;
                }
            }
        });
        Bundle extras = new Bundle();
        extras.putShort("sak", (short) 0);
        extras.putByteArray("atqa", new byte[]{0x44, 0x00});
        Tag tag = (Tag) Tag.class.getConstructor(byte[].class, int[].class, Bundle[].class, int.class, long.class, itf)
            .newInstance(new byte[]{0x04, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66}, new int[]{1}, new Bundle[]{extras}, 7, 0L, svc);
        return NfcA.get(tag);
    }

    private static final Pattern ENERGY = Pattern.compile("^(.*) 能量：(-?\\d+)%$", Pattern.DOTALL);

    static String normText(String s) {
        if ("等待充电完成...".equals(s)) return "{waiting_charge}";
        Matcher m = ENERGY.matcher(s);
        if (m.matches()) return "{refreshing_energy|" + m.group(1) + "|" + m.group(2) + "}";
        return s;
    }

    private void runProtocol(String only) throws Exception {
        loadAuthTable();
        File dir = new File(out, "protocol");
        dir.mkdirs();
        for (Scenario sc : Scenario.all()) {
            if (only != null && !sc.name.contains(only)) continue;
            final List<String> log = Collections.synchronizedList(new ArrayList<>());
            SimTag sim = new SimTag(sc, log);
            final Object info = epdInfo(sc.screenType);
            final Object type = screenType(sc.screenType);
            // bitmap: palette pattern at the EPD size
            int w = (Integer) info.getClass().getField("width").get(info);
            int h = (Integer) info.getClass().getField("height").get(info);
            Object pal0 = ((List<?>) info.getClass().getField("palette").get(info)).get(0);
            int[] palette = (int[]) pal0.getClass().getMethod("getPalette").invoke(pal0);
            final Bitmap bmp = Bitmap.createBitmap(TestImages.palettePattern(palette, w, h), w, h, Bitmap.Config.ARGB_8888);

            final Object listener = Proxy.newProxyInstance(vendor, new Class<?>[]{vc("com.tnepd.task.listener.EPDTaskListener")}, (p, m, a) -> {
                switch (m.getName()) {
                    case "onStart": log.add("L start"); break;
                    case "onTextProgress": log.add("L text " + normText((String) a[0])); break;
                    case "onNumberProgress": log.add("L num " + a[0]); break;
                    case "onSignalUpdate": log.add("L signal " + a[0] + " " + a[1]); break;
                    case "onSuccess": log.add("L success"); break;
                    case "onComplete": log.add("L complete"); break;
                    case "onFail": {
                        Object e = a[0];
                        Class<?> ec = vc("com.tnepd.driver.exception.EPDException");
                        int sid = ec.getField("stringId").getInt(e);
                        log.add("L fail " + e.getClass().getSimpleName() + " | " + ec.getField("message").get(e) + " | "
                            + ec.getField("warn").get(e) + " | " + stringNames.get(sid));
                        break;
                    }
                    case "hashCode": return 3;
                    case "equals": return Boolean.FALSE;
                    case "toString": return "listener";
                    default: break;
                }
                return null;
            });
            final Object changeListener = Proxy.newProxyInstance(vendor, new Class<?>[]{vc("com.tnepd.callback.ChangeScreenTypeListener")}, (p, m, a) -> {
                if (m.getName().equals("onScreenTypeChange")) log.add("L screenType " + a[0]);
                return m.getName().equals("hashCode") ? 4 : m.getName().equals("equals") ? Boolean.FALSE : null;
            });
            final Object[] task = new Object[1];
            final Exception[] err = new Exception[1];
            // as TNEPDPlugin.refreshEPD: EPDTask is created on the main thread
            runOnMainSync(() -> {
                try {
                    Class<?> tc = vc("com.tnepd.task.EPDTask");
                    Object t = tc.getConstructor(Context.class).newInstance(tokenContext());
                    Class<?> li = vc("com.tnepd.task.listener.EPDTaskListener");
                    tc.getMethod("setListener", li).invoke(t, listener);
                    Object dev = vc("com.tnepd.driver.bean.DeviceInfo").getConstructor(vc("c.b"), vc("com.tnepd.driver.bean.EPDInfo"))
                        .newInstance(vc("com.tnepd.entities.Boards").getField("boardHardwareInfoTNEPDV3").get(null), info);
                    tc.getMethod("setDeviceInfo", dev.getClass()).invoke(t, dev);
                    tc.getMethod("setBitmap", Bitmap.class).invoke(t, bmp);
                    tc.getMethod("setCurrentScreenType", vc("com.tnepd.driver.screen.ScreenType")).invoke(t, type);
                    tc.getMethod("setChangeScreenTypeListener", vc("com.tnepd.callback.ChangeScreenTypeListener")).invoke(t, changeListener);
                    tc.getMethod("setListener", li).invoke(t, listener);
                    task[0] = t;
                } catch (Exception e) {
                    err[0] = e;
                }
            });
            if (err[0] != null) throw err[0];
            NfcA nfcA = fakeNfcA(sim);
            long t0 = System.currentTimeMillis();
            try {
                task[0].getClass().getMethod("start", NfcA.class).invoke(task[0], nfcA);
            } catch (java.lang.reflect.InvocationTargetException e) {
                log.add("X " + e.getCause());
            }
            Log.i(TAG, sc.name + ": " + log.size() + " events in " + (System.currentTimeMillis() - t0) + " ms");
            StringBuilder sb = new StringBuilder("# scenario " + sc.name + " (vendor SDK, LaituShow 2.1.4)\n");
            synchronized (log) {
                for (String s : log) sb.append(s).append('\n');
            }
            write(new File(dir, sc.name + ".log"), sb.toString());
        }
    }

    private static void write(File f, String s) throws Exception {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
