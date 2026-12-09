package app.inktag.driver.testsim;

import java.io.IOException;

/**
 * Plain-JVM model of android.nfc.tech.NfcA / BasicTagTechnology on top of {@link SimTag}, matching
 * the framework behaviour measured on Android 15 (tools/oracle/probe/NfcAProbe.java):
 * connect() while already connected -> IOException("Only one TagTechnology can be connected at a time.");
 * transceive() before connect -> IllegalStateException("Call connect() first!");
 * isConnected() = connected && isPresent(); close() -> resetTimeouts + reconnect, disconnected.
 * Used by the JVM unit tests in place of the oracle's real NfcA + fake INfcTag.
 */
public final class NfcAModel {
    /** Plays the role of android.nfc.TagLostException. */
    public static final class TagLost extends IOException {
        public TagLost(String m) { super(m); }
    }

    private static final int HANDLE = 7;
    private static final int TECH_NFCA = 1;
    private final SimTag tag;
    private boolean isConnected = false;
    private int connectedTech = -1;

    public NfcAModel(SimTag tag) {
        this.tag = tag;
    }

    public void connect() throws IOException {
        int err = tag.connect(HANDLE, TECH_NFCA);
        if (err == 0) {
            if (connectedTech != -1) throw new IOException("Only one TagTechnology can be connected at a time.");
            connectedTech = TECH_NFCA;
            isConnected = true;
        } else {
            throw new IOException();
        }
    }

    public boolean isConnected() {
        if (!isConnected) return false;
        return tag.isPresent(HANDLE);
    }

    public void setTimeout(int ms) {
        tag.setTimeout(TECH_NFCA, ms);
    }

    public byte[] transceive(byte[] data) throws IOException {
        if (connectedTech != TECH_NFCA) throw new IllegalStateException("Call connect() first!");
        SimTag.Result r = tag.transceive(data);
        if (r == null) throw new IOException("transceive failed");
        if (r.status == SimTag.RESULT_SUCCESS) return r.data;
        if (r.status == SimTag.RESULT_TAGLOST) throw new TagLost("Tag was lost.");
        throw new IOException("Transceive failed");
    }

    public void close() {
        tag.resetTimeouts();
        tag.reconnect(HANDLE);
        isConnected = false;
        connectedTech = -1;
    }
}
