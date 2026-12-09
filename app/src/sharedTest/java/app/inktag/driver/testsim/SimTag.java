package app.inktag.driver.testsim;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic model of an NFC-powered TNEPD board (tag side), written from the reverse-engineered
 * protocol. Pure Java (no android.*): the same source drives the vendor SDK in the oracle app
 * (tools/oracle, behind a fake android.nfc.INfcTag) and the port in the repo tests.
 *
 * The method set mirrors android.nfc.INfcTag, so both sides produce identical service-level logs:
 * connect / setTimeout / isPresent / transceive / resetTimeouts / reconnect.
 *
 * Wire format (see app.inktag.driver.core.Protocol): requests are either the raw NFC-A READ
 * {30 page 00} or framed packets {5A hdr payload..}, hdr = seq<<4 | sync<<2. Responses echo the
 * request seq; sync 1 / 2 in a response signal "cannot sync" / "packet lost" to the phone.
 */
public final class SimTag {
    /** TransceiveResult codes (android.nfc.TransceiveResult). */
    public static final int RESULT_SUCCESS = 0;
    public static final int RESULT_FAILURE = 1;
    public static final int RESULT_TAGLOST = 2;

    public static final class Result {
        public final int status;
        public final byte[] data;

        Result(int status, byte[] data) {
            this.status = status;
            this.data = data;
        }
    }

    private final Scenario sc;
    private final List<String> log;
    private boolean present = true;
    private int transceiveCount = 0;
    private int dataFrames = 0;
    private int busyLeft;
    private int signalReads = 0;

    public SimTag(Scenario scenario, List<String> log) {
        this.sc = scenario;
        this.log = log;
        this.busyLeft = scenario.refreshBusyPolls;
    }

    public List<String> log() {
        return log;
    }

    // ----------------------------------------------------------------- INfcTag-like surface

    public synchronized int connect(int handle, int tech) {
        log.add("T connect " + tech);
        present = true;
        return 0;
    }

    public synchronized int setTimeout(int tech, int ms) {
        log.add("T setTimeout " + tech + " " + ms);
        return 0;
    }

    public synchronized boolean isPresent(int handle) {
        log.add("T isPresent " + present);
        return present;
    }

    public synchronized void resetTimeouts() {
        log.add("T resetTimeouts");
    }

    public synchronized int reconnect(int handle) {
        log.add("T reconnect");
        return 0;
    }

    public synchronized Result transceive(byte[] req) {
        transceiveCount++;
        log.add("> " + Hex.of(req));
        if (sc.tagLostAtTransceive == transceiveCount) {
            present = false;
            log.add("< TAGLOST");
            return new Result(RESULT_TAGLOST, null);
        }
        byte[] resp = respond(req);
        if (resp == null) {
            log.add("< FAILURE");
            return new Result(RESULT_FAILURE, null);
        }
        log.add("< " + Hex.of(resp));
        return new Result(RESULT_SUCCESS, resp);
    }

    // ----------------------------------------------------------------- tag behaviour

    private byte[] respond(byte[] req) {
        if (req.length == 3 && req[0] == 0x30) {
            return readPages(req[1] & 0xFF);
        }
        if (req.length < 2 || req[0] != 0x5A) return null;
        int seq = (req[1] >> 4) & 15;
        byte[] p = new byte[req.length - 2];
        System.arraycopy(req, 2, p, 0, p.length);
        byte[] body = command(p);
        int sync = 0;
        boolean dataFrame = p.length >= 2 && (p[0] & 0xFF) == 0xCD && (p[1] == 0x04 || p[1] == 0x05);
        if (dataFrame) {
            dataFrames++;
            if (dataFrames == sc.packetLossAtDataFrame) sync = 2;
            if (dataFrames == sc.cantSyncAtDataFrame) sync = 1;
        }
        byte[] out = new byte[body.length + 2];
        out[0] = 0x5A;
        out[1] = (byte) ((seq << 4) | (sync << 2));
        System.arraycopy(body, 0, out, 2, body.length);
        return out;
    }

    /** NFC-A READ: 16 bytes (4 pages) of the user memory holding the ASCII serial at page 24. */
    private byte[] readPages(int page) {
        byte[] mem = new byte[256];
        byte[] sn = sc.serial.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(sn, 0, mem, 24 * 4, sn.length);
        byte[] out = new byte[16];
        int off = page * 4;
        for (int i = 0; i < 16; i++) out[i] = off + i < mem.length ? mem[off + i] : 0;
        return out;
    }

    private static final byte[] ACK = {0, 0};

    private byte[] command(byte[] p) {
        int c0 = p.length > 0 ? p[0] & 0xFF : -1;
        int c1 = p.length > 1 ? p[1] & 0xFF : -1;
        if (c0 == 0xBC && c1 == 0xB1) return sc.firmwareInfo();
        if (c0 == 0xBC && c1 == 0xB0) return "FFFFFFFFFFFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        if (c0 == 0xBD && c1 == 0x57) return powerReading();
        if (c0 == 0xBD && c1 == 0x51) return voltReading();
        if (c0 == 0xFD) return sc.rejectPassword ? new byte[]{(byte) 0xFD, 0} : new byte[]{(byte) 0xFD, 1};
        if (c0 == 0xCD && c1 == 0x08) return busyPin();
        if (c0 == 0xCD && c1 == 0x07) return new byte[]{0, 0, 0x12, 0x34};
        return ACK;
    }

    /** Busy pin: [refreshBusyPolls] "busy" answers, then "idle" (rearmed after every idle answer). */
    private byte[] busyPin() {
        byte idle = (byte) (sc.busyPolarity == 0 ? 0x11 : 0x22);
        byte busy = (byte) (sc.busyPolarity == 0 ? 0x22 : 0x11);
        if (busyLeft > 0) {
            busyLeft--;
            return new byte[]{busy, busy};
        }
        busyLeft = sc.refreshBusyPolls;
        return new byte[]{idle, idle};
    }

    /** {BD 57}: {01 01} + x, Vmax, VLoad, x, Rrx, Vcap (mV / ohm, big endian). First reads weak. */
    private byte[] powerReading() {
        signalReads++;
        boolean weak = signalReads <= sc.weakSignalReads;
        int vmax = weak ? 5200 : 16000;
        int vload = weak ? 4100 : 15000;
        int rrx = weak ? 1000 : 200;
        int vcap = weak ? 2500 : 12800;
        return new byte[]{1, 1, 0, (byte) (vmax >> 8), (byte) vmax, (byte) (vload >> 8), (byte) vload, 0, 0,
            (byte) (rrx >> 8), (byte) rrx, (byte) (vcap >> 8), (byte) vcap};
    }

    /** {BD 51}: {01 01} + x, V1, V2, V3 (big endian); percent = V1*100/15000. */
    private byte[] voltReading() {
        signalReads++;
        int v = signalReads <= sc.weakSignalReads ? 3000 : 9000;
        return new byte[]{1, 1, 0, (byte) (v >> 8), (byte) v, 0x3A, (byte) 0x98, 0, 0};
    }
}
